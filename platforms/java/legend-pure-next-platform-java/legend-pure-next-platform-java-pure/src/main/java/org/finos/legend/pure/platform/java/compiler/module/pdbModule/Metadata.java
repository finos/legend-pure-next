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

package org.finos.legend.pure.platform.java.compiler.module.pdbModule;

import org.eclipse.collections.impl.factory.HashingStrategyMaps;
import org.eclipse.collections.api.factory.Lists;
import org.eclipse.collections.api.factory.Maps;
import org.eclipse.collections.api.factory.Sets;
import org.eclipse.collections.api.list.MutableList;
import org.eclipse.collections.api.map.MutableMap;
import org.eclipse.collections.api.set.MutableSet;
import org.eclipse.collections.impl.block.factory.HashingStrategies;
import org.eclipse.collections.impl.list.fixed.ArrayAdapter;
import org.eclipse.collections.impl.list.mutable.ListAdapter;

import java.util.List;

/**
 * The metadata translated code reads: a Pure element named in the source
 * (`NativeFunction`, `PureOne`, `platform::pure::functions::collection::List`) is
 * the metamodel object of the PDBs the host opened, not its name. The host
 * installs the runtime once, before running translated code.
 */
public final class Metadata
{
    static final String CANONICAL_GENERIC_TYPES = "platform::pure::metamodel::type::generics::optimization::";
    private static final String POINTER_PACKAGE = "platform::pure::metamodel::pointer::";
    private static final String HOLDER = "platform::pure::metamodel::valuespecification::GenericTypeAndMultiplicityHolder";
    private static final String USER_DEFINED_HOLDER = "platform::pure::metamodel::valuespecification::UserDefinedGenericTypeAndMultiplicityHolder";
    private static final String COMPILER_HOLDER = "platform::pure::metamodel::valuespecification::CompilerGenericTypeAndMultiplicityHolder";
    private static final String VALUE_SPECIFICATION = "platform::pure::metamodel::valuespecification::";
    private static final String TRANSLATE_VALUE =
            "platform::extensions::language::java::translation::translateFunctionValueProgram_UserDefinedFunction_1__String_1__String_1_";
    /** The Java of each dynamically compiled function, by identity. */
    private static final java.util.Map<Object, String> TRANSLATED = java.util.Collections.synchronizedMap(new java.util.IdentityHashMap<>());

    /** Where a function the program itself built is found (`__local::root/<n>`), when a lambda written inside it can outlive it. */
    private static final String LOCAL_ROOT = "__local::root/";
    private static final java.util.Map<String, Object> LOCAL_ROOTS = new java.util.concurrent.ConcurrentHashMap<>();
    private static final java.util.concurrent.atomic.AtomicLong LOCAL_COUNT = new java.util.concurrent.atomic.AtomicLong();

    private static volatile PdbRuntime runtime;

    private Metadata()
    {
    }

    public static void install(PdbRuntime pdbRuntime)
    {
        runtime = pdbRuntime;
    }

    public static PdbRuntime runtime()
    {
        PdbRuntime installed = runtime;
        if (installed == null)
        {
            throw new IllegalStateException("No metadata installed: call Metadata.install(PdbRuntime) before running translated code");
        }
        return installed;
    }

    /** The installed metadata, or null when a program runs without any. */
    static PdbRuntime runtimeOrNull()
    {
        return runtime;
    }

    /** `pathToElement(path)`: the element, or an error naming the path. */
    public static Object element(String path)
    {
        // An empty path is the root package, which the metadata spells "::".
        Object element = lenientElement(path);
        if (element == null)
        {
            throw new RuntimeException("Element not found: " + path);
        }
        return element;
    }

    /**
     * The classifier of an instance being constructed: a GenericTypeValue over
     * the class at `path`. Null when there is no metadata yet — the platform
     * builds objects while opening the PDBs, before any is installed.
     */
    public static Object classifier(String path)
    {
        PdbRuntime installed = runtime;
        // No classifier for the objects built while decoding an element: asking
        // for one would decode again, without end.
        if (installed == null || PdbRuntime.DECODING.get())
        {
            return null;
        }
        // The metadata holds a canonical GenericType element per class; a value's
        // classifier is that element, not a fresh one (the anchor tests check it).
        Object canonical = installed.canonicalGenericType(path);
        if (canonical != null)
        {
            return canonical;
        }
        // No canonical anchor (a language extension's class — a Diagram — has none): the CONCRETE generic
        // type the compiler gives `^X(...)`, a UserDefinedGenericType, as Truffle builds it. A bare
        // GenericTypeValue is abstract in the PDB's union and the writer has no arm for it.
        Object element = installed.element(path);
        return element == null
                ? null
                : userDefinedGenericType(installed)._type((org.finos.legend.pure.m3.platform.pure.metamodel.type.Type) element);
    }

    /**
     * A UserDefinedGenericType that carries its own classifier — the canonical GenericType element for
     * UserDefinedGenericType itself, which the PDB writer requires ([1]), as Truffle's compiled ones do.
     */
    private static org.finos.legend.pure.m3.platform.pure.metamodel.type.generics.UserDefinedGenericTypeImpl userDefinedGenericType(PdbRuntime installed)
    {
        org.finos.legend.pure.m3.platform.pure.metamodel.type.generics.UserDefinedGenericTypeImpl gt =
                new org.finos.legend.pure.m3.platform.pure.metamodel.type.generics.UserDefinedGenericTypeImpl();
        Object own = installed.element(CANONICAL_GENERIC_TYPES + "GenericType_platform_pure_metamodel_type_generics_UserDefinedGenericType");
        if (own != null)
        {
            // The platform's own canonical element, so nothing to check — and checking would recurse: the
            // check reads the anchor, reading builds objects, and each asks for a classifier like this one.
            boolean outer = PdbRuntime.DECODING.get();
            PdbRuntime.DECODING.set(Boolean.TRUE);
            try
            {
                gt._classifierGenericType(own);
            }
            finally
            {
                PdbRuntime.DECODING.set(outer);
            }
        }
        return gt;
    }

    /**
     * The classifier of an instance built as `^X<A, B>(...)`: a GenericTypeValue
     * over the class, carrying one over each type argument.
     */
    public static Object classifier(String path, List<Object> typeArguments)
    {
        if (typeArguments.isEmpty())
        {
            return classifier(path);
        }
        PdbRuntime installed = runtime;
        Object element = installed == null || PdbRuntime.DECODING.get() ? null : installed.element(path);
        if (element == null)
        {
            return null;
        }
        // Each argument, a path or a classifier with arguments of its own, as `^A(...)` would be classified: the canonical GenericType element when the metadata
        // has one (`^TDS<Any>` carries GenericType_..._Any, as the compiler gives Truffle), else a fresh one.
        List<Object> arguments = new java.util.ArrayList<>(typeArguments.size());
        for (Object typeArgument : typeArguments)
        {
            arguments.add(typeArgument instanceof String ? classifier((String) typeArgument) : typeArgument);
        }
        return userDefinedGenericType(installed)
                ._type((org.finos.legend.pure.m3.platform.pure.metamodel.type.Type) element)
                ._typeArguments(arguments);
    }

    /**
     * `genericTypeHolder(value)` — the value's type and multiplicity as a value
     * of their own: a holder whose classifier carries the one as a type
     * argument and the other as a multiplicity argument.
     */
    public static Object genericTypeHolder(Object value)
    {
        boolean many = value instanceof List;
        Object classifier = new org.finos.legend.pure.m3.platform.pure.metamodel.type.generics.GenericTypeValueImpl()
                ._type((org.finos.legend.pure.m3.platform.pure.metamodel.type.Type) element(HOLDER))
                ._typeArguments(Lists.fixedSize.of(genericType(value)))
                ._multiplicityArguments(Lists.fixedSize.of(element("platform::pure::metamodel::multiplicity::"
                        + (many ? "ZeroMany" : "PureOne"))));
        return new org.finos.legend.pure.m3.platform.pure.metamodel.valuespecification.GenericTypeAndMultiplicityHolderImpl()
                ._classifierGenericType(classifier);
    }

    /** `@X|m` written in the source: a holder of the class the compiler gives it, over the type and the multiplicity it names, each if it does. */
    public static Object genericTypeHolderOf(String typePath, List<Object> multiplicities)
    {
        return holder(new org.finos.legend.pure.m3.platform.pure.metamodel.valuespecification.UserDefinedGenericTypeAndMultiplicityHolderImpl(), USER_DEFINED_HOLDER,
                typePath == null ? Lists.fixedSize.of() : Lists.fixedSize.of(classifier(typePath)), multiplicities);
    }

    /** The same for a type with arguments of its own, `@Map<String, Integer>`: `type` is a classifier with them. */
    public static Object genericTypeHolderOf(Object type, List<Object> multiplicities)
    {
        return holder(new org.finos.legend.pure.m3.platform.pure.metamodel.valuespecification.UserDefinedGenericTypeAndMultiplicityHolderImpl(), USER_DEFINED_HOLDER, Lists.fixedSize.of(type), multiplicities);
    }

    /** The same for a relation type, `@(a:Integer)`: it has no path, so is given itself. */
    public static Object relationTypeHolderOf(Object relationType, List<Object> multiplicities)
    {
        return holder(new org.finos.legend.pure.m3.platform.pure.metamodel.valuespecification.UserDefinedGenericTypeAndMultiplicityHolderImpl(), USER_DEFINED_HOLDER, typeArguments(relationType), multiplicities);
    }

    /** The holder the compiler gives to `~a : x | ...`, over the relation type it infers, if it does. */
    public static Object compilerTypeHolderOf(Object relationType, List<Object> multiplicities)
    {
        return holder(new org.finos.legend.pure.m3.platform.pure.metamodel.valuespecification.CompilerGenericTypeAndMultiplicityHolderImpl(), COMPILER_HOLDER, typeArguments(relationType), multiplicities);
    }

    /**
     * A relation type whose columns say their type, Column<the relation type, what they hold|how many>: each points back to
     * it, so they are told once it is built.
     */
    public static Object withOwnedColumns(Object relationType)
    {
        PdbRuntime installed = runtime;
        Object column = installed == null || PdbRuntime.DECODING.get() ? null : installed.element("platform::pure::metamodel::relation::Column");
        if (column != null)
        {
            Object owner = userDefinedGenericType(installed)._type((org.finos.legend.pure.m3.platform.pure.metamodel.type.Type) relationType);
            values(relationType, "columns").forEach(c -> ((org.finos.legend.pure.m3.platform.pure.metamodel.relation.ColumnImpl) c)
                    ._classifierGenericType(userDefinedGenericType(installed)
                            ._type((org.finos.legend.pure.m3.platform.pure.metamodel.type.Type) column)
                            ._typeArguments(Lists.fixedSize.of(owner, first(values(c, "genericType"))))
                            ._multiplicityArguments(values(c, "multiplicity"))));
        }
        return relationType;
    }

    private static List<Object> typeArguments(Object relationType)
    {
        return relationType == null ? Lists.fixedSize.of() : Lists.fixedSize.of(new org.finos.legend.pure.m3.platform.pure.metamodel.type.generics.UserDefinedGenericTypeImpl()
                ._type((org.finos.legend.pure.m3.platform.pure.metamodel.type.Type) relationType));
    }

    private static Object holder(org.finos.legend.pure.m3.platform.pure.metamodel.valuespecification.GenericTypeAndMultiplicityHolder holder, String holderPath, List<Object> typeArguments, List<Object> multiplicities)
    {
        org.finos.legend.pure.m3.platform.pure.metamodel.type.generics.UserDefinedGenericTypeImpl held =
                new org.finos.legend.pure.m3.platform.pure.metamodel.type.generics.UserDefinedGenericTypeImpl();
        held._type((org.finos.legend.pure.m3.platform.pure.metamodel.type.Type) element(holderPath))
                ._typeArguments(typeArguments)
                ._multiplicityArguments(multiplicities);
        return holder._genericType(held)._classifierGenericType(held);
    }

    /** What a multiplicity parameter stands for, bound by `witness`: exactly as many values as it has. */
    public static Object multiplicityOf(Object witness)
    {
        long count = org.finos.legend.pure.platform.java.runtime.PureValues.list(witness).size();
        return new org.finos.legend.pure.m3.platform.pure.metamodel.multiplicity.UserDefinedAdHocMultiplicityImpl()
                ._lowerBound(new org.finos.legend.pure.m3.platform.pure.metamodel.multiplicity.MultiplicityValueImpl()._value(count))
                ._upperBound(new org.finos.legend.pure.m3.platform.pure.metamodel.multiplicity.MultiplicityValueImpl()._value(count));
    }

    /** `cast($holder)`: to the type and the multiplicity a held `@X|m` names. */
    public static Object castHeld(Object value, Object holder)
    {
        Object held = first(values(holder, "genericType"));
        values(held, "multiplicityArguments").forEach(m -> org.finos.legend.pure.platform.java.runtime.PureValues.checkedCount(
                value, bound(m, "lowerBound", 0L), bound(m, "upperBound", -1L)));
        List<Object> types = values(held, "typeArguments");
        return types.isEmpty() ? value : castTo(value, typeOf(types.get(0)));
    }

    /** `to($holder)` and `toMany($holder)` of a variant: the conversion to the type a held `@X` names. */
    public static java.util.function.Function variantConverter(Object holder)
    {
        return variantConverterTo(first(values(first(values(holder, "genericType")), "typeArguments")));
    }

    /** As the translator composes it for a type it knows (translation.pure: variantConverter). */
    private static java.util.function.Function variantConverterTo(Object genericType)
    {
        List<Object> arguments = values(genericType, "typeArguments");
        String name = variantTypeName(genericType);
        switch (path(typeOf(genericType), "::"))
        {
            case "platform::pure::metamodel::variant::Variant":
                return org.finos.legend.pure.platform.java.runtime.Variant::asVariant;
            case "platform::pure::metamodel::type::primitives::Integer":
                return org.finos.legend.pure.platform.java.runtime.Variant::asInteger;
            case "platform::pure::metamodel::type::primitives::Float":
                return org.finos.legend.pure.platform.java.runtime.Variant::asFloat;
            case "platform::pure::metamodel::type::primitives::Boolean":
                return org.finos.legend.pure.platform.java.runtime.Variant::asBoolean;
            case "platform::pure::metamodel::type::primitives::String":
                return org.finos.legend.pure.platform.java.runtime.Variant::asString;
            case "platform::pure::metamodel::type::primitives::StrictDate":
                return org.finos.legend.pure.platform.java.runtime.Variant::asStrictDate;
            case "platform::pure::metamodel::type::primitives::DateTime":
                return org.finos.legend.pure.platform.java.runtime.Variant::asDateTime;
            case "platform::pure::functions::collection::List":
                return arguments.size() == 1
                        ? org.finos.legend.pure.platform.java.runtime.Variant.asList(variantConverterTo(arguments.get(0)), name)
                        : org.finos.legend.pure.platform.java.runtime.Variant.unsupported(name);
            case "platform::pure::functions::collection::Map":
                return arguments.size() == 2 && "platform::pure::metamodel::type::primitives::String".equals(path(typeOf(arguments.get(0)), "::"))
                        ? org.finos.legend.pure.platform.java.runtime.Variant.asMap(variantConverterTo(arguments.get(1)), name)
                        : org.finos.legend.pure.platform.java.runtime.Variant.unsupported(name);
            default:
                return org.finos.legend.pure.platform.java.runtime.Variant.unsupported(name);
        }
    }

    /** A type as the error messages of a variant print it (translation.pure: variantTypeName). */
    private static String variantTypeName(Object genericType)
    {
        String path = path(typeOf(genericType), "::");
        String name = path.startsWith("platform::pure::metamodel::") || path.startsWith("platform::pure::functions::") ? path.substring(path.lastIndexOf("::") + 2) : path;
        List<Object> arguments = values(genericType, "typeArguments");
        return arguments.isEmpty() ? name : name + ListAdapter.adapt(arguments).collect(Metadata::variantTypeName).makeString("<", ", ", ">");
    }

    /**
     * The classifier of `^X(v)(...)`: a class may declare type VARIABLES
     * (`Class X(x:Integer[1])`), and the values written for them belong to the
     * instance's classifier, where its qualified properties and constraints
     * read them.
     */
    public static Object classifier(String path, List<Object> typeArguments, List<Object> typeVariableValues)
    {
        Object classifier = typeArguments.isEmpty() ? classifier(path) : classifier(path, typeArguments);
        if (classifier instanceof PureObject && !typeVariableValues.isEmpty())
        {
            // A canonical classifier is shared: give the values their own.
            PureObject own = new org.finos.legend.pure.m3.platform.pure.metamodel.type.generics.GenericTypeValueImpl()
                    ._type((org.finos.legend.pure.m3.platform.pure.metamodel.type.Type) typeOf(classifier))
                    ._typeArguments(values(classifier, "typeArguments"))
                    ._typeVariableValues(typeVariableValues);
            return own;
        }
        return classifier;
    }

    /**
     * The classifier of `^X<A|m>(...)`: the multiplicities written belong to it as the type arguments do.
     */
    public static Object classifier(String path, List<Object> typeArguments, List<Object> typeVariableValues, List<Object> multiplicities)
    {
        Object classifier = classifier(path, typeArguments, typeVariableValues);
        // Of its own: a canonical classifier is shared, and says no multiplicity.
        return classifier == null ? null : userDefinedGenericType(runtime)
                ._type((org.finos.legend.pure.m3.platform.pure.metamodel.type.Type) typeOf(classifier))
                ._typeArguments(values(classifier, "typeArguments"))
                ._typeVariableValues(typeVariableValues)
                ._multiplicityArguments(multiplicities);
    }

    /**
     * `$x` inside a qualified property or a constraint of a class that declares
     * type variables: the value the instance was built with, found by the
     * variable's position among the ones its class declares.
     */
    public static Object typeVariable(Object instance, String owner, String name)
    {
        Object classifier = first(values(instance, "classifierGenericType"));
        Object type = classifier != null || !(instance instanceof PureObject) ? typeOf(classifier) : element(((PureObject) instance)._purePath());
        Object given = genericTypeAs(classifier, type, owner);
        List<Object> declared = values(typeOf(given), "typeVariables");
        List<Object> bound = values(given, "typeVariableValues");
        for (int i = 0; i < declared.size() && i < bound.size(); i++)
        {
            if (name.equals(first(values(declared.get(i), "name"))))
            {
                return first(values(bound.get(i), "value"));
            }
        }
        return null;
    }

    /** The generic type `type` is `owner` by: `genericType` when it is that class, else the `X(3)` of the class it extends. */
    private static Object genericTypeAs(Object genericType, Object type, String owner)
    {
        if (type == null)
        {
            return null;
        }
        if (owner.equals(path(type, "::")))
        {
            return genericType;
        }
        return ListAdapter.adapt(values(type, "generalizations"))
                .collect(generalization -> first(values(generalization, "general")))
                .asLazy()
                .collect(general -> genericTypeAs(general, typeOf(general), owner))
                .detect(java.util.Objects::nonNull);
    }

    /** `lenientPathToElement(path)`: the element, or null. */
    public static Object lenientElement(String path)
    {
        return path.startsWith(LOCAL_ROOT) ? LOCAL_ROOTS.get(path) : runtime().element(path.isEmpty() ? "::" : path);
    }

    /** `moduleNameOfPath(path)`: the name of the module holding the element, or null. */
    public static String moduleName(String path)
    {
        return runtime().moduleName(path);
    }

    /** `pathToElement(path, separator)`: the path is written with `separator`. */
    public static Object element(String path, String separator)
    {
        return element(normalize(path, separator));
    }

    /** `lenientPathToElement(path, separator)`: the element, or null. */
    public static Object lenientElement(String path, String separator)
    {
        return lenientElement(normalize(path, separator));
    }

    /** A path written with `separator`, as the metadata spells it — the root package is "::". */
    private static String normalize(String path, String separator)
    {
        String normalized = "::".equals(separator) ? path : path.replace(separator, "::");
        return normalized.isEmpty() ? "::" : normalized;
    }

    /**
     * `elementToPath(element, separator)`: the names from the top-level package
     * down, the root package excluded. A property or column is its name.
     */
    /**
     * `elementPath(el)`: the packages from the outermost down to `el` itself.
     *
     * <p>The real root (`::`) is not part of any path, so `elementPath(::)` is
     * empty — but an ephemeral `^Package(name='Root')` with no package of its own
     * IS part of one. They are told apart by identity with the installed
     * runtime's root element, never by "has no parent".</p>
     */
    public static org.eclipse.collections.api.list.MutableList<Object> elementPath(Object element)
    {
        java.util.LinkedList<Object> out = new java.util.LinkedList<>();
        for (Object current = element; current != null && !isMetadataRoot(current); current = parentPackageOf(current))
        {
            out.addFirst(current);
        }
        return org.finos.legend.pure.platform.java.runtime.PureCollections.mutable(out);
    }

    /**
     * The installed runtime's root element — the one `::` names. An ephemeral
     * `^Package(name='Root')` is NOT it, so this is identity, never "has no
     * parent" or a name test.
     */
    private static boolean isMetadataRoot(Object element)
    {
        try
        {
            return element == lenientElement("::");
        }
        catch (RuntimeException e)
        {
            return false;
        }
    }

    /** The `package` of a metadata element or of one built at run time. */
    private static Object parentPackageOf(Object element)
    {
        if (element instanceof PureObject)
        {
            List<Object> pkg = ((PureObject) element).__values("package");
            return pkg.isEmpty() ? null : pkg.get(0);
        }
        try
        {
            return element.getClass().getMethod("package_").invoke(element);
        }
        catch (ReflectiveOperationException | RuntimeException e)
        {
            return null;
        }
    }

    public static String path(Object element, String separator)
    {
        // An element of a PDB keeps the path it was read at, which nothing changes: a copy of it does not have it.
        if (element instanceof LazyObject lazy && lazy.elementPath != null)
        {
            return "::".equals(lazy.elementPath) ? "" : "::".equals(separator) ? lazy.elementPath : lazy.elementPath.replace("::", separator);
        }
        // The root is the empty path: `elementToPath(::)` is '', not its own name.
        // Children already skip it (the owner-has-no-package guard below).
        if (isMetadataRoot(element))
        {
            return "";
        }
        // A function reference (`someFunction_Integer_1__String_1_` used as a value) is the element it names.
        Object named = PureLambda.elementOf(element);
        if (named != null)
        {
            return path(named, separator);
        }
        PureObject object = (PureObject) element;
        // A compiler pointer carries its canonical path itself: its name and
        // package are unset, so walking the package chain would read "". The
        // compiler relies on `elementToPath` working on a pointer (a pointer
        // stands in for the element it names until the graph is resolved).
        if (object._purePath().startsWith(POINTER_PACKAGE))
        {
            List<Object> pointerPath = object.__values("path");
            if (!pointerPath.isEmpty())
            {
                String path = (String) pointerPath.get(0);
                return "::".equals(separator) ? path : path.replace("::", separator);
            }
        }
        List<Object> names = object.__values("name");
        String name = names.isEmpty() ? "" : (String) names.get(0);
        List<Object> pkg = object.__values("package");
        if (pkg.isEmpty())
        {
            return name;
        }
        PureObject owner = (PureObject) pkg.get(0);
        // The root package has no package of its own; a POINTER to a package has
        // none either, but it does name one — a freshly compiled element sits in
        // a package that is still a pointer.
        if (!owner._purePath().startsWith(POINTER_PACKAGE) && owner.__values("package").isEmpty())
        {
            return name;
        }
        String ownerPath = path(owner, separator);
        return ownerPath.isEmpty() ? name : ownerPath + separator + name;
    }

    /**
     * `genericType(value)`: the value's classifier as a GenericType — the one a
     * metamodel object carries, or one over the type element of a Java value
     * (a String is a Pure String, a Long an Integer, ...).
     */
    public static Object genericType(Object value)
    {
        if (value instanceof List)
        {
            List<?> values = (List<?>) value;
            if (values.isEmpty())
            {
                throw new RuntimeException("Cannot get the generic type of an empty collection");
            }
            // A collection's type is what all its values are: their own type
            // when they agree, else the most specific type they all share
            // (`[$city, $country]` is GeographicEntity, not Any).
            Object first = genericType(values.get(0));
            for (Object value1 : values)
            {
                if (!java.util.Objects.equals(type(value1), type(values.get(0))))
                {
                    return new org.finos.legend.pure.m3.platform.pure.metamodel.type.generics.UserDefinedGenericTypeImpl()
                            ._type((org.finos.legend.pure.m3.platform.pure.metamodel.type.Type) commonType(values));
                }
            }
            return first;
        }
        // What the value says it is. A lambda answers from its own AST, where
        // the compiler wrote the whole `LambdaFunction<{->X[1]}>` structure —
        // its canonical anchors included; the fallback below has none of that.
        if (value instanceof PureObject || PureLambda.isPureLambda(value))
        {
            List<Object> classifier = values(value, "classifierGenericType");
            if (!classifier.isEmpty())
            {
                return classifier.get(0);
            }
        }
        return new org.finos.legend.pure.m3.platform.pure.metamodel.type.generics.UserDefinedGenericTypeImpl()._type((org.finos.legend.pure.m3.platform.pure.metamodel.type.Type) type(value));
    }

    /** `type(value)`: the type element a Java value stands for. */
    public static Object type(Object value)
    {
        if (value instanceof PureObject)
        {
            // What the value says it is, when it carries a classifier: an enum
            // value's type is its enumeration, not the Enum class its node is.
            for (Object classifier : ((PureObject) value).__values("classifierGenericType"))
            {
                List<Object> raw = ((PureObject) classifier).__values("type");
                List<Object> named = raw.isEmpty() ? ((PureObject) classifier).__values("rawType") : raw;
                if (!named.isEmpty())
                {
                    return named.get(0);
                }
            }
            return element(((PureObject) value)._purePath());
        }
        if (PureLambda.isPureLambda(value))
        {
            // A lambda value's classifier is the LambdaFunction class.
            return element("platform::pure::metamodel::function::LambdaFunction");
        }
        if (value instanceof PureEnumValue)
        {
            // An enum value's classifier is its enumeration.
            return element(((PureEnumValue) value)._purePath());
        }
        if (value instanceof org.finos.legend.pure.platform.java.runtime.PureDate)
        {
            // A date's type is its precision: %2015-03-14 is a StrictDate, and
            // only a year or year-month date is a plain Date. `instanceOf` walks
            // up from here, so the coarser types still answer true.
            return element("platform::pure::metamodel::type::primitives::"
                    + ((org.finos.legend.pure.platform.java.runtime.PureDate) value).kind);
        }
        if (value instanceof org.finos.legend.pure.platform.java.runtime.Variant variant)
        {
            return element(variant._purePath());
        }
        String primitive = PRIMITIVES.get(value == null ? null : value.getClass());
        if (primitive == null)
        {
            throw new UnsupportedOperationException("No Pure type for " + (value == null ? "null" : value.getClass().getName()));
        }
        return element("platform::pure::metamodel::type::primitives::" + primitive);
    }

    private static final java.util.Map<PureEnumValue, Object> ENUM_VALUE_OBJECTS = new java.util.concurrent.ConcurrentHashMap<>();

    /**
     * The metadata value a generated enum constant stands for: its enumeration's value of the same name,
     * where the PDB keeps what the constant does not (stereotypes, tagged values, source information).
     * Null when the enumeration holds no such value.
     */
    static Object enumValueObject(PureEnumValue constant)
    {
        return ENUM_VALUE_OBJECTS.computeIfAbsent(constant, c ->
        {
            String name = ((PureEnumConstant) c).name();
            for (Object value : enumValues(element(c._purePath())))
            {
                if (value instanceof PureObject && name.equals(enumName(value)))
                {
                    return value;
                }
            }
            return null;
        });
    }

    /** One `property` of the metadata value behind `constant`, or null. */
    static Object enumValueSlot(PureEnumValue constant, String property)
    {
        List<Object> slots = enumValueSlots(constant, property);
        return slots.isEmpty() ? null : slots.get(0);
    }

    /** The `property` values of the metadata value behind `constant`. */
    static List<Object> enumValueSlots(PureEnumValue constant, String property)
    {
        Object value = enumValueObject(constant);
        return value == null ? Lists.fixedSize.of() : ((PureObject) value).__values(property);
    }

    /**
     * `enumValues(enumeration)`: the enumeration's values. A PDB keeps them as
     * its `values`, or on each property's default value, and a value may be
     * stored as the text "Enumeration.VALUE" rather than an object.
     */
    public static org.eclipse.collections.api.list.MutableList<Object> enumValues(Object enumeration)
    {
        PureObject object = (PureObject) enumeration;
        List<Object> values = object.__values("values");
        if (values.isEmpty())
        {
            values = new java.util.ArrayList<>();
            for (Object property : object.__values("properties"))
            {
                for (Object defaultValue : ((PureObject) property).__values("defaultValue"))
                {
                    for (Object expression : ((PureObject) defaultValue).__values("expressionSequence"))
                    {
                        values.addAll(((PureObject) expression).__values("value"));
                    }
                }
            }
        }
        List<Object> enums = new java.util.ArrayList<>(values.size());
        for (Object value : values)
        {
            // The generated constant when the enumeration has its Java enum: one object per enum
            // value, whichever way it was reached (testEnumValuesOfAnEnumerationKnownAtRunTime).
            Object constant = enumConstant(path(enumeration, "::"), enumName(value instanceof String ? asEnum(value) : value));
            if (constant != null)
            {
                enums.add(constant);
                continue;
            }
            Object enumValue = asEnum(value);
            // A PDB stores an enum value as a bare name inside its enumeration,
            // with no classifier of its own — and nothing links it back. This is
            // where the owner is known, so the value learns its type here
            // (`CITY->instanceOf(GeographicEntityType)`).
            if (enumValue instanceof PureObject && ((PureObject) enumValue).__values("classifierGenericType").isEmpty())
            {
                ((PureObject) enumValue).__set("classifierGenericType",
                        new org.finos.legend.pure.m3.platform.pure.metamodel.type.generics.GenericTypeValueImpl()._type((org.finos.legend.pure.m3.platform.pure.metamodel.type.Type) enumeration));
            }
            enums.add(enumValue);
        }
        return org.finos.legend.pure.platform.java.runtime.PureCollections.mutable(enums);
    }

    /**
     * Calls a function value: a Java lambda (a closure translated in place), or
     * a function of the metadata — a PDB element, whose translated class is
     * named after its path — which is how a discovered test is run.
     */
    // -- `$f->eval(...)` with its arguments as they are -------------------------------------------------------------
    // What the translator emits for a function value called with up to three arguments. A lambda value
    // (PureLambdaValue) is called directly: nothing is looked up and no argument list is built. Anything else — a
    // property, a function of the metadata, a function reference — goes through invoke, as before.

    public static Object call(Object function)
    {
        return function instanceof PureLambda0 ? ((PureLambda0) function).get() : invoke(function, Lists.mutable.empty());
    }

    public static Object call(Object function, Object first)
    {
        return function instanceof PureLambda1 ? ((PureLambda1) function).apply(first) : invoke(function, Lists.mutable.with(first));
    }

    public static Object call(Object function, Object first, Object second)
    {
        return function instanceof PureLambda2 ? ((PureLambda2) function).apply(first, second) : invoke(function, Lists.mutable.with(first, second));
    }

    public static Object call(Object function, Object first, Object second, Object third)
    {
        return function instanceof PureLambda3 ? ((PureLambda3) function).apply(first, second, third) : invoke(function, Lists.mutable.with(first, second, third));
    }

    /** A function value as the Java interface of its arity: one that is not callable (a property, say) is called through {@link #invoke}. */
    public static java.util.function.Supplier<Object> asSupplier(Object function)
    {
        return function == null || function instanceof java.util.function.Supplier
                ? (java.util.function.Supplier<Object>) function
                : () -> invoke(function, Lists.mutable.empty());
    }

    public static java.util.function.Function<Object, Object> asFunction(Object function)
    {
        return function == null || function instanceof java.util.function.Function
                ? (java.util.function.Function<Object, Object>) function
                : argument -> invoke(function, Lists.mutable.with(argument));
    }

    public static java.util.function.BiFunction<Object, Object, Object> asBiFunction(Object function)
    {
        return function == null || function instanceof java.util.function.BiFunction
                ? (java.util.function.BiFunction<Object, Object, Object>) function
                : (first, second) -> invoke(function, Lists.mutable.with(first, second));
    }

    public static Object invoke(Object function, List<Object> args)
    {
        if (function instanceof PureObject && isProperty((PureObject) function))
        {
            // Calling a property reads it: `$p.name` passed as a function value.
            List<Object> names = ((PureObject) function).__values("name");
            String name = (String) names.get(0);
            // A QUALIFIED property is computed, not stored: the platform
            // generated a method for it (named without the signature its name
            // may carry, `inParameters()`).
            if (((PureObject) function)._purePath().endsWith("::QualifiedProperty"))
            {
                int signature = name.indexOf('(');
                return callQualifiedProperty(getterName(signature < 0 ? name : name.substring(0, signature)), args);
            }
            // Passed on as a T[n], the one object read is in a collection.
            Object owner = args.get(0) instanceof List<?> given && given.size() == 1 ? given.get(0) : args.get(0);
            List<Object> read = ((PureObject) owner).__values(name);
            return read.size() == 1 ? read.get(0) : read;
        }
        if (function instanceof PureObject column && "platform::pure::metamodel::relation::Column".equals(column._purePath()))
        {
            // A column is a function from a row to its cell, read as $row.name reads it.
            Object row = args.get(0) instanceof List<?> given && given.size() == 1 ? given.get(0) : args.get(0);
            try
            {
                return org.finos.legend.pure.platform.java.execution.Execute.invoke(COLUMN_VALUE, row, column.__values("name").get(0));
            }
            catch (RuntimeException e)
            {
                throw e;
            }
            catch (Exception e)
            {
                throw new RuntimeException("Cannot read the column " + column.__values("name").get(0) + ": " + e.getMessage(), e);
            }
        }
        if (function instanceof PureObject)
        {
            String path = path(function, "::");
            try
            {
                return org.finos.legend.pure.platform.java.execution.Execute.invoke(path, args.toArray());
            }
            catch (ClassNotFoundException e)
            {
                // A function the program built has no class: it is translated from the
                // value. One of a loaded module is generated before the program starts.
                if (lenientElement(path) == function && !runtime().isDefined(path))
                {
                    throw notGenerated(path);
                }
                return translateAndInvokeValue(function, path, args);
            }
            catch (RuntimeException e)
            {
                throw e;
            }
            catch (Exception e)
            {
                throw new RuntimeException("Cannot call " + path + ": " + e.getMessage(), e);
            }
        }
        if (args.isEmpty())
        {
            return ((java.util.function.Supplier<?>) function).get();
        }
        if (args.size() == 1)
        {
            return ((java.util.function.Function<Object, ?>) function).apply(args.get(0));
        }
        if (args.size() == 2)
        {
            return ((java.util.function.BiFunction<Object, Object, ?>) function).apply(args.get(0), args.get(1));
        }
        if (args.size() == 3)
        {
            return ((org.finos.legend.pure.platform.java.runtime.PureFunction3) function)
                    .apply(args.get(0), args.get(1), args.get(2));
        }
        if (args.size() == 4)
        {
            return ((org.finos.legend.pure.platform.java.runtime.PureFunction4) function)
                    .apply(args.get(0), args.get(1), args.get(2), args.get(3));
        }
        if (args.size() == 5)
        {
            return ((org.finos.legend.pure.platform.java.runtime.PureFunction5) function)
                    .apply(args.get(0), args.get(1), args.get(2), args.get(3), args.get(4));
        }
        if (args.size() == 6)
        {
            return ((org.finos.legend.pure.platform.java.runtime.PureFunction6) function)
                    .apply(args.get(0), args.get(1), args.get(2), args.get(3), args.get(4), args.get(5));
        }
        if (args.size() == 7)
        {
            return ((org.finos.legend.pure.platform.java.runtime.PureFunction7) function)
                    .apply(args.get(0), args.get(1), args.get(2), args.get(3), args.get(4), args.get(5), args.get(6));
        }
        throw new UnsupportedOperationException("Calling a function of " + args.size() + " arguments is not supported yet");
    }

    /**
     * `evaluate(f, [list(a), list(b)])`: one collection whose SIZE is the arity,
     * each element a Pure List holding one argument's values. An empty
     * collection calls `f` with nothing — which is why this cannot go through
     * {@link #invoke}, where the collection would read as a single argument.
     */
    @SuppressWarnings("unchecked")
    public static Object evaluate(Object function, Object arguments)
    {
        List<Object> wrappers = arguments == null ? Lists.fixedSize.of()
                : arguments instanceof List ? (List<Object>) arguments
                : Lists.fixedSize.of(arguments);
        // Only here: a List is `evaluate`'s envelope around one argument. It is
        // an ordinary value everywhere else, and unwrapping it there would take
        // a genuine List away from the function being called.
        int taken = parameterCount(function, wrappers.size());
        if (taken != wrappers.size())
        {
            throw new IllegalArgumentException("The function takes " + taken + " argument(s), got " + wrappers.size());
        }
        for (int i = 0; i < taken; i++)
        {
            int count = values(wrappers.get(i), "values").size();
            if (count != 1)
            {
                checkArgument(function, i, count);
            }
        }
        return invoke(function, unwrapArguments(wrappers, function));
    }

    /** One argument given none or several values: as many as its parameter may take. (One value fits every parameter in use.) */
    private static void checkArgument(Object function, int index, int count)
    {
        List<Object> parameters = values(typeOf(first(values(first(values(function, "classifierGenericType")), "typeArguments"))), "parameters");
        if (index >= parameters.size())
        {
            return;
        }
        Object parameter = parameters.get(index);
        Object multiplicity = first(values(parameter, "multiplicity"));
        long lower = bound(multiplicity, "lowerBound", 0L);
        long upper = bound(multiplicity, "upperBound", -1L);
        if (upper != -1L && count > upper || count < lower)
        {
            boolean above = count >= lower;
            throw new IllegalArgumentException("Argument multiplicity [" + count + "] " + (above ? "exceeds" : "below") + " parameter '"
                    + first(values(parameter, "name")) + "' declared " + (above ? "upper bound " + upper : "lower bound " + lower));
        }
    }

    /** How many arguments {@code function} takes, {@code given} when it does not tell (a property). */
    private static int parameterCount(Object function, int given)
    {
        if (function instanceof PureLambda0)
        {
            return 0;
        }
        if (function instanceof java.util.function.Function)
        {
            return 1;
        }
        if (function instanceof java.util.function.BiFunction)
        {
            return 2;
        }
        if (function instanceof org.finos.legend.pure.platform.java.runtime.PureFunction3)
        {
            return 3;
        }
        if (function instanceof org.finos.legend.pure.platform.java.runtime.PureFunction4)
        {
            return 4;
        }
        if (function instanceof org.finos.legend.pure.platform.java.runtime.PureFunction5)
        {
            return 5;
        }
        if (function instanceof org.finos.legend.pure.platform.java.runtime.PureFunction6)
        {
            return 6;
        }
        if (function instanceof org.finos.legend.pure.platform.java.runtime.PureFunction7)
        {
            return 7;
        }
        if (function instanceof PureObject column && "platform::pure::metamodel::relation::Column".equals(column._purePath()))
        {
            // The row it is read in.
            return 1;
        }
        boolean declares = function instanceof PureObject && !((PureObject) function)._purePath().endsWith("::property::Property");
        return declares ? values(function, "parameters").size() : given;
    }

    /**
     * `instanceOf(value, type)` where the type is known only at run time: the
     * value's own type, or one of its generalizations, is `type`.
     */
    public static boolean instanceOf(Object value, Object type)
    {
        return value != null && type != null && isOrSpecializes(type(value), type);
    }

    /**
     * The most specific type every value is an instance of: the first of one
     * value's ancestors (itself included, nearest first) that all the others
     * share. Any when they share nothing else.
     */
    private static Object commonType(List<?> values)
    {
        for (Object candidate : linearization(type(values.get(0))))
        {
            boolean all = true;
            for (Object value : values)
            {
                if (!isOrSpecializes(type(value), candidate))
                {
                    all = false;
                    break;
                }
            }
            if (all)
            {
                return candidate;
            }
        }
        return element("platform::pure::metamodel::type::Any");
    }

    /** `type` and its super types, the nearest first, in the order the compiler has them (C3). */
    private static MutableList<Object> linearization(Object type)
    {
        MutableList<Object> parents = ListAdapter.adapt(values(type, "generalizations"))
                .collect(generalization -> first(values(generalization, "general")))
                .collectIf(java.util.Objects::nonNull, Metadata::typeOf)
                .select(java.util.Objects::nonNull);
        MutableList<Object> result = Lists.mutable.with(type);
        MutableList<MutableList<Object>> orders = parents.collect(Metadata::linearization);
        if (parents.size() < 2)
        {
            return orders.isEmpty() ? result : result.withAll(orders.getFirst());
        }
        MutableList<MutableList<Object>> left = orders.with(parents);
        while (left.notEmpty())
        {
            MutableList<MutableList<Object>> current = left;
            // The first no other order has further on; orders which contradict each other are refused by the compiler
            Object next = current.collect(MutableList::getFirst)
                    .detectIfNone(head -> current.noneSatisfy(order -> order.drop(1).anySatisfy(t -> isSameType(t, head))), () -> current.getFirst().getFirst());
            result.add(next);
            left = current.collect(order -> order.reject(t -> isSameType(t, next))).select(MutableList::notEmpty);
        }
        return result;
    }

    private static boolean isSameType(Object one, Object other)
    {
        return one == other || path(one, "::").equals(path(other, "::"));
    }

    /**
     * The first parameter of a lambda VALUE, as `match` needs it: the type its
     * values must be instances of, and the multiplicity bounds they must fit
     * (`{a:String[*] | ...}` takes any number of Strings). Read from the
     * lambda's own metadata, which is how a match over arms held in a variable
     * dispatches — the translator cannot see those arms.
     */
    public static Object[] matchArm(Object lambda)
    {
        Object classifier = first(values(lambda, "classifierGenericType"));
        Object functionType = typeOf(first(values(classifier, "typeArguments")));
        Object parameter = first(values(functionType, "parameters"));
        Object type = typeOf(first(values(parameter, "genericType")));
        Object multiplicity = first(values(parameter, "multiplicity"));
        return new Object[]{type, bound(multiplicity, "lowerBound", 0L), bound(multiplicity, "upperBound", -1L)};
    }

    /** The type a GenericType names. */
    private static Object typeOf(Object genericType)
    {
        Object raw = first(values(genericType, "rawType"));
        return raw != null ? raw : first(values(genericType, "type"));
    }

    /** A multiplicity bound, or `absent` when it is unbounded (or a parameter). */
    private static long bound(Object multiplicity, String name, long absent)
    {
        Object value = first(values(multiplicity, name));
        Object number = value instanceof Number ? value : first(values(value, "value"));
        return number instanceof Number ? ((Number) number).longValue() : absent;
    }

    /**
     * `value.<property>` — read from the metadata of an object, or through the
     * interface a lambda value implements (which answers from its own AST).
     */
    @SuppressWarnings("unchecked")
    private static List<Object> values(Object value, String property)
    {
        if (value instanceof PureObject)
        {
            return ((PureObject) value).__values(property);
        }
        if (value == null)
        {
            return Lists.fixedSize.of();
        }
        try
        {
            Object read = value.getClass().getMethod(property).invoke(value);
            return read == null ? Lists.fixedSize.of() : read instanceof List ? (List<Object>) read : Lists.fixedSize.of(read);
        }
        catch (ReflectiveOperationException e)
        {
            return Lists.fixedSize.of();
        }
    }

    private static Object first(List<Object> values)
    {
        return values.isEmpty() ? null : values.get(0);
    }

    /**
     * `cast(@T)` where T is a type PARAMETER: the type comes from the argument
     * that witnesses it at the call site — its own type when it is one value,
     * the type its values share when it is a collection.
     */
    public static Object witnessType(Object witness)
    {
        // The check needs the metadata to name types: a host running translated
        // code without any (the Truffle harness) cannot make it, and the value
        // passes through as it did before there was a check at all.
        if (runtimeOrNull() == null)
        {
            return null;
        }
        if (witness instanceof List)
        {
            List<?> values = (List<?>) witness;
            return values.isEmpty() ? null : commonType(values);
        }
        return witness == null ? null : type(witness);
    }

    /**
     * `cast(@T)` in a default, a qualified property or a constraint of the class `declaringPath`, where T stands
     * for its parameter `name`, computed for `witness`: what the witness's type arguments bind it to, String
     * for a Box<T> built as Box<String>, and through its generalizations for a subclass, String for a StringBox
     * (extends Box<String>). Null, so no check, when nothing binds it (a raw class), or there is no metadata.
     */
    public static Object witnessClassTypeParameter(Object witness, String declaringPath, String name)
    {
        if (runtimeOrNull() == null || witness == null)
        {
            return null;
        }
        Object classifier = first(values(witness, "classifierGenericType"));
        Object type = classifier == null ? null : typeOf(classifier);
        if (type == null)
        {
            return null;
        }
        java.util.Map<String, Object> bindings = classBindingsAs(type, ListAdapter.adapt(values(classifier, "typeArguments")).collect(Metadata::typeOf), declaringPath);
        // An object made in a generic function has the parameter of that function for argument: it binds nothing.
        return bindings == null ? null : throughBindings(bindings.get(name), Maps.mutable.empty());
    }

    // `type`'s type parameters bound to `bound`, seen as its ancestor `ancestorPath`: walked up its
    // generalizations, each parent's type arguments read through the bindings below it (Box<U> under a
    // RenamedBox<Integer> is Box<Integer>). Null when it is not an ancestor.
    private static java.util.Map<String, Object> classBindingsAs(Object type, org.eclipse.collections.api.list.ListIterable<Object> bound, String ancestorPath)
    {
        MutableMap<String, Object> own = Maps.mutable.empty();
        ListAdapter.adapt(values(type, "typeParameters")).zip(bound).each(pair ->
        {
            Object parameterName = first(values(pair.getOne(), "name"));
            if (parameterName instanceof String n && pair.getTwo() != null)
            {
                own.put(n, pair.getTwo());
            }
        });
        if (ancestorPath.equals(path(type, "::")))
        {
            return own;
        }
        return ListAdapter.adapt(values(type, "generalizations")).asLazy()
                .collect(g ->
                {
                    Object general = first(values(g, "general"));
                    Object parent = general == null ? null : typeOf(general);
                    if (parent == null)
                    {
                        return null;
                    }
                    org.eclipse.collections.api.list.ListIterable<Object> parentBound = ListAdapter.adapt(values(general, "typeArguments"))
                            .collect(a -> Metadata.throughBindings(typeOf(a), own));
                    return classBindingsAs(parent, parentBound, ancestorPath);
                })
                .detect(java.util.Objects::nonNull);
    }

    // A parent's type argument as the bindings below it read it: one of the subclass's own type parameters
    // is what it is bound to; any other type is itself.
    private static Object throughBindings(Object argumentType, java.util.Map<String, Object> bindings)
    {
        if (argumentType instanceof PureObject lazy && lazy._purePath().endsWith("TypeParameter"))
        {
            Object parameterName = first(lazy.__values("name"));
            return parameterName instanceof String n ? bindings.get(n) : null;
        }
        return argumentType;
    }

    /** `value` when every one of its values is a `type`, or the error Pure gives. */
    public static Object castTo(Object value, Object type)
    {
        if (type == null)
        {
            return value;
        }
        for (Object one : value instanceof List ? (List<?>) value : value == null ? Lists.fixedSize.of() : Lists.fixedSize.of(value))
        {
            if (!instanceOf(one, type))
            {
                throw new RuntimeException("Cast exception: " + simpleName(type(one)) + " cannot be cast to " + simpleName(type));
            }
        }
        return value;
    }

    /** An element's own name, as Pure writes it in an error. */
    private static String simpleName(Object element)
    {
        Object name = element == null ? null : first(values(element, "name"));
        return name == null ? String.valueOf(element) : (String) name;
    }

    /** Is `type` the element `target`, or one of its specializations? */
    static boolean isOrSpecializes(Object type, Object target)
    {
        if (type == null || target == null)
        {
            return false;
        }
        java.util.Deque<Object> pending = new java.util.ArrayDeque<>();
        java.util.Set<Object> seen = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
        pending.add(type);
        while (!pending.isEmpty())
        {
            Object candidate = pending.removeFirst();
            if (candidate == target)
            {
                return true;
            }
            if (!(candidate instanceof PureObject) || !seen.add(candidate))
            {
                continue;
            }
            for (Object generalization : ((PureObject) candidate).__values("generalizations"))
            {
                for (Object general : ((PureObject) generalization).__values("general"))
                {
                    pending.addAll(((PureObject) general).__values("type"));
                    pending.addAll(((PureObject) general).__values("rawType"));
                }
            }
        }
        // Everything is an Any — the TARGET being Any is what makes this true,
        // whatever the type walked from.
        return target == lenientElement("platform::pure::metamodel::type::Any");
    }

    /** `^$x()` where the class of `x` is known only at run time (a T[1]). */
    public static Object copyOf(Object object)
    {
        if (!(object instanceof PureObject))
        {
            return object;
        }
        try
        {
            return object.getClass().getMethod("_copy").invoke(object);
        }
        catch (ReflectiveOperationException e)
        {
            throw new RuntimeException("Cannot copy an instance of " + ((PureObject) object)._purePath() + ": " + e.getMessage(), e);
        }
    }

    /**
     * `new(genericType)` where the class is known only at run time: the
     * instance of the class the generic type names, carrying it as its
     * classifier (what a holder holds, when given one: not the holder).
     */
    public static Object newInstance(Object genericType)
    {
        PureObject type = (PureObject) asGenericType(genericType);
        List<Object> raw = type.__values("type").isEmpty() ? type.__values("rawType") : type.__values("type");
        if (raw.isEmpty())
        {
            throw new RuntimeException("Cannot create an instance: the generic type names no class");
        }
        String path = path(raw.get(0), "::");
        requireArguments((PureObject) raw.get(0), path, "type", type);
        requireArguments((PureObject) raw.get(0), path, "multiplicity", type);
        try
        {
            PureObject instance = implementationOf(raw.get(0), path);
            // A generic type carrying nothing of its own anchors at the metadata's
            // canonical one, as `^X(...)` does — the identity the anchor tests pin.
            boolean bare = type.__values("typeArguments").isEmpty() && type.__values("multiplicityArguments").isEmpty();
            Object canonical = bare
                    ? lenientElement(CANONICAL_GENERIC_TYPES + "GenericType_" + path.replace("::", "_"))
                    : null;
            instance.__set("classifierGenericType", canonical == null ? type : canonical);
            return instance;
        }
        catch (ReflectiveOperationException e)
        {
            throw new RuntimeException("Cannot create an instance of " + path + ": " + e.getMessage(), e);
        }
    }

    /**
     * An instance is made from a type with an argument for each of its class's parameters.
     */
    private static void requireArguments(PureObject type, String path, String kind, PureObject genericType)
    {
        if ("platform::pure::metamodel::type::Class".equals(type._purePath()))
        {
            List<Object> parameters = type.__values(kind + "Parameters");
            int given = genericType.__values(kind + "Arguments").size();
            if (parameters.size() != given)
            {
                String names = org.eclipse.collections.impl.utility.ListIterate.collect(parameters, p -> ((PureObject) p).__values("name").get(0)).makeString(", ");
                throw new RuntimeException("The class '" + path + "' expects " + parameters.size() + " " + kind + " argument" + (parameters.size() == 1 ? "" : "s")
                        + (parameters.isEmpty() ? "" : " (" + names + ")") + ", got " + given);
            }
        }
    }

    /**
     * An instance of the class at `path`, or a plain Any when the platform has
     * no class for it — a type created at run time (newEnumeration) has none.
     */
    private static PureObject implementationOf(Object type, String path) throws ReflectiveOperationException
    {
        try
        {
            Class<?> implementation = org.finos.legend.pure.platform.java.execution.GeneratedClasses.load(org.finos.legend.pure.platform.java.execution.Execute.className(path) + "Impl");
            return (PureObject) implementation.getDeclaredConstructor().newInstance();
        }
        catch (ClassNotFoundException e)
        {
            // A type created at run time has no class of its own: build the
            // nearest one it generalizes to, so it behaves as that class.
            for (Object generalization : ((PureObject) type).__values("generalizations"))
            {
                for (Object general : ((PureObject) generalization).__values("general"))
                {
                    List<Object> raw = ((PureObject) general).__values("type").isEmpty()
                            ? ((PureObject) general).__values("rawType")
                            : ((PureObject) general).__values("type");
                    if (!raw.isEmpty())
                    {
                        return implementationOf(raw.get(0), path(raw.get(0), "::"));
                    }
                }
            }
            return new org.finos.legend.pure.m3.platform.pure.metamodel.type.AnyImpl();
        }
    }

    /**
     * Is `classifier` an acceptable classifierGenericType for `instance`? Its
     * RAW TYPE identifies the metaclass and is system-managed: a user value may
     * only refine it (type arguments, multiplicity arguments, type variables),
     * or name a subtype — which is how `^Enum(...)` becomes a specific
     * enumeration. Anything else is a mistake, and says so.
     */
    static void checkClassifier(PureObject instance, Object classifier)
    {
        if (runtime == null || PdbRuntime.DECODING.get() || !(classifier instanceof PureObject))
        {
            return;
        }
        Object proposed = typeOf(classifier);
        // A pointer stands in for an element that is not resolved yet.
        if (proposed == null || ((PureObject) proposed)._purePath().startsWith(POINTER_PACKAGE))
        {
            return;
        }
        Object expected = lenientElement(instance._purePath());
        // By PATH, not only by identity: `resolveAndReturnGraph` exists to produce a fresh
        // deep COPY of a graph, so the copied element carrying the same classifier is a
        // different object than the live one the metadata hands back. Comparing objects
        // alone rejects that with a message naming the same path twice ("from 'Class' to
        // 'Class'"), which is what it looked like on CI. bootstrap and Truffle both compare
        // paths here (samePackageableElement) and the JavaScript host compares path strings;
        // this host was the only one that did not.
        if (expected == null || proposed == expected
                || java.util.Objects.equals(path(proposed, "::"), path(expected, "::"))
                || isOrSpecializes(proposed, expected))
        {
            return;
        }
        throw new RuntimeException("Cannot change classifierGenericType.type from '" + instance._purePath()
                + "' to '" + path(proposed, "::") + "'. The classifier's raw type is system-managed (derived from the"
                + " instance's metaclass) — only typeArguments, multiplicityArguments and typeVariableValues are"
                + " user-customizable. Use platform::pure::functions::lang::new(GenericType[1]) to construct an instance"
                + " with a different metaclass.");
    }

    /**
     * The generic type `new` builds from. `new(@X|1, ...)` and
     * `new($x->genericTypeHolder(), ...)` name their type through a HOLDER: the
     * type it holds is the first type argument of the holder's own classifier.
     */
    private static Object asGenericType(Object target)
    {
        PureObject object = (PureObject) target;
        if (!object.__values("type").isEmpty() || !object.__values("rawType").isEmpty())
        {
            return target;
        }
        Object argument = first(values(first(object.__values("classifierGenericType")), "typeArguments"));
        return argument == null ? target : argument;
    }

    /**
     * `new(type, [^KeyExpression(name = ..., expression = ...)])` — the keys are
     * VALUES here, built by the program, so they are read when `new` runs rather
     * than compiled into setters.
     */
    public static Object setKeysFrom(Object instance, Object keyExpressions)
    {
        for (Object keyExpression : keyExpressions instanceof List ? (List<?>) keyExpressions
                : keyExpressions == null ? Lists.fixedSize.of() : Lists.fixedSize.of(keyExpressions))
        {
            Object name = first(values(keyExpression, "name"));
            if (name != null)
            {
                // The key's values ARE the expression: `expression = ['a','b','c']`
                // holds three of them, and only a single one can be a value
                // specification wrapping what it stands for.
                List<Object> expression = values(keyExpression, "expression");
                set(instance, (String) name, expression.size() == 1 ? valueOf(expression.get(0)) : expression);
            }
        }
        return instance;
    }

    /** What a key expression holds: a value specification's values, or the value. */
    private static Object valueOf(Object expression)
    {
        if (expression instanceof PureObject && ((PureObject) expression)._purePath().startsWith(VALUE_SPECIFICATION))
        {
            List<Object> values = ((PureObject) expression).__values("values");
            return values.isEmpty() ? ((PureObject) expression).__values("value") : values;
        }
        return expression;
    }

    /** An object just built holds the override it is made with. */
    public static Object withOverride(Object instance, Object override)
    {
        return set(instance, "elementOverride", override);
    }

    /**
     * An object just built whose class is known only at run time, its constraints checked (those of a class written in
     * the code are checked there).
     */
    public static Object checked(Object instance)
    {
        if (instance instanceof BuiltObject built && !hasConstraintsManager(built))
        {
            built.__checkConstraints();
        }
        return instance;
    }

    /** Whether an object was made with a constraints manager: its constraints are the manager's to check. */
    public static boolean hasConstraintsManager(Object object)
    {
        return object instanceof BuiltObject built
                && built.elementOverride instanceof org.finos.legend.pure.m3.platform.pure.metamodel.type.ConstraintsOverride override
                && !((PureObject) override).__values("constraintsManager").isEmpty();
    }

    /** Sets a property on an instance whose class is known only at run time. */
    public static Object set(Object instance, String property, Object value)
    {
        ((PureObject) instance).__set(property, value);
        return instance;
    }

    /** The method generated for a property: `_`-suffixed when java.lang.Object has one of its name (the translator's getterName). */
    private static String getterName(String property)
    {
        return ArrayAdapter.adapt(Object.class.getDeclaredMethods()).anySatisfy(m -> m.getName().equals(property)) ? property + "_" : property;
    }

    /** `$owner.<name>(rest...)` — the method the platform generated for a qualified property. */
    private static Object callQualifiedProperty(String name, List<Object> args)
    {
        Object owner = args.get(0);
        List<Object> rest = args.subList(1, args.size());
        for (java.util.Iterator<java.lang.reflect.Method> methods =
                     java.util.Arrays.asList(owner.getClass().getMethods()).iterator(); methods.hasNext(); )
        {
            java.lang.reflect.Method method = methods.next();
            // of that name and arity, the one whose parameters take the arguments: a class may hold several
            // qualified properties of one name
            if (method.getName().equals(name) && method.getParameterCount() == rest.size() && takes(method, rest))
            {
                try
                {
                    return method.invoke(owner, rest.toArray());
                }
                catch (IllegalAccessException e)
                {
                    throw new RuntimeException("Cannot read " + name + " of " + owner.getClass().getSimpleName(), e);
                }
                catch (java.lang.reflect.InvocationTargetException e)
                {
                    Throwable cause = e.getCause() == null ? e : e.getCause();
                    throw cause instanceof RuntimeException ? (RuntimeException) cause : new RuntimeException(cause);
                }
            }
        }
        throw new UnsupportedOperationException(
                owner.getClass().getSimpleName() + " has no qualified property " + name + "/" + rest.size());
    }

    /** Whether each argument is a value of the method's parameter at its position. */
    private static boolean takes(java.lang.reflect.Method method, List<Object> args)
    {
        Class<?>[] parameters = method.getParameterTypes();
        // (an Interval to -1 would count down from 0, not be empty)
        return parameters.length == 0 || org.eclipse.collections.impl.list.Interval.zeroTo(parameters.length - 1)
                .allSatisfy(i -> args.get(i) == null ? !parameters[i].isPrimitive() : boxed(parameters[i]).isInstance(args.get(i)));
    }

    private static Class<?> boxed(Class<?> type)
    {
        return type == long.class ? Long.class : type == double.class ? Double.class : type == boolean.class ? Boolean.class : type;
    }

    private static final String COLUMN_VALUE = "platform::pure::functions::relation::columnValue_Any_1__String_1__Any_$0_1$_";

    private static boolean isProperty(PureObject function)
    {
        return function._purePath().startsWith("platform::pure::metamodel::function::property::");
    }

    /**
     * Each argument in the shape the function's own parameter has: the value itself for a parameter of exactly
     * one, a collection for any other multiplicity. The signature is read from the function value; when it cannot
     * be (no metadata), one value is given as itself.
     */
    private static List<Object> unwrapArguments(List<Object> args, Object function)
    {
        List<Object> parameters = parametersOf(function);
        List<Object> unwrapped = new java.util.ArrayList<>(args.size());
        for (int i = 0; i < args.size(); i++)
        {
            Object arg = args.get(i);
            boolean wrapper = arg instanceof PureObject && "platform::pure::functions::collection::List".equals(((PureObject) arg)._purePath());
            List<Object> values = wrapper ? ((PureObject) arg).__values("values") : null;
            boolean one = i < parameters.size() ? takesExactlyOne(parameters.get(i)) : values != null && values.size() == 1;
            unwrapped.add(!wrapper ? arg : one && values.size() == 1 ? values.get(0) : values);
        }
        return unwrapped;
    }

    private static List<Object> parametersOf(Object function)
    {
        try
        {
            Object classifier = first(values(function, "classifierGenericType"));
            Object functionType = classifier == null ? null : typeOf(first(values(classifier, "typeArguments")));
            return functionType == null ? Lists.fixedSize.of() : values(functionType, "parameters");
        }
        catch (RuntimeException e)
        {
            return Lists.fixedSize.of();
        }
    }

    private static boolean takesExactlyOne(Object parameter)
    {
        Object multiplicity = first(values(parameter, "multiplicity"));
        return bound(multiplicity, "lowerBound", 0L) == 1L && bound(multiplicity, "upperBound", -1L) == 1L;
    }

    /**
     * What a call of a function of a loaded module fails with when the platform has no class for it. Java is generated
     * before a program starts, never as it runs, but for a function the program itself built.
     */
    public static RuntimeException notGenerated(String path)
    {
        return new RuntimeException("No Java was generated for '" + path + "': generate that of its module first ('pure-java generate'), or"
                + " add it to those the build generates (platforms/java/BUILD.bazel)");
    }

    /**
     * Translates, compiles and calls a function the metadata does NOT hold — one `compileSource`
     * just built, or a lambda the program assembled. It has a path, but nothing to look that path up in: the
     * translation runs from the function VALUE.
     */
    static Object translateAndInvokeValue(Object function, String path, List<Object> args)
    {
        String source = TRANSLATED.get(function);
        if (source == null)
        {
            // By identity, not by path: compiling the same source twice gives
            // two independent functions, and each must translate on its own.
            source = translate(function, path);
            TRANSLATED.put(function, source);
        }
        return invokeTranslated(source, path, function, args);
    }

    private static String translate(Object function, String path)
    {
        if (System.getenv("PURE_DIAG_TRANSLATE") != null)
        {
            // Each costs a translation and a javac.
            System.err.println("[DIAG] runtime translation: " + path);
        }
        try
        {
            String address = LOCAL_ROOT + LOCAL_COUNT.incrementAndGet();
            LOCAL_ROOTS.put(address, function);
            String source = null;
            try
            {
                source = (String) org.finos.legend.pure.platform.java.execution.Execute.invoke(TRANSLATE_VALUE, function, address);
                return source;
            }
            finally
            {
                if (source == null || !source.contains('"' + address + '"'))
                {
                    LOCAL_ROOTS.remove(address);
                }
            }
        }
        catch (Exception e)
        {
            if (System.getenv("PURE_DIAG_TRANSLATE") != null)
            {
                System.err.println("[DIAG] translate failed for '" + path + "'");
                e.printStackTrace();
            }
            throw new RuntimeException("Cannot translate " + path + ": " + e.getMessage(), e);
        }
    }

    /**
     * The class a PATHLESS function value is emitted as. A lambda assembled at run
     * time (`^LambdaFunction(expressionSequence = ...)`) has no name or package, so
     * `Execute.className("")` would ask for `org.finos.legend.pure.m3.` — a trailing
     * dot. Agreed with `translation::lambdaValueClassName`.
     */
    private static final String LAMBDA_VALUE_CLASS = "org.finos.legend.pure.m3.PureLambdaValue";

    private static Object invokeTranslated(String source, String path, Object function, List<Object> args)
    {
        String[] target = path == null || path.isEmpty()
                ? new String[]{LAMBDA_VALUE_CLASS, "execute"}
                : org.finos.legend.pure.platform.java.execution.Execute.target(path, function);
        return org.finos.legend.pure.platform.java.execution.JavaSource.compileAndExecute(source, target[0], target[1], args);
    }

    /** `openVariableValues(lambda)`: what a lambda value captured, by name. */
    public static java.util.Map<?, ?> openVariables(Object lambda)
    {
        return PureLambda.capturesOf(lambda);
    }

    /** The name of an enum value: a Java enum constant, a metamodel Enum, or "Enumeration.VALUE". */
    public static String enumName(Object value)
    {
        if (value instanceof PureEnumConstant constant)
        {
            return constant.name();
        }
        if (value instanceof Enum)
        {
            return ((Enum<?>) value).name();
        }
        if (value instanceof PureObject)
        {
            List<Object> names = ((PureObject) value).__values("name");
            return names.isEmpty() ? null : (String) names.get(0);
        }
        String text = String.valueOf(value);
        return text.substring(text.lastIndexOf('.') + 1);
    }

    // By class, its default value per property (inherited ones included), Optional.empty() for none.
    private static final java.util.Map<String, java.util.Map<String, java.util.Optional<Object>>> DEFAULT_VALUES = new java.util.concurrent.ConcurrentHashMap<>();
    // The defaults being computed, per object: one met again is a default that needs its own value.
    private static final MutableMap<PureObject, MutableSet<String>> COMPUTING_DEFAULTS = HashingStrategyMaps.mutable.of(HashingStrategies.identityStrategy());
    // Set while a class's metadata is read to find a default: those reads must not apply defaults themselves.
    private static final ThreadLocal<Boolean> FINDING_DEFAULT = ThreadLocal.withInitial(() -> false);

    /** rawEvalProperty(property, object): what the object holds for the property, never its default. */
    public static Object rawEvalProperty(Object property, Object object)
    {
        Object name = values(property, "name").isEmpty() ? null : values(property, "name").get(0);
        if (!(object instanceof PureObject lazy) || !(name instanceof String n))
        {
            return Lists.fixedSize.empty();
        }
        return lazy.__storedValues(n);
    }

    /**
     * The value of `object`'s never-set property `property` from its class's default (a function of the
     * object, {Owner[1]->V[1]}, called with it), or null when the class gives the property none. A default
     * that needs its own value is an error (testNewDefaultValueCycleIsAnError).
     */
    static List<Object> defaultValue(BuiltObject object, String property)
    {
        if (runtime == null || FINDING_DEFAULT.get())
        {
            return null;
        }
        String classPath = object._purePath();
        java.util.function.Supplier<Object> generated = object.__defaultValue(property);
        Object lambda = generated == null ? defaultValueOf(classPath, property) : null;
        if (generated == null && lambda == null)
        {
            return null;
        }
        if (generated == null && runtime().isDefined(classPath))
        {
            // Only a class the program itself built has its default translated from the metadata.
            throw notGenerated(classPath + "." + property);
        }
        MutableSet<String> computing;
        synchronized (COMPUTING_DEFAULTS)
        {
            computing = COMPUTING_DEFAULTS.getIfAbsentPut(object, Sets.mutable::empty);
            if (!computing.add(property))
            {
                throw new RuntimeException("default value cycle: " + classPath + "." + property + " is already being computed for this object");
            }
        }
        try
        {
            Object result = generated == null ? invoke(lambda, Lists.fixedSize.with(object)) : generated.get();
            return result == null ? Lists.fixedSize.empty() : result instanceof List<?> list ? Lists.immutable.<Object>withAll(list).castToList() : Lists.fixedSize.with(result);
        }
        finally
        {
            synchronized (COMPUTING_DEFAULTS)
            {
                computing.remove(property);
                if (computing.isEmpty())
                {
                    COMPUTING_DEFAULTS.remove(object);
                }
            }
        }
    }

    private static Object defaultValueOf(String classPath, String property)
    {
        java.util.Map<String, java.util.Optional<Object>> ofClass = DEFAULT_VALUES.get(classPath);
        java.util.Optional<Object> known = ofClass == null ? null : ofClass.get(property);
        if (known != null)
        {
            return known.orElse(null);
        }
        Object found;
        FINDING_DEFAULT.set(true);
        try
        {
            found = findDefaultValue(lenientElement(classPath), property);
        }
        finally
        {
            FINDING_DEFAULT.set(false);
        }
        DEFAULT_VALUES.computeIfAbsent(classPath, any -> new java.util.concurrent.ConcurrentHashMap<>()).put(property, java.util.Optional.ofNullable(found));
        return found;
    }

    // A class's own and inherited properties by name (not those of Any), Optional.empty() for none.
    private static final java.util.Map<String, java.util.Optional<PureObject>> DECLARED_PROPERTIES = new java.util.concurrent.ConcurrentHashMap<>();

    /** What the getter override an object was made with gives for a property it holds nothing for, or null when it has no say. */
    static List<Object> overriddenValue(PureObject object, Object override, String property)
    {
        if (!(override instanceof org.finos.legend.pure.m3.platform.pure.metamodel.type.GetterOverride))
        {
            return null;
        }
        String classPath = object._purePath();
        String key = classPath + "." + property;
        java.util.Optional<PureObject> declared = DECLARED_PROPERTIES.get(key);
        if (declared == null)
        {
            declared = java.util.Optional.ofNullable(findDeclaredProperty(lenientElement(classPath), property));
            DECLARED_PROPERTIES.put(key, declared);
        }
        if (declared.isEmpty())
        {
            return null;
        }
        long upperBound = bound(first(declared.get().__values("multiplicity")), "upperBound", -1L);
        Object getter = first(((PureObject) override).__values(upperBound == 0L || upperBound == 1L ? "getterOverrideToOne" : "getterOverrideToMany"));
        if (getter == null)
        {
            return null;
        }
        Object result = invoke(getter, Lists.fixedSize.with(object, declared.get()));
        return result == null ? Lists.fixedSize.empty() : result instanceof List<?> list ? Lists.immutable.<Object>withAll(list).castToList() : Lists.fixedSize.with(result);
    }

    private static PureObject findDeclaredProperty(Object type, String property)
    {
        return type == null ? null : (PureObject) linearization(type)
                .reject(t -> "platform::pure::metamodel::type::Any".equals(path(t, "::")))
                .flatCollect(t -> Lists.mutable.withAll(values(t, "properties")).withAll(values(t, "propertiesFromAssociations")))
                .detect(p -> p instanceof PureObject prop && property.equals(first(prop.__values("name"))));
    }

    /** That of the nearest declaration, none when it has none. */
    private static Object findDefaultValue(Object type, String property)
    {
        Object declared = type == null ? null : linearization(type)
                .flatCollect(t -> values(t, "properties"))
                .detect(p -> p instanceof PureObject prop && property.equals(first(prop.__values("name"))));
        return declared == null ? null : first(values(declared, "defaultValue"));
    }

    private static final java.util.Map<String, java.util.Optional<Class<?>>> ENUM_CLASSES = new java.util.concurrent.ConcurrentHashMap<>();


    /** Classes were added: an enumeration that had none may have one. */
    public static void forgetClasses()
    {
        ENUM_CLASSES.clear();
        ENUM_VALUE_OBJECTS.clear();
    }

    /**
     * The constant of the class generated for the enumeration at `enumerationPath` whose name (its Pure
     * name) is `name`, or null when the enumeration has no generated class (one compiled at run time) or
     * no such value.
     */
    @SuppressWarnings("unchecked")
    public static Object enumConstant(String enumerationPath, String name)
    {
        if (enumerationPath == null || name == null)
        {
            return null;
        }
        Class<?> enumClass = ENUM_CLASSES.computeIfAbsent(enumerationPath, p ->
        {
            try
            {
                Class<?> c = org.finos.legend.pure.platform.java.execution.GeneratedClasses.load(org.finos.legend.pure.platform.java.execution.Execute.className(p));
                return PureEnumConstant.class.isAssignableFrom(c) ? java.util.Optional.of(c) : java.util.Optional.empty();
            }
            catch (ClassNotFoundException | LinkageError e)
            {
                return java.util.Optional.empty();
            }
        }).orElse(null);
        if (enumClass == null)
        {
            return null;
        }
        try
        {
            for (Object constant : (List<Object>) enumClass.getMethod("values").invoke(null))
            {
                if (((PureEnumConstant) constant).name().equals(name))
                {
                    return constant;
                }
            }
            return null;
        }
        catch (ReflectiveOperationException e)
        {
            throw new RuntimeException("Cannot read the values of " + enumerationPath + ": " + e.getMessage(), e);
        }
    }

    private static Object asEnum(Object value)
    {
        if (!(value instanceof String))
        {
            return value;
        }
        String text = (String) value;
        return new org.finos.legend.pure.m3.platform.pure.metamodel.type.EnumImpl()._name(text.substring(text.lastIndexOf('.') + 1));
    }

    private static final java.util.Map<Class<?>, String> PRIMITIVES = java.util.Map.of(
            String.class, "String",
            Long.class, "Integer",
            Double.class, "Float",
            Boolean.class, "Boolean",
            java.math.BigDecimal.class, "Decimal",
            org.finos.legend.pure.platform.java.runtime.PureDate.class, "Date");
}
