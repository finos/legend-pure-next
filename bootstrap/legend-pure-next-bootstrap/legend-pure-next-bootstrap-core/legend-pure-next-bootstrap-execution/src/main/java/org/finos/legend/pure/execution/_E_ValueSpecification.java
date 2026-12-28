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

package org.finos.legend.pure.execution;

import platform.pure.metamodel.multiplicity.PackageableMultiplicity;
import platform.pure.metamodel.type.Type;
import platform.pure.metamodel.type.generics.GenericType;
import platform.pure.metamodel.valuespecification.AtomicValue;
import platform.pure.metamodel.valuespecification.AtomicValueImpl;
import platform.pure.metamodel.valuespecification.Collection;
import platform.pure.metamodel.valuespecification.CollectionImpl;
import platform.pure.metamodel.valuespecification.ValueSpecification;
import org.eclipse.collections.api.factory.Lists;
import org.finos.legend.pure.m3.module.MetadataAccess;
import org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.helper._GenericType;
import org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.helper._Type;

import java.util.ArrayList;
import java.util.List;

/**
 * Utility for querying Pure types and multiplicities from {@link ValueSpecification}
 * instances, without relying on Java {@code instanceof} checks on unwrapped values.
 */
public class _E_ValueSpecification
{
    private _E_ValueSpecification()
    {
    }

    // =========================================================================
    // Multiplicity checks
    // =========================================================================

    /**
     * Ensure a ValueSpecification is a Collection.
     * If it already is, return it as-is. Otherwise wrap it in a single-element Collection.
     */
    public static Collection toCollection(ValueSpecification vs, MetadataAccess resolver)
    {
        if (vs instanceof Collection col)
        {
            return col;
        }
        else if (vs instanceof AtomicValue)
        {
            Object value = ((AtomicValue) vs)._value();
            return value == null ?
                    new CollectionImpl(resolver)
                            ._values(Lists.mutable.empty())
                            ._genericType(vs._genericType())
                            ._multiplicity((PackageableMultiplicity) resolver.getElement("platform::pure::metamodel::multiplicity::PureZero"))
                    :
                    new CollectionImpl(resolver)
                            ._values(Lists.mutable.with(vs))
                            ._genericType(vs._genericType())
                            ._multiplicity((PackageableMultiplicity) resolver.getElement("platform::pure::metamodel::multiplicity::PureOne"));
        }
        else
        {
            return new CollectionImpl(resolver)
                    ._values(Lists.mutable.with(vs))
                    ._genericType(vs._genericType())
                    ._multiplicity((PackageableMultiplicity) resolver.getElement("platform::pure::metamodel::multiplicity::PureOne"));
        }
    }

    /**
     * Extract the raw Java value from a ValueSpecification.
     * Returns null for null inputs or GenericTypeAndMultiplicityHolder values.
     */
    public static Object unwrap(Object p)
    {
        if (p == null)
        {
            return null;
        }
        if (!(p instanceof ValueSpecification vs))
        {
            return p;
        }
        if (vs instanceof AtomicValue av)
        {
            return materialize(av, av._value());
        }
        // Collections — unwrap one level: each child unwrapped once
        if (vs instanceof Collection col)
        {
            List<Object> results = new ArrayList<>();
            for (Object v : col._values())
            {
                if (v instanceof AtomicValue childAv)
                {
                    results.add(materialize(childAv, childAv._value()));
                }
                else
                {
                    results.add(v);
                }
            }
            recordOrigin(results, col);
            return results;
        }
        return vs;
    }

    // -- identity (is.pure) ------------------------------------------------------------------------------------------
    // A collection is a ValueSpecification over values, unwrapped into a new raw list by every store and wrapped into a
    // new ValueSpecification by every read: `is` follows each back to the collection it came from. Weak: a record goes
    // when its value does.

    private static final Origins ORIGINS = new Origins();

    /** Record that {@code value} is {@code origin} under another form (a raw list, a re-wrapped or restamped copy). */
    public static void recordOrigin(Object value, Object origin)
    {
        if (value != null && origin != null && value != origin)
        {
            ORIGINS.put(value, origin);
        }
    }

    /** The collection {@code value} is, following its recorded origins: what {@code is} compares. */
    public static Object identityOf(Object value)
    {
        Object current = value;
        for (int i = 0; i < 1000; i++)
        {
            Object origin = ORIGINS.get(current);
            if (origin == null)
            {
                return current;
            }
            current = origin;
        }
        return current;
    }

    /** A map from objects, by identity and held weakly, to their origins. */
    private static final class Origins
    {
        private final java.lang.ref.ReferenceQueue<Object> queue = new java.lang.ref.ReferenceQueue<>();
        private final java.util.Map<Key, Object> map = new java.util.HashMap<>();

        synchronized void put(Object value, Object origin)
        {
            expunge();
            map.put(new Key(value, queue), origin);
        }

        synchronized Object get(Object value)
        {
            expunge();
            return map.get(new Key(value, null));
        }

        private void expunge()
        {
            for (java.lang.ref.Reference<?> r = queue.poll(); r != null; r = queue.poll())
            {
                map.remove(r);
            }
        }

        private static final class Key extends java.lang.ref.WeakReference<Object>
        {
            private final int hash;

            Key(Object referent, java.lang.ref.ReferenceQueue<Object> queue)
            {
                super(referent, queue);
                this.hash = System.identityHashCode(referent);
            }

            @Override
            public int hashCode()
            {
                return hash;
            }

            @Override
            public boolean equals(Object other)
            {
                if (other == this)
                {
                    return true;
                }
                Object referent = get();
                return referent != null && other instanceof Key key && key.get() == referent;
            }
        }
    }

    /**
     * A binary and a date literal carry their text on the AtomicValue (so they round-trip through a .pdb unchanged);
     * the runtime value of a Binary is always a {@code byte[]}, and the one of a date a {@link PrimitiveInstance}: its
     * text and the date type it is of, which a property typed by Any could not tell. Decoded here, at the one funnel
     * every AtomicValue passes through, so there is a single runtime representation.
     *
     * <p>Guarded on {@code value instanceof String} first: every other literal
     * kind leaves without touching the generic type.</p>
     */
    private static Object materialize(AtomicValue av, Object value)
    {
        // A string which is neither hex text nor starts as a date does is no such literal: decided on its characters,
        // for nearly every string, without resolving its type.
        if (!(value instanceof String text) || !(isHexText(text) || Character.isDigit(text.charAt(0)) || text.charAt(0) == '-'))
        {
            return value;
        }
        GenericType gt = av._genericType();
        if (gt == null)
        {
            return value;
        }
        platform.pure.metamodel.type.Type type = _GenericType.type(gt);
        if (type instanceof platform.pure.metamodel.PackageableElement pe && "Binary".equals(pe._name()))
        {
            return org.finos.legend.pure.execution.natives.binary.BinaryNatives.decodeHex(text);
        }
        return isDateType(type) ? new PrimitiveInstance(text, gt) : value;
    }

    private static final java.util.Set<String> DATE_TYPES = java.util.Set.of(
            "platform::pure::metamodel::type::primitives::Date",
            "platform::pure::metamodel::type::primitives::StrictDate",
            "platform::pure::metamodel::type::primitives::DateTime",
            "platform::pure::metamodel::type::primitives::StrictTime");

    private static boolean isDateType(Type type)
    {
        return type instanceof platform.pure.metamodel.type.PrimitiveType primitive
                && DATE_TYPES.contains(org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.helper._PackageableElement.path(primitive));
    }

    /** The text of a date, as it is written after its %. */
    public static String dateText(ValueSpecification date)
    {
        return ((PrimitiveInstance) unwrap(date)).getValue().toString();
    }

    private static boolean isHexText(String text)
    {
        int n = text.length();
        for (int i = 0; i < n; i++)
        {
            // As BinaryNatives.decodeHex reads a digit.
            if (Character.digit(text.charAt(i), 16) < 0)
            {
                return false;
            }
        }
        return true;
    }

    /**
     * Ensure a value is a ValueSpecification.
     * - null → empty Collection
     * - List → Collection (each element wrapped recursively)
     * - raw Java value → AtomicValue
     */
    public static ValueSpecification wrap(Object value,
                                   platform.pure.metamodel.type.generics.GenericType genericType,
                                   platform.pure.metamodel.multiplicity.Multiplicity multiplicity,
                                   MetadataAccess resolver)
    {
        if (value == null)
        {
            return new platform.pure.metamodel.valuespecification.CollectionImpl(resolver)
                    ._values(org.eclipse.collections.api.factory.Lists.mutable.empty())
                    ._genericType(genericType != null ? genericType
                            : (platform.pure.metamodel.type.generics.GenericType) resolver.getElement(
                                    "platform::pure::metamodel::type::generics::optimization::GenericType_platform_pure_metamodel_type_Nil"))
                    ._multiplicity((platform.pure.metamodel.multiplicity.Multiplicity)
                            resolver.getElement("platform::pure::metamodel::multiplicity::PureZero"));
        }
        if (value instanceof List<?> list)
        {
            java.util.List<ValueSpecification> items = new java.util.ArrayList<>(list.size());
            for (Object item : list)
            {
                items.add(wrap(item, genericType, null, resolver));
            }
            ValueSpecification wrapped = org.finos.legend.pure.execution.natives.collection.CollectionNatives.makeCollection(items, resolver);
            recordOrigin(wrapped, list);
            return wrapped;
        }
        return new AtomicValueImpl(resolver)
                ._value(value)
                // Every value has a type: its own when none is given (a pointer has none to read).
                ._genericType(genericType != null || value instanceof platform.pure.metamodel.pointer.TempCompilerPointer ? genericType : PureTypeResolver.getClassifierGenericType(value, resolver))
                ._multiplicity(multiplicity);
    }

    /**
     * Determine the Type of a runtime value.
     * Uses classifierGenericType for metamodel elements and DynamicInstances,
     * and the ValueSpecification's genericType for Java primitives.
     * Throws if the type cannot be determined.
     */
    public static Type getValueOriginalType(ValueSpecification vs)
    {
        return getValueOriginalType(vs, null);
    }

    /**
     * Determine the Type of a runtime value, with optional resolver for
     * self-referential classifierGenericType fallback.
     */
    public static Type getValueOriginalType(ValueSpecification vs, MetadataAccess resolver)
    {
        Object value = (vs instanceof AtomicValue av) ? av._value() : vs;
        // Collection — compute common type from actual elements
        if (vs instanceof Collection col)
        {
            if (col._values().isEmpty())
            {
                return resolver != null ? (Type) resolver.getElement("platform::pure::metamodel::type::Nil") : null;
            }
            // each element by its own type (a DynamicInstance by its class), as a single value is: a collection
            // declared of a supertype holding one instance of a subclass is of the subclass
            org.eclipse.collections.api.list.MutableList<Type> elementTypes =
                    col._values().collect(v -> getValueOriginalType(v, resolver)).select(java.util.Objects::nonNull);
            if (elementTypes.size() == col._values().size() && resolver != null)
            {
                return elementTypes.distinct().size() == 1
                        ? elementTypes.getFirst()
                        : _GenericType.type(_GenericType.findCommonGenericType(elementTypes.collect(t -> (GenericType) _GenericType.buildUserDefinedGenericType(t, resolver)), resolver));
            }
            return col._genericType() != null ? _GenericType.type(col._genericType()) : null;
        }
        // DynamicInstance — use classifierGenericType
        if (value instanceof DynamicInstance di)
        {
            return _GenericType.type(di.getClassifierGenericType());
        }
        // TempCompilerPointer — `_classifierGenericType()` is guarded on
        // pointer impls and throws under strict mode (the slot isn't
        // populated on a pointer). Derive the type from the Java class name
        // instead: every pointer impl in {@code platform.pure.metamodel.pointer}
        // maps 1:1 to a Pure type at the same package path. The match-arm
        // dispatcher only needs the runtime type to walk generalizations,
        // and the pointer's typed interface chain already encodes the right
        // ancestry (e.g. PackageableFunctionPointer → PackageableFunction →
        // Function → Any, and also → PackageableElement).
        if (value instanceof platform.pure.metamodel.pointer.TempCompilerPointer && resolver != null)
        {
            String simpleName = value.getClass().getSimpleName();
            if (simpleName.endsWith("Impl"))
            {
                simpleName = simpleName.substring(0, simpleName.length() - 4);
            }
            Object pointerType = resolver.getElement("platform::pure::metamodel::pointer::" + simpleName);
            if (pointerType instanceof Type t)
            {
                return t;
            }
        }
        if (value instanceof platform.pure.metamodel.type.Any any)
        {
            GenericType cgt = any._classifierGenericType();
            if (cgt == null)
            {
                throw new RuntimeException("classifierGenericType is null for " + value.getClass().getName()
                        + (value instanceof platform.pure.metamodel.PackageableElement pe ? " name='" + pe._name() + "'" : "")
                        + " — this is a constructor bug.");
            }
            return _GenericType.type(cgt);
        }
        if (value instanceof PrimitiveInstance instance)
        {
            return _GenericType.type(instance.getClassifierGenericType());
        }
        // Reconcile two views of the runtime type:
        //   - VS's declared genericType: from the AtomicValue / Collection /
        //     property accessor; carries any specialization the parser or
        //     compiler put there (e.g. a primitive extension).
        //   - Runtime Java class: maps Java primitive boxes to Pure primitives
        //     (Long→Integer, String→String, etc.).
        // Prefer whichever is the subtype (more specific). When the runtime
        // Java class produces a type narrower than the VS's declared type
        // (e.g. `Number[1]` property holding an Integer; `Any[*]` property
        // holding a String), use the narrower runtime type. When the VS type
        // is already narrower, keep the VS type.
        // Pinned by `platform::pure::functions::meta::tests::instanceOf::testInstanceOfFromAnyProperty`.
        Type vsType = vs != null && vs._genericType() != null ? _GenericType.type(vs._genericType()) : null;
        Type primitiveType = primitiveTypeForJavaValue(value, resolver);
        if (vsType != null && primitiveType != null && resolver != null)
        {
            // A primitive value declared of a class (a literal held in a property typed by the Any of the grammar
            // protocol) is no instance of it: it is of its own type.
            if (_Type.subtypeOf(primitiveType, vsType, resolver) || !(vsType instanceof platform.pure.metamodel.type.PrimitiveType))
            {
                return primitiveType;
            }
            return vsType;
        }
        if (primitiveType != null)
        {
            return primitiveType;
        }
        if (vsType != null)
        {
            return vsType;
        }
        throw new RuntimeException("Cannot determine type of value: " + value.getClass().getName());
    }

    private static Type primitiveTypeForJavaValue(Object value, MetadataAccess resolver)
    {
        if (resolver == null || value == null)
        {
            return null;
        }
        String pureTypePath = null;
        if (value instanceof Long || value instanceof Integer || value instanceof Short || value instanceof Byte)
        {
            pureTypePath = "platform::pure::metamodel::type::primitives::Integer";
        }
        else if (value instanceof Double || value instanceof Float)
        {
            pureTypePath = "platform::pure::metamodel::type::primitives::Float";
        }
        else if (value instanceof byte[])
        {
            pureTypePath = "platform::pure::metamodel::type::primitives::Binary";
        }
        else if (value instanceof java.math.BigDecimal)
        {
            pureTypePath = "platform::pure::metamodel::type::primitives::Decimal";
        }
        else if (value instanceof Boolean)
        {
            pureTypePath = "platform::pure::metamodel::type::primitives::Boolean";
        }
        else if (value instanceof String)
        {
            pureTypePath = "platform::pure::metamodel::type::primitives::String";
        }
        else if (value instanceof PureVariant)
        {
            pureTypePath = PureVariant.TYPE_PATH;
        }
        if (pureTypePath == null)
        {
            return null;
        }
        Object element = resolver.getElement(pureTypePath);
        return element instanceof Type t ? t : null;
    }
}

