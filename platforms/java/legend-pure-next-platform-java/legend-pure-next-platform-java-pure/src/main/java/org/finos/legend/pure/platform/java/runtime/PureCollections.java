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

import org.eclipse.collections.api.RichIterable;
import org.eclipse.collections.api.list.MutableList;
import org.eclipse.collections.impl.list.Interval;
import org.eclipse.collections.impl.list.mutable.FastList;
import org.eclipse.collections.impl.list.mutable.ListAdapter;
import org.eclipse.collections.impl.set.mutable.UnifiedSet;
import org.eclipse.collections.impl.utility.ListIterate;
import org.finos.legend.pure.m3.platform.pure.functions.collection.ListImpl;
import org.finos.legend.pure.m3.platform.pure.functions.collection.PairImpl;
import org.finos.legend.pure.m3.platform.pure.metamodel.type.Enum;

import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * Pure's collection functions over the Java Lists translated code holds a {@code [*]} in. A result that is a new
 * collection is a fresh Eclipse Collections {@link FastList} that nothing else references — never a
 * {@code subList} view (Pure-side equality unwraps standard collections but does not recognise SubList views),
 * never a shared or immutable singleton. That is what lets a caller the compiler marks {@code updatable in place} grow the
 * result in place (see {@link #isGrowable}).
 */
@SuppressWarnings({"rawtypes", "unchecked"})
public final class PureCollections
{
    private PureCollections()
    {
    }

    /** {@code toOne(values, message)}: the only value, or an error with {@code message}, evaluated only then. */
    public static Object toOne(RichIterable<?> values, Supplier<?> message)
    {
        // Two values are enough to know there is not exactly one: a lazy source is read no further.
        MutableList<?> firstTwo = values.asLazy().take(2).toList();
        if (firstTwo.size() != 1)
        {
            throw new RuntimeException(String.valueOf(message.get()));
        }
        return firstTwo.get(0);
    }

    /**
     * {@code toOneMany(values[, message])}: the values, or an error when there are none — with {@code message},
     * evaluated only then, else as the other platforms word it.
     */
    public static MutableList toOneMany(RichIterable<?> values, Supplier<?> message)
    {
        MutableList all = PureValues.list(values);
        if (all.isEmpty())
        {
            throw new RuntimeException(message == null ? "toOneMany expected at least 1 element, got 0" : String.valueOf(message.get()));
        }
        return all;
    }

    /**
     * The order {@code sort} uses without a comparator. Mixed numbers compare by value: Pure sorts [342, 5.0, -2.0]
     * numerically, where Long.compareTo(Double) would throw ClassCastException. Other values of different classes
     * order by class name first, as on the Truffle runtime (['aaa', 2] sorts without failing). Values of an
     * enumeration order by name.
     */
    public static Comparator naturalOrder()
    {
        return (a, b) ->
        {
            if (a instanceof Number && b instanceof Number && !(a instanceof Long && b instanceof Long))
            {
                return Double.compare(((Number) a).doubleValue(), ((Number) b).doubleValue());
            }
            if (a instanceof Enum x && b instanceof Enum y)
            {
                return x.name().compareTo(y.name());
            }
            if (a.getClass() != b.getClass() && !(a instanceof Number && b instanceof Number))
            {
                return a.getClass().getName().compareTo(b.getClass().getName());
            }
            return ((Comparable) a).compareTo(b);
        };
    }

    /**
     * The order the native {@code sort(col, key, comp)} sorts by: {@code key} and {@code comp} are each
     * {@code [0..1]} — a function, or none (null, or the empty list a {@code [0..1]} value holds when empty).
     * Without {@code comp}, natural order; with {@code key}, the values compare by their keys.
     */
    public static Comparator ordering(Object key, Object comp)
    {
        Object k = one(key);
        Object c = one(comp);
        Comparator order = c == null
                ? naturalOrder()
                : (x, y) -> Long.signum(((Number) ((BiFunction) c).apply(x, y)).longValue());
        return k == null ? order : Comparator.comparing((Function) k, order);
    }

    /** A {@code [0..1]} value: itself, or null when it holds none. */
    private static Object one(Object value)
    {
        return value instanceof List<?> list ? (list.isEmpty() ? null : list.get(0)) : value;
    }

    /** {@code compare(a, b)}: -1, 0 or 1, in the order {@code sort} uses. */
    public static long compare(Object a, Object b)
    {
        return Integer.signum(naturalOrder().compare(a, b));
    }

    /** {@code init}: everything except the last element; empty stays empty. */
    public static MutableList init(RichIterable<?> values)
    {
        MutableList<Object> all = PureValues.list(values);
        return all.isEmpty() ? FastList.newList() : all.take(all.size() - 1);
    }

    /**
     * {@code firstNonEmpty(thunks)}: the first non-empty result of the 0-argument suppliers, or empty if all
     * are. Null and an empty collection are empty; a scalar is always a value.
     */
    public static MutableList firstNonEmpty(RichIterable<?> thunks)
    {
        // Lazy: a thunk after the first that gives a value is never called.
        return PureValues.list(((RichIterable<Object>) thunks).asLazy()
                .collect(thunk -> ((Supplier<?>) thunk).get())
                .detect(r -> r != null && !(r instanceof Collection && ((Collection<?>) r).isEmpty())));
    }

    /** {@code range(end)}: 0 to {@code end}, exclusive. */
    public static MutableList range(long end)
    {
        return range(0L, end, 1L);
    }

    /** {@code range(start, end)}. */
    public static MutableList range(long start, long end)
    {
        return range(start, end, 1L);
    }

    /** {@code range(start, end, step)}: towards {@code end}, exclusive, by {@code step}; a negative step counts down. */
    public static MutableList range(long start, long end, long step)
    {
        if (step == 0L)
        {
            throw new IllegalArgumentException("range step must not be 0");
        }
        // Computed when read, not built (PureRange).
        return new PureRange(start, end, step);
    }

    /** What {@code zip} gives for one pair of values: a Pure Pair. A Pair prints `<1, a>`. */
    public static Object pair(Object pair)
    {
        org.eclipse.collections.api.tuple.Pair<?, ?> p = (org.eclipse.collections.api.tuple.Pair<?, ?>) pair;
        return new PairImpl()._first(p.getOne())._second(p.getTwo());
    }

    /** {@code groupBy(collection, key)}: each key to the Pure List of the elements with that key, in encounter order. */
    public static Map groupBy(RichIterable<?> values, Function key)
    {
        Map<Object, MutableList<Object>> groups = new LinkedHashMap<>();
        ((RichIterable<Object>) values).each(v -> groups.computeIfAbsent(key.apply(v), k -> FastList.newList()).add(v));
        Map<Object, Object> out = new LinkedHashMap<>();
        groups.forEach((k, group) -> out.put(k, new ListImpl()._values(group)));
        return out;
    }

    /** {@code contains(col, value, comparator)}: some element for which comparator(value, element) holds. */
    public static boolean contains(RichIterable<?> values, Object value, BiFunction comparator)
    {
        return ((RichIterable<Object>) values).anySatisfy(v -> (Boolean) comparator.apply(value, v));
    }

    /**
     * {@code removeDuplicates(col[, key][, eql])}: a value is dropped when its key (the value itself without
     * {@code key}) equals the key of one already kept — by {@code eql(keptKey, key)} when given, else
     * Objects.equals. Order preserved.
     */
    public static MutableList removeDuplicates(RichIterable<?> values, Function key, BiFunction eql)
    {
        // Without `eql` the keys are compared by equals: a hashed set, where a scan of the kept keys is quadratic.
        java.util.Set<Object> hashed = UnifiedSet.newSet();
        MutableList<Object> keys = FastList.newList();
        return ((RichIterable<Object>) values).select(v ->
        {
            Object k = key == null ? v : key.apply(v);
            return eql == null ? hashed.add(k) : !seen(keys, k, eql) && keys.add(k);
        }, FastList.newList());
    }

    private static boolean seen(MutableList<Object> keys, Object k, BiFunction eql)
    {
        return keys.anySatisfy(kept -> (Boolean) eql.apply(kept, k));
    }

    /** {@code add(set, val)}: a fresh list, {@code values} then {@code value}. */
    public static MutableList add(RichIterable<?> values, Object value)
    {
        MutableList<Object> out = FastList.newList((Iterable<Object>) values);
        out.add(value);
        return out;
    }

    /** {@code add(set, offset, val)}: a fresh list with {@code value} inserted at {@code offset}. */
    public static MutableList add(RichIterable<?> values, long offset, Object value)
    {
        MutableList<Object> out = FastList.newList((Iterable<Object>) values);
        out.add((int) offset, value);
        return out;
    }

    /** {@code concatenate(a, b)}: a fresh list, {@code a}'s values then {@code b}'s. */
    public static MutableList concatenate(RichIterable<?> a, RichIterable<?> b)
    {
        MutableList<Object> out = FastList.newList((Iterable<Object>) a);
        out.addAllIterable(b);
        return out;
    }

    /** {@code reverse(coll)}: a fresh list in reverse order. */
    public static MutableList reverse(RichIterable<?> values)
    {
        return FastList.newList((Iterable<Object>) values).reverseThis();
    }

    /**
     * {@code add(set, val)} where the compiler marked {@code set} updatable in place (IN_PLACE_UPDATE_ANALYSIS.md): appended in
     * place when it is a list this runtime allocated, else copied as {@link #add(List, Object)}.
     */
    public static MutableList addInPlace(RichIterable<?> values, Object value)
    {
        if (values instanceof FastList)
        {
            ((FastList<Object>) values).add(value);
            return (MutableList) values;
        }
        return add(values, value);
    }

    /** {@code add(set, offset, val)} on an updatable in place {@code set}: in place when growable, else copied. */
    public static MutableList addInPlace(RichIterable<?> values, long offset, Object value)
    {
        if (values instanceof FastList)
        {
            ((FastList<Object>) values).add((int) offset, value);
            return (MutableList) values;
        }
        return add(values, offset, value);
    }

    /** {@code concatenate(a, b)} on an updatable in place {@code a}: {@code b} appended in place when growable, else copied. */
    public static MutableList concatenateInPlace(RichIterable<?> a, RichIterable<?> b)
    {
        if (a instanceof FastList)
        {
            ((FastList<Object>) a).addAllIterable(b);
            return (MutableList) a;
        }
        return concatenate(a, b);
    }

    /** {@code reverse(coll)} on an updatable in place {@code coll}: reversed in place when growable, else copied. */
    public static MutableList reverseInPlace(RichIterable<?> values)
    {
        if (values instanceof FastList<?> list)
        {
            return list.reverseThis();
        }
        return reverse(values);
    }

    /** {@code add(set, val)} on a {@code set} updatable in place when {@code updatable in place}: in place when also growable, else copied. */
    public static MutableList addIfUpdatableInPlace(RichIterable<?> values, Object value, boolean updatableInPlace)
    {
        return updatableInPlace ? addInPlace(values, value) : add(values, value);
    }

    /** {@code add(set, offset, val)} on a {@code set} updatable in place when {@code updatable in place}. */
    public static MutableList addIfUpdatableInPlace(RichIterable<?> values, long offset, Object value, boolean updatableInPlace)
    {
        return updatableInPlace ? addInPlace(values, offset, value) : add(values, offset, value);
    }

    /** {@code concatenate(a, b)} on an {@code a} updatable in place when {@code updatable in place}. */
    public static MutableList concatenateIfUpdatableInPlace(RichIterable<?> a, RichIterable<?> b, boolean updatableInPlace)
    {
        return updatableInPlace ? concatenateInPlace(a, b) : concatenate(a, b);
    }

    /** {@code reverse(coll)} on a {@code coll} updatable in place when {@code updatable in place}. */
    public static MutableList reverseIfUpdatableInPlace(RichIterable<?> values, boolean updatableInPlace)
    {
        return updatableInPlace ? reverseInPlace(values) : reverse(values);
    }

    private static List asList(Object value)
    {
        return PureValues.list(value);
    }

    /** What a lazy {@code let} holds when it is read more than once, or other than as a source ({@link PureLazyOnce}). */
    public static RichIterable lazyOnce(RichIterable<?> lazy)
    {
        return new PureLazyOnce<>((RichIterable<Object>) lazy);
    }

    /** A lazy {@code let} read as a value: the whole of it, as the list it stands for. */
    public static MutableList forced(RichIterable<?> lazy)
    {
        return PureValues.list(lazy);
    }

    /**
     * A list a caller may grow in place: one this runtime allocated ({@link FastList}). Everything else — a PDB
     * value, a value read off an instance (an unmodifiable view), an EC fixed-size or immutable list, a JDK list
     * from outside — is never mutated; an in-place operation copies it instead.
     */
    /**
     * The read-only view a stored list is handed out as (a property's value): reads only, so a read of a property is
     * never a list a caller may grow in place (it is not {@link #isGrowable}), and the list it views is the collection
     * that was stored — what {@code is} compares ({@link #storedList}).
     */
    public static final class StoredList<T> extends PureReadOnlyList<T>
    {
        private final List<T> list;

        private StoredList(List<T> list)
        {
            this.list = list;
        }

        @Override
        public T get(int index)
        {
            return list.get(index);
        }

        @Override
        public int size()
        {
            return list.size();
        }
    }

    /** {@code list} held read-only as a property's value (see {@link StoredList}). */
    @SuppressWarnings("unchecked")
    public static <T> MutableList<T> stored(List<? extends T> list)
    {
        return list instanceof StoredList ? (MutableList<T>) list : new StoredList<>((List<T>) list);
    }

    /**
     * A list as the Eclipse Collections list every Pure collection is: itself when it is one, a view of it
     * otherwise (a list the JDK made).
     */
    public static MutableList mutable(List<?> list)
    {
        return list instanceof MutableList ? (MutableList) list : org.eclipse.collections.impl.list.mutable.ListAdapter.adapt((List<Object>) list);
    }

    /** The collection a list is: the one stored, for a property's read-only view of it. */
    public static List<?> storedList(List<?> list)
    {
        return list instanceof StoredList<?> stored ? stored.list : list;
    }

    public static boolean isGrowable(Object values)
    {
        return values instanceof FastList;
    }

    /** {@code at(coll, idx)}: the element at a zero-based offset, with Pure's message when there is none. */
    public static Object at(RichIterable<?> values, long index)
    {
        MutableList<?> all = PureValues.list(values);
        if (index < 0 || index >= all.size())
        {
            throw new RuntimeException("The system is trying to get an element at offset " + index + " where the collection is of size " + all.size());
        }
        return all.get((int) index);
    }
}
