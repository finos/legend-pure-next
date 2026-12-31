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

package org.finos.legend.pure.truffle.execution.types;

import com.oracle.truffle.api.CompilerDirectives.TruffleBoundary;
import org.finos.legend.pure.truffle.execution.natives.collection.CollectionHelper;

import java.util.Arrays;
import java.util.Objects;

/**
 * What {@code ^$x(p += v)} gives: the values p held, then v. A list grown one add at a time would otherwise be copied at
 * each: the text a serializer writes, line by line, is copied as many times as it has lines.
 *
 * <p>Its values are the first {@code size} of an array with room after them. Appending to it writes in that room, past what
 * any sequence holds, and gives a longer sequence on the same array; only the first append to a sequence may, the next
 * copies. So no sequence is ever seen to change: the counterpart, at the end, of {@link PrependLongSequence}.</p>
 */
public final class AppendSequence extends PureSequence
{
    /** Below this size a copy costs less than the room: an {@link ObjectSequence} of the exact size. */
    private static final int SMALL = 16;

    private final Object[] values;
    private final int size;
    /** Another sequence holds what follows this one in the array. */
    private boolean extended;

    private AppendSequence(Object[] values, int size)
    {
        this.values = values;
        this.size = size;
    }

    /** The values of {@code existing}, then those of {@code added}: each nothing, a value or a sequence. */
    @TruffleBoundary
    public static PureSequence append(Object existing, Object added)
    {
        int before = CollectionHelper.size(existing);
        int more = CollectionHelper.size(added);
        int total = before + more;
        if (total == 0)
        {
            return EMPTY;
        }
        if (existing instanceof AppendSequence sequence && !sequence.extended && total <= sequence.values.length)
        {
            sequence.extended = true;
            copy(added, more, sequence.values, before);
            return new AppendSequence(sequence.values, total);
        }
        Object[] values = new Object[total < SMALL ? total : total * 2];
        copy(existing, before, values, 0);
        copy(added, more, values, before);
        return total < SMALL ? new ObjectSequence(values) : new AppendSequence(values, total);
    }

    private static void copy(Object from, int count, Object[] to, int start)
    {
        if (from instanceof AppendSequence sequence)
        {
            System.arraycopy(sequence.values, 0, to, start, count);
            return;
        }
        for (int i = 0; i < count; i++)
        {
            to[start + i] = CollectionHelper.at(from, i);
        }
    }

    static boolean shareStorage(PureSequence a, PureSequence b)
    {
        return a instanceof AppendSequence x && b instanceof AppendSequence y && x.values == y.values;
    }

    @Override
    public int size()
    {
        return size;
    }

    @Override
    public boolean isEmpty()
    {
        return size == 0;
    }

    @Override
    public Object getBoxed(int index)
    {
        if (index >= size)
        {
            throw new IndexOutOfBoundsException("Index " + index + " out of bounds for length " + size);
        }
        return values[index];
    }

    @Override
    public Object[] toBoxedArray()
    {
        return Arrays.copyOf(values, size);
    }

    @Override
    public boolean equals(Object o)
    {
        if (this == o)
        {
            return true;
        }
        if (!(o instanceof PureSequence other) || size != other.size())
        {
            return false;
        }
        for (int i = 0; i < size; i++)
        {
            if (!Objects.equals(values[i], other.getBoxed(i)))
            {
                return false;
            }
        }
        return true;
    }

    @Override
    public int hashCode()
    {
        int h = 1;
        for (int i = 0; i < size; i++)
        {
            h = 31 * h + Objects.hashCode(values[i]);
        }
        return h;
    }
}
