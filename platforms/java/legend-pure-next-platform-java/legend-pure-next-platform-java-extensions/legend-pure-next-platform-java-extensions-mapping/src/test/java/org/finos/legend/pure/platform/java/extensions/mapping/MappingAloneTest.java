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

package org.finos.legend.pure.platform.java.extensions.mapping;

import org.eclipse.collections.api.factory.Lists;
import org.finos.legend.pure.platform.java.compiler.module.ModuleRegistry;
import org.finos.legend.pure.platform.java.execution.Execute;
import org.finos.legend.pure.platform.java.runtime.PureRuntime;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

/** The mapping extension in a host which has not the relational one. */
public class MappingAloneTest
{
    private static final String MODEL = "###Pure\nClass my::Person { name: String[1]; }\nClass my::S { a: String[1]; }\n";

    @Test
    public void mappingsAreCompiledWithoutTheRelationalExtension(@TempDir Path dir) throws Exception
    {
        compile(dir, MODEL + "###Mapping\nMapping my::map (my::Person: Pure { ~src my::S name: $src.a })\n");
        Assertions.assertTrue(Files.size(dir.resolve("out").resolve("alone.pdb")) > 0);
    }

    @Test
    public void aRelationalMappingIsRefusedWithoutItsExtension(@TempDir Path dir)
    {
        Throwable e = Assertions.assertThrows(Throwable.class, () -> compile(dir, MODEL + "###Mapping\nMapping my::map (my::Person: Relational { name: [my::db]T.a })\n"));
        Assertions.assertTrue(String.valueOf(e.getMessage()).contains("Nothing maps 'Relational': the kinds of mapping are Operation, Pure, XStore"), e.getMessage());
    }

    private static void compile(Path dir, String text) throws Exception
    {
        Path source = Files.createDirectories(dir.resolve("src"));
        Files.writeString(source.resolve("module.json"), "{ \"name\": \"alone\", \"packagePattern\": \"(my)(::.*)?\", \"dependencies\": [\"core\"] }");
        Files.writeString(source.resolve("alone.pure"), text);
        Path out = Files.createDirectories(dir.resolve("out"));
        PureRuntime runtime = PureRuntime.builder().withRegistry(new ModuleRegistry()).withLanguages(MappingLanguage.all()).withModuleRoot(repoRoot()).build();
        try
        {
            Execute.call("platform::pure::compiler::archive::compileModule_String_MANY__String_1__String_1__CompilerExtension_MANY__String_MANY_",
                    Lists.mutable.with(source.toString()), out.toString(), "none", runtime.compilerExtensions());
        }
        finally
        {
            runtime.close();
        }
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
