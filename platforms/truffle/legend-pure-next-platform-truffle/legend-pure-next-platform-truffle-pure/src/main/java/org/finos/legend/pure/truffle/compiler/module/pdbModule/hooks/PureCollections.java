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

import org.eclipse.collections.api.RichIterable;
import org.eclipse.collections.api.list.MutableList;
import org.eclipse.collections.impl.list.mutable.FastList;

import java.util.List;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * The collection functions the generated PDB reader calls — Truffle's own copies of the Java platform's runtime
 * library methods (platforms/java/…/runtime/PureCollections), kept here so Truffle depends on no other platform.
 */
@SuppressWarnings({"rawtypes", "unchecked"})
public final class PureCollections
{
    private PureCollections()
    {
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

    public static MutableList range(long end)
    {
        return range(0L, end, 1L);
    }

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
        MutableList<Object> out = FastList.newList();
        for (long i = start; step > 0L ? i < end : i > end; i += step)
        {
            out.add(i);
        }
        return out;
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

}
