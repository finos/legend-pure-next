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

package org.finos.legend.pure.execution.natives;

import org.finos.legend.pure.execution.DynamicInstance;
import org.finos.legend.pure.execution.PureAssertionError;
import org.finos.legend.pure.execution.PureMap;
import org.finos.legend.pure.execution.ValueSpecificationEvaluator;
import org.finos.legend.pure.execution._E_ValueSpecification;

import platform.pure.metamodel.PackageableElement;
import platform.pure.metamodel.valuespecification.FunctionExpression;
import platform.pure.metamodel.valuespecification.ValueSpecification;
import org.finos.legend.pure.execution.natives.boolean_.BooleanNatives;
import org.finos.legend.pure.execution.natives.collection.CollectionNatives;
import org.finos.legend.pure.execution.natives.meta.CompilerNatives;
import org.finos.legend.pure.next.parser.GrammarExtension;
import org.finos.legend.pure.next.parser.ParserExtension;
import org.finos.legend.pure.execution.natives.io.IONatives;
import org.finos.legend.pure.execution.natives.lang.AssertNatives;
import org.finos.legend.pure.execution.natives.lang.LangNatives;
import org.finos.legend.pure.execution.natives.math.MathNatives;
import org.finos.legend.pure.execution.natives.meta.ElementPathNatives;
import org.finos.legend.pure.execution.natives.meta.MetaNatives;
import org.finos.legend.pure.execution.natives.string.StringNatives;
import org.finos.legend.pure.m3.module.MetadataAccess;
import org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.helper._GenericType;
import org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.helper._PackageableElement;
import org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.helper._Type;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Registry of Java implementations for Pure native functions.
 *
 * <p>Each native function is registered by its full id — its package and mangled signature
 * (e.g. {@code "platform::pure::functions::string::plus_String_MANY__String_1_"}) — so that each
 * overload has a distinct, type-specific implementation, and two natives of one name in different
 * packages are never one another's.</p>
 */
public class NativeRegistry
{
    /**
     * A native function implementation.
     * Each implementation receives the resolved return {@code genericType} and {@code multiplicity}
     * from the caller. In the normal call path these come from the call-site
     * {@link FunctionExpression}; when invoked as a first-class value they come from
     * the {@link platform.pure.metamodel.function.NativeFunction}'s declared return type.
     * The {@link #execute} method wraps raw values using these.
     * Natives that return a {@code ValueSpecification} directly will be passed through unchanged.
     */
    @FunctionalInterface
    public interface NativeImpl
    {
        ValueSpecification apply(List<ValueSpecification> args, ValueSpecificationEvaluator eval,
                                 platform.pure.metamodel.type.generics.GenericType genericType,
                                 platform.pure.metamodel.multiplicity.Multiplicity multiplicity);
    }

    /**
     * A lazy native function implementation that receives the unevaluated
     * {@link FunctionExpression} and controls parameter evaluation itself.
     * Used for short-circuit operators (and, or) and other special forms.
     */
    @FunctionalInterface
    public interface LazyNativeImpl
    {
        ValueSpecification apply(FunctionExpression fe, ValueSpecificationEvaluator eval);
    }

    /**
     * Marker exception for Pure assertion failures. {@code assertError} catches
     * any exception and checks the message — a mismatched message re-throws,
     * so there's no longer any propagate-by-type behavior; this class is purely
     * for identifying the origin in stack traces / error formatting.
     */
    public static class PureAssertionError extends RuntimeException
    {
        public PureAssertionError(String message)
        {
            super(message);
        }
    }

    private final Map<String, NativeImpl> natives = new HashMap<>();
    private final Map<String, LazyNativeImpl> lazyNatives = new HashMap<>();
    private final MetadataAccess resolver;
    /** The runtime's compilation, reached lazily by {@code compileSource}; null outside a runtime. */
    private final java.util.function.Supplier<org.finos.legend.pure.m3.compilation.Compilation> compilation;
    /**
     * Per-runtime grammar registry: name → {@link GrammarExtension}. Looked up
     * by the {@code parseAntlr} native (registered in {@link #registerDefaults}).
     * Frozen at construction; rebuilding the registry requires a new
     * {@link NativeRegistry} instance.
     */
    private final Map<String, GrammarExtension> grammars;

    public NativeRegistry(MetadataAccess resolver)
    {
        this(resolver, null, List.of(), List.of(), null);
    }

    private NativeRegistry(MetadataAccess resolver,
                             Iterable<? extends NativesExtension> extensions,
                             List<? extends ParserExtension> parserExtensions,
                             List<? extends GrammarExtension> grammarExtensions,
                             java.util.function.Supplier<org.finos.legend.pure.m3.compilation.Compilation> compilation)
    {
        this.resolver = resolver;
        this.compilation = compilation;
        this.grammars = new HashMap<>();
        for (GrammarExtension g : grammarExtensions)
        {
            if (this.grammars.put(g.grammarName(), g) != null)
            {
                throw new IllegalStateException(
                        "Duplicate grammar registration for '" + g.grammarName() + "'");
            }
        }
        // Defaults: M3Parser + TopParser. Any path that constructs a
        // NativeRegistry — Builder.build() OR the back-compat
        // `new NativeRegistry(resolver)` — gets them automatically. Explicit
        // registrations under the same name win (we only add if absent).
        if (!this.grammars.containsKey("M3Parser"))
        {
            this.grammars.put("M3Parser", new org.finos.legend.pure.next.parser.M3GrammarExtension());
        }
        if (!this.grammars.containsKey("TopParser"))
        {
            this.grammars.put("TopParser", new org.finos.legend.pure.next.parser.TopGrammarExtension());
        }
        registerDefaults(parserExtensions);
        if (extensions != null)
        {
            extensions.forEach(ext -> ext.registerAll(this));
        }
    }

    /**
     * Look up a registered grammar by name. Used by {@code AntlrNatives}'
     * {@code parseAntlr} implementation; not part of the public API.
     */
    public GrammarExtension lookupGrammar(String name)
    {
        return grammars.get(name);
    }

    /** The names of the registered grammars, sorted. */
    public java.util.SortedSet<String> grammarNames()
    {
        return new java.util.TreeSet<>(grammars.keySet());
    }


    public static class Builder
    {
        private MetadataAccess resolver;
        private final List<NativesExtension> nativeExtensions = new ArrayList<>();
        private final List<ParserExtension> parserExtensions = new ArrayList<>();
        private final List<GrammarExtension> grammarExtensions = new ArrayList<>();
        private java.util.function.Supplier<org.finos.legend.pure.m3.compilation.Compilation> compilation;

        public Builder withResolver(MetadataAccess resolver)
        {
            this.resolver = resolver;
            return this;
        }

        public Builder withNativeExtensions(Iterable<? extends NativesExtension> extensions)
        {
            if (extensions != null)
            {
                extensions.forEach(this.nativeExtensions::add);
            }
            return this;
        }

        public Builder withParserExtensions(Iterable<? extends ParserExtension> extensions)
        {
            if (extensions != null)
            {
                extensions.forEach(this.parserExtensions::add);
            }
            return this;
        }

        public Builder withGrammarExtensions(Iterable<? extends GrammarExtension> extensions)
        {
            if (extensions != null)
            {
                extensions.forEach(this.grammarExtensions::add);
            }
            return this;
        }

        /** The runtime's compilation strategy, used by {@code compileSource}. */
        public Builder withCompilation(java.util.function.Supplier<org.finos.legend.pure.m3.compilation.Compilation> compilation)
        {
            this.compilation = compilation;
            return this;
        }

        public NativeRegistry build()
        {
            return new NativeRegistry(resolver, nativeExtensions, parserExtensions, grammarExtensions, compilation);
        }
    }

    public static Builder builder()
    {
        return new Builder();
    }

    /**
     * The natives this platform does not implement, by full id, each with why: declared, never registered (the
     * execution's check fails an entry for one), and a call to one fails saying so.
     */
    public static final org.eclipse.collections.api.map.ImmutableMap<String, String> NOT_ON_THIS_PLATFORM =
            org.eclipse.collections.api.factory.Maps.mutable.<String, String>empty()
                    .withKeyValue("platform::pure::functions::collection::getAll_Class_1__T_MANY_",
                            "there is no store of instances to read: the instances of a class exist only where a query is translated")
                    .withKeyValue("platform::extensions::language::java::compileAndExecute_String_1__String_1__String_1__Any_MANY__Any_MANY_",
                            "compiling Java at run time needs a Java compiler: Truffle and the Java platform have one")
                    .withKeyValue("platform::extensions::language::truffle::truffleAstFor_LambdaFunction_1__String_1_",
                            "a Truffle AST exists on Truffle only")
                    .withKeyValue("platform::extensions::language::javascript::compileModule_String_1__Any_1_",
                            "running JavaScript needs a JavaScript engine: the JavaScript host has one")
                    .withKeyValue("platform::extensions::language::javascript::drainCompiledSources__String_MANY_",
                            "running JavaScript needs a JavaScript engine: the JavaScript host has one")
                    .withKeyValue("platform::extensions::language::javascript::execute_Any_1__String_1__Any_MANY__GenericType_$0_1$__Multiplicity_$0_1$__Any_$0_1$__Any_MANY_",
                            "running JavaScript needs a JavaScript engine: the JavaScript host has one")
                    .toImmutable();


    /** The full ids registered, eager and lazy — what the execution's check compares with the loaded modules. */
    public org.eclipse.collections.api.set.SetIterable<String> ids()
    {
        return org.eclipse.collections.impl.factory.Sets.mutable.withAll(natives.keySet()).withAll(lazyNatives.keySet());
    }

    /** Register an eager native under its full id. */
    public NativeRegistry register(String signature, NativeImpl impl)
    {
        natives.put(signature, impl);
        return this;
    }

    /**
     * Register a lazy native — it receives the unevaluated {@link FunctionExpression}
     * and controls argument evaluation (short-circuit operators, special forms).
     * Bootstrap extra.
     */
    public NativeRegistry registerLazy(String signature, LazyNativeImpl impl)
    {
        lazyNatives.put(signature, impl);
        return this;
    }

    public MetadataAccess resolver()
    {
        return resolver;
    }

    /**
     * Resolved binding for a native call site — exactly one of {@code impl}
     * (eager) or {@code lazyImpl} (lazy) is non-null. {@link #binding} caches
     * these per signature so the hot dispatch path is one
     * {@code ConcurrentHashMap.get} instead of one {@code containsKey} +
     * one {@code get}.
     */
    private static final class Binding
    {
        final NativeImpl impl;
        final LazyNativeImpl lazyImpl;

        Binding(NativeImpl impl, LazyNativeImpl lazyImpl)
        {
            this.impl = impl;
            this.lazyImpl = lazyImpl;
        }
    }

    private final java.util.concurrent.ConcurrentHashMap<String, Binding> bindingCache =
            new java.util.concurrent.ConcurrentHashMap<>();

    private final java.util.concurrent.ConcurrentHashMap<platform.pure.metamodel.function.NativeFunction, String> idCache =
            new java.util.concurrent.ConcurrentHashMap<>();

    /**
     * The key {@code nativeFunction} is implemented under: its full id
     * ({@code platform::pure::functions::collection::size_Any_MANY__Integer_1_}), never its name alone — two
     * natives of one name in different packages are never one another's. Cached: the evaluator asks on every call.
     */
    public String id(platform.pure.metamodel.function.NativeFunction nativeFunction)
    {
        return idCache.computeIfAbsent(nativeFunction,
                _PackageableElement::path);
    }

    private Binding binding(String signature)
    {
        Binding b = bindingCache.get(signature);
        if (b != null)
        {
            return b;
        }
        LazyNativeImpl lazy = lazyNatives.get(signature);
        if (lazy != null)
        {
            return bindingCache.computeIfAbsent(signature, s -> new Binding(null, lazy));
        }
        NativeImpl eager = natives.get(signature);
        if (eager != null)
        {
            return bindingCache.computeIfAbsent(signature, s -> new Binding(eager, null));
        }
        return null;
    }

    /**
     * Resolve a binding for the call site. The evaluator looks this up
     * once and either passes the unevaluated {@link FunctionExpression}
     * to {@link #invokeLazy} or pre-evaluates args and calls
     * {@link #invokeEager} — one cache lookup per native call.
     */
    public Object resolve(String signature)
    {
        Binding b = binding(signature);
        if (b == null)
        {
            throw notImplemented(signature);
        }
        return b;
    }

    private static RuntimeException notImplemented(String signature)
    {
        return new RuntimeException(NOT_ON_THIS_PLATFORM.containsKey(signature)
                ? "The native " + signature + " is not implemented on the bootstrap: " + NOT_ON_THIS_PLATFORM.get(signature)
                : "No native implementation for: " + signature);
    }

    public boolean isLazyResolved(Object resolved)
    {
        return ((Binding) resolved).lazyImpl != null;
    }

    public ValueSpecification invokeLazy(Object resolved, FunctionExpression fe, ValueSpecificationEvaluator evaluator)
    {
        Binding b = (Binding) resolved;
        try
        {
            return b.lazyImpl.apply(fe, evaluator);
        }
        catch (PureAssertionError e)
        {
            if (!e.getMessage().contains("\nPure stack trace:"))
            {
                throw new PureAssertionError(e.getMessage() + evaluator.getCallStackTrace());
            }
            throw e;
        }
    }

    public ValueSpecification invokeEager(Object resolved, List<ValueSpecification> args,
                                          ValueSpecificationEvaluator evaluator,
                                          platform.pure.metamodel.type.generics.GenericType genericType,
                                          platform.pure.metamodel.multiplicity.Multiplicity multiplicity)
    {
        Binding b = (Binding) resolved;
        try
        {
            return b.impl.apply(args, evaluator, genericType, multiplicity);
        }
        catch (PureAssertionError e)
        {
            if (!e.getMessage().contains("\nPure stack trace:"))
            {
                throw new PureAssertionError(e.getMessage() + evaluator.getCallStackTrace());
            }
            throw e;
        }
    }

    /**
     * Check if the given signature is registered as a lazy native.
     */
    public boolean isLazy(String signature)
    {
        Binding b = binding(signature);
        return b != null && b.lazyImpl != null;
    }

    /**
     * Execute a lazy native function — parameters are NOT pre-evaluated.
     */
    public ValueSpecification executeLazy(String signature, ValueSpecificationEvaluator evaluator, FunctionExpression fe)
    {
        Binding b = binding(signature);
        if (b == null || b.lazyImpl == null)
        {
            throw new RuntimeException("No lazy native implementation for: " + signature);
        }
        try
        {
            return b.lazyImpl.apply(fe, evaluator);
        }
        catch (PureAssertionError e)
        {
            if (!e.getMessage().contains("\nPure stack trace:"))
            {
                throw new PureAssertionError(e.getMessage() + evaluator.getCallStackTrace());
            }
            throw e;
        }
    }

    /**
     * Execute a native function identified by its full mangled signature.
     */
    public ValueSpecification execute(String signature, List<ValueSpecification> args,
                                      ValueSpecificationEvaluator evaluator,
                                      platform.pure.metamodel.type.generics.GenericType genericType,
                                      platform.pure.metamodel.multiplicity.Multiplicity multiplicity)
    {
        Binding b = binding(signature);
        if (b == null || b.impl == null)
        {
            throw notImplemented(signature);
        }
        try
        {
            return b.impl.apply(args, evaluator, genericType, multiplicity);
        }
        catch (PureAssertionError e)
        {
            if (!e.getMessage().contains("\nPure stack trace:"))
            {
                throw new PureAssertionError(e.getMessage() + evaluator.getCallStackTrace());
            }
            throw e;
        }
    }

    private void registerDefaults(List<? extends ParserExtension> parserExtensions)
    {
        StringNatives.register(natives, lazyNatives, resolver);
        MathNatives.register(natives, lazyNatives, resolver);
        BooleanNatives.register(natives, lazyNatives, resolver);
        LangNatives.register(natives, lazyNatives, resolver);
        org.finos.legend.pure.execution.natives.relation.RelationNatives.register(natives, lazyNatives, resolver);
        AssertNatives.register(natives, lazyNatives, resolver);
        CollectionNatives.register(natives, lazyNatives, resolver);
        MetaNatives.register(natives, lazyNatives, resolver);
        ElementPathNatives.register(natives, lazyNatives, resolver);
        IONatives.register(natives, lazyNatives, resolver);
        org.finos.legend.pure.execution.natives.io.FileSystemNatives.register(natives, lazyNatives, resolver);
        org.finos.legend.pure.execution.natives.io.ArchiveNatives.register(natives, lazyNatives, resolver);
        org.finos.legend.pure.execution.natives.date.DateNatives.register(natives, lazyNatives, resolver);
        org.finos.legend.pure.execution.natives.binary.BinaryNatives.register(natives, lazyNatives, resolver);
        org.finos.legend.pure.execution.natives.variant.VariantNatives.register(natives, lazyNatives, resolver);
        org.finos.legend.pure.execution.natives.meta.antlr.AntlrNatives.register(natives, lazyNatives, resolver, this);
        new CompilerNatives(parserExtensions, this.compilation).registerAll(this);
    }

    // =========================================================================
    // Shared utilities used by handler classes
    // =========================================================================

    /**
     * Pure-semantics equality: PackageableElements are compared by path,
     * DynamicInstances by class+values, Lists element-wise.
     *
     * <p>Back-compat overload — does not use the per-resolver equality-key
     * cache. Prefer {@link #pureEquals(Object, Object, MetadataAccess)} so
     * key-property derivation is memoised.</p>
     */
    public static boolean pureEquals(Object a, Object b)
    {
        return pureEquals(a, b, null);
    }

    /**
     * Pure-semantics equality with cached equality-key derivation. The
     * resolver's {@link MetadataAccess#equalityKeyPropertiesCache cache}
     * memoises the {@code <<equality.Key>>} property-name lookup per Type,
     * which is otherwise re-walked for every DynamicInstance comparison.
     */
    public static boolean pureEquals(Object a, Object b, MetadataAccess resolver)
    {
        // Unwrap ValueSpecification wrappers before comparison
        if (a instanceof platform.pure.metamodel.valuespecification.ValueSpecification vsA)
        {
            a = _E_ValueSpecification.unwrap(vsA);
        }
        if (b instanceof platform.pure.metamodel.valuespecification.ValueSpecification vsB)
        {
            b = _E_ValueSpecification.unwrap(vsB);
        }

        if (Objects.equals(a, b))
        {
            return true;
        }
        // A Binary is a host byte[], whose natural equals() is identity. Pure
        // equality on a primitive is by VALUE, so compare contents — otherwise
        // two Binaries holding the same bytes compare unequal, which is a trap
        // for every caller including assertEquals.
        if ((a instanceof byte[] || a instanceof org.finos.legend.pure.execution.natives.binary.PrependByteSequence) && (b instanceof byte[] || b instanceof org.finos.legend.pure.execution.natives.binary.PrependByteSequence))
        {
            return java.util.Arrays.equals(org.finos.legend.pure.execution.natives.binary.BinaryNatives.asBytes(a), org.finos.legend.pure.execution.natives.binary.BinaryNatives.asBytes(b));
        }
        if (a == null && b instanceof List<?> listB && listB.isEmpty())
        {
            return true;
        }
        if (b == null && a instanceof List<?> listA && listA.isEmpty())
        {
            return true;
        }
        if (a == null || b == null)
        {
            return false;
        }

        // Numeric equality: handles -0.0 vs 0.0 and cross-type precision (Long vs Decimal)
        if (a instanceof Number na && b instanceof Number nb)
        {
            java.math.BigDecimal bdA = na instanceof java.math.BigDecimal ? (java.math.BigDecimal) na : new java.math.BigDecimal(na.toString());
            java.math.BigDecimal bdB = nb instanceof java.math.BigDecimal ? (java.math.BigDecimal) nb : new java.math.BigDecimal(nb.toString());
            return bdA.compareTo(bdB) == 0;
        }

        // Normalize single-element List to its element for comparison
        if (a instanceof List<?> listA && listA.size() == 1 && !(b instanceof List<?>))
        {
            return pureEquals(listA.get(0), b, resolver);
        }
        if (b instanceof List<?> listB && listB.size() == 1 && !(a instanceof List<?>))
        {
            return pureEquals(a, listB.get(0), resolver);
        }


        // Pure Enum values — compare by name AND owning enumeration
        if (a instanceof platform.pure.metamodel.type.Enum enumA && b instanceof platform.pure.metamodel.type.Enum enumB)
        {
            if (!Objects.equals(enumA._name(), enumB._name()))
            {
                return false;
            }
            platform.pure.metamodel.type.generics.GenericType gtA = enumA._classifierGenericType();
            platform.pure.metamodel.type.generics.GenericType gtB = enumB._classifierGenericType();
            if (gtA != null && gtB != null)
            {
                platform.pure.metamodel.type.Type typeA = _GenericType.type(gtA);
                platform.pure.metamodel.type.Type typeB = _GenericType.type(gtB);
                if (typeA instanceof PackageableElement peA && typeB instanceof PackageableElement peB)
                {
                    return Objects.equals(
                            org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.helper._PackageableElement.path(peA),
                            org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.helper._PackageableElement.path(peB));
                }
            }
            return true;
        }

        // DynamicInstance — compare by class + equality key properties
        if (a instanceof DynamicInstance diA && b instanceof DynamicInstance diB)
        {
            if (!Objects.equals(diA.getClassPath(), diB.getClassPath()))
            {
                return false;
            }
            // Find equality key properties from the class's stereotypes
            platform.pure.metamodel.type.generics.GenericType cgtA = diA.getClassifierGenericType();
            if (cgtA != null)
            {
                platform.pure.metamodel.type.Type type = _GenericType.type(cgtA);
                if (type instanceof platform.pure.metamodel.SimplePropertyOwner spo)
                {
                    java.util.List<String> keyProps = collectEqualityKeyProperties(spo, type, resolver);
                    if (!keyProps.isEmpty())
                    {
                        // Compare only equality key properties
                        for (String prop : keyProps)
                        {
                            if (!pureEquals(diA.get(prop), diB.get(prop), resolver))
                            {
                                return false;
                            }
                        }
                        return true;
                    }
                }
            }
            return false;
        }

        // PureMap — delegate to PureMap.equals which uses structural equality
        if (a instanceof PureMap && b instanceof PureMap)
        {
            return a.equals(b);
        }

        // List — element-wise
        if (a instanceof List<?> listA && b instanceof List<?> listB)
        {
            if (listA.size() != listB.size())
            {
                return false;
            }
            for (int i = 0; i < listA.size(); i++)
            {
                if (!pureEquals(listA.get(i), listB.get(i), resolver))
                {
                    return false;
                }
            }
            return true;
        }
        return false;
    }

    /**
     * Collect property names with the {@code <<equality.Key>>} stereotype
     * from the given type and its supertypes.
     * <p>
     * If a subclass redefines a property that a superclass marked with
     * {@code <<equality.Key>>}, the subclass's definition takes precedence.
     * This means a property overridden WITHOUT the stereotype will NOT
     * be treated as an equality key.
     * <p>
     * When {@code resolver} is non-null the result is memoised in
     * {@link MetadataAccess#equalityKeyPropertiesCache}, keyed by the
     * {@code Type} associated with {@code owner}. The walk is otherwise
     * re-executed on every call.
     */
    private static java.util.List<String> collectEqualityKeyProperties(
            platform.pure.metamodel.SimplePropertyOwner owner,
            platform.pure.metamodel.type.Type cacheKey,
            MetadataAccess resolver)
    {
        if (resolver != null && cacheKey != null)
        {
            Map<platform.pure.metamodel.type.Type, java.util.List<String>> cache = resolver.equalityKeyPropertiesCache();
            java.util.List<String> cached = cache.get(cacheKey);
            if (cached != null)
            {
                return cached;
            }
            java.util.List<String> keys = new ArrayList<>();
            addEqualityKeyProperties(owner, keys, resolver);
            java.util.List<String> immutable = keys.isEmpty()
                    ? java.util.Collections.emptyList()
                    : java.util.List.copyOf(keys);
            cache.put(cacheKey, immutable);
            return immutable;
        }
        java.util.List<String> keys = new ArrayList<>();
        addEqualityKeyProperties(owner, keys, resolver);
        return keys;
    }

    /** The nearest declaration of a property says whether it is a key. */
    private static void addEqualityKeyProperties(platform.pure.metamodel.SimplePropertyOwner owner, java.util.List<String> keys, org.finos.legend.pure.m3.module.MetadataAccess resolver)
    {
        java.util.Set<String> seen = new java.util.LinkedHashSet<>();
        ownEqualityKeyProperties(owner, keys, seen);
        if (resolver != null && owner instanceof platform.pure.metamodel.type.Type type)
        {
            _Type.linearize(type, resolver)
                    .reject(t -> t == type)
                    .selectInstancesOf(platform.pure.metamodel.SimplePropertyOwner.class)
                    .forEach(superType -> ownEqualityKeyProperties(superType, keys, seen));
        }
    }

    private static void ownEqualityKeyProperties(platform.pure.metamodel.SimplePropertyOwner owner, java.util.List<String> keys, java.util.Set<String> seen)
    {
        if (owner._properties() != null)
        {
            for (platform.pure.metamodel.function.property.Property p : owner._properties())
            {
                String propName = p._name();
                if (seen.contains(propName))
                {
                    // Already defined by a subclass — subclass definition takes precedence
                    continue;
                }
                seen.add(propName);
                if (p._stereotypes() != null)
                {
                    for (platform.pure.metamodel.extension.Stereotype st : p._stereotypes())
                    {
                        if ("Key".equals(st._value())
                                && st._profile() instanceof PackageableElement pe
                                && "platform::pure::profiles::equality".equals(_PackageableElement.path(pe)))
                        {
                            keys.add(propName);
                            break;
                        }
                    }
                }
            }
        }
    }

    /**
     * Format a Pure value for human-readable display in assertion messages.
     */
    public static String pureToString(Object obj)
    {
        // Unwrap ValueSpecification wrappers before rendering — symmetric with pureEquals
        if (obj instanceof platform.pure.metamodel.valuespecification.ValueSpecification vs)
        {
            obj = _E_ValueSpecification.unwrap(vs);
        }
        if (obj == null)
        {
            return "null";
        }
        if (obj instanceof PureMap pm)
        {
            return pm.toString();
        }
        if (obj instanceof PackageableElement pe)
        {
            return org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.helper._PackageableElement.path(pe);
        }
        if (obj instanceof platform.pure.metamodel.type.Enum e)
        {
            return e._name();
        }
        if (obj instanceof DynamicInstance di && di.getClassifierGenericType() != null)
        {
            // Render as classPath{prop=value,...}
            StringBuilder sb = new StringBuilder(di.getClassPath());
            sb.append('{');
            di.getValues().forEach((k, vs) ->
                    sb.append(k).append('=').append(pureToString(_E_ValueSpecification.unwrap(vs))).append(','));
            if (sb.charAt(sb.length() - 1) == ',')
            {
                sb.setCharAt(sb.length() - 1, '}');
            }
            else
            {
                sb.append('}');
            }
            return sb.toString();
        }
        if (obj instanceof List<?> list)
        {
            return "[" + list.stream().map(NativeRegistry::pureToString).reduce((a, b) -> a + ", " + b).orElse("") + "]";
        }
        return String.valueOf(obj);
    }
}
