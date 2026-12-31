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

package org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.elements;

import platform.pure.metamodel.function.LambdaFunctionImpl;
import platform.pure.metamodel.function.property.PropertyImpl;
import platform.pure.metamodel.multiplicity.Multiplicity;
import platform.pure.metamodel.relationship.GeneralizationImpl;
import platform.pure.metamodel.type.EnumImpl;
import platform.pure.metamodel.type.Enumeration;
import platform.pure.metamodel.type.EnumerationImpl;
import platform.pure.metamodel.type.Type;
import platform.pure.metamodel.type.generics.InferredGenericTypeImpl;
import platform.pure.metamodel.type.generics.UserDefinedGenericTypeImpl;
import platform.pure.metamodel.valuespecification.AtomicValueImpl;
import org.eclipse.collections.api.factory.Lists;
import org.eclipse.collections.api.list.MutableList;
import org.finos.legend.pure.m3.module.MetadataAccess;
import org.finos.legend.pure.m3.module.sourceModule.topLevel.CompilationContext;
import org.finos.legend.pure.m3.module.sourceModule.topLevel.CompilationError;
import org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.helper._FunctionType;
import org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.helper._GenericType;
import org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.structural.AnnotationCompiler;
import org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.structural.SourceInformationCompiler;
import org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.helper._G_PackageableElement;

import java.util.Objects;

/**
 * Handler for Enumeration.
 */
public final class EnumerationHandler
{
    private EnumerationHandler()
    {
    }

    public static Enumeration firstPass(platform.pure.protocol.grammar.type.Enumeration grammar, MetadataAccess model, org.finos.legend.pure.m3.module.sourceModule.topLevel.CompilationContext context)
    {
        return new EnumerationImpl() // the classifierGenericType is set in the secondPass
                ._name(grammar._name());
    }

    public static Enumeration secondPass(EnumerationImpl result, platform.pure.protocol.grammar.type.Enumeration grammar, MutableList<String> imports, MetadataAccess model, CompilationContext context)
    {
        // Add generalization: every user-defined enumeration extends Enum
        Type enumType = (Type) model.getElement("platform::pure::metamodel::type::Enum");
        Type propertyType = (Type) model.getElement("platform::pure::metamodel::function::property::Property");
        Type enumerationType = (Type) model.getElement("platform::pure::metamodel::type::Enumeration");
        Multiplicity pureOne = (Multiplicity) model.getElement("platform::pure::metamodel::multiplicity::PureOne");

        // GenericType for this specific enumeration (e.g., CC_GeographicEntityType)
        UserDefinedGenericTypeImpl enumGT = _GenericType.buildUserDefinedGenericType(result, model);
        // GenericType for Enumeration<E> parameterized with this enum type
        UserDefinedGenericTypeImpl enumerationOfE = _GenericType.buildUserDefinedGenericType(enumerationType, model)
                ._typeArguments(Lists.mutable.with(enumGT));

        // Check for duplicate enum value names, in the order they are written
        var names = grammar._properties().collect(platform.pure.protocol.grammar.function.property.Property::_name);
        names.select(name -> names.count(name::equals) > 1).distinct()
                .each(name -> context.addError(new CompilationError(
                        "Duplicate enum value '" + name + "'",
                        SourceInformationCompiler.compile(grammar._p_sourceInformation(), context.getSourceId(), model))));

        // Create one Property per enum value, each with a defaultValue containing the Enum instance.
        // Push sub-element caller path so stereotype/tag refs on each value
        // attribute to {@code EnumName.VALUE} in the reverse index.
        var properties = grammar._properties().collect(grammarProp ->
                context.withCallerSubElement(grammarProp._name(), () ->
        {
            // Create the Enum instance
            EnumImpl enumInstance = new EnumImpl()  // the classifierGenericType is set below
                    ._name(grammarProp._name())
                    ._classifierGenericType(enumGT)
                    ._sourceInformation(SourceInformationCompiler.compile(grammarProp._p_sourceInformation(), context.getSourceId(), model));

            // A lambda whose body is the AtomicValue. Like every default it takes the object the
            // property belongs to — here the enumeration — as `this` (Property.defaultValue is
            // {Owner[1]->V[1]}); the value does not use it.
            platform.pure.metamodel.valuespecification.VariableExpressionImpl thisVar =
                    org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.helper._VariableExpression.newVariableExpression(model)
                            ._name("this")
                            ._genericType(enumerationOfE)
                            ._multiplicity(pureOne);

            // ClassifierGenericType -----
            platform.pure.metamodel.type.FunctionTypeImpl ft = _FunctionType.newFunctionType(model);
            ft._parameters(Lists.mutable.with(thisVar));
            ft._returnType(enumGT);
            ft._returnMultiplicity(pureOne);
            InferredGenericTypeImpl classifierGenericType = _GenericType.buildInferredGenericType((Type) model.getElement("platform::pure::metamodel::function::LambdaFunction"), model)
                    ._typeArguments(org.eclipse.collections.impl.factory.Lists.mutable.with(
                            new platform.pure.metamodel.type.generics.InferredGenericTypeImpl(model)._type(ft)));
            // ClassifierGenericType -----

            LambdaFunctionImpl defaultValueLambda = new LambdaFunctionImpl();
            defaultValueLambda._parameters(Lists.mutable.with(thisVar));
            defaultValueLambda._expressionSequence(Lists.mutable.with(
                    new AtomicValueImpl(model)
                                ._sourceInformation(SourceInformationCompiler.compile(grammarProp._p_sourceInformation(), context.getSourceId(), model))
                                ._value(enumInstance)
                                ._genericType(enumGT)
                                ._multiplicity(pureOne)
                    )
            )._classifierGenericType(classifierGenericType);




            // Create the Property: Property<Enumeration<E>, E | 1>
            int annotErrorsBefore = context.currentErrorCount();
            platform.pure.metamodel.function.property.Property value = new PropertyImpl(
                            _GenericType.buildUserDefinedGenericType(propertyType, model)
                            ._typeArguments(Lists.mutable.with(enumerationOfE, enumGT))
                            ._multiplicityArguments(Lists.mutable.with(pureOne))
                        )._aggregation((platform.pure.metamodel.function.property.AggregationKind) org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.helper._Enumeration.resolveEnumValue("platform::pure::metamodel::function::property::AggregationKind", "None", model))
                         ._name(grammarProp._name())
                         ._owner(result)
                         ._genericType(enumGT)
                         ._multiplicity(pureOne)
                         ._defaultValue(defaultValueLambda)
                         ._stereotypes(grammarProp._stereotypes()
                                 .collect(s -> AnnotationCompiler.resolveStereotype(s, imports, model, context))
                                 .select(Objects::nonNull))
                         ._taggedValues(grammarProp._taggedValues()
                                 .collect(tv -> AnnotationCompiler.resolveTaggedValue(tv, imports, model, context))
                                 .select(Objects::nonNull))
                         ._sourceInformation(SourceInformationCompiler.compile(grammarProp._p_sourceInformation(), context.getSourceId(), model));
            context.enrichCurrentErrorsFrom(annotErrorsBefore, "property '" + grammarProp._name() + "'");
            return value;
        }));

        org.eclipse.collections.api.list.MutableList<platform.pure.metamodel.function.property.Property> props =
                (org.eclipse.collections.api.list.MutableList) properties;

        result._classifierGenericType(enumerationOfE)
                ._generalizations(Lists.mutable.with(
                        new GeneralizationImpl(model)
                                ._general(_GenericType.buildUserDefinedGenericType(enumType, model))
                                ._specific(result)))
                ._properties(props)
                ._stereotypes(grammar._stereotypes()
                        .collect(s -> AnnotationCompiler.resolveStereotype(s, imports, model, context))
                        .select(Objects::nonNull))
                ._taggedValues(grammar._taggedValues()
                        .collect(tv -> AnnotationCompiler.resolveTaggedValue(tv, imports, model, context))
                        .select(Objects::nonNull))
                ._sourceInformation(SourceInformationCompiler.compile(grammar._p_sourceInformation(), context.getSourceId(), model));

        context.enrichCurrentErrors("enumeration '" + _G_PackageableElement.fullPath(grammar) + "'");
        return result;
    }

    public static Enumeration thirdPass(Enumeration cls, platform.pure.protocol.grammar.type.Enumeration grammar, CompilationContext context)
    {
        return cls;
    }

}
