// Copyright 2024 Goldman Sachs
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

package org.finos.legend.pure.runtime;

import org.finos.legend.pure.cli.CompilerNatives;
import org.finos.legend.pure.execution.InterpretedExecution;
import org.finos.legend.pure.execution.PureAssertionError;

import platform.pure.metamodel.PackageableElement;
import platform.pure.metamodel.extension.Stereotype;
import platform.pure.metamodel.function.FunctionDefinition;
import org.eclipse.collections.api.factory.Lists;
import org.finos.legend.pure.execution.natives.io.IONatives;
import org.finos.legend.pure.m3.module.bootstrapModule.BootstrapModule;
import org.finos.legend.pure.m3.module.ModuleRegistry;
import org.finos.legend.pure.m3.module.pdbModule.PdbModule;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;

/**
 * PCT (Pure Compatibility Test) runner for the in-memory execution engine.
 *
 * <p>Discovers all Pure functions annotated with {@code <<PCT.test>>} from
 * the compiled core.pdb and executes each one by passing the in-memory
 * adapter function ({@code testAdapterForInMemoryExecution}) as argument.</p>
 *
 * <p>The adapter simply calls {@code $f->eval()}, which makes the interpreter
 * execute the test expression directly. Each PCT test is surfaced as an
 * individual JUnit 5 dynamic test for per-test pass/fail reporting.</p>
 */
class TestPCT
{
    @TestFactory
    Collection<DynamicTest> pctTests() throws IOException
    {
        // The PCT tests and their adapter live in core-tests.pdb, the functions they test in core.pdb. The compiler is
        // for the <<PCT.requiresCompiler>> tests, which compile source as they run (compileSource).
        PdbModule coreTestsModule = PdbModule.open(BootstrapModule.locateCoreTestsPdb());
        ModuleRegistry registry = new ModuleRegistry();
        registry.register(PdbModule.open(BootstrapModule.locateCorePdb()));
        registry.register(coreTestsModule);
        for (Path pdb : BootstrapModule.locateCompilerPdbs())
        {
            registry.register(PdbModule.open(pdb));
        }
        registry.validate();
        PureRuntime execution = PureRuntime.builder()
                .withRegistry(registry)
                .withExecution(InterpretedExecution.builder().withNativeExtensions(Lists.mutable.with(new CompilerNatives())))
                .build();

        // Both <<PCT.adapter>> and <<PCT.test>> functions live in core-tests.pdb
        // (the TestElementFilter sends the PCT test/adapter stereotypes plus
        // all <<test.*>>-annotated model classes to the tests companion;
        // <<PCT.function>> natives like map/filter stay in lean core.pdb).
        FunctionDefinition adapterFd = null;
        List<DynamicTest> tests = new ArrayList<>();

        for (String path : coreTestsModule.elementPaths())
        {
            PackageableElement element = coreTestsModule.getElement(path);
            if (element instanceof FunctionDefinition fd)
            {
                if (isPCTAdapter(element))
                {
                    adapterFd = fd;
                }
            }
        }

        assertNotNull(adapterFd, "Should find a <<PCT.adapter>> function in core-tests.pdb");
        FunctionDefinition adapter = adapterFd;

        for (String path : coreTestsModule.elementPaths())
        {
            PackageableElement element = coreTestsModule.getElement(path);
            if (element instanceof FunctionDefinition fd && isPCTTest(element))
            {
                tests.add(DynamicTest.dynamicTest(path, () ->
                {
                    Boolean prevSilenced = IONatives.SILENCED.get();
                    IONatives.SILENCED.set(Boolean.TRUE);
                    try
                    {
                        execution.execute(fd, adapter);
                    }
                    catch (PureAssertionError e)
                    {
                        throw new org.opentest4j.AssertionFailedError(e.getMessage(), e);
                    }
                    finally
                    {
                        IONatives.SILENCED.set(prevSilenced);
                    }
                }));
            }
        }

        assertFalse(tests.isEmpty(), "Should discover at least one PCT test function");
        return tests;
    }

    /**
     * Check if an element has the {@code <<PCT.test>>} stereotype.
     */
    private static boolean isPCTTest(PackageableElement element)
    {
        if (element instanceof platform.pure.metamodel.extension.ElementWithStereotypes ews)
        {
            for (Stereotype s : ews._stereotypes())
            {
                if (s != null && "test".equals(s._value()) && "PCT".equals(s._profile()._name()))
                {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * Check if an element has the {@code <<PCT.adapter>>} stereotype.
     */
    private static boolean isPCTAdapter(PackageableElement element)
    {
        if (element instanceof platform.pure.metamodel.extension.ElementWithStereotypes ews)
        {
            for (Stereotype s : ews._stereotypes())
            {
                if (s != null && "adapter".equals(s._value()) && "PCT".equals(s._profile()._name()))
                {
                    return true;
                }
            }
        }
        return false;
    }
}
