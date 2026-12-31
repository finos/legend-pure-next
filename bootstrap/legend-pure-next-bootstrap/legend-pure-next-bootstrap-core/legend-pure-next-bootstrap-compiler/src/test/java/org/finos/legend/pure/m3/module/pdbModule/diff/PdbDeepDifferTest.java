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

package org.finos.legend.pure.m3.module.pdbModule.diff;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** Two passes: the bytes of an element, then its properties when the bytes differ. */
public class PdbDeepDifferTest
{
    @TempDir
    Path directory;

    /** These bytes are no element: decoding them fails. */
    @Test
    public void anElementOfTheSameBytesIsNotDecoded() throws Exception
    {
        PdbDeepDiffer.Result result = diff(archive("a.pdb", "elements/a/A.Class", "not an element"),
                                           archive("b.pdb", "elements/a/A.Class", "not an element"));
        Assertions.assertTrue(result.isClean());
        Assertions.assertEquals(1, result.identical);
        Assertions.assertEquals(0, result.decoded);
    }

    @Test
    public void anElementOfOtherBytesIsDecoded() throws Exception
    {
        Path a = archive("a.pdb", "elements/a/A.Class", "not an element");
        Path b = archive("b.pdb", "elements/a/A.Class", "nor is this one");
        Assertions.assertThrows(RuntimeException.class, () -> diff(a, b));
    }

    @Test
    public void theSameBytesUnderAnotherTypeAreADifference() throws Exception
    {
        PdbDeepDiffer.Result result = diff(archive("a.pdb", "elements/a/A.Class", "not an element"),
                                           archive("b.pdb", "elements/a/A.Profile", "not an element"));
        Assertions.assertFalse(result.isClean());
    }

    private static PdbDeepDiffer.Result diff(Path a, Path b) throws Exception
    {
        return PdbDeepDiffer.diff(a, b, new PrintStream(new ByteArrayOutputStream(), true, StandardCharsets.UTF_8));
    }

    private Path archive(String name, String entry, String content) throws IOException
    {
        Path path = this.directory.resolve(name);
        try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(path)))
        {
            zip.putNextEntry(new ZipEntry(entry));
            zip.write(content.getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
        }
        return path;
    }
}
