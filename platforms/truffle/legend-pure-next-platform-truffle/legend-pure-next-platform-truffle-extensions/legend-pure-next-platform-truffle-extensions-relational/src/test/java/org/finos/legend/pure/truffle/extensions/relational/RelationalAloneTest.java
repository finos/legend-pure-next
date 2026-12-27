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

package org.finos.legend.pure.truffle.extensions.relational;

import org.finos.legend.pure.truffle.grammar.Language;
import org.finos.legend.pure.truffle.grammar.PureLanguage;
import org.finos.legend.pure.truffle.compiler.module.TestElementFilter;
import org.finos.legend.pure.truffle.runtime.compilation.TruffleCompilerBinaryBuilder;
import org.eclipse.collections.api.list.ImmutableList;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/** The relational extension in a host which has not the mapping one. */
public class RelationalAloneTest
{
    private static final String MODEL = "###Relational\nDatabase my::db (Table T (id INTEGER PRIMARY KEY, a VARCHAR(20)))\n";

    @Test
    public void databasesAreCompiledWithoutTheMappingExtension(@TempDir Path dir) throws Exception
    {
        compile(dir, MODEL);
        Assertions.assertTrue(Files.size(dir.resolve("out").resolve("alone.pdb")) > 0);
    }

    @Test
    public void aMappingIsRefusedWithoutItsExtension(@TempDir Path dir)
    {
        Throwable e = Assertions.assertThrows(Throwable.class, () -> compile(dir, MODEL + "###Mapping\nMapping my::map ()\n"));
        Assertions.assertTrue(String.valueOf(e.getMessage()).contains("No parser registered for section: ###Mapping"), e.getMessage());
    }

    private static void compile(Path dir, String text) throws Exception
    {
        Path source = Files.createDirectories(dir.resolve("src"));
        Files.writeString(source.resolve("module.json"), "{ \"name\": \"alone\", \"packagePattern\": \"(my)(::.*)?\", \"dependencies\": [\"core\"] }");
        Files.writeString(source.resolve("alone.pure"), text);
        Path out = Files.createDirectories(dir.resolve("out"));
        ImmutableList<Language> languages = PureLanguage.all().newWithAll(RelationalLanguage.all());
        TruffleCompilerBinaryBuilder.compile(
                languages.flatCollect(Language::pdbs).distinct().collect(repoRoot()::resolve).castToList(),
                List.of(source), out, TestElementFilter.Mode.NONE, languages, b -> { });
    }

    private static Path repoRoot()
    {
        Path current = Path.of("").toAbsolutePath();
        while (current != null && !Files.exists(current.resolve("shared").resolve("core.pdb")))
        {
            current = current.getParent();
        }
        Assertions.assertNotNull(current, "Cannot locate the repository (shared/core.pdb)");
        return current;
    }
}
