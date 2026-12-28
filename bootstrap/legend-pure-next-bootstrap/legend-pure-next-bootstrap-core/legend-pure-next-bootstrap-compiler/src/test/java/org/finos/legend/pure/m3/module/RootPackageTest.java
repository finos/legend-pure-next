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

package org.finos.legend.pure.m3.module;

import org.eclipse.collections.api.factory.Lists;
import org.finos.legend.pure.m3.module.inMemoryModule.InMemoryModule;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import platform.pure.metamodel.Package;
import platform.pure.metamodel.PackageImpl;
import platform.pure.metamodel.PackageableElement;

import java.util.List;

/**
 * The root package has the top-level packages of the modules that are registered, though the first module alone stores one.
 */
public class RootPackageTest
{
    @Test
    public void hasTheTopLevelPackagesOfTheRegisteredModules()
    {
        Package root = new PackageImpl()._name("::");
        Package platform = new PackageImpl()._name("platform");
        root._children(Lists.mutable.with(platform));
        InMemoryModule core = new InMemoryModule("core", List.of(), Lists.mutable.<PackageableElement>with(root, platform));
        InMemoryModule other = new InMemoryModule("other", List.of("core"), Lists.mutable.<PackageableElement>with(new PackageImpl()._name("platform"), new PackageImpl()._name("m")));
        ModuleRegistry registry = new ModuleRegistry(List.of(core, other));

        Assertions.assertEquals(Lists.mutable.with("platform", "m"), rootChildren(registry));
        registry.unregister("other");
        Assertions.assertEquals(Lists.mutable.with("platform"), rootChildren(registry));
        registry.register(other);
        Assertions.assertEquals(Lists.mutable.with("platform", "m"), rootChildren(registry));
    }

    private static List<String> rootChildren(ModuleRegistry registry)
    {
        return ((Package) registry.getElement("::"))._children().collect(PackageableElement::_name);
    }
}
