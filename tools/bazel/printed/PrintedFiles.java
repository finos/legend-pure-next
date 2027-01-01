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

import org.eclipse.collections.api.list.ListIterable;
import org.eclipse.collections.api.list.MutableList;
import org.eclipse.collections.api.map.MutableMap;
import org.eclipse.collections.api.map.sorted.MutableSortedMap;
import org.eclipse.collections.impl.factory.Lists;
import org.eclipse.collections.impl.factory.Maps;
import org.eclipse.collections.impl.factory.SortedMaps;
import org.eclipse.collections.impl.utility.ArrayIterate;

import java.io.BufferedOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.zip.CRC32;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

/**
 * The files a translator printed, written to the jar of its sources and to that of the rest (the source position tables),
 * without a file on disk for each: there are thousands.
 *
 * <p>Every '//// FILE &lt;path&gt;' line starts a file, which the following lines fill; a file named twice in one print is
 * appended to, and one that an earlier print wrote is replaced.</p>
 */
public final class PrintedFiles
{
    private static final String HEADER = "//// FILE ";
    private static final LocalDateTime SAME_TIME = LocalDateTime.of(2010, 1, 1, 0, 0);

    private final MutableSortedMap<String, String> files = SortedMaps.mutable.empty();

    /**
     * Usage: &lt;srcjar&gt; &lt;positions jar&gt; [--held &lt;jar&gt;]... [--printed &lt;prefix kept, '' for every file&gt; &lt;print&gt;]...
     */
    public static void main(String[] args) throws IOException
    {
        PrintedFiles printed = new PrintedFiles();
        MutableList<Path> held = Lists.mutable.empty();
        int i = 2;
        while (i < args.length)
        {
            switch (args[i])
            {
                case "--held" ->
                {
                    held.add(Path.of(args[i + 1]));
                    i += 2;
                }
                case "--printed" ->
                {
                    printed.add(Files.readString(Path.of(args[i + 2])), args[i + 1]);
                    i += 3;
                }
                default -> throw new IllegalArgumentException("Unknown argument: " + args[i]);
            }
        }
        for (Path jar : held)
        {
            printed.leaveOut(jar);
        }
        printed.write(Path.of(args[0]), Path.of(args[1]));
    }

    /** The files of one print, those below the prefix only. */
    void add(String print, String keep)
    {
        MutableMap<String, StringBuilder> ofThisPrint = Maps.mutable.empty();
        StringBuilder current = null;
        int start = 0;
        while (start < print.length())
        {
            int newLine = print.indexOf('\n', start);
            int end = newLine < 0 ? print.length() : newLine;
            if (print.startsWith(HEADER, start))
            {
                String path = print.substring(start + HEADER.length(), end).trim();
                current = path.startsWith(keep) ? ofThisPrint.getIfAbsentPut(path, StringBuilder::new) : null;
            }
            else if (current != null)
            {
                current.append(print, start, end).append('\n');
            }
            start = end + 1;
        }
        ofThisPrint.reject((path, content) -> content.isEmpty())
                .forEachKeyValue((path, content) -> this.files.put(path, content.toString()));
    }

    /** Leaves out the files a jar holds already. */
    void leaveOut(Path jar) throws IOException
    {
        try (ZipFile zip = new ZipFile(jar.toFile()))
        {
            zip.entries().asIterator().forEachRemaining(entry -> this.files.remove(entry.getName()));
        }
    }

    void write(Path sources, Path positions) throws IOException
    {
        writeJar(sources, this.files.keysView().select(path -> path.endsWith(".java")).toList());
        ListIterable<String> others = this.files.keysView().select(path -> ArrayIterate.anySatisfy(new String[]{".pos", ".target"}, path::endsWith)).toList();
        if (others.isEmpty())
        {
            // A jar holds at least an entry.
            this.files.put("META-INF/MANIFEST.MF", "Manifest-Version: 1.0\n");
            others = Lists.immutable.with("META-INF/MANIFEST.MF");
        }
        writeJar(positions, others);
    }

    /** The entries uncompressed and all of the same time: the jar depends on the files only. */
    private void writeJar(Path jar, ListIterable<String> paths) throws IOException
    {
        try (OutputStream out = new BufferedOutputStream(Files.newOutputStream(jar), 1 << 16); ZipOutputStream zip = new ZipOutputStream(out))
        {
            zip.setMethod(ZipOutputStream.STORED);
            for (String path : paths)
            {
                byte[] content = this.files.get(path).getBytes(StandardCharsets.UTF_8);
                CRC32 crc = new CRC32();
                crc.update(content);
                ZipEntry entry = new ZipEntry(path);
                entry.setTimeLocal(SAME_TIME);
                entry.setSize(content.length);
                entry.setCrc(crc.getValue());
                zip.putNextEntry(entry);
                zip.write(content);
                zip.closeEntry();
            }
        }
    }
}
