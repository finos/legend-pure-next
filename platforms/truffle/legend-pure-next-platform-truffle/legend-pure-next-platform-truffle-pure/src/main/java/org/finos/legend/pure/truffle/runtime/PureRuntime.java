// Copyright 2024 Goldman Sachs
// ©2026 JP Morgan Chase & Co. All rights reserved.
//
// Licensed under the Apache License, Version 2.0 (the "License");
// you may not use this file except in compliance with the License.
// You may obtain a copy of the License at
//
//      http://www.apache.org/licenses/LICENSE-2.0
//
// Unless required by applicable law or agreed to in writing, software
// distributed under the License is distributed on an "AS IS" BASIS,
// WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
// See the License for the specific language governing permissions and
// limitations under the License.

package org.finos.legend.pure.truffle.runtime;

import org.finos.legend.pure.truffle.compiler.module.CompilationResult;
import org.finos.legend.pure.truffle.execution.PropertyAccessor;

import org.finos.legend.pure.truffle.execution.PureContext;
import org.finos.legend.pure.truffle.execution.PureLanguage;

import com.oracle.truffle.api.frame.FrameDescriptor;
import com.oracle.truffle.api.nodes.RootNode;
import org.finos.legend.pure.truffle.compiler.module.MetadataAccess;
import java.io.IOException;
import org.finos.legend.pure.truffle.compiler.module.pdbModule.PdbModule;
import org.finos.legend.pure.truffle.compiler.module.ModuleRegistry;
import org.finos.legend.pure.truffle.execution.ast.literal.AtomicValueNode;
import org.finos.legend.pure.truffle.execution.ast.PureNode;
import org.finos.legend.pure.truffle.execution.PureSourceHelper;
import org.finos.legend.pure.truffle.execution.natives.NativeRegistry;
import org.finos.legend.pure.truffle.execution.types.PureSequence;
import org.finos.legend.pure.truffle.execution.ast.root.PureRootNode;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.finos.legend.pure.truffle.grammar.TrufflePureParser;

/**
 * Plain Java entry point for running Pure code through the Truffle interpreter.
 *
 * <p>Mirrors bootstrap's {@code PureRuntime} Builder pattern. Bypasses the Polyglot
 * Context boundary: we don't embed Pure as a language; we just use Truffle
 * as an AST/execution runtime.</p>
 */
public final class PureRuntime
{
    private final org.graalvm.polyglot.Context polyglotContext;
    private final org.graalvm.polyglot.Engine engine;
    private final ByteArrayOutputStream graalLog;
    private final PureContext context;
    private final MetadataAccess resolver;

    private final org.eclipse.collections.api.list.ListIterable<org.finos.legend.pure.truffle.grammar.Language> languages;

    private PureRuntime(MetadataAccess resolver,
                        NativeRegistry natives,
                               List<? extends org.finos.legend.pure.truffle.grammar.GrammarExtension> grammarExtensions,
                               List<Path> sourceRoots,
                               Map<String, String> polyglotOptions,
                               org.eclipse.collections.api.list.ListIterable<org.finos.legend.pure.truffle.grammar.Language> languages)
    {
        this.resolver = resolver;
        this.languages = languages;

        // Register source roots before any AST is built — once a Source is
        // cached for a sourceId, later root additions don't update its content.
        for (Path root : sourceRoots)
        {
            PureSourceHelper.addSourceRoot(root);
        }

        // Build a shared Engine with the Graal compilation tripwire wired in:
        //   - TraceCompilation logs every `opt done` / `opt failed` event
        //   - err is redirected into a buffer we scan in graalCompilationFailures()
        //   - CompileImmediately forces every reached function through Tier-1
        //     so the tripwire surfaces bailouts in code paths the suite calls
        //     just once (Truffle's default lazy threshold ~10 invocations
        //     would otherwise hide them).
        // Skipped under native-image AOT — the runtime never JITs there, so
        // there are no compilation events and no risk of "Too deep inlining"
        // bailouts at all.
        if (org.graalvm.nativeimage.ImageInfo.inImageRuntimeCode())
        {
            this.graalLog = null;
            this.engine = null;
        }
        else
        {
            this.graalLog = new ByteArrayOutputStream();
            org.graalvm.polyglot.Engine.Builder engineBuilder = org.graalvm.polyglot.Engine.newBuilder()
                    .allowExperimentalOptions(true)
                    .err(new PrintStream(graalLog, true, StandardCharsets.UTF_8))
                    .option("engine.TraceCompilation", "true")
                    .option("engine.WarnInterpreterOnly", "false")
                    .option("engine.CompilationFailureAction", "Silent")
                    // Functions that call each other in a chain, as those the
                    // parser builds an expression with do (one per priority of
                    // the operators), are inlined into each other: with a large
                    // budget every one of them held all the others, and took
                    // 5 s or more to compile. At 100000 these six took 37 of
                    // the 62 s Graal spent on an in-memory run of the PCT.
                    .option("compiler.InliningExpansionBudget", "12000")
                    .option("compiler.InliningInliningBudget", "12000")
                    // Big enough that lambda-heavy parent FDs don't hit
                    // "Too deep inlining" PermanentBailouts or GraphTooBig
                    // bailouts. NOTE: this cannot double as a code-size guard
                    // for the AArch64 ±1MB branch-displacement range —
                    // measured: a graph within a 110000 cap still emitted a
                    // 1.17MB method (graph size does not bound code size),
                    // while the tighter cap made three legitimate compiler
                    // lambdas bail with GraphTooBig. The resulting
                    // BranchTargetOutOfBoundsException is instead classified
                    // as an unavoidable code-size bailout — see
                    // isUnavoidableCodeSizeBailout.
                    // NOTE: a GraphTooBig bailout landing marginally OVER this
                    // cap (e.g. 300008/300000) does NOT mean the cap is too
                    // tight — PE expands greedily until the budget is
                    // exhausted, so an expansion with unbounded appetite
                    // always lands "just over" WHATEVER the cap is (measured:
                    // raising to 340000 moved the same two parser-mapping
                    // bailouts to 340004/340102). Diagnose with
                    // `--engine-option compiler.TraceInlining=true` plus a
                    // temporarily-raised cap (the trace only prints for
                    // COMPLETED compiles) and -Dpure.truffle.graalLogDump.
                    // Past instance: a dead `fb instanceof PropertyAccessor`
                    // branch in PureDynamicObject.decodeFromFb devirtualized
                    // once the generated helpers were deleted and PE inlined
                    // a phantom read cycle 331 levels deep.
                    .option("compiler.MaximumGraalGraphSize", "300000")
                    // The write functions generated from the schema (pdb::gen)
                    // are huge, and under CompileImmediately produce
                    // pathological Graal units (multi-minute compiles,
                    // code-size bailouts, and compiler-thread OOM on
                    // writeDotApplication_body): they stay interpreted. The
                    // rest of the writer (pdb::fbb, pdb::writerHelper,
                    // pdb::archive), which they call for every field, is
                    // small, and compiled.
                    .option("engine.CompileOnly", "~platform::pure::pdb::gen::");
            // Instrument options (cpusampler.*, pureprofiler.*) and explicit
            // engine.* overrides must go on the Engine, not the Context — when
            // a Context shares an Engine, instrument-scope options can only
            // be set when the Engine is built. Routing them here lets
            // `--cpu-sampler` / `--pure-profiler` flags actually take effect.
            for (Map.Entry<String, String> e : polyglotOptions.entrySet())
            {
                if (isEngineOption(e.getKey()))
                {
                    engineBuilder.option(e.getKey(), e.getValue());
                }
            }
            this.engine = engineBuilder.build();
        }

        // Configure and create the Truffle polyglot context
        Map<String, org.finos.legend.pure.truffle.grammar.GrammarExtension> grammarMap = new LinkedHashMap<>();
        for (org.finos.legend.pure.truffle.grammar.GrammarExtension g : grammarExtensions)
        {
            if (grammarMap.put(g.grammarName(), g) != null)
            {
                throw new IllegalStateException("Duplicate grammar registration for '" + g.grammarName() + "'");
            }
        }
        PureLanguage.configure(resolver, natives, grammarMap);
        org.graalvm.polyglot.Context.Builder ctxBuilder = org.graalvm.polyglot.Context.newBuilder(PureLanguage.ID)
                .allowAllAccess(true)
                .allowExperimentalOptions(true);
        if (engine != null)
        {
            ctxBuilder.engine(engine);
        }
        for (Map.Entry<String, String> e : polyglotOptions.entrySet())
        {
            if (!isEngineOption(e.getKey()))
            {
                ctxBuilder.option(e.getKey(), e.getValue());
            }
        }
        this.polyglotContext = ctxBuilder.build();
        this.polyglotContext.initialize(PureLanguage.ID);
        this.polyglotContext.enter();

        // Get the PureContext created by the language
        this.context = PureLanguage.get(null);
        // compileSource compiles with this runtime's languages, as a build does.
        this.context.setCompilerExtensions(this::compilerExtensions);

        // Build the TrufflePureParser. The entire parse pipeline (top-level
        // dispatch + every section parser) runs through the Pure interpreter
        // loaded from parser-mappings.pdb; callers compose the section
        // registry as a Pure Pair list (see TrufflePureParser).
        this.context.setPureParser(TrufflePureParser.builder()
                .resolver(resolver)
                .languages(languages)
                .build());
    }

    private static boolean isEngineOption(String key)
    {
        // Engine-level instruments and engine.* options must be configured
        // when the Engine is built; setting them on a Context that shares
        // an Engine throws an IllegalArgumentException.
        return key.startsWith("engine.")
                || key.startsWith("compiler.")
                || key.startsWith("cpusampler")
                || key.startsWith("pureprofiler");
    }

    /**
     * Close the underlying polyglot context (and the shared Engine, if any).
     * Triggers any attached engine tools (e.g. {@code cpusampler}) to flush
     * their output, and flushes any in-flight Graal compilations to the
     * captured err buffer so {@link #graalCompilationFailures()} sees them.
     */
    public void close()
    {
        try
        {
            polyglotContext.leave();
        }
        catch (RuntimeException ignored)
        {
            // already left or never entered
        }
        polyglotContext.close();
        if (engine != null)
        {
            engine.close();
        }
        // Diagnostics: dump the FULL captured Graal err stream (all
        // engine.Trace* output, not just the opt-failed lines the tripwire
        // filters) when requested, e.g.
        //   -Dpure.truffle.graalLogDump=/tmp/graal.log \
        //   --engine-option engine.TraceInlining=true
        String dumpPath = System.getProperty("pure.truffle.graalLogDump");
        if (dumpPath != null && graalLog != null)
        {
            try
            {
                java.nio.file.Files.write(java.nio.file.Path.of(dumpPath), graalLog.toByteArray());
            }
            catch (java.io.IOException e)
            {
                System.err.println("Failed to dump graal log to " + dumpPath + ": " + e.getMessage());
            }
        }
    }

    /**
     * Lines from the captured Graal err stream that match {@code opt failed}.
     * Empty under native-image AOT (no JIT events at all).
     *
     * <p>Callers should invoke {@link #close()} first so in-flight Graal
     * compilations have flushed their events into the buffer.</p>
     */
    public List<String> graalCompilationFailures()
    {
        if (graalLog == null)
        {
            return List.of();
        }
        return graalLog.toString(StandardCharsets.UTF_8).lines()
                .filter(line -> line.contains("opt failed"))
                .collect(Collectors.toList());
    }

    /**
     * Subset of {@link #graalCompilationFailures()} that excludes bailouts
     * we cannot fix by tuning Truffle — specifically HotSpot's per-method
     * code-installation size ceiling ("Code installation failed: code is
     * too large"). That limit is a JVM property (max emitted machine-code
     * bytes per installed method, dictated by branch-displacement encoding);
     * no {@code engine.*} or {@code compiler.*} option lifts it, and the
     * affected lambda gracefully stays Tier-1 without breaking correctness.
     *
     * <p>Tripwires that translate failures into process exit / test failures
     * should call this variant; the unfiltered {@link
     * #graalCompilationFailures()} remains for diagnostic / logging use.</p>
     */
    public List<String> graalActionableCompilationFailures()
    {
        return graalCompilationFailures().stream()
                .filter(line -> !isUnavoidableCodeSizeBailout(line))
                .collect(Collectors.toList());
    }

    /**
     * True for an {@code opt failed} line whose bailout reason is a
     * per-method code-size ceiling no configuration can lift. Two forms:
     * <ul>
     * <li>"Code installation failed: code is too large" — HotSpot's
     * code-installation ceiling;</li>
     * <li>{@code BranchTargetOutOfBoundsException} — the Graal AArch64
     * assembler's ±1MB branch-displacement limit (it emits no far-branch
     * veneers for huge methods).</li>
     * </ul>
     * Both degrade gracefully: the method stays Tier 1.
     *
     * <p>Tolerating the AArch64 form was decided (2026-07-05) after every
     * alternative was tried and measured on the parser's mutually-recursive
     * expression ladder, whose FULL inlining at Tier 2 exceeds 1MB from
     * whichever entry point gets hot: hoisting fold-lambda bodies into named
     * step functions (failure moved to the next entry point);
     * MaximumGraalGraphSize 200000 (still emitted a 1.19MB method); 110000
     * (still emitted 1.17MB — graph size does not bound code size — AND made
     * three legitimate big compiler lambdas bail with GraphTooBig). Source
     * splitting remains good hygiene for Tier-1 units (keep the buildXxxStep
     * pattern in mapping_value_spec.pure), but it cannot prevent Tier-2
     * ladder inlining.</p>
     */
    public static boolean isUnavoidableCodeSizeBailout(String optFailedLine)
    {
        return optFailedLine != null
                && (optFailedLine.contains("Code installation failed: code is too large")
                        || optFailedLine.contains("BranchTargetOutOfBoundsException"));
    }

    /**
     * Total Graal compilation events ({@code opt done} + {@code opt failed})
     * recorded during this runtime's lifetime. 0 under native-image AOT.
     */
    public long graalCompilationAttempts()
    {
        if (graalLog == null)
        {
            return 0;
        }
        return graalLog.toString(StandardCharsets.UTF_8).lines()
                .filter(line -> line.contains("opt done") || line.contains("opt failed"))
                .count();
    }

    public static final class Builder
    {
        private ModuleRegistry registry;
        private NativeRegistry natives;
        private final List<Path> sourceRoots = new ArrayList<>();
        private org.eclipse.collections.api.list.ListIterable<org.finos.legend.pure.truffle.grammar.Language> languages =
                org.eclipse.collections.api.factory.Lists.immutable.empty();
        private Path moduleRoot;
        private final Map<String, String> polyglotOptions = new LinkedHashMap<>();

        /** The registry this runtime resolves through, and registers the languages' modules in. Required. */
        public Builder withRegistry(ModuleRegistry registry)
        {
            this.registry = registry;
            return this;
        }

        /** Natives to install. Required: {@link NativeRegistry#createDefault()} is the usual choice. */
        public Builder withNatives(NativeRegistry natives)
        {
            this.natives = natives;
            return this;
        }

        /**
         * Register a directory whose contents should be embedded in Truffle
         * {@link com.oracle.truffle.api.source.Source} objects when their
         * sourceId resolves under it. Required for {@code --cpu-sampler}
         * flamegraphs to render Pure source lines.
         */
        public Builder withSourceRoot(Path root)
        {
            if (root != null)
            {
                this.sourceRoots.add(root);
            }
            return this;
        }

        /**
         * Pass through a polyglot engine option, e.g.
         * {@code option("cpusampler", "true")}.
         */
        public Builder withPolyglotOption(String key, String value)
        {
            this.polyglotOptions.put(key, value);
            return this;
        }

        /**
         * Force Graal to compile every reached CallTarget on first invocation
         * (no warm-up threshold). Sets {@code engine.CompileImmediately=true}.
         *
         * <p>Use this in functional tests so the graalCompilationFailures
         * tripwire sees a compilation event for every Pure function the test
         * suite touches — without it, single-call paths stay in the interpreter
         * and any inlining bailout in them slips by silently. Off by default
         * in production runs (CLI compile/execute) where it would multiply
         * startup cost.</p>
         *
         * <p>Explicit calls override the {@code pure.truffle.compileImmediately}
         * system-property default. Pass {@code false} from benchmarks to keep
         * measuring steady-state warm wall regardless of the property.</p>
         */
        public Builder withCompileImmediately(boolean enabled)
        {
            this.polyglotOptions.put("engine.CompileImmediately", String.valueOf(enabled));
            return this;
        }

        /**
         * The extensions this runtime parses and compiles beyond {@code ###Pure} — {@code DiagramLanguage.all()},
         * say. {@code ###Pure} is never optional, so {@code build()} puts {@code PureLanguage.all()} first unless
         * the list already names it. Their MODULES are opened by {@code build()} (with {@code withModuleRoot})
         * from each language's own manifest, so a host names languages rather than repeating module lists.
         */
        public Builder withLanguages(
                org.eclipse.collections.api.list.ListIterable<org.finos.legend.pure.truffle.grammar.Language> languages)
        {
            this.languages = languages;
            return this;
        }

        /**
         * Where the repo-relative module paths a language declares are resolved from. Required as soon as a
         * language declares any.
         */
        public Builder withModuleRoot(Path root)
        {
            this.moduleRoot = root;
            return this;
        }

        public PureRuntime build()
        {
            if (registry == null)
            {
                throw new IllegalStateException("PureRuntime needs withRegistry(...)");
            }
            if (natives == null)
            {
                throw new IllegalStateException("PureRuntime needs withNatives(...) — NativeRegistry.createDefault() for the built-in natives");
            }
            // ###Pure is never optional, so it is always there: the always-active languages first, unless
            // the host already named them — as on the Java platform and in JavaScript. Its compiler
            // extension is what writes m3's elements to a PDB.
            if (languages.noneSatisfy(org.finos.legend.pure.truffle.grammar.Language::bundled))
            {
                languages = org.finos.legend.pure.truffle.grammar.PureLanguage.all().newWithAll(languages);
            }
            // Every installed language's PDB schema — m3's from ###Pure, a generated fragment from each
            // extension whose elements have a PDB form; without one, a PDB holding those elements fails to
            // decode. From the class path, so it does not depend on withModuleRoot.
            languages.forEach(org.finos.legend.pure.truffle.compiler.module.pdbModule.GenericFbDecoder::registerLanguage);
            registerDeclaredModules();
            // System-property default: the test JVM flags set this so every
            // test that drives PureRuntime gets aggressive JIT
            // automatically. Explicit withCompileImmediately(...) calls win.
            if (!polyglotOptions.containsKey("engine.CompileImmediately"))
            {
                String prop = System.getProperty("pure.truffle.compileImmediately");
                if (prop != null)
                {
                    polyglotOptions.put("engine.CompileImmediately", prop);
                }
            }
            // Top is the engine's own grammar — it splits a file into sections and belongs to no language.
            // Every other grammar, M3 included, comes from the language that declares it.
            org.eclipse.collections.api.list.MutableList<org.finos.legend.pure.truffle.grammar.GrammarExtension> allGrammars =
                    org.eclipse.collections.api.factory.Lists.mutable.with(new org.finos.legend.pure.truffle.grammar.TopGrammarExtension());
            languages.forEach((language) ->
            {
                if (language.grammar() != null
                        && allGrammars.noneSatisfy((g) -> g.grammarName().equals(language.grammar().grammarName())))
                {
                    allGrammars.add(language.grammar());
                }
            });
            NativeRegistry all = withLanguageNatives();
            checkNatives(all);
            return new PureRuntime(registry, all, allGrammars, sourceRoots, polyglotOptions, languages);
        }

        /**
         * The host's natives and every language's own — in a new registry, the host's left as it was given.
         *
         * <p>Each language's are checked against what its module DECLARES, when that module is loaded: a
         * native it declares with no implementation here, or an implementation of a native it does not
         * declare, fails the build naming both — rather than a call failing later, or a stale implementation
         * lingering. A language whose module is not loaded (yet) still has its natives installed, so the
         * module can arrive late; it is checked when it is there.</p>
         */
        private NativeRegistry withLanguageNatives()
        {
            NativeRegistry all = NativeRegistry.empty().registerAll(natives);
            languages.select((language) -> language.natives() != null).forEach((language) ->
            {
                NativeRegistry own = NativeRegistry.empty();
                language.natives().registerAll(own);
                org.finos.legend.pure.truffle.compiler.module.Module module =
                        language.module() == null ? null : registry.module(language.module());
                if (module != null)
                {
                    org.eclipse.collections.api.set.SetIterable<String> declared = declaredNatives(module);
                    org.eclipse.collections.api.set.SetIterable<String> missing = declared.difference(own.signatures());
                    org.eclipse.collections.api.set.SetIterable<String> undeclared = own.signatures().difference(declared);
                    if (missing.notEmpty() || undeclared.notEmpty())
                    {
                        throw new IllegalStateException("the natives of the language '" + language.name() + "' on Truffle do not match its module '"
                                + module.name() + "'"
                                + (missing.isEmpty() ? "" : "; declared but not implemented: " + missing.toSortedList().makeString(", "))
                                + (undeclared.isEmpty() ? "" : "; implemented but not declared: " + undeclared.toSortedList().makeString(", ")));
                    }
                }
                all.registerAll(own);
            });
            return all;
        }

        /**
         * The natives against what the loaded modules declare, keyed by full id: every native a loaded module
         * declares is implemented here (an entry, or lowered by the AST builder itself), and no entry is for an
         * element that is not a native — a function written in Pure is never replaced. An entry for an element
         * no loaded module has is inert: its module is not loaded.
         */
        private void checkNatives(NativeRegistry all)
        {
            org.eclipse.collections.api.list.MutableList<org.finos.legend.pure.truffle.compiler.module.Module> modules =
                    org.eclipse.collections.impl.factory.Lists.mutable.withAll(registry.modules());
            org.eclipse.collections.api.list.MutableList<String> missing = modules
                    .flatCollect((module) -> org.eclipse.collections.impl.factory.Sets.adapt(module.elementPaths()).select(module::isNativeFunction))
                    .reject((id) -> all.signatures().contains(id) || org.finos.legend.pure.truffle.execution.PureASTBuilder.LOWERED_NATIVES.contains(id)
                            || org.finos.legend.pure.truffle.execution.PureASTBuilder.NOT_ON_THIS_PLATFORM.containsKey(id))
                    .distinct().sortThis();
            org.eclipse.collections.api.list.MutableList<String> listedAsMissing = all.signatures()
                    .select(org.finos.legend.pure.truffle.execution.PureASTBuilder.NOT_ON_THIS_PLATFORM::containsKey)
                    .toSortedList();
            org.eclipse.collections.api.list.MutableList<String> notNatives = all.signatures()
                    .select((id) -> registry.hasElement(id) && modules.noneSatisfy((module) -> module.isNativeFunction(id)))
                    .toSortedList();
            if (missing.notEmpty() || notNatives.notEmpty() || listedAsMissing.notEmpty())
            {
                throw new IllegalStateException("the natives on Truffle do not match the loaded modules"
                        + (missing.isEmpty() ? "" : "; declared but not implemented: " + missing.makeString(", "))
                        + (listedAsMissing.isEmpty() ? "" : "; implemented but listed as not on this platform: " + listedAsMissing.makeString(", "))
                        + (notNatives.isEmpty() ? "" : "; implemented but not natives (a function written in Pure is never replaced): " + notNatives.makeString(", ")));
            }
        }

        /** The full ids of the native functions {@code module} declares: how a language's natives are keyed. */
        private static org.eclipse.collections.api.set.SetIterable<String> declaredNatives(org.finos.legend.pure.truffle.compiler.module.Module module)
        {
            return org.eclipse.collections.impl.factory.Sets.adapt(module.elementPaths()).select(module::isNativeFunction);
        }

        /**
         * Register what the languages DECLARE, so a host names its languages and never repeats their module
         * lists. Each language's {@code pdbs} comes from its own manifest; paths are repo-relative, so
         * {@code withModuleRoot} anchors them.
         *
         * <p>This platform adds nothing of its own to make Pure runnable — it runs Pure directly — so a
         * language's list is the whole of it, unlike the Java and JavaScript platforms which each bring a
         * translator.</p>
         *
         * <p>Only with {@code withModuleRoot}: without one the host's registry is all there is — the CLI's
         * {@code --pdb} list, say — and nothing is opened on its behalf. A module already registered is left
         * alone.</p>
         */
        private void registerDeclaredModules()
        {
            org.eclipse.collections.api.list.MutableList<String> declared =
                    org.eclipse.collections.api.factory.Lists.mutable.empty();
            languages.forEach((language) -> declared.addAllIterable(language.pdbs()));
            if (declared.isEmpty())
            {
                return;
            }
            if (moduleRoot == null)
            {
                // No root, nothing opened: the host's registry is what this runtime has. That is the host's
                // explicit choice (the CLI's --pdb list, a test that needs only core.pdb), not a default —
                // build() adds nothing it was not asked for. A language whose module is absent is inert.
                return;
            }
            declared.distinct().forEach((pdb) ->
            {
                try
                {
                    PdbModule module = PdbModule.open(moduleRoot.resolve(pdb));
                    if (registry.module(module.name()) == null)
                    {
                        registry.register(module);
                    }
                }
                catch (IOException e)
                {
                    throw new RuntimeException("cannot open the module '" + pdb + "' a language declares", e);
                }
            });
        }
    }

    public static Builder builder()
    {
        return new Builder();
    }

    // The overload taking the LANGUAGES' compiler passes. Each of the three passes ends in a catch-all arm
    // that ignores what it does not recognise, and an extension fills that arm; without it a `###Diagram`
    // section parsed and then produced nothing.
    private static final String COMPILE_FN_PATH =
            "platform::pure::compiler::compile_PureFile_MANY__CompilerExtension_MANY__Boolean_1__CompilationResult_1_";

    /** The registry this runtime resolves through. */
    public MetadataAccess registry()
    {
        return resolver;
    }

    /** The languages this runtime parses and compiles: {@code ###Pure}'s first, then the host's extensions. */
    public org.eclipse.collections.api.list.ListIterable<org.finos.legend.pure.truffle.grammar.Language> languages()
    {
        return languages;
    }

    /**
     * Compile, in dependency order, the in-memory modules with code: parse their sources, compile them with
     * compiler-pure, and replace each module's elements with the result, so later modules and {@link #execute}
     * see the fresh elements. Stops at the first module that fails; that module keeps its previous elements.
     */
    public CompilationResult compile()
    {
        ModuleRegistry registry = moduleRegistry();
        List<Object> elements = new ArrayList<>();
        List<String> errors = new ArrayList<>();
        for (org.finos.legend.pure.truffle.compiler.module.Module module : new ArrayList<>(registry.modules()))
        {
            if (module instanceof org.finos.legend.pure.truffle.compiler.module.inMemoryModule.InMemoryModule inMemory && inMemory.hasCode()
                    && !compileModule(registry, inMemory, elements, errors))
            {
                break;
            }
        }
        return new CompilationResult(List.copyOf(elements), List.copyOf(errors));
    }

    /**
     * The compiler passes every installed language contributes, as a Pure sequence.
     *
     * <p>GUARDED on the element being present: an extension whose Pure module is not registered contributes
     * nothing rather than failing, which is what lets a module arrive late.</p>
     */
    /**
     * The compiler passes of this runtime's languages — what {@link #compile()} hands compiler-pure — for a host
     * that compiles a module itself (`pure-truffle compile`), so a module compiled that way and one compiled in
     * memory see the same languages.
     */
    public org.finos.legend.pure.truffle.execution.types.ObjectSequence compilerExtensions()
    {
        return compilerExtensions(moduleRegistry());
    }

    private org.finos.legend.pure.truffle.execution.types.ObjectSequence compilerExtensions(ModuleRegistry registry)
    {
        org.eclipse.collections.api.list.MutableList<Object> extensions =
                org.eclipse.collections.api.factory.Lists.mutable.empty();
        languages.forEach((language) ->
        {
            String path = language.compilerExtension();
            if (path == null)
            {
                return;
            }
            Object element = registry.getElement(path);
            if (element == null)
            {
                return;
            }
            Object value = execute(element);
            if (value instanceof PureSequence seq)
            {
                for (int i = 0; i < seq.size(); i++)
                {
                    extensions.add(seq.getBoxed(i));
                }
            }
            else if (value != null)
            {
                extensions.add(value);
            }
        });
        return new org.finos.legend.pure.truffle.execution.types.ObjectSequence(extensions.toArray());
    }

    private boolean compileModule(ModuleRegistry registry, org.finos.legend.pure.truffle.compiler.module.inMemoryModule.InMemoryModule module,
                                  List<Object> elements, List<String> errors)
    {
        Object compileFn = registry.getElement(COMPILE_FN_PATH);
        if (compileFn == null)
        {
            throw new IllegalStateException("compiler.pdb must be registered to compile (" + COMPILE_FN_PATH + ")");
        }
        // Compile against the registry without the module (and the modules depending on it), so its current
        // elements don't shadow what its sources declare; put back the fresh module, or the old one on failure.
        List<org.finos.legend.pure.truffle.compiler.module.Module> removed = unregisterWithDependents(registry, module.name());
        List<org.finos.legend.pure.truffle.compiler.module.Module> restore = removed;
        try
        {
            org.finos.legend.pure.truffle.grammar.TrufflePureParser parser =
                    org.finos.legend.pure.truffle.grammar.TrufflePureParser.builder()
                            .resolver(registry).languages(languages).build();
            List<Object> files = new ArrayList<>();
            for (Map.Entry<String, String> source : module.sources().entrySet())
            {
                files.add(parser.parse(source.getKey(), source.getValue()));
            }
            Object result = execute(compileFn,
                    new org.finos.legend.pure.truffle.execution.types.ObjectSequence(files.toArray()),
                    compilerExtensions(registry), Boolean.TRUE);
            Object errorsObj = org.finos.legend.pure.truffle.compiler.helper._Any.read(result, "errors");
            if (errorsObj instanceof PureSequence errorSeq && errorSeq.size() > 0)
            {
                for (int i = 0; i < errorSeq.size(); i++)
                {
                    errors.add(String.valueOf(errorSeq.getBoxed(i)));
                }
                return false;
            }
            Object elementsObj = org.finos.legend.pure.truffle.compiler.helper._Any.read(result, "elements");
            PureSequence compiled = elementsObj instanceof PureSequence seq ? seq : new org.finos.legend.pure.truffle.execution.types.ObjectSequence(new Object[0]);
            restore = new ArrayList<>(removed);
            restore.set(0, module.withElements(compiled, registry));
            for (int i = 0; i < compiled.size(); i++)
            {
                elements.add(compiled.getBoxed(i));
            }
            return true;
        }
        catch (RuntimeException e)
        {
            errors.add(module.name() + ": " + e.getMessage());
            return false;
        }
        finally
        {
            for (org.finos.legend.pure.truffle.compiler.module.Module m : restore)
            {
                registry.register(m);
            }
        }
    }

    /** Unregister {@code name} and every module depending on it; returns them in registration order ({@code name} first). */
    private static List<org.finos.legend.pure.truffle.compiler.module.Module> unregisterWithDependents(ModuleRegistry registry, String name)
    {
        java.util.Set<String> names = new java.util.HashSet<>(List.of(name));
        List<org.finos.legend.pure.truffle.compiler.module.Module> removed = new ArrayList<>();
        for (org.finos.legend.pure.truffle.compiler.module.Module m : registry.modules())
        {
            if (m.name().equals(name) || m.dependencies().stream().anyMatch(names::contains))
            {
                names.add(m.name());
                removed.add(m);
            }
        }
        registry.unregister(name);
        return removed;
    }

    private ModuleRegistry moduleRegistry()
    {
        if (resolver instanceof ModuleRegistry registry)
        {
            return registry;
        }
        throw new IllegalStateException("setSource/compile need the runtime built withRegistry(ModuleRegistry)");
    }


    /**
     * Execute a compiled {@link FunctionDefinition} with the given raw Java args.
     * Uses StandaloneEvaluator as primary path. TruffleEvaluator stays on
     * EvaluatorHolder for BridgedNativeCallNode fallback on remaining bridge
     * signatures.
     */
    public Object execute(Object function, Object... args)
    {
        context.beginExecution();
        try
        {
            Object result = context.executeFunction(function, args);
            if (result instanceof PureSequence ps && ps.isEmpty())
            {
                return null;
            }
            return result;
        }
        finally
        {
            context.endExecution();
        }
    }

    /**
     * Phase A smoke test — compiles and runs a constant-returning RootNode.
     */
    public static Object hello()
    {
        PureNode body = new AtomicValueNode(42L);
        RootNode root = new PureRootNode(null, "hello", FrameDescriptor.newBuilder().build(), body);
        return root.getCallTarget().call();
    }
}
