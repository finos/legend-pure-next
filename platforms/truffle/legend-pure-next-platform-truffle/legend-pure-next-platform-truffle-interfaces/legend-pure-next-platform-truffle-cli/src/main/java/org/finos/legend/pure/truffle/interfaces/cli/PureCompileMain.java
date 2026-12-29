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

package org.finos.legend.pure.truffle.interfaces.cli;

import org.eclipse.collections.api.factory.Lists;
import org.finos.legend.pure.truffle.compiler.module.ModuleRegistry;
import org.finos.legend.pure.truffle.compiler.module.pdbModule.PdbModule;
import org.finos.legend.pure.truffle.execution.natives.NativeRegistry;
import org.finos.legend.pure.truffle.extensions.diagram.DiagramLanguage;
import org.finos.legend.pure.truffle.extensions.mapping.MappingLanguage;
import org.finos.legend.pure.truffle.extensions.relational.RelationalLanguage;
import org.finos.legend.pure.truffle.extensions.graph.GraphLanguage;
import org.finos.legend.pure.truffle.extensions.tds.TdsLanguage;
import org.finos.legend.pure.truffle.grammar.PureLanguage;
import org.finos.legend.pure.truffle.runtime.PureRuntime;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Standalone entry point for running Pure functions through the Truffle
 * interpreter. JVM-mode today; Native Image packaging comes in Phase F.
 *
 * <p>Mirrors the {@code execute} subcommand of {@code pure-interpreted}:</p>
 * <pre>
 *   pure-truffle execute --pdb core.pdb --pdb compiler.pdb \
 *       --function platform::pure::some::fn_... \
 *       [--args arg1 arg2 ...]
 * </pre>
 *
 * <p>Profiling: pass {@code --cpu-sampler} (optionally with
 * {@code --cpu-sampler-period}, {@code --cpu-sampler-output},
 * {@code --cpu-sampler-output-file}) to attach Truffle's polyglot CPU sampler
 * for the run. To get readable Pure source locations in the report, pass
 * {@code --source-root <dir>} (repeatable) for each directory whose tree the
 * sourceIds in the PDB are relative to (typically {@code compiler-pure} for
 * compiler PDBs).</p>
 */
public final class PureCompileMain
{
    private PureCompileMain()
    {
    }

    public static void main(String[] args) throws Exception
    {
        if (args.length == 0 || "--help".equals(args[0]) || "-h".equals(args[0]))
        {
            printUsage();
            System.exit(args.length == 0 ? 1 : 0);
        }

        String command = args[0];
        String[] rest = Arrays.copyOfRange(args, 1, args.length);
        switch (command)
        {
            case "compile" -> compile(rest);
            case "execute" -> execute(rest);
            case "execute-from-memory" -> executeFromMemory(rest);
            default ->
            {
                System.err.println("Unknown command: " + command);
                printUsage();
                System.exit(1);
            }
        }
    }

    private static void printUsage()
    {
        System.err.println("Usage: pure-truffle <command> [options]");
        System.err.println();
        System.err.println("Commands:");
        System.err.println("  compile --base-pdb <file>... --source <dir> --output-dir <dir> [--tests <mode>]   Compile Pure sources against base PDB(s)");
        System.err.println("  execute --pdb <file>... --function <path> [--args <arg>...]   Execute a Pure function");
        System.err.println("  execute-from-memory --pdb <file>... --source-dir <dir>... --function <path> [--args <arg>...]   Compile sources to an in-memory module then execute a function");
        System.err.println();
        System.err.println("Profiling options (work for both commands):");
        System.err.println("  --source-root <dir>             Probe <dir>/<sourceId> to embed Pure source content (repeatable)");
        System.err.println("  --cpu-sampler                   Attach Truffle's polyglot CPU sampler");
        System.err.println("  --cpu-sampler-period <ms>       Sampling period in milliseconds (default: 10)");
        System.err.println("  --cpu-sampler-output <fmt>      histogram | json | flamegraph (default: histogram)");
        System.err.println("  --cpu-sampler-output-file <p>   Write report to <p> instead of stdout");
        System.err.println("  --cpu-sampler-show-tiers        Show JIT tier breakdown in the histogram");
        System.err.println("  --pure-profiler                 Per-Pure-function CPU profiler (works under libgraal,");
        System.err.println("                                  unlike --cpu-sampler — uses Truffle instrumentation)");
        System.err.println("  --pure-profiler-output-file <p> Write Pure profiler histogram to <p> instead of stdout");
        System.err.println("  --pure-profiler-top <n>         Show top <n> entries (default: 50)");
        System.err.println();
        System.err.println("Runs the Pure compiler / executor through the GraalVM Truffle interpreter.");
    }

    /**
     * Mutable accumulator for the cross-cutting CLI options (source roots and
     * cpu-sampler flags) that {@link #compile(String[])} and
     * {@link #execute(String[])} both honour. We strip recognised flags from
     * the argv during parsing; whatever remains is the subcommand-specific
     * options.
     */
    private static final class ProfilingOptions
    {
        final List<Path> sourceRoots = new ArrayList<>();
        final Map<String, String> polyglotOptions = new LinkedHashMap<>();
        boolean cpuSampler;

        void apply(PureRuntime.Builder b)
        {
            sourceRoots.forEach(b::withSourceRoot);
            polyglotOptions.forEach(b::withPolyglotOption);
        }
    }

    /**
     * Strip {@code --source-root}, {@code --cpu-sampler*} flags out of {@code args},
     * accumulating them on {@code opts}. Returns the residual arg list with those
     * flags removed.
     */
    private static String[] consumeProfilingFlags(String[] args, ProfilingOptions opts)
    {
        List<String> rest = new ArrayList<>(args.length);
        for (int i = 0; i < args.length; i++)
        {
            String a = args[i];
            switch (a)
            {
                case "--source-root" -> opts.sourceRoots.add(Path.of(args[++i]));
                // Generic polyglot option passthrough for diagnostics, e.g.
                // --engine-option engine.TraceInlining=true
                case "--engine-option" ->
                {
                    String kv = args[++i];
                    int eq = kv.indexOf('=');
                    if (eq <= 0)
                    {
                        throw new IllegalArgumentException("--engine-option expects key=value, got: " + kv);
                    }
                    opts.polyglotOptions.put(kv.substring(0, eq), kv.substring(eq + 1));
                }
                case "--cpu-sampler" ->
                {
                    opts.cpuSampler = true;
                    opts.polyglotOptions.put("cpusampler", "true");
                }
                case "--cpu-sampler-period" ->
                {
                    opts.cpuSampler = true;
                    opts.polyglotOptions.put("cpusampler", "true");
                    opts.polyglotOptions.put("cpusampler.Period", args[++i]);
                }
                case "--cpu-sampler-output" ->
                {
                    opts.cpuSampler = true;
                    opts.polyglotOptions.put("cpusampler", "true");
                    opts.polyglotOptions.put("cpusampler.Output", args[++i]);
                }
                case "--cpu-sampler-output-file" ->
                {
                    opts.cpuSampler = true;
                    opts.polyglotOptions.put("cpusampler", "true");
                    opts.polyglotOptions.put("cpusampler.OutputFile", args[++i]);
                }
                case "--cpu-sampler-show-tiers" ->
                {
                    opts.cpuSampler = true;
                    opts.polyglotOptions.put("cpusampler", "true");
                    opts.polyglotOptions.put("cpusampler.ShowTiers", "true");
                }
                case "--pure-profiler" -> opts.polyglotOptions.put("pureprofiler", "true");
                case "--pure-profiler-output-file" ->
                {
                    opts.polyglotOptions.put("pureprofiler", "true");
                    opts.polyglotOptions.put("pureprofiler.OutputFile", args[++i]);
                }
                case "--pure-profiler-top" ->
                {
                    opts.polyglotOptions.put("pureprofiler", "true");
                    opts.polyglotOptions.put("pureprofiler.Top", args[++i]);
                }
                default -> rest.add(a);
            }
        }
        return rest.toArray(String[]::new);
    }

    private static void compile(String[] args) throws Exception
    {
        ProfilingOptions profiling = new ProfilingOptions();
        args = consumeProfilingFlags(args, profiling);

        List<String> basePdbPaths = new ArrayList<>();
        List<Path> sources = new ArrayList<>();
        String outputDir = null;
        org.finos.legend.pure.truffle.compiler.module.TestElementFilter.Mode mode =
                org.finos.legend.pure.truffle.compiler.module.TestElementFilter.Mode.NONE;
        for (int i = 0; i < args.length; i++)
        {
            switch (args[i])
            {
                case "--base-pdb" -> basePdbPaths.add(args[++i]);
                case "--source" -> sources.add(Path.of(args[++i]));   // repeatable: code/ and generated/
                case "--output-dir" -> outputDir = args[++i];
                case "--tests" -> mode = org.finos.legend.pure.truffle.compiler.module.TestElementFilter.Mode.parse(args[++i]);
                default -> throw new IllegalArgumentException("Unknown option: " + args[i]);
            }
        }

        if (basePdbPaths.isEmpty() || sources.isEmpty() || outputDir == null)
        {
            System.err.println("Usage: pure-truffle compile --base-pdb <file>... --source <dir>... --output-dir <dir> [--tests {none|with|only|split}]");
            System.err.println("  Output filename comes from the module manifest 'name' field.");
            System.exit(1);
        }

        // If --source-root wasn't given, default to the source directories we're
        // compiling — their files match the sourceIds the parser embeds in the PDB.
        if (profiling.sourceRoots.isEmpty())
        {
            profiling.sourceRoots.addAll(sources);
        }

        List<Path> basePdbs = new ArrayList<>();
        for (String p : basePdbPaths)
        {
            basePdbs.add(Path.of(p));
        }
        // The same languages as execute: a module's ###Diagram (or other extension) section parses and
        // compiles here exactly as it does when the runtime compiles in memory.
        org.finos.legend.pure.truffle.runtime.compilation.TruffleCompilerBinaryBuilder.compile(
                basePdbs, sources, Path.of(outputDir), mode, languages(),
                profiling::apply);
    }

    /**
     * THE COMPOSITION ROOT, shared by every command: every extension this CLI was linked against — ###Pure is
     * always there, put first by build(). That registers each language's grammar, section parser and
     * compiler passes. An extension stays inert until its own module is loaded.
     */
    private static org.eclipse.collections.api.list.ListIterable<org.finos.legend.pure.truffle.grammar.Language> languages()
    {
        return DiagramLanguage.all().newWithAll(GraphLanguage.all()).newWithAll(TdsLanguage.all()).newWithAll(MappingLanguage.all()).newWithAll(RelationalLanguage.all());   // ###Pure is always there
    }

    private static void execute(String[] args) throws Exception
    {
        ProfilingOptions profiling = new ProfilingOptions();
        args = consumeProfilingFlags(args, profiling);

        List<String> pdbPaths = new ArrayList<>();
        String function = null;
        List<String> fnArgs = new ArrayList<>();
        // See the note in the compile mode above.
        Path moduleRoot = null;

        for (int i = 0; i < args.length; i++)
        {
            switch (args[i])
            {
                case "--root" -> moduleRoot = Path.of(args[++i]);
                case "--pdb" -> pdbPaths.add(args[++i]);
                case "--function" -> function = args[++i];
                case "--strict-jit" -> strictJit = true;
                case "--args" ->
                {
                    while (i + 1 < args.length && !args[i + 1].startsWith("--"))
                    {
                        fnArgs.add(args[++i]);
                    }
                }
                default -> throw new IllegalArgumentException("Unknown option: " + args[i]);
            }
        }

        if (pdbPaths.isEmpty() || function == null)
        {
            System.err.println("Usage: pure-truffle execute --pdb <file>... --function <path> [--strict-jit] [--args <arg>...]");
            System.exit(1);
        }


        // Build truffle PDB pdbModules + module registry. Identity (name +
        // dependencies) comes from each archive's embedded manifest; the
        // registry resolves cross-module references in registration order.
        java.util.List<PdbModule> pdbModules = new java.util.ArrayList<>();
        ModuleRegistry registry =
                new ModuleRegistry();
        for (String p : modulesToOpen(moduleRoot, pdbPaths))
        {
            PdbModule pdbModule =
                    PdbModule.open(java.nio.file.Path.of(p));
            registry.register(pdbModule);
            pdbModules.add(pdbModule);
        }
        // Wire composite registry into each pdbModule for cross-module FBW resolution
        for (var pdbModule : pdbModules) pdbModule.setResolver(registry);

        // Section parsers (CompiledGraph / CompilerStats / TestFile /
        // ReverseIndex / Error) come from compiler-pure's testSectionParsers()
        // via TrufflePureParser's Pure-side registry; no Java extensions needed.
        PureRuntime.Builder runtimeBuilder = PureRuntime.builder()
                .withRegistry(registry)
                .withNatives(NativeRegistry.createDefault())
                // The composition root — see languages().
                .withLanguages(languages());
        profiling.apply(runtimeBuilder);
        if (strictJit)
        {
            runtimeBuilder.withCompileImmediately(true);
        }
        PureRuntime runtime = runtimeBuilder.build();
        // Decoding needs the languages' schema, which build() installs: preload after it. Then globally
        // validate cross-references so any missing dependency PDB (e.g. forgot --pdb shared/core.pdb)
        // fails here with a clear "missing class" diagnostic instead of a downstream NPE.
        for (var pdbModule : pdbModules) pdbModule.preloadAll();
        registry.validate();

        try
        {
            Object fd = registry.getElement(function);
            if (fd == null)
            {
                System.err.println("Function not found: " + function);
                System.exit(1);
            }

            Object result = runtime.execute(fd, fnArgs.toArray());
            if (result != null)
            {
                System.out.println(result);
            }
        }
        finally
        {
            // Closing the polyglot context flushes any attached engine tools
            // (cpusampler, etc.) so their reports actually print, and any
            // in-flight Graal compilations write their `opt failed` events
            // into the captured err buffer before we scan it below.
            runtime.close();
            failOnGraalCompilationFailures(runtime);
        }
    }

    /**
     * {@code execute-from-memory}: same shape as {@link #execute}, but
     * additionally compiles every Pure source under each {@code --source-dir}
     * via Pure-on-Truffle and registers the filtered result as an in-memory
     * module before resolving {@code --function}. Used by the
     * {@code inMemory} variants of the suites to drive
     * {@code runTests} / {@code runPCTTests} over freshly-compiled tests
     * instead of {@code core-tests.pdb} — exercising the from-source code
     * path end-to-end without staging a PDB on disk.
     *
     * <p>Filter rule mirrors {@code TestElementFilter.isTestElement} (the
     * bootstrap's core.pdb / core-tests.pdb split): keep test-stereotyped
     * functions and every {@code Package} PDO; everything else (library
     * helpers, profiles) must come through the registry from the base PDBs.
     * See {@link org.finos.legend.pure.truffle.runtime.compilation.TruffleFromMemoryRunner}.</p>
     */
    private static void executeFromMemory(String[] args) throws Exception
    {
        ProfilingOptions profiling = new ProfilingOptions();
        args = consumeProfilingFlags(args, profiling);

        List<String> pdbPaths = new ArrayList<>();
        List<String> sourceDirs = new ArrayList<>();
        String function = null;
        List<String> fnArgs = new ArrayList<>();
        // See the note in `execute` above.
        Path moduleRoot = null;

        for (int i = 0; i < args.length; i++)
        {
            switch (args[i])
            {
                case "--root" -> moduleRoot = Path.of(args[++i]);
                case "--pdb" -> pdbPaths.add(args[++i]);
                case "--source-dir" -> sourceDirs.add(args[++i]);
                case "--function" -> function = args[++i];
                case "--strict-jit" -> strictJit = true;
                case "--args" ->
                {
                    while (i + 1 < args.length && !args[i + 1].startsWith("--"))
                    {
                        fnArgs.add(args[++i]);
                    }
                }
                default -> throw new IllegalArgumentException("Unknown option: " + args[i]);
            }
        }

        if (pdbPaths.isEmpty() || sourceDirs.isEmpty() || function == null)
        {
            System.err.println("Usage: pure-truffle execute-from-memory --pdb <file>... --source-dir <dir>... --function <path> [--args <arg>...]");
            System.exit(1);
        }

        // Same PDB-load + registry plumbing as execute().
        ModuleRegistry registry =
                new ModuleRegistry();
        java.util.List<PdbModule> pdbModules = new java.util.ArrayList<>();
        for (String p : modulesToOpen(moduleRoot, pdbPaths))
        {
            PdbModule pdbModule =
                    PdbModule.open(Path.of(p));
            registry.register(pdbModule);
            pdbModules.add(pdbModule);
        }
        for (var pdbModule : pdbModules) pdbModule.setResolver(registry);

        // Section parsers (CompiledGraph / CompilerStats / TestFile /
        // ReverseIndex / Error) come from compiler-pure's testSectionParsers()
        // via TrufflePureParser's Pure-side registry; no Java extensions needed.
        PureRuntime.Builder runtimeBuilder = PureRuntime.builder()
                .withRegistry(registry)
                .withNatives(NativeRegistry.createDefault())
                // The composition root — see languages().
                .withLanguages(languages());
        profiling.apply(runtimeBuilder);
        if (strictJit)
        {
            runtimeBuilder.withCompileImmediately(true);
        }
        PureRuntime runtime = runtimeBuilder.build();
        // Decoding needs the languages' schema, which build() installs: preload after it. Then globally
        // validate cross-references so any missing dependency PDB (e.g. forgot --pdb shared/core.pdb)
        // fails here with a clear "missing class" diagnostic instead of a downstream NPE.
        for (var pdbModule : pdbModules) pdbModule.preloadAll();
        registry.validate();

        try
        {
            // Compile sources to an inmem module BEFORE resolving --function:
            // the function itself may live in the inmem module (e.g. a test
            // helper) and would otherwise be unresolvable.
            org.finos.legend.pure.truffle.runtime.compilation.TruffleFromMemoryRunner.compileAndRegister(
                    registry, runtime, sourceDirs, "inmem-runtime-tests");

            Object fd = registry.getElement(function);
            if (fd == null)
            {
                System.err.println("Function not found: " + function);
                System.exit(1);
            }

            Object result = runtime.execute(fd, fnArgs.toArray());
            if (result != null)
            {
                System.out.println(result);
            }
        }
        finally
        {
            runtime.close();
            failOnGraalCompilationFailures(runtime);
        }
    }

    /**
     * Tripwire: every Graal compilation Truffle attempted during this run
     * must succeed. Scans the captured err buffer for {@code opt failed}
     * lines and exits non-zero if any are present.
     *
     * <p>No-op under native-image AOT (no JIT events at runtime). On the JVM
     * with GraalVM, {@link PureRuntime} runs with
     * {@code engine.CompileImmediately=true} so every reached Pure function
     * is JITed — recursive-inlining bailouts in cold paths surface here.</p>
     */
    /**
     * Set by {@code --strict-jit} (execute / execute-from-memory): every reached Pure function is
     * compiled immediately, and the run fails unless Truffle's optimizing (Graal-backed) runtime is
     * active — the specification runs' guarantee that the Pure stack stays fully Graal-compiled.
     */
    private static boolean strictJit;

    /**
     * The modules to open, in order: what the LANGUAGES declare in their manifests first — core.pdb before
     * anything that depends on it — then whatever the caller named with {@code --pdb}, skipping any it
     * already covered.
     *
     * <p>Expanded here rather than left to {@code PureRuntime.withModuleRoot} because this CLI does more to
     * each module than register it: it wires the composite resolver in, preloads it, and validates the set.
     * Both read the same manifests; only the mechanics differ.</p>
     *
     * <p>Without {@code --root} there is nothing to resolve the repo-relative paths against, so the
     * caller's list stands alone — which is what every caller did before manifests carried `pdbs`.</p>
     */
    private static List<String> modulesToOpen(Path moduleRoot, List<String> named)
    {
        java.util.LinkedHashSet<String> ordered = new java.util.LinkedHashSet<>();
        if (moduleRoot != null)
        {
            PureLanguage.all().newWithAll(languages())
                    .forEach((language) -> language.pdbs()
                            .forEach((pdb) -> ordered.add(moduleRoot.resolve(pdb).normalize().toString())));
        }
        named.forEach((p) -> ordered.add(Path.of(p).toAbsolutePath().normalize().toString()));
        return new ArrayList<>(ordered);
    }

    private static void failOnGraalCompilationFailures(PureRuntime runtime)
    {
        if (strictJit)
        {
            String runtimeName = com.oracle.truffle.api.Truffle.getRuntime().getClass().getName();
            if (!runtimeName.contains("HotSpotTruffleRuntime") && !runtimeName.contains("GraalRuntime"))
            {
                System.err.println("[graal-tripwire] --strict-jit: expected a Graal-backed Truffle runtime but got "
                        + runtimeName + " — run on a GraalVM 25 JDK.");
                System.exit(1);
            }
        }
        long attempts = runtime.graalCompilationAttempts();
        java.util.List<String> failures = runtime.graalCompilationFailures();
        java.util.List<String> actionable = runtime.graalActionableCompilationFailures();
        int tolerated = failures.size() - actionable.size();
        // Permanent CLI output — every run prints the Graal tripwire status
        // so users see at a glance whether Truffle's optimizing compiler
        // actually engaged. Under native-image AOT this prints "0/0" since
        // there is no JIT at runtime; on the JVM with GraalVM, expect
        // attempts >> 0 and failures == 0. `tolerated` counts HotSpot
        // code-installation size bailouts that no engine option can lift —
        // those lambdas stay Tier-1, which is correct (just slower).
        System.err.println("[graal-tripwire] " + attempts
                + " compilations attempted, " + failures.size() + " failed"
                + (tolerated > 0 ? " (" + tolerated + " tolerated, " + actionable.size() + " actionable)." : "."));
        if (actionable.isEmpty())
        {
            return;
        }
        System.err.println();
        System.err.println("Graal compilation failures: " + actionable.size()
                + " of " + runtime.graalCompilationAttempts() + " attempts. Top failures:");
        actionable.stream().limit(10).forEach(System.err::println);
        System.err.println();
        System.err.println("To diagnose, re-run with `-Dpolyglot.engine.CompilationFailureAction=Diagnose`");
        System.err.println("and inspect the produced graal_dumps/ directory.");
        System.exit(1);
    }
}
