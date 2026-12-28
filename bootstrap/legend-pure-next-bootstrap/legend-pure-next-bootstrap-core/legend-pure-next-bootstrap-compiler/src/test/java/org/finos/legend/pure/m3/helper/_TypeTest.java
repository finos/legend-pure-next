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

package org.finos.legend.pure.m3.helper;

import org.eclipse.collections.api.factory.Lists;
import org.finos.legend.pure.m3.JavaCompiler;
import org.finos.legend.pure.m3.module.CompilationResult;
import org.finos.legend.pure.m3.module.bootstrapModule.BootstrapModule;
import org.finos.legend.pure.m3.module.sourceModule.PureContent;
import org.finos.legend.pure.m3.module.sourceModule.SourceModule;
import org.finos.legend.pure.m3.pureLanguage.PureLanguageExtension;
import org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.helper._Type;
import org.junit.jupiter.api.Test;
import platform.pure.metamodel.type.Type;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class _TypeTest
{
    /** A class with no package named as the top or the bottom type is neither. */
    @Test
    public void testClassWithNoPackageNamedAsTheTopOrTheBottomType()
    {
        JavaCompiler model = JavaCompiler.withModules(
                Lists.mutable.with(new BootstrapModule(BootstrapModule.locateM3Ttl()),
                        new SourceModule("test", "*", Lists.mutable.with("m3"),
                                Lists.mutable.with(new PureContent("Class Any\n{\n}\n\nClass Nil\n{\n}\n", "test.pure"))))
        ).withExtensions(Lists.mutable.with(new PureLanguageExtension())).build();
        CompilationResult result = model.compile();
        assertTrue(result.errors().isEmpty(), "Compilation errors should be empty: " + result.errors());

        assertFalse(_Type.isTopType((Type) model.registry().module("test").getElement("Any")));
        assertFalse(_Type.isBottomType((Type) model.registry().module("test").getElement("Nil")));
        assertTrue(_Type.isTopType((Type) model.registry().getElement("platform::pure::metamodel::type::Any")));
        assertTrue(_Type.isBottomType((Type) model.registry().getElement("platform::pure::metamodel::type::Nil")));
    }
}
