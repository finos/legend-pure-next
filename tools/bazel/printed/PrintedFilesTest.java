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

package org.finos.legend.pure.tools.printed;

import org.eclipse.collections.api.map.sorted.MutableSortedMap;
import org.eclipse.collections.impl.factory.SortedMaps;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

class PrintedFilesTest
{
    @TempDir
    Path dir;

    @Test
    void sourcesAndPositionsGoToTheirOwnJar() throws IOException
    {
        PrintedFiles.main(new String[]{path("s"), path("p"), "--printed", "", print("//// FILE a/A.java\nclass A\n{\n}\n//// FILE a/A.pos\n1 2\n")});
        assertEquals(SortedMaps.mutable.with("a/A.java", "class A\n{\n}\n"), read("s"));
        assertEquals(SortedMaps.mutable.with("a/A.pos", "1 2\n"), read("p"));
    }

    @Test
    void aFileIsAppendedToInOnePrintAndReplacedByALaterOne() throws IOException
    {
        String first = print("//// FILE A.java\none\n//// FILE B.java\nb\n//// FILE A.java\ntwo\n");
        PrintedFiles.main(new String[]{path("s"), path("p"), "--printed", "", first});
        assertEquals(SortedMaps.mutable.with("A.java", "one\ntwo\n", "B.java", "b\n"), read("s"));

        PrintedFiles.main(new String[]{path("s"), path("p"), "--printed", "", first, "--printed", "", print("//// FILE A.java\nthree\n")});
        assertEquals(SortedMaps.mutable.with("A.java", "three\n", "B.java", "b\n"), read("s"));
    }

    @Test
    void onlyTheFilesBelowThePrefixAreKept() throws IOException
    {
        PrintedFiles.main(new String[]{path("s"), path("p"), "--printed", "a/", print("//// FILE a/A.java\na\n//// FILE b/B.java\nb\n")});
        assertEquals(SortedMaps.mutable.with("a/A.java", "a\n"), read("s"));
    }

    @Test
    void whatAnotherJarHoldsIsLeftOut() throws IOException
    {
        PrintedFiles.main(new String[]{path("held"), path("heldPositions"), "--printed", "", print("//// FILE A.java\na\n//// FILE A.pos\n1\n")});
        PrintedFiles.main(new String[]{path("s"), path("p"), "--held", path("held"), "--held", path("heldPositions"),
                "--printed", "", print("//// FILE A.java\na\n//// FILE A.pos\n1\n//// FILE B.java\nb\n")});
        assertEquals(SortedMaps.mutable.with("B.java", "b\n"), read("s"));
        assertEquals(SortedMaps.mutable.with("META-INF/MANIFEST.MF", "Manifest-Version: 1.0\n"), read("p"));
    }

    @Test
    void theSamePrintGivesTheSameBytes() throws IOException
    {
        String print = print("//// FILE B.java\né\n//// FILE A.java\na\n");
        PrintedFiles.main(new String[]{path("s"), path("p"), "--printed", "", print});
        PrintedFiles.main(new String[]{path("s2"), path("p2"), "--printed", "", print});
        assertArrayEquals(Files.readAllBytes(this.dir.resolve("s")), Files.readAllBytes(this.dir.resolve("s2")));
        assertEquals("é\n", read("s").get("B.java"));
    }

    private String path(String name)
    {
        return this.dir.resolve(name).toString();
    }

    private String print(String content) throws IOException
    {
        return Files.writeString(Files.createTempFile(this.dir, "print", ".txt"), content).toString();
    }

    private MutableSortedMap<String, String> read(String name) throws IOException
    {
        MutableSortedMap<String, String> entries = SortedMaps.mutable.empty();
        try (ZipInputStream zip = new ZipInputStream(Files.newInputStream(this.dir.resolve(name))))
        {
            for (ZipEntry entry = zip.getNextEntry(); entry != null; entry = zip.getNextEntry())
            {
                entries.put(entry.getName(), new String(zip.readAllBytes(), StandardCharsets.UTF_8));
            }
        }
        return entries;
    }
}
