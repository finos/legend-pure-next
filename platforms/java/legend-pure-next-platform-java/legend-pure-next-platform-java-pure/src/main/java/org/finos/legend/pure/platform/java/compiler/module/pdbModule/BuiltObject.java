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

import org.eclipse.collections.api.factory.Lists;
import org.eclipse.collections.api.list.MutableList;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Base of the generated implementations of Pure classes: an object built at run time ({@code ^X(...)}), whose
 * properties are the values set through the generated {@code _p(v)} setters. {@link LazyObject} extends it for an
 * object read from a PDB, which decodes what it was not given.
 *
 * <p>WHERE A PROPERTY IS HELD. A generated class has one Java field for each property of its Pure class, and what
 * the object holds for a property is in that field: a read is a field read, not a lookup by name. The class tells
 * this one about its fields through four methods it overrides ({@link #__heldField}, {@link #__holdField},
 * {@link #__heldFieldNames}, {@link #__copyFieldsInto}), so everything here that works by property NAME — reflection,
 * defaults, copies — reads and writes the same fields. What no field can hold goes in {@link #values}: a to-one
 * property given something other than at most one value. A property is in its field or in that map, never both.</p>
 */
public abstract class BuiltObject extends PureObject
{
    /** What the object's PDB node holds for a property: nothing, for an object no PDB backs (LazyObject decodes). */
    List<Object> __decoded(String property)
    {
        return Lists.fixedSize.empty();
    }

    /** Whether a PDB node backs this object (LazyObject). */
    boolean __isBacked()
    {
        return false;
    }

    /** Give a copy of this object what backs it (LazyObject: its node). */
    void __copyBackingInto(BuiltObject copy)
    {
    }

    /**
     * What the object holds that no field of its class can: null until there is something. Insertion order, the
     * order properties were set (or first read).
     */
    private Map<String, List<Object>> values;
    /** The default values computed for this object's unset properties, kept once read (not carried by a copy). */
    private Map<String, List<Object>> defaults;

    /** The Pure class path of this object. */
    public abstract String _purePath();

    // -- the fields of a generated class -------------------------------------------------------------------------------
    // A to-MANY property's field is the list the object holds for it, null when it holds none. A to-ONE property's
    // field is the value itself, null when the object holds nothing for the property, and NONE when it holds the
    // empty collection (set to nothing, or read and found to have no value and no default).

    /** In a to-one property's field: the object holds the empty collection for it. */
    protected static final Object NONE = new Object()
    {
        @Override
        public String toString()
        {
            return "<no value>";
        }
    };

    /**
     * The three properties every Pure object has (they are {@code Any}'s): held here, once, and not by each
     * generated class. The generated getters and setters read and write them as they do their own fields.
     */
    protected Object elementOverride;
    protected Object classifierGenericType;
    protected Object sourceInformation;

    /*
     * Their getters and setters, for every generated class: declared by the generated Any interface, which every
     * class's interface extends. A setter returns Any (the object, which is one): generated code that goes on
     * setting names its class again. A pointer class overrides them with its guarded ones.
     */

    public org.finos.legend.pure.m3.platform.pure.metamodel.type.ElementOverride elementOverride()
    {
        return (org.finos.legend.pure.m3.platform.pure.metamodel.type.ElementOverride) one(elementOverride, "elementOverride");
    }

    public org.finos.legend.pure.m3.platform.pure.metamodel.type.Any _elementOverride(Object value)
    {
        if (storesInField("elementOverride", value))
        {
            elementOverride = value;
        }
        else
        {
            set("elementOverride", value);
        }
        return (org.finos.legend.pure.m3.platform.pure.metamodel.type.Any) this;
    }

    public org.finos.legend.pure.m3.platform.pure.metamodel.type.generics.GenericTypeValue classifierGenericType()
    {
        return (org.finos.legend.pure.m3.platform.pure.metamodel.type.generics.GenericTypeValue) one(classifierGenericType, "classifierGenericType");
    }

    public org.finos.legend.pure.m3.platform.pure.metamodel.type.Any _classifierGenericType(Object value)
    {
        set("classifierGenericType", value);
        return (org.finos.legend.pure.m3.platform.pure.metamodel.type.Any) this;
    }

    public org.finos.legend.pure.m3.platform.pure.metamodel.SourceInformation sourceInformation()
    {
        return (org.finos.legend.pure.m3.platform.pure.metamodel.SourceInformation) one(sourceInformation, "sourceInformation");
    }

    public org.finos.legend.pure.m3.platform.pure.metamodel.type.Any _sourceInformation(Object value)
    {
        if (storesInField("sourceInformation", value))
        {
            sourceInformation = value;
        }
        else
        {
            set("sourceInformation", value);
        }
        return (org.finos.legend.pure.m3.platform.pure.metamodel.type.Any) this;
    }

    private List<Object> heldInAField(String property)
    {
        switch (property)
        {
            case "elementOverride": return heldOne(elementOverride);
            case "classifierGenericType": return heldOne(classifierGenericType);
            case "sourceInformation": return heldOne(sourceInformation);
            default: return __heldField(property);
        }
    }

    private boolean holdInAField(String property, List<Object> held)
    {
        switch (property)
        {
            case "elementOverride": return (elementOverride = asOne(held)) != null;
            case "classifierGenericType": return (classifierGenericType = asOne(held)) != null;
            case "sourceInformation": return (sourceInformation = asOne(held)) != null;
            default: return __holdField(property, held);
        }
    }

    /** The class's own properties first, then Any's: the order they are declared in. */
    private void namesHeldInFields(java.util.Collection<String> names)
    {
        __heldFieldNames(names);
        if (elementOverride != null)
        {
            names.add("elementOverride");
        }
        if (classifierGenericType != null)
        {
            names.add("classifierGenericType");
        }
        if (sourceInformation != null)
        {
            names.add("sourceInformation");
        }
    }

    /** What a field holds for a property, as its values; null when it holds none or the class has no such field. */
    protected List<Object> __heldField(String property)
    {
        return null;
    }

    /** What a PDB holds of an enum value is its name: the value itself, for a property of an enumeration, or the name as it is. */
    protected Object __enumValue(String property, String name)
    {
        return name;
    }

    /** Hold {@code held} in the property's field: false when the class has no such field, or it cannot hold that. */
    protected boolean __holdField(String property, List<Object> held)
    {
        return false;
    }

    /** Add to {@code names} the properties a field holds something for. */
    protected void __heldFieldNames(java.util.Collection<String> names)
    {
    }

    /** Check the constraints of the object's class and of every class it extends: generated for a class that has some. */
    protected void __checkConstraints()
    {
    }

    /**
     * What computes the default value of a property for this object, null when the class gives it none. Generated
     * for a class whose properties have some, its own or inherited.
     */
    protected java.util.function.Supplier<Object> __defaultValue(String property)
    {
        return null;
    }

    /** Give {@code target}, an object of this class, what the fields hold; a growable list is read-only for both from then on. */
    protected void __copyFieldsInto(BuiltObject target)
    {
    }

    /** A to-one field's content as the values held. */
    protected static List<Object> heldOne(Object field)
    {
        return field == null ? null : field == NONE ? Lists.fixedSize.empty() : Lists.fixedSize.of(field);
    }

    /** The values to hold as a to-one field's content; null when a field cannot hold them (more than one, or a list of the object's own). */
    protected static Object asOne(List<Object> held)
    {
        return held.isEmpty() ? NONE
                : held.size() == 1 && !org.finos.legend.pure.platform.java.runtime.PureCollections.isGrowable(held) ? held.get(0)
                : null;
    }

    /** A primitive field's content as the values held: nothing until its flag says it holds one. */
    protected static List<Object> heldPrimitive(boolean held, Object value)
    {
        return held ? Lists.fixedSize.of(value) : null;
    }

    /**
     * The one value a typed field holds (a property of exactly one): whatever list brought it, since such a field
     * owns no list — a built object's getter reads the field and nothing else. Null when there is not exactly one
     * value (it is then held by name).
     */
    protected static Object asOneValue(List<Object> held)
    {
        return held.size() == 1 ? held.get(0) : null;
    }

    /** A typed setter stored the property's value in its field: it is all the object holds for it. */
    protected final void __heldInField(String property)
    {
        if (values != null)
        {
            values.remove(property);
        }
    }

    /** A to-many field's list, read-only from now on. */
    protected static List<Object> readOnly(List<Object> field)
    {
        return field != null && org.finos.legend.pure.platform.java.runtime.PureCollections.isGrowable(field)
                ? org.finos.legend.pure.platform.java.runtime.PureCollections.stored(field) : field;
    }

    /** A to-one property read: its field when it holds something, else the read by name (decoding, default). */
    protected final Object one(Object field, String property)
    {
        return field == null ? one(property) : field == NONE ? null : field;
    }

    /** A to-many property read: its field when it holds a list anyone may read, else the read by name. */
    @SuppressWarnings("unchecked")
    protected final <T> MutableList<T> many(List<Object> field, String property)
    {
        return field == null || org.finos.legend.pure.platform.java.runtime.PureCollections.isGrowable(field) ? many(property) : (MutableList<T>) (List<?>) field;
    }

    /**
     * Whether a to-one property's setter may store {@code value} in the field as it is: one plain value. Then the
     * field is all the object holds for the property. Anything else (nothing, a collection, a value marked
     * updatable in place) goes through {@link #set}.
     */
    protected final boolean storesInField(String property, Object value)
    {
        if (value == null || value instanceof List || value instanceof UpdatingInPlace)
        {
            return false;
        }
        if (values != null)
        {
            values.remove(property);
        }
        return true;
    }

    /** What the object holds for a property, as it is: null when nothing. */
    private List<Object> held(String property)
    {
        List<Object> field = heldInAField(property);
        return field != null ? field : values == null ? null : values.get(property);
    }

    private void hold(String property, List<Object> held)
    {
        // Every collection a property holds is an Eclipse Collections list: what a getter hands out.
        held = org.finos.legend.pure.platform.java.runtime.PureCollections.mutable(held);
        if (holdInAField(property, held))
        {
            if (values != null)
            {
                values.remove(property);
            }
            return;
        }
        if (values == null)
        {
            values = new LinkedHashMap<>();
        }
        values.put(property, held);
    }

    /**
     * Every value of a property, decoded lazily (empty when absent).
     *
     * <p>Two underscores, because one would put this in the same namespace as
     * the generated setters (`_&lt;property&gt;(value)`): a Pure class with a
     * property named `values` — {@code List} has one — generates
     * {@code _values(Object)}, and {@code ^List(values='ok')} would then bind
     * to this reader instead, which is applicable and more specific for a
     * String. The property was silently never set.</p>
     */
    public final List<Object> __values(String property)
    {
        List<Object> cached = frozen(property);
        if (cached == null)
        {
            List<Object> ofItsClass = classifierOfItsClass(property);
            if (ofItsClass != null)
            {
                return ofItsClass;
            }
            cached = __decoded(property);
            if (cached.isEmpty())
            {
                // Never set: its default value, if the class gives it one, computed for this object on its first
                // read and kept, so every read is the same collection (is.pure). Kept apart from what was set: a
                // copy holds only that, and computes its own (testCopyKeepsDefaultValues).
                List<Object> computed = defaults == null ? null : defaults.get(property);
                if (computed == null)
                {
                    computed = Metadata.defaultValue(this, property);
                    if (computed != null)
                    {
                        computed = org.finos.legend.pure.platform.java.runtime.PureCollections.mutable(computed);
                        if (defaults == null)
                        {
                            defaults = new java.util.HashMap<>();
                        }
                        defaults.put(property, computed);
                    }
                }
                if (computed == null && elementOverride != null)
                {
                    // Not kept: the getter override is asked at each read.
                    List<Object> overridden = Metadata.overriddenValue(this, elementOverride, property);
                    computed = overridden == null ? null : org.finos.legend.pure.platform.java.runtime.PureCollections.mutable(overridden);
                }
                if (computed != null)
                {
                    return computed;
                }
            }
            hold(property, cached);
        }
        return cached;
    }

    /**
     * What this object holds for a property — set, or decoded from its PDB node — without the default a read
     * computes for an unset one (rawEvalProperty).
     */
    public final List<Object> __storedValues(String property)
    {
        List<Object> cached = frozen(property);
        if (cached != null)
        {
            return cached;
        }
        List<Object> ofItsClass = classifierOfItsClass(property);
        if (ofItsClass != null)
        {
            return ofItsClass;
        }
        List<Object> decoded = __decoded(property);
        // Decoded once, as a read keeps it: every read is the same collection (is.pure). An empty one is not kept,
        // so a later read still computes the default.
        if (!decoded.isEmpty())
        {
            hold(property, decoded);
        }
        return decoded;
    }

    /**
     * The classifier of an object built at run time that was given none: the generic type of its class, which the
     * metadata holds. {@code ^X(...)} stores a classifier only when it says more than the class does (type arguments,
     * type variable values), so an object costs nothing for metadata until something reads it. Not kept: the answer
     * is the metadata's own element, the same at every read, and the object stays what was set on it. Null for any
     * other property, an object read from a PDB, or when the metadata cannot answer (none installed, or decoding).
     */
    private List<Object> classifierOfItsClass(String property)
    {
        if (__isBacked() || !"classifierGenericType".equals(property))
        {
            return null;
        }
        Object classifier = Metadata.classifier(_purePath());
        return classifier == null ? null : Lists.fixedSize.of(classifier);
    }

    /** The properties this object holds values for: set, or already decoded from its PDB node. */
    public final java.util.Set<String> _propertyNames()
    {
        java.util.Set<String> names = new java.util.LinkedHashSet<>();
        namesHeldInFields(names);
        if (values != null)
        {
            names.addAll(values.keySet());
        }
        return Collections.unmodifiableSet(names);
    }

    // -- a field's own collection (pure/specification/IN_PLACE_UPDATE_ANALYSIS.md) --------------------------------------------
    // A growable list held as a property's value is referenced by nothing but this object: it was stored updatable in place
    // (UpdatingInPlace) and has not been read since, other than by a read the compiler proved holds the only reference to it
    // (updatableInPlaceValues). Any other read, and a copy, hands out a read-only view of it from then on.

    /** A value the compiler proved updatable in place, being stored: a growable list is kept as this object's own. */
    public record UpdatingInPlace(Object value)
    {
    }

    public static Object updatableInPlace(Object value)
    {
        return new UpdatingInPlace(value);
    }

    public static Object updatableInPlaceIf(Object value, boolean updatableInPlace)
    {
        return updatableInPlace ? new UpdatingInPlace(value) : value;
    }

    /**
     * A property's values, read where the compiler proved the read holds the only reference to them: the object's
     * own list itself, which the reader may change in place. Anything else reads as usual.
     */
    public static MutableList<Object> updatableInPlaceValues(Object object, String property)
    {
        if (object instanceof BuiltObject lazy)
        {
            List<Object> own = lazy.held(property);
            if (own != null && org.finos.legend.pure.platform.java.runtime.PureCollections.isGrowable(own))
            {
                return (MutableList<Object>) own;
            }
            // Not one it holds as its own (a default computed for it, say): read-only.
            List<Object> read = lazy.__values(property);
            return org.finos.legend.pure.platform.java.runtime.PureCollections.isGrowable(read)
                    ? org.finos.legend.pure.platform.java.runtime.PureCollections.stored(read) : (MutableList<Object>) read;
        }
        return null;
    }

    /** What this object holds for a property, its own list from now on read-only (null when nothing is held). */
    private List<Object> frozen(String property)
    {
        List<Object> held = held(property);
        if (held != null && org.finos.legend.pure.platform.java.runtime.PureCollections.isGrowable(held))
        {
            held = org.finos.legend.pure.platform.java.runtime.PureCollections.stored(held);
            hold(property, held);
        }
        return held;
    }

    @Override
    public final void __set(String property, Object value)
    {
        set(property, value);
    }

    /** Set a property: a List is its values, null none, anything else the single value. */
    @SuppressWarnings("unchecked")
    protected final void set(String property, Object value)
    {
        if (value instanceof UpdatingInPlace updatableInPlace)
        {
            if (updatableInPlace.value() instanceof List<?> list && org.finos.legend.pure.platform.java.runtime.PureCollections.isGrowable(list))
            {
                hold(property, (List<Object>) list);
                return;
            }
            value = updatableInPlace.value();
        }
        if ("classifierGenericType".equals(property))
        {
            Metadata.checkClassifier(this, value instanceof List && !((List<?>) value).isEmpty() ? ((List<?>) value).get(0) : value);
        }
        // Shared, not copied: Pure values are immutable, and a copy of a list
        // here means a copy of every byte buffer a node is built over. Held
        // behind a read-only view, so a read of the property is never a list a
        // caller may grow in place (PureCollections.isGrowable) — the caller
        // that set it may still hold the list itself — yet `is` the very list
        // that was stored (PureCollections.StoredList).
        hold(property, value == null ? Lists.fixedSize.empty()
                : value instanceof List<?> list ? org.finos.legend.pure.platform.java.runtime.PureCollections.stored(list)
                : Lists.fixedSize.of(value));
    }

    /** The reverse end of an association, linked by the construction that made this object (PureNew.link). */
    @Override
    public final void __link(String property, boolean many, Object other)
    {
        if (many)
        {
            add(property, other);
        }
        else
        {
            set(property, other);
        }
    }

    /** Append to a property: the current values, then {@code value}'s. */
    protected final void add(String property, Object value)
    {
        MutableList<Object> all = Lists.mutable.withAll(__values(property));
        if (value instanceof List<?> list)
        {
            all.addAll(list);
        }
        else if (value != null)
        {
            all.add(value);
        }
        hold(property, all.asUnmodifiable());
    }

    /**
     * This object, about to be changed by a copy expression that holds its only reference
     * (pure/specification/IN_PLACE_UPDATE_ANALYSIS.md): made what a copy would be — the defaults it kept dropped, since a copy
     * computes its own from its own values.
     */
    public final BuiltObject __reusedForCopy()
    {
        defaults = null;
        return this;
    }

    /** {@link #__reusedForCopy} on a value typed by its class's interface, as the translated code holds it. */
    /**
     * A copy with several keys changing its source itself: {@code keys}, every key value, computed before any is set
     * (as a copy would), then set on the object by {@code set}.
     */
    public static Object reuse(Object object, java.util.function.BiFunction<Object, Object[], Object> set, Object... keys)
    {
        return set.apply(reusedForCopy(object), keys);
    }

    public static Object reusedForCopy(Object object)
    {
        return object instanceof BuiltObject lazy ? lazy.__reusedForCopy() : object;
    }

    /** A shallow copy into {@code target}: same backing node, same values so far. */
    protected final <T extends BuiltObject> T copyInto(T target)
    {
        BuiltObject copy = target;
        __copyBackingInto(copy);
        // A list this object updatable in place is now held by two: both read it as a view from now on. What is
        // not in a field first: making one read-only can move it to its field.
        if (values != null)
        {
            for (String property : new java.util.ArrayList<>(values.keySet()))
            {
                frozen(property);
            }
        }
        copy.elementOverride = elementOverride;
        copy.classifierGenericType = classifierGenericType;
        copy.sourceInformation = sourceInformation;
        __copyFieldsInto(copy);
        copy.values = values == null || values.isEmpty() ? null : new LinkedHashMap<>(values);
        if (this instanceof org.finos.legend.pure.m3.platform.pure.metamodel.function.LambdaFunction)
        {
            PureLambda.capturing(copy, PureLambda.capturesOf(this));
        }
        return target;
    }

    protected final Object one(String property)
    {
        List<Object> all = __values(property);
        return all.isEmpty() ? null : all.get(0);
    }

    @SuppressWarnings("unchecked")
    protected final <T> MutableList<T> many(String property)
    {
        return (MutableList<T>) (List<?>) __values(property);
    }

    /**
     * The pointer-access contract (feature_pointerAccess.pure): a
     * {@code TempCompilerPointer} carries only the path of the element it stands
     * in for, so reading a slot it merely inherits from that element means a
     * consumer read through a pointer the resolution pass should have replaced.
     * The unset slot would come back empty and read like a real answer, so the
     * read throws instead — as it does on every other host (Truffle's
     * {@code PureDynamicObject.isPointerNativeSlot}, the JavaScript runtime's
     * {@code __guardPointer}, bootstrap's {@code PointerAccessGuard}).
     *
     * <p>Only the generated getters of a pointer class call this — the translator
     * emits the call for that package alone — so property reads on the ~4000
     * other generated classes pay nothing. The runtime's own raw reads
     * ({@link #__values}, and {@code PointerGraph} and {@code Metadata} through
     * it) bypass it entirely, which is what lets a pointer be resolved at all.</p>
     */
    protected final void checkPointerAccess(String property)
    {
        // `path` is a pointer's whole content and `element` the property name a
        // PropertyPointer adds, while classifierGenericType and generalizations
        // are what every dispatch (match, genericType, subtypeOf) reads on every
        // value, a pointer included. The same list Truffle and JavaScript keep;
        // holding it here rather than in the translator keeps one copy of it.
        if ("path".equals(property) || "element".equals(property)
                || "classifierGenericType".equals(property) || "generalizations".equals(property))
        {
            return;
        }
        throw new IllegalStateException("Unresolved pointer access: " + _purePath() + "." + property
                + " — pointer reached a non-pointer-native slot read. compile() should resolve every pointer"
                + " via resolveAndReturnGraph before returning; check whether a producer skipped the boundary");
    }

    @Override
    public String toString()
    {
        Object name = one("name");
        return "<" + (name == null ? "" : name + " ") + "instanceOf " + _purePath() + ">";
    }
}
