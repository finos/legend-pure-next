// ©2026 JP Morgan Chase & Co. All rights reserved.
//
// Licensed under the Apache License, Version 2.0 (the "License");
// you may not use this file except in compliance with the License.
// You may obtain a copy of the License at
//
//     http://www.apache.org/licenses/LICENSE-2.0
//
// Unless required by applicable law or agreed to in writing, software
// distributed under the License is distributed on an "AS IS" BASIS,
// WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
// See the License for the specific language governing permissions and
// limitations under the License.

package org.finos.legend.pure.m3.module.pdbModule.archive;

import com.google.flatbuffers.FlatBufferBuilder;
import org.eclipse.collections.api.factory.Lists;
import org.eclipse.collections.api.factory.Maps;
import org.eclipse.collections.api.list.MutableList;
import org.eclipse.collections.api.map.MutableMap;

/**
 * A FlatBufferBuilder that writes identical tables and vectors once, and points to them from
 * everywhere else, as {@link FlatBufferBuilder#createSharedString} does for strings. Children are written before
 * what holds them and are shared in turn, so whole graphs are: a relation type, which every expression over it
 * repeats, is written once. A reader follows offsets, so it needs to know nothing of this.
 *
 * <p>The fields of a table are kept until it ends, since only then is it known whether the buffer already holds it.
 * The Pure writer ({@code platform::pure::pdb::fbb::writeTable}) shares the same ones: the PDB goldens hold both to
 * the same bytes.</p>
 */
public final class SharingFlatBufferBuilder extends FlatBufferBuilder
{
    private enum Building
    {
        NOTHING, TABLE, VECTOR, STRING
    }

    /** What a table or vector holds, its children by their offsets, and where it is. */
    private final MutableMap<String, Integer> pool = Maps.mutable.empty();
    private final MutableList<String> keys = Lists.mutable.empty();
    private final MutableList<Runnable> writes = Lists.mutable.empty();
    private Building building = Building.NOTHING;
    private int count;
    private int elementSize;

    public SharingFlatBufferBuilder(int initialSize)
    {
        super(initialSize);
    }

    @Override
    public void startTable(int fieldCount)
    {
        this.start(Building.TABLE, fieldCount);
    }

    @Override
    public int endTable()
    {
        return this.shared("T", () ->
        {
            super.startTable(this.count);
            this.writes.forEach(Runnable::run);
            return super.endTable();
        });
    }

    @Override
    public void startVector(int elementSize, int elementCount, int alignment)
    {
        if (this.building == Building.STRING)
        {
            super.startVector(elementSize, elementCount, alignment);
        }
        else
        {
            this.start(Building.VECTOR, elementCount);
            this.elementSize = elementSize;
        }
    }

    @Override
    public int endVector()
    {
        if (this.building == Building.STRING)
        {
            return super.endVector();
        }
        if (this.writes.size() != this.count)
        {
            throw new IllegalStateException("a vector of a PDB is of offsets or of bytes: " + this.writes.size() + " given of " + this.count);
        }
        return this.shared("V" + this.elementSize + ":", () ->
        {
            super.startVector(this.elementSize, this.count, this.elementSize);
            this.writes.forEach(Runnable::run);
            return super.endVector();
        });
    }

    /** The builder writes the bytes of a string itself, between the start and the end of a vector. */
    @Override
    public int createString(CharSequence text)
    {
        this.start(Building.STRING, 0);
        int offset = super.createString(text);
        this.building = Building.NOTHING;
        return offset;
    }

    @Override
    public int createByteVector(byte[] bytes)
    {
        throw new UnsupportedOperationException("a vector of bytes of a PDB is written byte by byte");
    }

    @Override
    public void addByte(byte value)
    {
        if (this.building == Building.VECTOR)
        {
            this.record(String.valueOf(value), () -> super.addByte(value));
        }
        else
        {
            super.addByte(value);
        }
    }

    @Override
    public void addOffset(int offset)
    {
        if (this.building == Building.VECTOR)
        {
            this.record(String.valueOf(offset), () -> super.addOffset(offset));
        }
        else
        {
            super.addOffset(offset);
        }
    }

    @Override
    public void addOffset(int field, int offset, int defaultOffset)
    {
        this.field(field, ">", offset, defaultOffset, () -> super.addOffset(field, offset, defaultOffset));
    }

    @Override
    public void addBoolean(int field, boolean value, boolean defaultValue)
    {
        this.field(field, ":1:", value ? 1 : 0, defaultValue ? 1 : 0, () -> super.addBoolean(field, value, defaultValue));
    }

    @Override
    public void addByte(int field, byte value, int defaultValue)
    {
        this.field(field, ":1:", value, defaultValue, () -> super.addByte(field, value, defaultValue));
    }

    @Override
    public void addShort(int field, short value, int defaultValue)
    {
        this.field(field, ":2:", value, defaultValue, () -> super.addShort(field, value, defaultValue));
    }

    @Override
    public void addInt(int field, int value, int defaultValue)
    {
        this.field(field, ":4:", value, defaultValue, () -> super.addInt(field, value, defaultValue));
    }

    @Override
    public void addLong(int field, long value, long defaultValue)
    {
        this.field(field, ":8:", value, defaultValue, () -> super.addLong(field, value, defaultValue));
    }

    @Override
    public void addFloat(int field, float value, double defaultValue)
    {
        throw new UnsupportedOperationException("no field of a PDB is a 4-byte float");
    }

    @Override
    public void addDouble(int field, double value, double defaultValue)
    {
        if (value != defaultValue)
        {
            this.record(field + "~" + Double.doubleToRawLongBits(value), () -> super.addDouble(field, value, defaultValue));
        }
    }

    @Override
    public void addStruct(int field, int value, int defaultValue)
    {
        throw new UnsupportedOperationException("no field of a PDB is a struct");
    }

    @Override
    public void slot(int field)
    {
        // A field given without its default (an optional scalar) comes this way, its bytes already in the buffer.
        if (this.building == Building.TABLE)
        {
            throw new UnsupportedOperationException("no field of a PDB is an optional scalar");
        }
        super.slot(field);
    }

    private void start(Building what, int size)
    {
        if (this.building != Building.NOTHING)
        {
            throw new IllegalStateException("a table or a vector is written before what holds it");
        }
        this.building = what;
        this.count = size;
        this.keys.clear();
        this.writes.clear();
    }

    /** A field that has its default is left out, as the builder leaves it out. */
    private void field(int field, String kind, long value, long defaultValue, Runnable write)
    {
        if (value != defaultValue)
        {
            this.record(field + kind + value, write);
        }
    }

    private void record(String key, Runnable write)
    {
        this.keys.add(key);
        this.writes.add(write);
    }

    private int shared(String kind, java.util.function.IntSupplier write)
    {
        this.building = Building.NOTHING;
        String key = this.keys.makeString(kind, ",", "");
        Integer already = this.pool.get(key);
        if (already != null)
        {
            return already;
        }
        int offset = write.getAsInt();
        this.pool.put(key, offset);
        return offset;
    }
}
