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

package org.finos.legend.pure.platform.java.runtime;

import org.finos.legend.pure.m3.platform.pure.functions.collection.ListImpl;
import org.finos.legend.pure.m3.platform.pure.metamodel.valuespecification.AtomicValue;
import org.finos.legend.pure.platform.java.compiler.module.pdbModule.PureLambda;

import org.eclipse.collections.api.LazyIterable;
import org.eclipse.collections.api.RichIterable;
import org.eclipse.collections.api.list.ImmutableList;
import org.eclipse.collections.api.list.MutableList;
import org.eclipse.collections.impl.list.mutable.FastList;

import java.math.BigDecimal;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * How translated code reads Pure values: one value or several (a {@code [*]} is a List, a {@code [1]} the value
 * itself, {@code []} null or an empty List), and Pure equality over them.
 */
public final class PureValues
{
    private PureValues()
    {
    }

    /** A one-element list as its element, absence as the empty list. */
    public static Object norm(Object v)
    {
        if (v == null)
        {
            return FastList.newList(0);
        }
        return v instanceof List && ((List<?>) v).size() == 1 ? ((List<?>) v).get(0) : v;
    }

    /**
     * Whether {@code value} is, by Pure equality ({@link #equal}), one of {@code values}: what {@code removeAll}
     * rejects with — so an {@code <<equality.Key>>} class matches a freshly built instance by its keys, as
     * bootstrap's CollectionNatives and Truffle's RemoveAllNode do.
     */
    public static boolean isIn(Object value, Object values)
    {
        return ((MutableList<Object>) values).anySatisfyWith(PureValues::equal, value);
    }

    public static boolean equal(Object a, Object b)
    {
        // An AtomicValue is itself, never the literal it holds: a read that should give the value gives the value.
        Object x = norm(a);
        Object y = norm(b);
        // Pure has one zero: Double.equals tells -0.0 from 0.0, and `%-000.000` parses to a negative zero that
        // must still equal the literal 0.0.
        if (x instanceof Double && y instanceof Double && ((Double) x) == 0.0 && ((Double) y) == 0.0)
        {
            return true;
        }
        // Two Decimals are equal by value: `3.0d` and `3.00d` differ by their scale only, which BigDecimal.equals
        // tells apart.
        if (x instanceof java.math.BigDecimal && y instanceof java.math.BigDecimal)
        {
            return ((java.math.BigDecimal) x).compareTo((java.math.BigDecimal) y) == 0;
        }
        // A function reference and the element it names are one Pure element.
        if (same(x, y))
        {
            return true;
        }
        // A Binary is a host byte[], whose natural equals() is identity. Pure equality on a primitive is by
        // VALUE, so compare contents.
        if (x instanceof byte[] && y instanceof byte[])
        {
            return Arrays.equals((byte[]) x, (byte[]) y);
        }
        return Objects.equals(x, y);
    }

    /** A lambda's captured variables, from alternating names and values: each value as a Pure List. */
    public static Map<Object, Object> captures(List<?> namesAndValues)
    {
        Map<Object, Object> captures = new LinkedHashMap<>();
        for (int i = 0; i + 1 < namesAndValues.size(); i += 2)
        {
            captures.put(namesAndValues.get(i), new ListImpl()._values(list(namesAndValues.get(i + 1))));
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
     * A value as a held collection, an Eclipse Collections MutableList: a list is itself (not copied — it may be shared, so a caller must not mutate it unless
     * {@link PureCollections#isGrowable} and the compiler said it is updatable in place), one value a fresh list of it, and
     * absence a fresh empty list.
     */
    public static MutableList list(Object v)
    {
        if (v == null)
        {
            return FastList.newList(0);
        }
        // One value, the common case, is settled by one test: every collection is an Iterable.
        if (!(v instanceof Iterable))
        {
            return FastList.newListWith(v);
        }
        if (v instanceof MutableList)
        {
            return (MutableList) v;
        }
        if (v instanceof List)
        {
            return PureCollections.mutable((List<?>) v);
        }
        // A collection that is not held: one computed as it is read (a lazy iterable), or an immutable list.
        if (v instanceof LazyIterable || v instanceof ImmutableList)
        {
            return ((RichIterable) v).toList();
        }
        return FastList.newListWith(v);
    }

    /**
     * Arguments on their way into translated code from the host: a list the JDK made is viewed as the Eclipse
     * Collections list a Pure collection is there (a RichIterable parameter would refuse it). The same array when
     * there is nothing to change.
     */
    public static Object[] entering(Object[] args)
    {
        Object[] out = args;
        for (int i = 0; i < args.length; i++)
        {
            if (args[i] instanceof List && !(args[i] instanceof RichIterable))
            {
                out = out == args ? args.clone() : out;
                out[i] = PureCollections.mutable((List<?>) args[i]);
            }
        }
        return out;
    }

    public static Object one(Object v)
    {
        if (!(v instanceof List))
        {
            return v;
        }
        List<?> l = (List<?>) v;
        return l.isEmpty() ? null : l.get(0);
    }

    /**
     * {@code toOne}, which is {@link #one} with Pure's contract enforced: NOT exactly one value is an error, not
     * a silent first-element read. Same message and exception as bootstrap's CollectionNatives, Truffle's
     * ToOneNode and the JS runtime, so the text is identical on all four backends.
     */
    public static Object toOne(Object v)
    {
        if (!(v instanceof List))
        {
            return v;
        }
        List<?> l = (List<?>) v;
        if (l.size() != 1)
        {
            throw new RuntimeException("toOne expected exactly 1 element, got " + l.size());
        }
        return l.get(0);
    }

    /** `value`, when it has as many values as the cast asks for (`cast(@Integer|1)`); no upper bound is -1. */
    public static <T> T checkedCount(T value, long lower, long upper)
    {
        int count = list(value).size();
        if (count < lower || (upper >= 0 && count > upper))
        {
            throw new RuntimeException("Cast exception: multiplicity violation — value count " + count + " does not fit [" + lower + ".." + (upper < 0 ? "*" : upper) + "]");
        }
        return value;
    }

    /** `cast(@T|m)`, m standing for the count of {@code witness}. */
    public static <T> T checkedCountOf(T value, Object witness)
    {
        long count = list(witness).size();
        return checkedCount(value, count, count);
    }

    /**
     * {@code cast(value, @T)}: every value must be a {@code type}, else {@code Cast exception: <its type> cannot be
     * cast to <name>}, its type named as Pure names it.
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
        if (v instanceof BigDecimal)
        {
            return "Decimal";
        }
        if (PureDate.is(v, "StrictTime"))
        {
            return "StrictTime";
        }
        if (v instanceof PureDate)
        {
            return v.toString().contains("T") ? "DateTime" : v.toString().length() >= 10 ? "StrictDate" : "Date";
        }
        return v.getClass().getSimpleName();
    }

    /** Identity — with a function reference standing for the element it names. */
    public static boolean same(Object a, Object b)
    {
        Object x = identityOf(a);
        Object y = identityOf(b);
        if (x == NO_VALUES || y == NO_VALUES)
        {
            return x == y;
        }
        Object ea = PureLambda.elementOf(x);
        Object eb = PureLambda.elementOf(y);
        Object u = ea == null ? x : ea;
        Object v = eb == null ? y : eb;
        // A primitive is its value: two boxes of one number are the same number.
        return u == v || (u instanceof Number || u instanceof String || u instanceof Boolean) && u.getClass() == v.getClass() && u.equals(v);
    }

    /** {@code identityHash(v)}: equal for the values that are the {@link #same}. */
    public static long identityHash(Object v)
    {
        Object x = identityOf(v);
        Object element = PureLambda.elementOf(x);
        Object u = element == null ? x : element;
        return u instanceof Number || u instanceof String || u instanceof Boolean ? u.hashCode() : System.identityHashCode(u);
    }

    private static final Object NO_VALUES = new Object();

    /**
     * What {@code is} compares a value by: nothing for an empty collection (every empty collection is the same), the
     * element of a collection of one, the collection itself otherwise — seen through the read-only view a stored list
     * is handed out as, so a property read is the collection that was stored.
     */
    private static Object identityOf(Object v)
    {
        if (v == null)
        {
            return NO_VALUES;
        }
        if (v instanceof List<?> list)
        {
            if (list.isEmpty())
            {
                return NO_VALUES;
            }
            return list.size() == 1 ? identityOf(list.get(0)) : PureCollections.storedList(list);
        }
        return v;
    }

    /**
     * `a + b`, `a - b`, `a * b`, `a % b` on two values typed Number, by what they hold: two Integers give an Integer, a Decimal
     * makes it a Decimal, anything else a Float, as on every host. Java has no operator for two Numbers; the
     * translator calls these only then (primitiveInfix), concrete operands keeping their own operator.
     */
    public static Number plus(Number a, Number b)
    {
        return arithmetic(a, b, (x, y) -> x + y, (x, y) -> x + y, BigDecimal::add);
    }

    public static Number minus(Number a, Number b)
    {
        return arithmetic(a, b, (x, y) -> x - y, (x, y) -> x - y, BigDecimal::subtract);
    }

    public static Number times(Number a, Number b)
    {
        return arithmetic(a, b, (x, y) -> x * y, (x, y) -> x * y, BigDecimal::multiply);
    }

    public static Number rem(Number a, Number b)
    {
        nonZero(a, b);
        return arithmetic(a, b, (x, y) -> x % y, (x, y) -> x % y, BigDecimal::remainder);
    }

    public static long rem(long a, long b)
    {
        return a % (b == 0 ? nonZero(a, b) : b);
    }

    public static double rem(long a, double b)
    {
        return a % (b == 0 ? nonZero(a, b) : b);
    }

    public static double rem(double a, double b)
    {
        return a % (b == 0 ? nonZero(a, b) : b);
    }

    public static BigDecimal rem(BigDecimal a, BigDecimal b)
    {
        return a.remainder(nonZero(a, b));
    }

    /** `mod`: never negative, whatever the signs. */
    public static long mod(long a, long b)
    {
        long rem = rem(a, b);
        return rem < 0 ? rem + Math.abs(b) : rem;
    }

    /** `divide` to a scale, rounded HALF_UP. */
    public static BigDecimal divide(BigDecimal a, BigDecimal b, long scale)
    {
        return a.divide(nonZero(a, b), (int) scale, java.math.RoundingMode.HALF_UP);
    }

    /** The divisor, when it is not zero: only a Float has a result for that. */
    private static <T extends Number> T nonZero(Number dividend, T divisor)
    {
        if (divisor instanceof BigDecimal d ? d.signum() == 0 : divisor.doubleValue() == 0)
        {
            throw new ArithmeticException("Cannot divide " + PureStrings.toString(dividend) + " by zero");
        }
        return divisor;
    }

    /**
     * The order of two values typed Number, by what they hold: two Integers as such (a double holds one to 53 bits
     * only), a Decimal exactly, anything else as a Float.
     */
    public static int compareNumbers(Number a, Number b)
    {
        if (a instanceof Long x && b instanceof Long y)
        {
            return Long.compare(x, y);
        }
        return a instanceof BigDecimal || b instanceof BigDecimal
                ? new BigDecimal(a.toString()).compareTo(new BigDecimal(b.toString()))
                : Double.compare(a.doubleValue(), b.doubleValue());
    }

    private static Number arithmetic(Number a, Number b, java.util.function.LongBinaryOperator integer,
                                     java.util.function.DoubleBinaryOperator floating, java.util.function.BinaryOperator<BigDecimal> decimal)
    {
        if (a instanceof Long x && b instanceof Long y)
        {
            return integer.applyAsLong(x, y);
        }
        if (a instanceof BigDecimal || b instanceof BigDecimal)
        {
            return decimal.apply(new BigDecimal(a.toString()), new BigDecimal(b.toString()));
        }
        return floating.applyAsDouble(a.doubleValue(), b.doubleValue());
    }

    /**
     * Java has no unary minus for Number: {@code -n} where n is a function parameter typed Number (Pure's minus
     * accepts any). Each kind keeps its own, so negating an Integer is an Integer.
     */
    public static Object negate(Object v)
    {
        if (v instanceof Long)
        {
            return -((Long) v);
        }
        if (v instanceof Double)
        {
            return -((Double) v);
        }
        if (v instanceof BigDecimal)
        {
            return ((BigDecimal) v).negate();
        }
        if (v instanceof Number)
        {
            return -((Number) v).doubleValue();
        }
        throw new RuntimeException("Cannot negate " + (v == null ? "[]" : v.getClass().getName()));
    }

    /** A call of a native this platform has no implementation of: it fails when it is made. */
    public static Object notImplemented(String why)
    {
        throw new UnsupportedOperationException(why);
    }
}
