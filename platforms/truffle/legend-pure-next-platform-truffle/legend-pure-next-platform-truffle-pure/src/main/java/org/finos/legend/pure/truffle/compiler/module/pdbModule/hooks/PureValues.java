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


package org.finos.legend.pure.truffle.compiler.module.pdbModule.hooks;

/**
 * Value normalisation as the Pure language sees values, for the generated PDB
 * reader.
 *
 * <p>The translator generates a class of this name for each host. Truffle's is
 * written out rather than generated for ONE reason: the generated `captures`
 * wraps each captured value in `platform::pure::functions::collection::ListImpl`,
 * which would drag the collection metamodel into Truffle's generated set for no
 * benefit — Truffle's {@link org.finos.legend.pure.truffle.compiler.module.pdbModule.hooks.PureLambda}
 * discards captures, because every lambda in the reader is consumed by the
 * translated code itself. Every other method is a faithful copy; keep them in
 * step with `pureValuesHelperClass` in translation.pure.</p>
 */
public class PureValues
{
    public static Object norm(Object v)
    {
        if (v == null) { return java.util.Collections.emptyList(); }
        return v instanceof java.util.List && ((java.util.List<?>) v).size() == 1 ? ((java.util.List<?>) v).get(0) : v;
    }

    public static boolean equal(Object a, Object b)
    {
        Object x = norm(a), y = norm(b);
        if (x instanceof Double && y instanceof Double && ((Double) x) == 0.0 && ((Double) y) == 0.0) { return true; }
        if (same(x, y)) { return true; }
        if (x instanceof byte[] && y instanceof byte[]) { return java.util.Arrays.equals((byte[]) x, (byte[]) y); }
        return java.util.Objects.equals(x, y);
    }

    /** Captured values by name. Unwrapped — see the class note. */
    public static java.util.Map captures(java.util.List namesAndValues)
    {
        java.util.LinkedHashMap<Object, Object> captures = new java.util.LinkedHashMap<>();
        for (int i = 0; i + 1 < namesAndValues.size(); i += 2)
        {
            captures.put(namesAndValues.get(i), list(namesAndValues.get(i + 1)));
        }
        return captures;
    }

    /**
     * A value or {@code null} as the collection of none or one that a {@code [0..1]} is. For what is KNOWN to be a
     * value or null (a getter of an optional property, {@code getFirst()}): only the null is looked at.
     */
    public static org.eclipse.collections.api.list.MutableList optional(Object value)
    {
        // A FastList, as every other held collection is: a second list class here was measured to slow UNRELATED
        // code down (a fold over a range, 2x) — the JIT no longer sees one implementation behind the interface.
        return value == null ? org.eclipse.collections.impl.list.mutable.FastList.newList(0) : org.eclipse.collections.impl.list.mutable.FastList.newListWith(value);
    }

    /** A fresh list of ONE value: a {@code [1]} is a value, never null and never a collection, so nothing is looked at. */
    public static org.eclipse.collections.api.list.MutableList listOf(Object value)
    {
        return org.eclipse.collections.impl.list.mutable.FastList.newListWith(value);
    }

    /** {@code toOne} of a value or {@code null} (a {@code [0..1]} read straight from where it is held): none is an error. */
    public static Object toOneValue(Object value)
    {
        if (value == null)
        {
            throw new RuntimeException("toOne expected exactly 1 element, got 0");
        }
        return value;
    }

    /**
     * A collection as a list: what an expression of many values is seen as where a list is needed. It is one already,
     * or a lazy one, read into one. Its multiplicity said it is a collection: no null, no lone value, to look for.
     */
    public static org.eclipse.collections.api.list.MutableList asList(org.eclipse.collections.api.RichIterable<?> values)
    {
        return values instanceof org.eclipse.collections.api.list.MutableList ? (org.eclipse.collections.api.list.MutableList) values : values.toList();
    }

    /** A Pure count as the {@code int} a collection takes: none below zero, all above what an int holds. */
    public static int count(long n)
    {
        return (int) Math.min(Math.max(0L, n), Integer.MAX_VALUE);
    }

    /**
     * A value as a held collection, an Eclipse Collections MutableList (what every Pure collection is in translated
     * code, whose type for one is RichIterable): a list is itself, a list the JDK made is viewed as one, a
     * collection computed as it is read gives its values, one value is a list of it, and absence an empty list.
     */
    public static org.eclipse.collections.api.list.MutableList list(Object v)
    {
        if (v == null) { return org.eclipse.collections.api.factory.Lists.fixedSize.empty(); }
        if (v instanceof org.eclipse.collections.api.list.MutableList) { return (org.eclipse.collections.api.list.MutableList) v; }
        if (v instanceof java.util.List) { return org.eclipse.collections.impl.list.mutable.ListAdapter.adapt((java.util.List) v); }
        if (v instanceof org.eclipse.collections.api.LazyIterable || v instanceof org.eclipse.collections.api.list.ImmutableList) { return ((org.eclipse.collections.api.RichIterable) v).toList(); }
        return org.eclipse.collections.api.factory.Lists.fixedSize.of(v);
    }

    public static Object one(Object v)
    {
        if (!(v instanceof java.util.List)) { return v; }
        java.util.List<?> l = (java.util.List<?>) v;
        return l.isEmpty() ? null : l.get(0);
    }

    /**
     * Pure's toOne on a value the translator knows is many-valued: a CHECK, as on every backend —
     * {@code []->toOne()} and {@code [1,2]->toOne()} fail rather than yield nothing or the first element.
     * The translator calls it as {@code PureValues.toOne} on whichever host's PureValues it targets.
     */
    public static Object toOne(Object v)
    {
        if (!(v instanceof java.util.List))
        {
            return v;
        }
        java.util.List<?> l = (java.util.List<?>) v;
        if (l.size() != 1)
        {
            throw new RuntimeException("toOne expected exactly 1 element, got " + l.size());
        }
        return l.get(0);
    }

    /**
     * {@code cast(value, @T)}: every value must be a {@code type}, else {@code Cast exception: <its type> cannot be
     * cast to <name>}, its type named as Pure names it — as the Java platform's runtime library does.
     */
    public static Object checkedCast(Object value, Class<?> type, String name)
    {
        for (Object v : list(value))
        {
            if (v != null && !type.isInstance(v))
            {
                throw new RuntimeException("Cast exception: " + pureTypeName(v) + " cannot be cast to " + name);
            }
        }
        return value;
    }

    private static String pureTypeName(Object v)
    {
        if (v instanceof byte[])
        {
            return "Binary";
        }
        if (v instanceof Long)
        {
            return "Integer";
        }
        if (v instanceof Double)
        {
            return "Float";
        }
        if (v instanceof java.math.BigDecimal)
        {
            return "Decimal";
        }
        if (v.getClass().getSimpleName().equals("PureDate"))
        {
            return v.toString().contains("T") ? "DateTime" : v.toString().length() >= 10 ? "StrictDate" : "Date";
        }
        return v.getClass().getSimpleName();
    }

    public static boolean same(Object a, Object b)
    {
        Object x = norm(a), y = norm(b);
        Object ea = org.finos.legend.pure.truffle.compiler.module.pdbModule.hooks.PureLambda.elementOf(x);
        Object eb = org.finos.legend.pure.truffle.compiler.module.pdbModule.hooks.PureLambda.elementOf(y);
        return (ea == null ? x : ea) == (eb == null ? y : eb);
    }

    /** The order of two values typed Number, by what they hold (a double holds an Integer to 53 bits only). */
    public static int compareNumbers(Number a, Number b)
    {
        if (a instanceof Long x && b instanceof Long y)
        {
            return Long.compare(x, y);
        }
        return a instanceof java.math.BigDecimal || b instanceof java.math.BigDecimal
                ? new java.math.BigDecimal(a.toString()).compareTo(new java.math.BigDecimal(b.toString()))
                : Double.compare(a.doubleValue(), b.doubleValue());
    }

    public static Object negate(Object v)
    {
        if (v instanceof Long) { return -((Long) v); }
        if (v instanceof Double) { return -((Double) v); }
        if (v instanceof java.math.BigDecimal) { return ((java.math.BigDecimal) v).negate(); }
        if (v instanceof Number) { return -((Number) v).doubleValue(); }
        throw new RuntimeException("Cannot negate " + (v == null ? "[]" : v.getClass().getName()));
    }
}
