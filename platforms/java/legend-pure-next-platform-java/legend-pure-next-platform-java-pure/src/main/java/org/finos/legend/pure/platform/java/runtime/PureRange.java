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

/**
 * What {@code range(start, end, step)} gives: the integers from {@code start} towards {@code end}, exclusive, by
 * {@code step}, computed when read. A range of five million integers is three longs, not five million objects and
 * the array holding them — which is all most ranges are ever asked for, since they are written to be iterated once.
 *
 * <p>A Pure collection like any other ({@link PureReadOnlyList}), equal to a list of the same integers.</p>
 */
public final class PureRange extends PureReadOnlyList<Long>
{
    private final long start;
    private final long step;
    private final int size;

    PureRange(long start, long end, long step)
    {
        this.start = start;
        this.step = step;
        this.size = size(start, end, step);
    }

    private static int size(long start, long end, long step)
    {
        long span = step > 0L ? end - start : start - end;
        if (span <= 0L)
        {
            return 0;
        }
        long stride = Math.abs(step);
        long count = (span + stride - 1L) / stride;
        if (count > Integer.MAX_VALUE)
        {
            throw new IllegalArgumentException("range of " + count + " values: a collection holds at most " + Integer.MAX_VALUE);
        }
        return (int) count;
    }

    @Override
    public Long get(int index)
    {
        if (index < 0 || index >= size)
        {
            throw new IndexOutOfBoundsException("Index: " + index + ", Size: " + size);
        }
        return start + index * step;
    }

    @Override
    public int size()
    {
        return size;
    }

    @Override
    public boolean contains(Object value)
    {
        return indexOf(value) >= 0;
    }

    @Override
    public int indexOf(Object value)
    {
        if (!(value instanceof Long))
        {
            return -1;
        }
        long offset = (Long) value - start;
        long index = offset / step;
        return offset % step == 0L && index >= 0L && index < size ? (int) index : -1;
    }

    @Override
    public int lastIndexOf(Object value)
    {
        return indexOf(value);
    }
}
