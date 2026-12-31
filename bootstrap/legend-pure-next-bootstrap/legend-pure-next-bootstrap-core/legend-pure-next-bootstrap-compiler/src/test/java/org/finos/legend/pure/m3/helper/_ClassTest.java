// Copyright 2026 Goldman Sachs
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

import platform.pure.metamodel.type.Class;
import platform.pure.metamodel.type.generics.GenericType;
import platform.pure.metamodel.function.property.Property;
import org.eclipse.collections.api.factory.Lists;
import org.finos.legend.pure.m3.JavaCompiler;
import org.finos.legend.pure.m3.module.CompilationResult;
import org.finos.legend.pure.m3.module.bootstrapModule.BootstrapModule;
import org.finos.legend.pure.m3.module.sourceModule.SourceModule;
import org.finos.legend.pure.m3.module.sourceModule.PureContent;
import org.finos.legend.pure.m3.pureLanguage.PureLanguageExtension;
import org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.ParametersBinding;
import org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.helper._Class;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

public class _ClassTest
{
    @Test
    public void testBuildBindingsFromGenericType()
    {
        String source = 
            "Class test::Wrapper<Z>\n" +
            "{\n" +
            "}\n" +
            "\n" +
            "Class test::Target\n" +
            "{\n" +
            "   prop2 : platform::pure::metamodel::relation::Column<test::Wrapper<String>, Integer|1..*>[1];\n" +
            "}\n";

        JavaCompiler model = JavaCompiler.withModules(
                Lists.mutable.with(new BootstrapModule(BootstrapModule.locateM3Ttl()),
                        new SourceModule("test", "*", Lists.mutable.with("m3"),
                                Lists.mutable.with(new PureContent(source, "test.pure"))))
        ).withExtensions(Lists.mutable.with(new PureLanguageExtension())).build();

        CompilationResult result = model.compile();
        assertTrue(result.errors().isEmpty(), "Compilation errors should be empty: " + result.errors());

        Class ownerClass = (Class) model.registry().module("m3").getElement("platform::pure::metamodel::relation::Column");
        Class targetClass = (Class) model.registry().module("test").getElement("test::Target");
        
        Property prop2 = targetClass._properties().getFirst();
        GenericType receiverType = prop2._genericType();

        ParametersBinding bindings = _Class.buildBindingsFromGenericType(ownerClass, receiverType);
        assertEquals("{U=test::Wrapper<String>, V=Integer | m=[1..*]}", bindings.toString());
    }

    @Test
    public void testFindProperty()
    {
        String source = 
            "Class test::SuperClass\n" +
            "{\n" +
            "   superProp : String[1];\n" +
            "}\n" +
            "Class test::SubClass extends test::SuperClass\n" +
            "{\n" +
            "   subProp : Integer[1];\n" +
            "}\n" +
            "Association test::Asso\n" +
            "{\n" +
            "   origin : test::SubClass[1];\n" +
            "   assocProp : test::SuperClass[1];\n" +
            "}\n";

        JavaCompiler model = JavaCompiler.withModules(
                Lists.mutable.with(new BootstrapModule(BootstrapModule.locateM3Ttl()),
                        new SourceModule("test", "*", Lists.mutable.with("m3"),
                                Lists.mutable.with(new PureContent(source, "test.pure"))))
        ).withExtensions(Lists.mutable.with(new PureLanguageExtension())).build();

        CompilationResult result = model.compile();
        assertTrue(result.errors().isEmpty(), "Compilation errors should be empty: " + result.errors());

        Class subClass = (Class) model.registry().module("test").getElement("test::SubClass");

        // Direct
        Property subProp = _Class.findProperty(subClass, "subProp", model.registry());
        assertNotNull(subProp);
        assertEquals("subProp", subProp._name());

        // Inherited
        Property superProp = _Class.findProperty(subClass, "superProp", model.registry());
        assertNotNull(superProp);
        assertEquals("superProp", superProp._name());

        // Association
        Property assocProp = _Class.findProperty(subClass, "assocProp", model.registry());
        assertNotNull(assocProp);
        assertEquals("assocProp", assocProp._name());

        // Not Found
        Property notFound = _Class.findProperty(subClass, "notFound", model.registry());
        assertNull(notFound);
    }

    @Test
    public void testFindQualifiedProperties()
    {
        String source = 
            "Class test::SuperClass\n" +
            "{\n" +
            "   superQual(a:String[1]) { $a } : String[1];\n" +
            "   overloadedQual(a:String[1]) { $a } : String[1];\n" +
            "}\n" +
            "Class test::SubClass extends test::SuperClass\n" +
            "{\n" +
            "   subQual(a:String[1]) { $a } : String[1];\n" +
            "   overloadedQual(a:String[1], b:String[1]) { $a } : String[1];\n" +
            "}\n";

        JavaCompiler model = JavaCompiler.withModules(
                Lists.mutable.with(new BootstrapModule(BootstrapModule.locateM3Ttl()),
                        new SourceModule("test", "*", Lists.mutable.with("m3"),
                                Lists.mutable.with(new PureContent(source, "test.pure"))))
        ).withExtensions(Lists.mutable.with(new PureLanguageExtension())).build();

        CompilationResult result = model.compile();
        assertTrue(result.errors().isEmpty(), "Compilation errors should be empty: " + result.errors());

        Class subClass = (Class) model.registry().module("test").getElement("test::SubClass");

        assertEquals(1, _Class.findQualifiedProperties(subClass, "subQual", model.registry()).size());
        assertEquals(1, _Class.findQualifiedProperties(subClass, "superQual", model.registry()).size());
        // Since SubClass defines overloadedQual with different signature than SuperClass, both are returned
        assertEquals(2, _Class.findQualifiedProperties(subClass, "overloadedQual", model.registry()).size());

        assertEquals(0, _Class.findQualifiedProperties(subClass, "notFound", model.registry()).size());
    }
}
