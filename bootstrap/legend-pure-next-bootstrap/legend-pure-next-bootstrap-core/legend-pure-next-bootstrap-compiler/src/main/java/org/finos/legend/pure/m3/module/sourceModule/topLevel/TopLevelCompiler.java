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

package org.finos.legend.pure.m3.module.sourceModule.topLevel;

import platform.pure.metamodel.Package;
import platform.pure.metamodel.PackageImpl;
import platform.pure.metamodel.PackageableElement;
import platform.pure.metamodel.SourceInformation;
import platform.pure.metamodel.type.Type;
import platform.pure.metamodel.type.generics.GenericType;
import platform.pure.metamodel.type.generics.GenericTypeValue;
import platform.pure.protocol.PureFile;
import platform.pure.protocol.Section;
import org.eclipse.collections.api.factory.Lists;
import org.eclipse.collections.api.factory.Sets;
import org.eclipse.collections.api.factory.Maps;
import org.eclipse.collections.api.list.MutableList;
import org.eclipse.collections.api.map.MutableMap;
import org.eclipse.collections.api.set.MutableSet;
import org.finos.legend.pure.m3.module.ProgressBar;
import org.finos.legend.pure.m3.JavaCompiler;
import org.finos.legend.pure.m3.module.MetadataAccess;
import org.finos.legend.pure.m3.module.sourceModule.SourceModule;
import org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.PureLanguageCompilerExtension;
import org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.helper._GenericType;
import org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.structural.SourceInformationCompiler;
import org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.structural.TypeVariableValuesValidator;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Holds the compilation state for locally compiled files and orchestrates
 * the multi-pass compilation pipeline.
 *
 * <p>
 * This class is scoped to the local source files only.
 * Cross-module concerns (element resolution across modules, merging
 * function indices from pre-compiled modules) are handled by
 * {@link JavaCompiler}.
 * </p>
 *
 * <p>
 * The compiler uses a three-pass strategy:
 * <ol>
 *   <li><b>First pass</b> – creates every element with its name and registers
 *       it in the index.  No cross-references are resolved.</li>
 *   <li><b>Second pass</b> – resolves cross-references such as properties
 *       and generalizations, now that every element is reachable by path.</li>
 *   <li><b>Third pass</b> – resolves function references now that the
 *       function index is available.</li>
 * </ol>
 * </p>
 */
public class TopLevelCompiler
{
    public static final MutableList<String> DEFAULT_IMPORTS = Lists.mutable.with(
            "platform::pure::metamodel::type::primitives",
            "platform::pure::metamodel",
            "platform::pure::metamodel::function::property",
            "platform::pure::metamodel::type",
            "platform::pure::metamodel::type::generics",
            "platform::pure::metamodel::function",
            "platform::pure::metamodel::multiplicity",
            "platform::pure::metamodel::relation",
            "platform::pure::metamodel::valuespecification",
            "platform::pure::functions::math",
            "platform::pure::functions::lang",
            "platform::pure::functions::string",
            "platform::pure::functions::collection",
            "platform::pure::functions::boolean",
            "platform::pure::functions::relation",
            "platform::pure::functions::multiplicity",
            "platform::pure::functions::asserts",
            "platform::pure::functions::meta",
            "platform::pure::functions::io",
            "platform::pure::profiles"
    );

    private final Package root;
    private final MutableMap<String, IndexEntry> elementIndex;
    private final PureLanguageCompilerExtension pureLanguageCompilerExtension;
    private final List<CompilerExtension> extensions;
    private final ProgressBar progress;

    /** Per-element timing: elementPath → [firstPassNanos, secondPassNanos, thirdPassNanos, rollbacks, candidateEvals] */
    private final Map<String, long[]> elementTimings = new LinkedHashMap<>();
    private long firstPassDurationNanos;
    private long secondPassDurationNanos;
    private long thirdPassDurationNanos;

    public TopLevelCompiler(Package root, List<? extends CompilerExtension> extensions)
    {
        this(root, extensions, ProgressBar.silent());
    }

    public TopLevelCompiler(Package root, List<? extends CompilerExtension> extensions, ProgressBar progress)
    {
        this.progress = progress;
        this.root = root;
        // Registration-ordered (LinkedHashMap-backed): elementPaths() iteration
        // is the declaration/registration order, so every order-sensitive
        // derived artifact (PDB element entries, elementIndex, functionIndex)
        // is deterministic and reproducible by the ports — a hash-ordered
        // registry would leak arbitrary iteration order into golden bytes.
        this.elementIndex = org.eclipse.collections.impl.map.mutable.MapAdapter.adapt(new LinkedHashMap<>());
        this.pureLanguageCompilerExtension = new PureLanguageCompilerExtension();
        MutableList<CompilerExtension> allExtensions = Lists.mutable.with(this.pureLanguageCompilerExtension);
        allExtensions.addAllIterable(extensions);
        this.extensions = allExtensions;
    }

    // -----------------------------------------------------------------------
    // Compile pipeline
    // -----------------------------------------------------------------------

    /**
     * Run the full compilation pipeline on the given files.
     *
     * @param files   the parsed PureFiles to compile
     * @param model   the JavaCompiler for cross-module resolution
     * @param context the compilation context for error collection
     * @return true if compilation completed all passes, false if there are errors
     */
    public boolean compile(SourceModule localModule, MutableList<PureFile> files, String packagePattern, MetadataAccess model, CompilationContext context)
    {
        // Every cross-element lookup during compilation funnels through the
        // recording wrapper so the resulting (caller, target) pairs land in
        // the CompilationContext's reverse index. The index becomes a
        // first-class artifact (queried by validators, IDE features, etc.)
        // and is persisted to the produced PDB.
        MetadataAccess recordingModel = new org.finos.legend.pure.m3.module.RecordingMetadataAccess(model, context);

        long t0 = System.nanoTime();
        firstPass(files, recordingModel, context);
        this.firstPassDurationNanos = System.nanoTime() - t0;

        validatePathForModulePattern(packagePattern, recordingModel, context);

        t0 = System.nanoTime();
        secondPass(recordingModel, context);
        this.secondPassDurationNanos = System.nanoTime() - t0;

        removeInheritanceCycles(context);

        // An error of the second pass does not hide those of the third: only the bodies it is in are not resolved.
        updatePackageTree(recordingModel);

        t0 = System.nanoTime();
        thirdPass(localModule, recordingModel, context);
        TypeVariableValuesValidator.validate(recordingModel, context);
        this.thirdPassDurationNanos = System.nanoTime() - t0;

        return context.errors().isEmpty();
    }

    /** An error for each element outside the packages of the module. */
    private void validatePathForModulePattern(String packagePattern, MetadataAccess model, CompilationContext context)
    {
        if (packagePattern != null && !packagePattern.equals("*"))
        {
            Pattern regex = Pattern.compile(packagePattern);
            elementIndex.forEachKeyValue((path, entry) ->
            {
                if (!(entry.element() instanceof Package) && !regex.matcher(path).matches())
                {
                    SourceInformation si = entry.grammarElement() != null
                            ? SourceInformationCompiler.compile(entry.grammarElement()._p_sourceInformation(), entry.sourceId(), model)
                            : null;
                    context.errors().add(new CompilationError("Element '" + path + "' does not match module package pattern '" + packagePattern + "'", si));
                }
            });
        }
    }

    // -----------------------------------------------------------------------
    // Accessors
    // -----------------------------------------------------------------------

    public Package root()
    {
        return root;
    }

    public MutableMap<String, IndexEntry> elementIndex()
    {
        return elementIndex;
    }

    public PureLanguageCompilerExtension pureLanguageCompilerExtension()
    {
        return pureLanguageCompilerExtension;
    }

    public PackageableElement getElement(String path)
    {
        IndexEntry entry = elementIndex.get(path);
        return entry != null ? entry.element() : null;
    }

    public boolean hasElement(String path)
    {
        return elementIndex.containsKey(path);
    }

    public Set<String> elementPaths()
    {
        return elementIndex.keySet();
    }

    /**
     * Per-element timing data collected during compilation.
     * Key: element path, Value: [firstPassNanos, secondPassNanos, thirdPassNanos]
     */
    public Map<String, long[]> elementTimings()
    {
        return elementTimings;
    }

    public long firstPassDurationNanos()
    {
        return firstPassDurationNanos;
    }

    public long secondPassDurationNanos()
    {
        return secondPassDurationNanos;
    }

    public long thirdPassDurationNanos()
    {
        return thirdPassDurationNanos;
    }

    // -----------------------------------------------------------------------
    // First pass
    // -----------------------------------------------------------------------

    private void firstPass(MutableList<PureFile> files, MetadataAccess model, CompilationContext context)
    {
        MutableSet<String> packages = files.flatCollect(PureFile::_sections).flatCollect(Section::_elements)
                .collect(element -> element._package() == null ? null : element._package()._value())
                .select(java.util.Objects::nonNull)
                .distinct()
                .flatCollect(TopLevelCompiler::packagesTo)
                .toSet();
        startPass("1/3 — Skeletons", (int) files.flatCollect(PureFile::_sections).flatCollect(Section::_elements).size());
        files.forEach(file ->
        {
            String fileSourceId = file._sourceId();
            // Mirror compiler-pure compiler.pure phase-2 wiring: every pass
            // sets context.sourceId from the file currently being compiled so
            // SourceInformationCompiler.compile(grammar, context.getSourceId(), model)
            // falls back to the file when the grammar SI has no sourceId.
            context.setSourceId(fileSourceId);
            file._sections().forEach(section ->
                    section._elements().forEach(grammarElement ->
                    {
                        String name = grammarElement._name();
                        String packagePath = grammarElement._package() != null
                                ? grammarElement._package()._value()
                                : null;
                        String fullPath = packagePath != null
                                ? packagePath + "::" + name
                                : name;
                        progress.tick(fullPath);
                        if (elementIndex.containsKey(fullPath))
                        {
                            // Dropped: nothing could tell it from the first
                            context.addErrorWithoutContext(new CompilationError("The element '" + fullPath + "' is declared more than once",
                                    SourceInformationCompiler.compile(grammarElement._p_sourceInformation(), fileSourceId, model)));
                            return;
                        }
                        if (packages.contains(fullPath))
                        {
                            // Dropped: the path would name them both
                            context.addErrorWithoutContext(new CompilationError("The element '" + fullPath + "' has the path of a package",
                                    SourceInformationCompiler.compile(grammarElement._p_sourceInformation(), fileSourceId, model)));
                            return;
                        }
                        long t0 = System.nanoTime();
                        PackageableElement element = firstPassElement(grammarElement, model, context);
                        long elapsed = System.nanoTime() - t0;
                        elementTimings.computeIfAbsent(fullPath, k -> new long[5])[0] = elapsed;
                        elementIndex.put(fullPath, new IndexEntry(element, grammarElement, section, fileSourceId));
                    }));
        });
        progress.finish();
    }

    /** A package and those it is in: `a`, `a::b` and `a::b::c` for the last. */
    public static MutableList<String> packagesTo(String packagePath)
    {
        MutableList<String> parts = Lists.mutable.with(packagePath.split("::"));
        return org.eclipse.collections.impl.list.Interval.oneTo(parts.size()).collect(size -> parts.take(size).makeString("::")).toList();
    }

    private PackageableElement firstPassElement(
            platform.pure.protocol.grammar.PackageableElement grammar, MetadataAccess model, CompilationContext context)
    {
        for (CompilerExtension ext : this.extensions)
        {
            PackageableElement result = ext.firstPass(grammar, model, context);
            if (result != null)
            {
                return result;
            }
        }
        throw new UnsupportedOperationException("Unsupported element type: " + grammar.getClass().getName());
    }

    // -----------------------------------------------------------------------
    // Second pass
    // -----------------------------------------------------------------------

    private void secondPass(MetadataAccess model, CompilationContext context)
    {
        startPass("2/3 — Bodies", declaredElements());
        elementIndex.forEachKeyValue((fullPath, entry) ->
        {
            if (entry.grammarElement() != null)
            {
                progress.tick(fullPath);
                context.setSourceId(entry.sourceId());
                if (entry.section() != null)
                {
                    context.setImports(resolveImports(entry.section()));
                }
                long t0 = System.nanoTime();
                context.setCurrentElement(fullPath);
                PackageableElement updated;
                try
                {
                    updated = secondPassEntry(entry, model, context);
                }
                finally
                {
                    context.setCurrentElement(null);
                }
                long elapsed = System.nanoTime() - t0;
                elementTimings.computeIfAbsent(fullPath, k -> new long[5])[1] = elapsed;
                context.flushCurrentErrors();
                elementIndex.put(fullPath, new IndexEntry(updated, entry.grammarElement(), entry.section(), entry.sourceId()));
            }
        });
        progress.finish();
    }

    /**
     * A type which extends itself, through others or not, is reported, and extends nothing from there on: what follows walks
     * up the super types.
     */
    private void removeInheritanceCycles(CompilationContext context)
    {
        elementIndex.valuesView().collect(IndexEntry::element).selectInstancesOf(Type.class)
                .select(type -> superTypesAbove(Lists.mutable.with(type)).contains(type))
                .toList()
                .forEach(type ->
                {
                    context.addErrorWithoutContext(new CompilationError("The type '" + context.getResolvedPath((PackageableElement) type) + "' extends itself", ((PackageableElement) type)._sourceInformation()));
                    type._generalizations().clear();
                });
    }

    private static MutableSet<Type> superTypesAbove(MutableList<Type> types)
    {
        MutableSet<Type> seen = Sets.mutable.empty();
        MutableList<Type> next = types;
        while (next.notEmpty())
        {
            next = next.flatCollect(t -> t._generalizations() == null ? Lists.mutable.<platform.pure.metamodel.relationship.Generalization>empty() : t._generalizations())
                    .collect(g -> _GenericType.type(g._general()))
                    .select(t -> t != null && seen.add(t));
        }
        return seen;
    }

    private PackageableElement secondPassEntry(IndexEntry entry, MetadataAccess model, CompilationContext context)
    {
        for (CompilerExtension ext : this.extensions)
        {
            PackageableElement result = ext.secondPass(entry, model, context);
            if (result != null)
            {
                return result;
            }
        }
        throw new UnsupportedOperationException("Unsupported element type: " + entry.grammarElement().getClass().getName());
    }

    // -----------------------------------------------------------------------
    // Third pass
    // -----------------------------------------------------------------------

    private void thirdPass(SourceModule localModule, MetadataAccess model, CompilationContext context)
    {
        for (CompilerExtension ext : this.extensions)
        {
            ext.preThirdPass(localModule, model);
        }
        startPass("3/3 — Resolution", declaredElements());
        // Snapshot to avoid ConcurrentModificationException when swapping
        var snapshot = Lists.mutable.withAll(elementIndex.keyValuesView());
        snapshot.forEach(pair ->
        {
            String fullPath = pair.getOne();
            IndexEntry entry = pair.getTwo();
            if (entry.grammarElement() == null)
            {
                return;
            }
            progress.tick(fullPath);
            context.setSourceId(entry.sourceId());
            if (entry.section() != null)
            {
                context.setImports(resolveImports(entry.section()));
            }
            int rollbacksBefore = context.inferenceRollbackCount();
            int candidatesBefore = context.candidateEvaluationCount();
            long t0 = System.nanoTime();
            context.setCurrentElement(fullPath);
            PackageableElement updated;
            try
            {
                updated = thirdPassEntry(entry, model, context);
            }
            finally
            {
                context.setCurrentElement(null);
            }
            long elapsed = System.nanoTime() - t0;
            long[] timings = elementTimings.computeIfAbsent(fullPath, k -> new long[5]);
            timings[2] = elapsed;
            timings[3] = context.inferenceRollbackCount() - rollbacksBefore;
            timings[4] = context.candidateEvaluationCount() - candidatesBefore;
            elementIndex.put(fullPath, new IndexEntry(updated, entry.grammarElement(), entry.section(), entry.sourceId()));
            context.flushCurrentErrors();
        });
        progress.finish();
    }

    private void startPass(String name, int elements)
    {
        progress.start("  Pass " + name + " (" + elements + " elements)", elements);
    }

    /** The elements the sources declare: the index has their packages too. */
    private int declaredElements()
    {
        return elementIndex.count(entry -> entry.grammarElement() != null);
    }

    private PackageableElement thirdPassEntry(IndexEntry entry, MetadataAccess model, CompilationContext context)
    {
        for (CompilerExtension ext : this.extensions)
        {
            PackageableElement result = ext.thirdPass(entry, model, context);
            if (result != null)
            {
                return result;
            }
        }
        throw new UnsupportedOperationException("Unsupported element type: " + entry.grammarElement().getClass().getName());
    }

    // -----------------------------------------------------------------------
    // Package tree (local only)
    // -----------------------------------------------------------------------

    private void updatePackageTree(MetadataAccess model)
    {
        // Snapshot entries — getOrCreatePackage modifies elementIndex
        var snapshot = Lists.mutable.withAll(elementIndex.keyValuesView());
        snapshot.forEach(pair ->
        {
            String fullPath = pair.getOne();
            IndexEntry entry = pair.getTwo();
            if (entry.grammarElement() != null)
            {
                String packagePath = entry.grammarElement()._package() != null
                        ? entry.grammarElement()._package()._value()
                        : null;
                // Anchor sub-package classifier at canonical GenericType_Package (UDPGT) so the
                // chain matches Pure's `^Package(...)` (platform fix in MetaNatives.new substitutes canonical).
                platform.pure.metamodel.type.generics.GenericTypeValue packageCanonical =
                        (platform.pure.metamodel.type.generics.GenericTypeValue) model.getElement(
                                "platform::pure::metamodel::type::generics::optimization::GenericType_platform_pure_metamodel_Package");
                Package parent = packagePath != null
                        ? getOrCreatePackage(root, packagePath,
                                packageCanonical != null
                                        ? packageCanonical
                                        : _GenericType.buildUserDefinedGenericType((Type)model.getElement("platform::pure::metamodel::Package"), model),
                                model)
                        : root;
                entry.element()._package(parent);
                parent._children().add(entry.element());
            }
        });
    }

    // -----------------------------------------------------------------------
    // Helpers
    // -----------------------------------------------------------------------

    public static MutableList<String> resolveImports(Section section)
    {
        MutableList<String> allImports = Lists.mutable.withAll(DEFAULT_IMPORTS);
        allImports.addAllIterable(section._imports().collect(imp ->
                imp.endsWith("::*") ? imp.substring(0, imp.length() - 3) : imp));
        return allImports;
    }

    private Package getOrCreatePackage(Package root, String packagePath, GenericTypeValue packageGT, MetadataAccess model)
    {
        Package current = root;
        StringBuilder currentPath = new StringBuilder();
        for (String part : packagePath.split("::"))
        {
            if (!currentPath.isEmpty())
            {
                currentPath.append("::");
            }
            currentPath.append(part);

            Package existing = (Package) current._children()
                    .detect(c -> c instanceof Package && part.equals(c._name()));
            if (existing == null)
            {
                PackageImpl newPkg = new PackageImpl(model)
                                            ._name(part)
                                            ._package(current)
                                            ._classifierGenericType(packageGT);
                current._children().add(newPkg);
                elementIndex.put(currentPath.toString(), new IndexEntry(newPkg, null, null, null));
                existing = newPkg;
            }
            current = existing;
        }
        return current;
    }
}
