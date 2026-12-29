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
import org.finos.legend.pure.truffle.compiler.module.inMemoryModule.InMemoryModule;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * The registry API every host shares: register and registerAll return the registry (so a host can build
 * one inline), unregister returns the removed module or null, validate returns the registry.
 */
public class ModuleRegistryApiTest
{
    @Test
    public void registerAllKeepsTheOrderGivenAndReturnsTheRegistry()
    {
        ModuleRegistry registry = new ModuleRegistry();
        ModuleRegistry returned = registry.registerAll(Lists.immutable.of(
                new InMemoryModule("a", List.of()), new InMemoryModule("b", List.of("a"))));
        Assertions.assertSame(registry, returned);
        Assertions.assertEquals(Lists.mutable.of("a", "b"), Lists.mutable.withAll(registry.modules()).collect(Module::name));
    }

    @Test
    public void registerReturnsTheRegistry()
    {
        ModuleRegistry registry = new ModuleRegistry();
        Assertions.assertSame(registry, registry.register(new InMemoryModule("a", List.of())));
    }

    @Test
    public void unregisterReturnsTheRemovedModuleOrNull()
    {
        InMemoryModule a = new InMemoryModule("a", List.of());
        ModuleRegistry registry = new ModuleRegistry().register(a);
        Assertions.assertSame(a, registry.unregister("a"));
        Assertions.assertNull(registry.unregister("a"));
    }

    @Test
    public void validateReturnsTheRegistry()
    {
        ModuleRegistry registry = new ModuleRegistry().register(new InMemoryModule("a", List.of()));
        Assertions.assertSame(registry, registry.validate());
    }

    /** The compiler looks each name up in every package imported: most lookups are of a path no module has. */
    @Test
    public void aPathNoModuleHasIsLookedUpOnce()
    {
        AtomicInteger lookups = new AtomicInteger();
        ModuleRegistry registry = new ModuleRegistry().register(counting(new InMemoryModule("a", List.of()), lookups));
        Assertions.assertNull(registry.getElement("a::Missing"));
        Assertions.assertNull(registry.getElement("a::Missing"));
        Assertions.assertEquals(1, lookups.get());
    }

    @Test
    public void aPathLookedUpBeforeItsModuleIsRegisteredIsFoundAfter()
    {
        Object element = new Object();
        ModuleRegistry registry = new ModuleRegistry().register(new InMemoryModule("a", List.of()));
        Assertions.assertNull(registry.getElement("b::Late"));
        registry.register((Module) Proxy.newProxyInstance(Module.class.getClassLoader(), new Class<?>[]{Module.class}, (proxy, method, args) ->
                "getElement".equals(method.getName()) && "b::Late".equals(args[0]) ? element : method.invoke(new InMemoryModule("b", List.of()), args)));
        Assertions.assertSame(element, registry.getElement("b::Late"));
    }

    private static Module counting(Module module, AtomicInteger lookups)
    {
        return (Module) Proxy.newProxyInstance(Module.class.getClassLoader(), new Class<?>[]{Module.class}, (proxy, method, args) ->
        {
            if ("getElement".equals(method.getName()))
            {
                lookups.incrementAndGet();
            }
            return method.invoke(module, args);
        });
    }
}
