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

import platform.pure.metamodel.function.property.Property;
import platform.pure.metamodel.type.Class;
import platform.pure.metamodel.type.generics.GenericType;
import platform.pure.metamodel.type.generics.GenericTypeValue;
import platform.pure.metamodel.relation.RelationType;
import org.eclipse.collections.api.factory.Lists;
import org.finos.legend.pure.m3.JavaCompiler;
import org.finos.legend.pure.m3.module.CompilationResult;
import org.finos.legend.pure.m3.module.bootstrapModule.BootstrapModule;
import org.finos.legend.pure.m3.module.sourceModule.SourceModule;
import org.finos.legend.pure.m3.module.sourceModule.PureContent;
import org.finos.legend.pure.m3.pureLanguage.PureLanguageExtension;
import org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.helper._GenericType;
import org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.helper._RelationType;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;
import org.finos.legend.pure.m3.module.ScopedMetadataAccess;

public class _RelationTypeTest
{
    private static JavaCompiler model;
    private static Class testClass;

    @BeforeAll
    public static void setUp()
    {
        String source = 
            "Class test::RelClass<T>\n" +
            "{\n" +
            "    emptyRt: platform::pure::metamodel::relation::Relation<Any>[1];\n" +
            "    simpleRt: platform::pure::metamodel::relation::Relation<(col1:String, col2:Integer)>[1];\n" +
            "    wildcardRt: platform::pure::metamodel::relation::Relation<(?:T)>[1];\n" +
            "    subRt: platform::pure::metamodel::relation::Relation<(col1:String, col2:Integer, col3:Float)>[1];\n" +
            "    otherRt: platform::pure::metamodel::relation::Relation<(col2:Integer, col4:Boolean)>[1];\n" +
            "    otherRt2: platform::pure::metamodel::relation::Relation<(col3:Float)>[1];\n" +
            "}\n";

        model = JavaCompiler.withModules(
                Lists.mutable.with(new BootstrapModule(BootstrapModule.locateM3Ttl()),
                        new SourceModule("test", "*", Lists.mutable.with("m3"),
                                Lists.mutable.with(new PureContent(source, "test.pure"))))
        ).withExtensions(Lists.mutable.with(new PureLanguageExtension())).build();

        CompilationResult result = model.compile();
        assertTrue(result.errors().isEmpty(), "Compilation errors should be empty: " + result.errors());

        testClass = (Class) model.registry().module("test").getElement("test::RelClass");
    }

    private RelationType getPropRT(String name)
    {
        Property prop = testClass._properties().detect(p -> name.equals(p._name()));
        GenericType gt = prop._genericType();
        GenericType arg = _GenericType.typeArguments(gt).get(0);
        return (RelationType) ((GenericTypeValue) arg)._type();
    }

    @Test
    public void testPrintRelationType()
    {
        RelationType simpleRt = getPropRT("simpleRt");
        Assertions.assertEquals("(col1:String[1], col2:Integer[1])", _RelationType.print(simpleRt, false));
        assertEquals("(col1:String[1], col2:Integer[1])", _RelationType.print(simpleRt, true));
        
        RelationType wildcardRt = getPropRT("wildcardRt");
        assertEquals("(?:T[1])", _RelationType.print(wildcardRt, false));
    }

    @Test
    public void testIsConcreteRelationType()
    {
        RelationType simpleRt = getPropRT("simpleRt");
        assertTrue(_RelationType.isConcrete(simpleRt));

        RelationType wildcardRt = getPropRT("wildcardRt");
        assertFalse(_RelationType.isConcrete(wildcardRt));
    }

    @Test
    public void testCollectReferencedTypeParameterNames()
    {
        RelationType simpleRt = getPropRT("simpleRt");
        assertTrue(_RelationType.collectReferencedTypeParameterNames(simpleRt).isEmpty());

        RelationType wildcardRt = getPropRT("wildcardRt");
        assertEquals(1, _RelationType.collectReferencedTypeParameterNames(wildcardRt).size());
        assertTrue(_RelationType.collectReferencedTypeParameterNames(wildcardRt).contains("T"));
    }

    @Test
    public void testIsCompatibleRelationType()
    {
        RelationType simpleRt = getPropRT("simpleRt");
        RelationType subRt = getPropRT("subRt");
        RelationType otherRt = getPropRT("otherRt");

        ScopedMetadataAccess scopedModel = new ScopedMetadataAccess(model.registry().module("test"), model.registry());

        // exact match
        assertTrue(_RelationType.isCompatible(simpleRt, simpleRt, false, org.eclipse.collections.impl.factory.Sets.mutable.empty(), scopedModel));
        
        // subRt has (col1:String, col2:Integer, col3:Float), which extends simpleRt horizontally
        assertTrue(_RelationType.isCompatible(simpleRt, subRt, false, org.eclipse.collections.impl.factory.Sets.mutable.empty(), scopedModel));
        
        // simpleRt is NOT compatible with subRt because it lacks col3
        assertFalse(_RelationType.isCompatible(subRt, simpleRt, false, org.eclipse.collections.impl.factory.Sets.mutable.empty(), scopedModel));

        // otherRt lacks col1, so not compatible
        assertFalse(_RelationType.isCompatible(simpleRt, otherRt, false, org.eclipse.collections.impl.factory.Sets.mutable.empty(), scopedModel));
    }

    @Test
    public void testFindCommonRelationType()
    {
        RelationType simpleRt = getPropRT("simpleRt"); // col1:String, col2:Integer
        RelationType otherRt = getPropRT("otherRt");   // col2:Integer, col4:Boolean

        ScopedMetadataAccess scopedModel = new ScopedMetadataAccess(model.registry().module("test"), model.registry());

        platform.pure.metamodel.type.Type commonType = _RelationType.findCommonRelationType(Lists.mutable.with(simpleRt, otherRt), scopedModel);
        
        assertTrue(commonType instanceof RelationType);
        RelationType commonRt = (RelationType) commonType;
        assertEquals("(col2:Integer[1])", _RelationType.print(commonRt, false));
        
        // If we intersect two types with nothing in common, should return Any
        RelationType otherRt2 = getPropRT("otherRt2"); // col3
        platform.pure.metamodel.type.Type noCommon = _RelationType.findCommonRelationType(Lists.mutable.with(simpleRt, otherRt2), scopedModel);
        assertEquals("Any", ((platform.pure.metamodel.PackageableElement) noCommon)._name());
    }
}
