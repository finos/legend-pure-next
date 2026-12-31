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

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

/** What a buffer already holds is pointed to, not written again (sharedTablesTests.pure holds the Pure builder to the same). */
public class SharingFlatBufferBuilderTest
{
    private final SharingFlatBufferBuilder builder = new SharingFlatBufferBuilder(64);

    @Test
    public void testAnIdenticalTableIsWrittenOnce()
    {
        int first = this.table(7, 0);
        int size = this.builder.offset();
        assertEquals(first, this.table(7, 0));
        assertEquals(size, this.builder.offset());
    }

    @Test
    public void testATableThatDiffersIsWritten()
    {
        int first = this.table(7, 0);
        assertNotEquals(first, this.table(8, 0));
        assertNotEquals(first, this.table(7, this.builder.createSharedString("a")));
    }

    @Test
    public void testAnIdenticalVectorIsWrittenOnce()
    {
        int a = this.builder.createSharedString("a");
        int b = this.builder.createSharedString("b");
        int first = this.offsets(a, b);
        int size = this.builder.offset();
        assertEquals(first, this.offsets(a, b));
        assertEquals(size, this.builder.offset());
        assertNotEquals(first, this.offsets(b, a));
    }

    @Test
    public void testAVectorOfBytesIsNotOneOfOffsets()
    {
        int text = this.builder.createSharedString("a");
        int offsets = this.offsets(text);
        this.builder.startVector(1, 1, 1);
        this.builder.addByte((byte) text);
        assertNotEquals(offsets, this.builder.endVector());
    }

    @Test
    public void testAStringBetweenTablesIsWrittenAsItIs()
    {
        int first = this.table(7, this.builder.createString("text"));
        this.builder.finish(first);
        java.nio.ByteBuffer buffer = this.builder.dataBuffer();
        String bytes = new String(buffer.array(), buffer.position(), buffer.remaining(), java.nio.charset.StandardCharsets.ISO_8859_1);
        assertEquals(true, bytes.contains("text\0"));
    }

    private int table(int number, int text)
    {
        this.builder.startTable(2);
        this.builder.addOffset(1, text, 0);
        this.builder.addInt(0, number, 0);
        return this.builder.endTable();
    }

    private int offsets(int... offsets)
    {
        this.builder.startVector(4, offsets.length, 4);
        for (int i = offsets.length - 1; i >= 0; i--)
        {
            this.builder.addOffset(offsets[i]);
        }
        return this.builder.endVector();
    }
}
