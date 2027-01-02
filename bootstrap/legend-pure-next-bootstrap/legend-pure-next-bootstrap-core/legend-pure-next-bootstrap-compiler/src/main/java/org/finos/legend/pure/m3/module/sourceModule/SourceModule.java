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

package org.finos.legend.pure.m3.module.sourceModule;

import org.finos.legend.pure.m3.module.ProgressBar;
import org.finos.legend.pure.m3.module.ModuleRegistry;
import platform.pure.metamodel.Package;
import platform.pure.metamodel.PackageableElement;
import platform.pure.protocol.PureFile;
import org.eclipse.collections.api.list.MutableList;
import org.eclipse.collections.api.map.MutableMap;
import org.eclipse.collections.api.tuple.Pair;
import org.eclipse.collections.impl.factory.Maps;
import org.eclipse.collections.impl.list.mutable.ListAdapter;
import org.finos.legend.pure.m3.LanguageExtension;
import org.finos.legend.pure.m3.JavaCompiler;
import org.finos.legend.pure.m3.module.CompilationError;
import org.finos.legend.pure.m3.module.CompilationResult;
import org.finos.legend.pure.m3.module.CompilationStatistics;
import org.finos.legend.pure.m3.module.ElementStatistics;
import org.finos.legend.pure.m3.module.MetadataAccessExtension;
import org.finos.legend.pure.m3.module.Module;
import org.finos.legend.pure.m3.module.ModuleManifest;
import org.finos.legend.pure.m3.module.ScopedMetadataAccess;
import org.finos.legend.pure.m3.module.TestDependencyValidator;
import org.finos.legend.pure.m3.module.TestElementFilter;
import org.finos.legend.pure.m3.module.sourceModule.topLevel.CompilationContext;
import org.finos.legend.pure.m3.module.sourceModule.topLevel.CompilerExtension;
import org.finos.legend.pure.m3.module.sourceModule.topLevel.IndexEntry;
import org.finos.legend.pure.m3.module.sourceModule.topLevel.TopLevelCompiler;
import org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.structural.SourceInformationCompiler;
import org.finos.legend.pure.next.parser.PureParser;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Stream;

/**
 * A module representing local source files being compiled.
 *
 * <p>Accepts either a folder {@link Path} (production) or a list of
 * {@link PureContent} (tests). Parsing is handled internally during
 * {@link #compile()}.</p>
 */
public class SourceModule implements Module
{
    private final String name;
    private final String packagePattern;
    private final List<String> dependencies;
    /** Those of the dependencies only the tests of the module may use. */
    private final List<String> testDependencies;

    /** Sources provided as content strings (for tests). */
    private final List<PureContent> sources;
    /** Source folders containing .pure files (for production). */
    private final List<Path> sourceFolders;

    private ModuleRegistry registry;
    private List<LanguageExtension> extensions;
    private TopLevelCompiler state;
    private CompilationContext compilationContext;
    private ProgressBar progress = ProgressBar.silent();
    private MutableList<MetadataAccessExtension> metadataAccessExtensions;

    /**
     * Create a module from a list of source content strings.
     */
    public SourceModule(String name, String packagePattern, List<String> dependencies, List<PureContent> sources)
    {
        this(new ModuleManifest(name, packagePattern, dependencies), sources);
    }

    /**
     * Create the module of a manifest from a list of source content strings.
     */
    public SourceModule(ModuleManifest manifest, List<PureContent> sources)
    {
        this.name = manifest.name();
        this.packagePattern = manifest.packagePattern();
        this.dependencies = manifest.allDependencies();
        this.testDependencies = manifest.testDependencies();
        this.sources = sources;
        this.sourceFolders = null;
    }

    @Override
    public <T extends MetadataAccessExtension> MutableList<T> getMetadataAccessExtension(Class<T> clz)
    {
        return this.metadataAccessExtensions.selectInstancesOf(clz);
    }

    /**
     * Create a module from a folder of .pure files.
     */
    public SourceModule(String name, String packagePattern, List<String> dependencies, Path sourceFolder)
    {
        this(name, packagePattern, List.of(sourceFolder), dependencies);
    }

    /**
     * Create a module from multiple folders of .pure files.
     */
    public SourceModule(String name, String packagePattern, Iterable<Path> sourceFolders, List<String> dependencies)
    {
        this(new ModuleManifest(name, packagePattern, dependencies), sourceFolders);
    }

    /**
     * Create the module of a manifest from folders of .pure files.
     */
    public SourceModule(ModuleManifest manifest, Iterable<Path> sourceFolders)
    {
        this.name = manifest.name();
        this.packagePattern = manifest.packagePattern();
        this.dependencies = manifest.allDependencies();
        this.testDependencies = manifest.testDependencies();
        this.sources = null;
        this.sourceFolders = new java.util.ArrayList<>();
        if (sourceFolders != null) {
            sourceFolders.forEach(this.sourceFolders::add);
        }
    }

    @Override
    public void attach(ModuleRegistry registry, List<LanguageExtension> extensions)
    {
        this.registry = registry;
        this.extensions = extensions;
        this.metadataAccessExtensions = ListAdapter.adapt(extensions).collect(e -> e.buildMetadataExtensionForModule(this)).select(Objects::nonNull);
    }

    @Override
    public String name()
    {
        return name;
    }

    @Override
    public List<String> dependencies()
    {
        return dependencies;
    }

    @Override
    public String packagePattern()
    {
        return packagePattern;
    }

    @Override
    public PackageableElement getElement(String path)
    {
        return state != null ? state.getElement(path) : null;
    }

    @Override
    public boolean hasElement(String path)
    {
        return state != null && state.hasElement(path);
    }

    @Override
    public Set<String> elementPaths()
    {
        return state != null ? state.elementPaths() : Set.of();
    }

    /** Sources held as content strings ({@code null} when the module was constructed from folders). */
    public List<PureContent> sources()
    {
        return sources;
    }

    /**
     * Filesystem roots this module owns ({@code null} when the module was
     * constructed from in-memory {@link PureContent}s rather than a folder).
     * Exposed for tools that need to re-read or re-compile the module's
     * source — e.g. an IDE backend driving a parallel compile pipeline.
     */
    public List<Path> sourceFolders()
    {
        return sourceFolders == null ? List.of() : List.copyOf(sourceFolders);
    }

    @Override
    public Set<String> sourceFiles()
    {
        Set<String> files = new java.util.LinkedHashSet<>();
        collectSources().forEach(c -> files.add(c.sourceId()));
        return files;
    }

    public String getSourceIdForElement(String elementPath)
    {
        if (state != null && state.elementIndex().containsKey(elementPath))
        {
            return state.elementIndex().get(elementPath).sourceId();
        }
        return null;
    }

    public String getSourceText(String sourceId)
    {
        if (sources != null)
        {
            for (PureContent c : sources)
            {
                if (sourceId.equals(c.sourceId()))
                {
                    return c.content();
                }
            }
        }
        if (sourceFolders != null)
        {
            for (Path folder : sourceFolders)
            {
                Path file = folder.resolve(sourceId);
                if (Files.exists(file))
                {
                    try
                    {
                        return Files.readString(file, StandardCharsets.UTF_8);
                    }
                    catch (IOException e)
                    {
                        // ignore and try next
                    }
                }
            }
        }
        return null;
    }


    public boolean saveSourceText(String sourceId, String content)
    {
        if (sourceFolders != null)
        {
            for (Path folder : sourceFolders)
            {
                Path file = folder.resolve(sourceId);
                if (Files.exists(file))
                {
                    try
                    {
                        Files.writeString(file, content, StandardCharsets.UTF_8);
                        return true;
                    }
                    catch (IOException e)
                    {
                        return false;
                    }
                }
            }
        }
        return false;
    }

    /** Shows the progress of its compile on {@code bar}. Without it, a compile prints nothing. */
    public SourceModule withProgress(ProgressBar bar)
    {
        this.progress = bar;
        return this;
    }

    /**
     * Parse source files and run the full compilation pipeline.
     *
     * @return the compilation result with any errors
     */
    public CompilationResult compile(JavaCompiler compiler)
    {
        long compileStart = System.nanoTime();
        Runtime runtime = Runtime.getRuntime();
        runtime.gc();
        long memBefore = runtime.totalMemory() - runtime.freeMemory();

        // Collect raw sources
        List<PureContent> rawSources = collectSources();

        // Parse all sources (extensions provide custom section parsers)
        List<LanguageExtension> extensions = this.extensions;

        // Parse
        long parseStart = System.nanoTime();
        progress.start("  Parsing (" + rawSources.size() + " files)", rawSources.size());
        PureParser parser = PureParser.builder().withExtensions(extensions).build();
        MutableList<PureFile> files = ListAdapter.adapt(rawSources)
                .collect(source ->
                {
                    progress.tick(source.sourceId());
                    return parser.parse(source.sourceId(), source.content());
                });
        progress.finish();
        long parsingDurationNanos = System.nanoTime() - parseStart;

        // Compile
        this.compilationContext = new CompilationContext(
                ListAdapter.adapt(this.extensions).collect(CompilerExtension::buildCompilerContextExtension).select(Objects::nonNull),
                ListAdapter.adapt(this.extensions).flatCollect(CompilerExtension::islandHandlers));
        this.state = new TopLevelCompiler(compiler.root(), extensions, progress);
        this.state.compile(this, files, packagePattern, new ScopedMetadataAccess(this, registry), compilationContext);
        validateNonDuplicateElements(this.state);

        // Build per-element statistics
        MutableMap<String, ElementStatistics> elementStats = Maps.mutable.empty();
        state.elementTimings().forEach((path, timings) ->
        {
            IndexEntry entry = state.elementIndex().get(path);
            String elementType = entry != null && entry.element() != null
                    ? entry.element().getClass().getSimpleName().replace("Impl", "")
                    : "Unknown";
            elementStats.put(path, new ElementStatistics(path, elementType, timings[0], timings[1], timings[2], (int) timings[3], (int) timings[4]));
        });

        long memAfter = runtime.totalMemory() - runtime.freeMemory();
        long totalDurationNanos = System.nanoTime() - compileStart;

        CompilationStatistics statistics = new CompilationStatistics(
                totalDurationNanos,
                parsingDurationNanos,
                state.firstPassDurationNanos(),
                state.secondPassDurationNanos(),
                state.thirdPassDurationNanos(),
                state.elementIndex().size(),
                rawSources.size(),
                memAfter - memBefore,
                compilationContext.inferenceRollbackCount(),
                compilationContext.candidateEvaluationCount(),
                compilationContext.candidatesRankedCount(),
                elementStats,
                compilationContext.rollbackSites());

        List<CompilationError> errors = compilationContext.errors().collect(
                e -> new CompilationError(e.formatMessage(), e.sourceInformation())).toList();

        // Snapshot the reverse reference index built during compile. Convert
        // Eclipse Collections MutableSet → java.util.Set so consumers don't
        // need to depend on EC. The map is per-compile transient state in
        // the CompilationContext; copying it here decouples lifetime.
        java.util.LinkedHashMap<String, java.util.Set<String>> refIndex = new java.util.LinkedHashMap<>();
        compilationContext.referencedBy().forEachKeyValue((target, callers) ->
                refIndex.put(target, new java.util.LinkedHashSet<>(callers.toList())));

        // Derive function-reference edges from the compiled AST. The in-flight
        // recording at the function-/dot-application success sites was prone
        // to multi-candidate trial pollution (phantom edges from candidates
        // that lost specificity, or missing edges if those recordings were
        // rolled back too aggressively). Walking the final {@code _func}
        // slots is structurally exact — the edges match what the PDB
        // actually serialises.
        java.util.List<platform.pure.metamodel.PackageableElement> compiledElements =
                this.state.elementIndex().valuesView()
                        .collect(org.finos.legend.pure.m3.module.sourceModule.topLevel.IndexEntry::element)
                        .reject(java.util.Objects::isNull)
                        .toList();
        org.finos.legend.pure.m3.module.FunctionRefExtractor.extractInto(compiledElements, (target, caller) ->
                refIndex.computeIfAbsent(target, k -> new java.util.LinkedHashSet<>()).add(caller));

        // In-place update analysis (pure/specification/IN_PLACE_UPDATE_ANALYSIS.md): marks the variable uses that hold
        // the only reference to their value, and each function's result summary, on the resolved graph. The
        // natives it reads annotations from are reached through the module-scoped resolver, as the lean-references
        // validator does, so no function is loaded through the function index.
        if (errors.isEmpty())
        {
            org.finos.legend.pure.m3.module.ScopedMetadataAccess accessForAnalysis =
                    new org.finos.legend.pure.m3.module.ScopedMetadataAccess(this, registry);
            org.finos.legend.pure.m3.module.InPlaceUpdateAnalyzer.annotate(compiledElements, accessForAnalysis::getElement, refIndex);
        }

        // Lean-references validator: scan the reverse index for any non-test
        // element that references a test-only element. Uses the per-module
        // resolver so cross-module callers can be classified. Violations are
        // appended to the compile errors and formatted via the same
        // CompilationError pipeline as compiler errors (preserves the
        // {@code (at sourceId:line c col)} suffix from the caller element).
        org.finos.legend.pure.m3.module.ScopedMetadataAccess accessForValidator =
                new org.finos.legend.pure.m3.module.ScopedMetadataAccess(this, registry);
        java.util.function.Function<String, platform.pure.metamodel.PackageableElement> resolveForValidator =
                path -> accessForValidator.getElement(path);
        List<CompilationError> leanRefsViolations = org.finos.legend.pure.m3.module.LeanReferencesValidator.validate(refIndex, resolveForValidator)
                .stream()
                .map(e ->
                {
                    org.finos.legend.pure.m3.module.sourceModule.topLevel.CompilationError wrapped =
                            new org.finos.legend.pure.m3.module.sourceModule.topLevel.CompilationError(
                                    e.message(), e.sourceInformation());
                    return new CompilationError(wrapped.formatMessage(), wrapped.sourceInformation());
                })
                .toList();
        if (!leanRefsViolations.isEmpty())
        {
            List<CompilationError> combined = new java.util.ArrayList<>(errors);
            combined.addAll(leanRefsViolations);
            errors = combined;
        }

        // The modules only the tests may use are left out of the dependencies of the lean PDB, which is loaded without
        // them: nothing but the tests may refer to their elements.
        List<CompilationError> testDependencyViolations = TestDependencyValidator.validate(refIndex, testDependencies, registry::moduleName, this::callerOf)
                .stream()
                .map(e -> new org.finos.legend.pure.m3.module.sourceModule.topLevel.CompilationError(e.message(), e.sourceInformation()))
                .map(wrapped -> new CompilationError(wrapped.formatMessage(), wrapped.sourceInformation()))
                .toList();
        if (!testDependencyViolations.isEmpty())
        {
            List<CompilationError> combined = new java.util.ArrayList<>(errors);
            combined.addAll(testDependencyViolations);
            errors = combined;
        }

        // Updatability annotations are claims the analysis trusts: check what can be checked.
        List<CompilationError> inPlaceUpdateViolations = org.finos.legend.pure.m3.module.InPlaceUpdateAnnotationValidator.validate(compiledElements)
                .stream()
                .map(e -> new org.finos.legend.pure.m3.module.sourceModule.topLevel.CompilationError(e.message(), e.sourceInformation()))
                .map(wrapped -> new CompilationError(wrapped.formatMessage(), wrapped.sourceInformation()))
                .toList();
        if (!inPlaceUpdateViolations.isEmpty())
        {
            List<CompilationError> combined = new java.util.ArrayList<>(errors);
            combined.addAll(inPlaceUpdateViolations);
            errors = combined;
        }

        return new CompilationResult(errors.isEmpty() ? compiledElements() : List.of(), errors, statistics, refIndex);
    }

    private TestDependencyValidator.Caller callerOf(String path)
    {
        PackageableElement element = getElement(path);
        return element == null ? null : new TestDependencyValidator.Caller(TestElementFilter.isTestElement(element), element._sourceInformation());
    }

    private List<PackageableElement> compiledElements()
    {
        List<PackageableElement> elements = new java.util.ArrayList<>();
        for (String path : elementPaths())
        {
            PackageableElement element = getElement(path);
            if (element != null)
            {
                elements.add(element);
            }
        }
        return elements;
    }

    private List<PureContent> collectSources()
    {
        if (sources != null)
        {
            return sources;
        }
        if (sourceFolders == null || sourceFolders.isEmpty())
        {
            return List.of();
        }
        List<PureContent> result = new java.util.ArrayList<>();
        for (Path sourceFolder : sourceFolders)
        {
            if (!Files.exists(sourceFolder)) continue;
            try (Stream<Path> walk = Files.walk(sourceFolder))
            {
                walk.filter(p -> p.toString().endsWith(".pure"))
                        .sorted(Comparator.comparing(Path::toString))
                        .forEachOrdered(p ->
                        {
                            try
                            {
                                String content = Files.readString(p, StandardCharsets.UTF_8);
                                String sourceId = sourceFolder.relativize(p).toString();
                                result.add(new PureContent(content, sourceId));
                            }
                            catch (IOException e)
                            {
                                throw new RuntimeException("Failed to read: " + p, e);
                            }
                        });
            }
            catch (IOException e)
            {
                throw new RuntimeException("Failed to scan folder: " + sourceFolder, e);
            }
        }
        return result;
    }

    /** The path of an element, or of a package it is in, is that of no element of a dependency. */
    private void validateNonDuplicateElements(TopLevelCompiler cs)
    {
        MutableList<Module> modules = ListAdapter.adapt(dependencies).collect(registry::module).select(Objects::nonNull);
        MutableList<Pair<String, IndexEntry>> written = cs.elementIndex().keyValuesView().select(entry -> entry.getTwo().grammarElement() != null).toList();
        written.select(entry -> modules.anySatisfy(module -> module.hasElement(entry.getOne())))
                .forEach(entry -> addAtElement("Element '" + entry.getOne() + "' is already defined in a dependency module", entry.getTwo()));
        written.select(entry -> entry.getTwo().grammarElement()._package() != null)
                .collect(entry -> entry.getTwo().grammarElement()._package()._value())
                .distinct()
                .flatCollect(TopLevelCompiler::packagesTo)
                .distinct()
                .select(path -> modules.anySatisfy(module -> module.hasElement(path) && !(module.getElement(path) instanceof Package)))
                .forEach(path -> addAtElement("The package '" + path + "' has the path of an element of a dependency module",
                        written.detect(entry -> entry.getOne().startsWith(path + "::")).getTwo()));
    }

    private void addAtElement(String message, IndexEntry entry)
    {
        compilationContext.addErrorWithoutContext(new org.finos.legend.pure.m3.module.sourceModule.topLevel.CompilationError(message,
                SourceInformationCompiler.compile(entry.grammarElement()._p_sourceInformation(), entry.sourceId(), new ScopedMetadataAccess(this, registry))));
    }
}
