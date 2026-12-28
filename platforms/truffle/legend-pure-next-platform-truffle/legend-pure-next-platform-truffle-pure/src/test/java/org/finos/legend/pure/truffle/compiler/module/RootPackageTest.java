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

package org.finos.legend.pure.truffle.compiler.module;

import org.eclipse.collections.api.factory.Lists;
import org.eclipse.collections.api.factory.Sets;
import org.eclipse.collections.api.set.MutableSet;
import org.finos.legend.pure.truffle.compiler.helper._Any;
import org.finos.legend.pure.truffle.compiler.module.pdbModule.PdbModule;
import org.finos.legend.pure.truffle.execution.natives.NativeRegistry;
import org.finos.legend.pure.truffle.execution.types.PureSequence;
import org.finos.legend.pure.truffle.grammar.PureLanguage;
import org.finos.legend.pure.truffle.runtime.PureRuntime;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * The root package has the top-level packages of the modules that are registered, though core.pdb alone stores one. The other
 * module is a golden of the specification, whose elements are in the packages 'island' and 'm'.
 */
public class RootPackageTest
{
    @Test
    public void hasTheTopLevelPackagesOfTheRegisteredModules() throws IOException
    {
        Path root = Path.of("").toAbsolutePath();
        while (!Files.exists(root.resolve("shared").resolve("compiler-tests.pdb")))
        {
            root = root.getParent();
        }
        PdbModule core = new PdbModule(root.resolve("shared/core.pdb"));
        PdbModule golden = new PdbModule(root.resolve("pure/specification/compiler/tests/pdb/valueSpecification/island/ref.pdb"));
        ModuleRegistry registry = new ModuleRegistry().registerAll(Lists.immutable.of(core, golden));
        core.setResolver(registry);
        golden.setResolver(registry);
        PureRuntime.builder().withRegistry(registry).withLanguages(PureLanguage.all()).withNatives(NativeRegistry.createDefault()).build();

        Assertions.assertEquals(Sets.mutable.of("platform", "island", "m"), rootChildren(registry));
        registry.unregister(golden.name());
        Assertions.assertEquals(Sets.mutable.of("platform"), rootChildren(registry));
        registry.register(golden);
        Assertions.assertEquals(Sets.mutable.of("platform", "island", "m"), rootChildren(registry));
    }

    private static MutableSet<Object> rootChildren(ModuleRegistry registry)
    {
        PureSequence children = (PureSequence) _Any.read(registry.getElement("::"), "children");
        MutableSet<Object> names = Sets.mutable.empty();
        for (int i = 0; i < children.size(); i++)
        {
            names.add(_Any.read(children.getBoxed(i), "name"));
        }
        return names;
    }
}
