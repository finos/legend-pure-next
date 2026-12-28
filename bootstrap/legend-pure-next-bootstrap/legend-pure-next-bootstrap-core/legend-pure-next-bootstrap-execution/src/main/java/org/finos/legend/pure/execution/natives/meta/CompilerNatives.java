// Copyright 2026 Goldman Sachs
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

package org.finos.legend.pure.execution.natives.meta;

import java.util.function.Supplier;
import org.finos.legend.pure.m3.module.CompilationResult;
import org.finos.legend.pure.m3.module.CompilationError;
import org.finos.legend.pure.m3.compilation.CompilationUnavailableException;
import org.finos.legend.pure.m3.compilation.Compilation;
import org.finos.legend.pure.execution.natives.NativeRegistry;

import platform.pure.protocol.PureFile;
import org.finos.legend.pure.execution.DynamicInstance;
import org.finos.legend.pure.execution.natives.NativesExtension;
import org.finos.legend.pure.execution.natives.NativeRegistry.LazyNativeImpl;
import org.finos.legend.pure.execution.natives.NativeRegistry.NativeImpl;
import org.finos.legend.pure.execution.ProtocolToDynamicInstance;
import org.finos.legend.pure.execution._E_ValueSpecification;
import org.finos.legend.pure.m3.module.MetadataAccess;
import org.finos.legend.pure.m3.pureLanguage.metadata.CompositePureLanguageMetadata;
import org.finos.legend.pure.m3.pureLanguage.metadata.PureLanguageMetadata;
import org.finos.legend.pure.m3.pureLanguage.metadata.lazyFunctions.FunctionIndexEntry;
import org.finos.legend.pure.next.parser.ParserExtension;
import org.finos.legend.pure.next.parser.PureParser;
import org.finos.legend.pure.next.parser.pureLanguage.PureLanguageParser;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public class CompilerNatives implements NativesExtension
{
    private final List<ParserExtension> extraExtensions;
    private final Supplier<Compilation> compilation;

    public CompilerNatives()
    {
        this(List.of(), null);
    }

    public CompilerNatives(List<? extends ParserExtension> extraExtensions, Supplier<Compilation> compilation)
    {
        this.extraExtensions = List.copyOf(extraExtensions);
        this.compilation = compilation;
    }

    @Override
    public void registerAll(NativeRegistry registry)
    {
        MetadataAccess resolver = registry.resolver();
        // platform::pure::functions::meta::parse(sourceId:String[1], content:String[1]):PureFile[1]
        List<ParserExtension> extensions = new ArrayList<>();
        extensions.add(new PureLanguageParser());
        extensions.addAll(this.extraExtensions);
        PureParser parser = PureParser.builder()
                .withExtensions(extensions)
                .build();

        registry.register("platform::pure::functions::meta::parse_String_1__String_1__PureFile_1_", (args, eval, genericType, multiplicity) ->
        {
            String sourceId = (String) _E_ValueSpecification.unwrap(args.get(0));
            String content = (String) _E_ValueSpecification.unwrap(args.get(1));

            PureFile pureFile = parser.parse(sourceId, content);

            ProtocolToDynamicInstance translator = new ProtocolToDynamicInstance(resolver, obj ->
            {
                for (ParserExtension ext : extensions)
                {
                    String resolved = ext.resolveType(obj);
                    if (resolved != null)
                    {
                        return resolved;
                    }
                }
                return ProtocolToDynamicInstance.defaultTypeResolutionStrategy(obj);
            });
            Object resultValue = translator.convert(pureFile);

            return _E_ValueSpecification.wrap(resultValue, genericType, multiplicity, resolver);
        });

        // platform::pure::functions::meta::compileSource(file:PureFile[1], dependencies:String[*]):CompileSourceResult[1]
        // THE dynamic-evaluation primitive: compiles through the RUNTIME's
        // compilation strategy (by default the Pure compiler, compiler.pdb) and returns the compiled
        // elements as SELF-CONTAINED VALUES — mutates no global state (the
        // module registry is immutable after boot); compile diagnostics are
        // DATA on the result, not exceptions. `dependencies` names loaded
        // modules; an unknown name is a caller bug and throws (message pinned
        // by the PCT contract tests).
        registry.register("platform::pure::functions::meta::compileSource_PureFile_1__String_MANY__CompileSourceResult_1_", (args, eval, genericType, multiplicity) ->
        {
            for (platform.pure.metamodel.valuespecification.ValueSpecification depVS
                    : _E_ValueSpecification.toCollection(args.get(1), resolver)._values())
            {
                String dep = String.valueOf(_E_ValueSpecification.unwrap(depVS));
                if (!resolver.moduleNames().contains(dep))
                {
                    throw new RuntimeException("compileSource: dependency module '" + dep + "' is not loaded");
                }
            }
            if (this.compilation == null)
            {
                throw new RuntimeException("compileSource: no compilation strategy — run through a PureRuntime");
            }
            Object file = _E_ValueSpecification.unwrap(args.get(0));

            DynamicInstance out = new DynamicInstance("platform::pure::functions::meta::CompileSourceResult");
            try
            {
                // With the runtime's languages, as on every host: a source holding a section or an island compiles.
                CompilationResult result = this.compilation.get().compileParsedWithLanguages(List.of(file));
                boolean failed = !result.errors().isEmpty();
                out.put("elements", failed ? new ArrayList<>() : new ArrayList<Object>(result.elements()));
                out.put("errors", new ArrayList<Object>(result.errors().stream().map(CompilationError::message).toList()));
            }
            catch (CompilationUnavailableException e)
            {
                throw new RuntimeException("compileSource: " + e.getMessage(), e);
            }
            catch (RuntimeException e)
            {
                out.put("elements", List.of());
                out.put("errors", List.of(e.getMessage() == null ? e.toString() : e.getMessage()));
            }
            return _E_ValueSpecification.wrap(out, genericType, multiplicity, resolver);
        });

        // platform::pure::compiler::findFunctionsByNameAndArity(name:String[1], arity:Integer[1]):PackageableFunction<Any>[*]
        registry.register("platform::pure::compiler::findFunctionsByNameAndArity_String_1__Integer_1__PackageableFunction_MANY_", (args, eval, genericType, multiplicity) ->
        {
            String name = (String) _E_ValueSpecification.unwrap(args.get(0));
            long arity = (Long) _E_ValueSpecification.unwrap(args.get(1));
            CompositePureLanguageMetadata fnMetadata = new CompositePureLanguageMetadata(
                    resolver.getMetadataAccessExtension(PureLanguageMetadata.class), resolver);
            org.eclipse.collections.api.list.MutableList<FunctionIndexEntry> entries = fnMetadata.findFunctionHeadersByNameAndArity(name, (int) arity);
            List<platform.pure.metamodel.valuespecification.ValueSpecification> wrapped = new ArrayList<>();
            for (FunctionIndexEntry entry : entries)
            {
                wrapped.add(_E_ValueSpecification.wrap(entry, null, null, resolver));
            }
            return org.finos.legend.pure.execution.natives.collection.CollectionNatives.makeCollection(wrapped, resolver);
        });

        // platform::pure::compiler::findFunctionsByName(name:String[1]):PackageableFunction<Any>[*]
        registry.register("platform::pure::compiler::findFunctionsByName_String_1__PackageableFunction_MANY_", (args, eval, genericType, multiplicity) ->
        {
            CompositePureLanguageMetadata metadata = new CompositePureLanguageMetadata(resolver.getMetadataAccessExtension(PureLanguageMetadata.class), resolver);
            org.eclipse.collections.api.map.MutableMap<Integer, org.eclipse.collections.api.list.MutableList<FunctionIndexEntry>> entries = metadata.findFunctionHeadersByName((String) _E_ValueSpecification.unwrap(args.get(0)));
            List<platform.pure.metamodel.valuespecification.ValueSpecification> wrapped = entries == null
                    ? new java.util.ArrayList<>()
                    : entries.valuesView().flatCollect(e -> e).collect(entry -> _E_ValueSpecification.wrap(entry, null, null, resolver)).toList();
            return org.finos.legend.pure.execution.natives.collection.CollectionNatives.makeCollection(wrapped, resolver);
        });

        // platform::pure::compiler::findAllTypes():Type[*]
        // Enumerates every Type-typed PackageableElement across all loaded
        // modules. Used by buildLinearizationCache to seed the cache without
        // relying on package-tree traversal (which is split per module).
        registry.register("platform::pure::compiler::findAllTypes__Type_MANY_", (args, eval, genericType, multiplicity) ->
        {
            List<platform.pure.metamodel.valuespecification.ValueSpecification> wrapped = new ArrayList<>();
            for (String path : resolver.elementPaths())
            {
                platform.pure.metamodel.PackageableElement element = resolver.getElement(path);
                if (element instanceof platform.pure.metamodel.type.Type)
                {
                    wrapped.add(_E_ValueSpecification.wrap(element, null, null, resolver));
                }
            }
            return org.finos.legend.pure.execution.natives.collection.CollectionNatives.makeCollection(wrapped, resolver);
        });

        // platform::pure::compiler::structural::valueSpecificationCompiler::normalizeDateString(dateStr:String[1]):String[1]
        // Normalizes date literals: zero-pads components and converts timezone offsets to UTC.
        registry.register("platform::pure::compiler::structural::valueSpecificationCompiler::normalizeDateString_String_1__String_1_", (args, eval, genericType, multiplicity) ->
        {
            String dateStr = (String) _E_ValueSpecification.unwrap(args.get(0));
            String result = org.finos.legend.pure.execution.natives.string.StringNatives.normalizePureDate(dateStr);
            return _E_ValueSpecification.wrap(result != null ? result : dateStr, genericType, multiplicity, resolver);
        });

        // platform::pure::functions::meta::resolveAndReturnGraph(elements:Map<String, PackageableElement>[1]):PackageableElement[*]
        //
        // Deep-copies every input PE and recursively rewrites every
        // TempCompilerPointer (top-level or nested in any slot) to the live
        // element — looked up first in the input map itself (by `_path()`),
        // then via the cross-module resolver. Input map and PE PDOs are left
        // untouched: each copied PE is built via the XImpl-generated `_copy()`
        // (shallow), and rewritten slot values are written onto the copy via
        // fluent setters. Identity-based cycle tracking keeps the metamodel's
        // back-edges (e.g. PE.package → Package.children → same PE) finite.
        registry.register("platform::pure::functions::meta::resolveAndReturnGraph_Map_1__PackageableElement_MANY_", (args, eval, genericType, multiplicity) ->
        {
            org.finos.legend.pure.execution.PureMap pureMap =
                    (org.finos.legend.pure.execution.PureMap) _E_ValueSpecification.unwrap(args.get(0));
            java.util.Map<String, Object> byPath = new java.util.HashMap<>();
            for (java.util.Map.Entry<platform.pure.metamodel.valuespecification.ValueSpecification,
                                     platform.pure.metamodel.valuespecification.ValueSpecification> e :
                    pureMap.getMap().entrySet())
            {
                Object key = _E_ValueSpecification.unwrap(e.getKey());
                Object val = _E_ValueSpecification.unwrap(e.getValue());
                if (key instanceof String && !(val instanceof platform.pure.metamodel.pointer.TempCompilerPointer))
                {
                    byPath.put((String) key, val);
                }
            }
            java.util.IdentityHashMap<Object, Object> copies = new java.util.IdentityHashMap<>();
            org.eclipse.collections.api.list.MutableList<platform.pure.metamodel.valuespecification.ValueSpecification> wrapped =
                    org.eclipse.collections.api.factory.Lists.mutable.empty();
            for (java.util.Map.Entry<platform.pure.metamodel.valuespecification.ValueSpecification,
                                     platform.pure.metamodel.valuespecification.ValueSpecification> e :
                    pureMap.getMap().entrySet())
            {
                platform.pure.metamodel.valuespecification.ValueSpecification value = e.getValue();
                Object unwrapped = _E_ValueSpecification.unwrap(value);
                Object rewritten = deepCopyAndRewritePointers(unwrapped, byPath, resolver, copies);
                if (rewritten != unwrapped)
                {
                    value = _E_ValueSpecification.wrap(rewritten, null,
                            (platform.pure.metamodel.multiplicity.Multiplicity)
                                    resolver.getElement("platform::pure::metamodel::multiplicity::PureOne"),
                            resolver);
                }
                wrapped.add(value);
            }
            return org.finos.legend.pure.execution.natives.collection.CollectionNatives.makeCollection(wrapped, resolver);
        });
    }

    /**
     * Deep-copy {@code value} and recursively rewrite every
     * {@link platform.pure.metamodel.pointer.TempCompilerPointer} encountered to
     * the live element resolved via {@code byPath} (in-map first) or
     * {@code resolver} (cross-module).
     *
     * <p>Pointers are <i>not</i> copied — they are replaced. Non-pointer PEs
     * are shallow-cloned via the generated {@code _copy()} method; each slot
     * is then re-walked, and any rewritten value is set back onto the copy
     * via its fluent setter. Cycles are tracked by reference identity: a
     * second visit returns the in-progress copy, leaving the back-edge intact.
     * Live targets produced by the resolver are shared (not copied) — they
     * are already the canonical instances and don't contain pointers.</p>
     */
    private static Object deepCopyAndRewritePointers(Object value,
                                                     Map<String, Object> byPath,
                                                     MetadataAccess resolver,
                                                     java.util.IdentityHashMap<Object, Object> copies)
    {
        if (value == null)
        {
            return null;
        }
        if (value instanceof platform.pure.metamodel.pointer.TempCompilerPointer p)
        {
            String path = p._path();
            String member = memberName(p);
            if (member != null)
            {
                // A member of an owner (a property, a stereotype, an enum value): `path` is the owner, the pointer
                // resolves to the member of that name, as Truffle's PointerGraphImmutableResolver does.
                Object inGraphOwner = byPath.get(path);
                Object owner = inGraphOwner != null ? deepCopyAndRewritePointers(inGraphOwner, byPath, resolver, copies) : resolver.getElement(path);
                Object resolved = owner == null ? null : member(owner, p, member);
                if (resolved == null)
                {
                    throw new RuntimeException("resolveAndReturnGraph: cannot resolve the pointer to '" + member + "' of '" + path + "'");
                }
                return resolved;
            }
            // An element of the graph resolves to its RESOLVED copy — the one returned — so the result
            // is self-consistent (a property's owner is the returned class); copied on first reach, the
            // copies table closing any cycle back to it. Anything else resolves to the live element.
            Object inGraph = byPath.get(path);
            if (inGraph != null)
            {
                return deepCopyAndRewritePointers(inGraph, byPath, resolver, copies);
            }
            if (path == null || path.isEmpty() || path.equals("::"))
            {
                // The root package: no element to resolve to, and none needed.
                return value;
            }
            Object live = resolver.getElement(path);
            if (live == null || live instanceof platform.pure.metamodel.pointer.TempCompilerPointer)
            {
                // The graph handed back holds no pointers: one that names nothing is an error.
                throw new RuntimeException(
                        "resolveAndReturnGraph: cannot resolve the pointer to '" + path + "'");
            }
            return live;
        }
        if (value instanceof String || value instanceof Number || value instanceof Boolean || value instanceof org.finos.legend.pure.execution.PrimitiveInstance
                || value instanceof Character)
        {
            return value;
        }
        if (value instanceof java.util.Collection<?> col)
        {
            org.eclipse.collections.api.list.MutableList<Object> out =
                    org.eclipse.collections.api.factory.Lists.mutable.ofInitialCapacity(col.size());
            boolean anyChange = false;
            for (Object elem : col)
            {
                Object rewritten = deepCopyAndRewritePointers(elem, byPath, resolver, copies);
                if (rewritten != elem)
                {
                    anyChange = true;
                }
                out.add(rewritten);
            }
            return anyChange ? out : value;
        }
        Object cached = copies.get(value);
        if (cached != null)
        {
            return cached;
        }
        if (value instanceof DynamicInstance instance)
        {
            // An instance of a class defined in Pure (an island value, say): its slots can hold elements and
            // pointers as a generated class does, so they are rewritten on a copy the same way.
            DynamicInstance copy = new DynamicInstance(instance.getClassPath());
            copy.setClassifierGenericType(instance.getClassifierGenericType());
            copies.put(value, copy);
            org.eclipse.collections.impl.factory.Maps.adapt(instance.getValues())
                    .forEachKeyValue((name, slot) -> copy.put(name, deepCopyAndRewritePointers(slot, byPath, resolver, copies)));
            return copy;
        }
        // Resolver-indexed dep element that is NOT being (re)compiled: return
        // it AS-IS. These are the live canonical instances (Integer, Any, …)
        // referenced by the compiled output; cloning them breaks identity-based
        // operations downstream (`cast(@Integer)` on a dynamically compiled
        // function's result compared a CLONED Integer against the live one —
        // "Integer cannot be cast to Integer"). Mirrors the Truffle rule in
        // PointerGraphImmutableResolver ("dep-PDB elements must not be cloned").
        if (value instanceof platform.pure.metamodel.PackageableElement pe)
        {
            String path = ElementPathNatives.elementToPathString(pe, "::");
            if (path != null && !path.isEmpty() && !byPath.containsKey(path)
                    && resolver.getElement(path) == value)
            {
                return value;
            }
        }
        try
        {
            java.lang.reflect.Method copyMethod = value.getClass().getMethod("_copy");
            Object copy = copyMethod.invoke(value);
            copies.put(value, copy);
            for (java.lang.reflect.Method getter : getPropertyAccessors(value.getClass()))
            {
                Object slotVal = getter.invoke(value);
                if (slotVal == null)
                {
                    continue;
                }
                Object newSlotVal = deepCopyAndRewritePointers(slotVal, byPath, resolver, copies);
                if (newSlotVal != slotVal)
                {
                    java.lang.reflect.Method setter = findSetter(copy.getClass(), getter.getName(), newSlotVal);
                    if (setter != null)
                    {
                        setter.invoke(copy, newSlotVal);
                    }
                }
            }
            return copy;
        }
        catch (NoSuchMethodException ex)
        {
            // Non-XImpl Java object (e.g. PureMap, PureDate). Leave as-is —
            // these don't contain Pure PEs in slots, so there's nothing to
            // rewrite.
            return value;
        }
        catch (Exception ex)
        {
            // Include the cause chain in the MESSAGE — the Pure-level stack
            // formatter only surfaces messages, so a bare wrapped cause is
            // invisible in test output.
            StringBuilder chain = new StringBuilder();
            for (Throwable t = ex; t != null; t = t.getCause())
            {
                chain.append(" <- ").append(t.getClass().getSimpleName())
                        .append(t.getMessage() != null ? ": " + t.getMessage() : "");
            }
            throw new RuntimeException("resolveAndReturnGraph: deep-copy + rewrite failed on "
                    + value.getClass().getName() + chain, ex);
        }
    }

    /** The member an owner-and-member pointer names (`element`), or null for a pointer to an element itself. */
    private static String memberName(platform.pure.metamodel.pointer.TempCompilerPointer pointer)
    {
        try
        {
            Object element = pointer.getClass().getMethod("_element").invoke(pointer);
            return element instanceof String name && !name.isEmpty() ? name : null;
        }
        catch (NoSuchMethodException e)
        {
            return null;
        }
        catch (ReflectiveOperationException e)
        {
            throw new RuntimeException("resolveAndReturnGraph: cannot read the member of " + pointer.getClass().getName(), e);
        }
    }

    /** The member `name` of `owner`: the slots and the key Truffle reads for each kind of pointer. */
    private static Object member(Object owner, platform.pure.metamodel.pointer.TempCompilerPointer pointer, String name)
    {
        if (pointer instanceof platform.pure.metamodel.pointer.PropertyPointer)
        {
            Object property = memberOf(owner, "properties", "name", name);
            return property != null ? property : memberOf(owner, "propertiesFromAssociations", "name", name);
        }
        if (pointer instanceof platform.pure.metamodel.pointer.QualifiedPropertyPointer)
        {
            return memberOf(owner, "qualifiedProperties", "id", name);
        }
        if (pointer instanceof platform.pure.metamodel.pointer.StereotypePointer)
        {
            return memberOf(owner, "p_stereotypes", "value", name);
        }
        if (pointer instanceof platform.pure.metamodel.pointer.TagPointer)
        {
            return memberOf(owner, "p_tags", "value", name);
        }
        if (pointer instanceof platform.pure.metamodel.pointer.EnumPointer)
        {
            return memberOf(owner, "values", "name", name);
        }
        return owner;
    }

    /** The value of `owner`'s slot `slot` whose `key` is `name`, or null. */
    private static Object memberOf(Object owner, String slot, String key, String name)
    {
        try
        {
            Object members = owner.getClass().getMethod("_" + slot).invoke(owner);
            if (!(members instanceof java.util.Collection<?> collection))
            {
                return null;
            }
            return org.eclipse.collections.impl.factory.Lists.adapt(new ArrayList<Object>(collection)).detect(candidate ->
            {
                try
                {
                    return name.equals(candidate.getClass().getMethod("_" + key).invoke(candidate));
                }
                catch (ReflectiveOperationException e)
                {
                    return false;
                }
            });
        }
        catch (NoSuchMethodException e)
        {
            return null;
        }
        catch (ReflectiveOperationException e)
        {
            throw new RuntimeException("resolveAndReturnGraph: cannot read '" + slot + "' of " + owner.getClass().getName(), e);
        }
    }

    private static final java.util.concurrent.ConcurrentHashMap<Class<?>, java.util.List<java.lang.reflect.Method>>
            PROPERTY_ACCESSORS_CACHE = new java.util.concurrent.ConcurrentHashMap<>();

    private static java.util.List<java.lang.reflect.Method> getPropertyAccessors(Class<?> cls)
    {
        return PROPERTY_ACCESSORS_CACHE.computeIfAbsent(cls, c ->
        {
            java.util.List<java.lang.reflect.Method> result = new ArrayList<>();
            for (java.lang.reflect.Method m : c.getMethods())
            {
                String name = m.getName();
                // No-arg `_X` getters only — skip `_copy` and `_elementOverride` (compile-pure
                // internal anchor). `_classifierGenericType` IS walked: compile-pure leaves pointers
                // there (an enum value's enumeration), and the canonical anchors it otherwise holds are
                // resolver elements, returned as they are.
                if (name.startsWith("_") && m.getParameterCount() == 0
                        && !name.equals("_copy")
                        && !name.equals("_elementOverride"))
                {
                    result.add(m);
                }
            }
            return List.copyOf(result);
        });
    }

    private static java.lang.reflect.Method findSetter(Class<?> cls, String name, Object arg)
    {
        java.lang.reflect.Method best = null;
        for (java.lang.reflect.Method m : cls.getMethods())
        {
            if (m.getName().equals(name) && m.getParameterCount() == 1)
            {
                Class<?> paramType = m.getParameterTypes()[0];
                if (arg == null || paramType.isInstance(arg))
                {
                    // Prefer the most specific matching overload.
                    if (best == null || best.getParameterTypes()[0].isAssignableFrom(paramType))
                    {
                        best = m;
                    }
                }
            }
        }
        return best;
    }
}
