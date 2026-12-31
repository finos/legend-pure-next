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

import platform.pure.metamodel.type.ClassImpl;
import platform.pure.metamodel.type.Type;
import platform.pure.metamodel.type.generics.GenericType;
import platform.pure.metamodel.type.generics.TypeParameter;
import platform.pure.metamodel.type.generics.UserDefinedGenericTypeImpl;
import platform.pure.metamodel.valuespecification.VariableExpression;
import platform.pure.metamodel.valuespecification.VariableExpressionImpl;
import org.eclipse.collections.api.factory.Lists;
import org.eclipse.collections.api.list.MutableList;
import org.finos.legend.pure.m3.module.MetadataAccess;
import org.finos.legend.pure.m3.module.sourceModule.topLevel.CompilationContext;
import org.finos.legend.pure.m3.module.sourceModule.topLevel.CompilationError;
import org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.resolution.valueSpecification.AtomicValueResolver;
import org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.PureLanguageCompilerContext;
import org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.helper._GenericType;
import org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.helper._Lambda;
import org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.helper._Multiplicity;
import org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.helper._PackageableElement;
import org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.helper._Type;
import org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.helper._VariableExpression;
import org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.resolution.FunctionDefinitionResolver;
import org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.structural.AnnotationCompiler;
import org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.structural.ConstraintCompiler;
import org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.structural.GeneralizationCompiler;
import org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.structural.GenericTypeCompiler;
import org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.structural.PropertyCompiler;
import org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.structural.QualifiedPropertyCompiler;
import org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.structural.SourceInformationCompiler;
import org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.structural.VariableCompiler;
import org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.helper._Variance;
import org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.structural.VarianceValidator;
import org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.helper._G_PackageableElement;

import java.util.Objects;

/**
 * Handler for Class.
 */
public final class ClassHandler
{
    private ClassHandler()
    {
    }

    public static platform.pure.metamodel.type.Class firstPass(platform.pure.protocol.grammar.type.Class grammar, MetadataAccess model, org.finos.legend.pure.m3.module.sourceModule.topLevel.CompilationContext context)
    {
        ClassImpl result = new ClassImpl() // the classifierGenericType is set in the secondPass
                   ._name(grammar._name());

        // Known before any type is compiled: a type which names this class is checked against them.
        // Compile and set type parameters (e.g., T, U for Class<T, U>)
        MutableList<TypeParameter> typeParameters = grammar._typeParameters()
                .collect(tp -> GenericTypeCompiler.compileTypeParameter(tp, result, model))
                .select(Objects::nonNull);
        if (typeParameters.notEmpty())
        {
            result._typeParameters(typeParameters);
        }

        // Compile and set multiplicity parameters (e.g., m for Class<T|m>)
        MutableList<platform.pure.metamodel.multiplicity.MultiplicityParameter> multiplicityParameters = grammar._multiplicityParameters()
                .select(Objects::nonNull)
                .collect(mp -> org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.structural.MultiplicityCompiler.compileMultiplicityParameter(mp, result, model)
                        ._variance(_Variance.compile(mp._variance(), model)));
        if (multiplicityParameters.notEmpty())
        {
            result._multiplicityParameters(multiplicityParameters);
        }
        return result;
    }

    public static platform.pure.metamodel.type.Class secondPass(ClassImpl result, platform.pure.protocol.grammar.type.Class grammar, MutableList<String> imports, MetadataAccess model, CompilationContext context)
    {
        MutableList<TypeParameter> typeParameters = result._typeParameters();
        MutableList<platform.pure.metamodel.multiplicity.MultiplicityParameter> multiplicityParameters = result._multiplicityParameters();

        // Register declared type/multiplicity params in scope so property GenericType references reuse the same objects
        PureLanguageCompilerContext plcc = context.compilerContextExtensions(PureLanguageCompilerContext.class);
        plcc.setEnclosingOwner(result);

        // Build the owner GenericType: for Pair<U,V> this is Pair<U,V>, not just Pair
        UserDefinedGenericTypeImpl ownerGenericType = _GenericType.buildUserDefinedGenericType(result, model);
        if (typeParameters.notEmpty())
        {
            ownerGenericType._typeArguments(
                    typeParameters.collect(tp ->
                            _GenericType.buildUserDefinedGenericType(tp, model)));
        }
        if (multiplicityParameters.notEmpty())
        {
            ownerGenericType._multiplicityArguments(
                    multiplicityParameters.collect(mp -> mp));
        }

        // Per-property compile attributes references to the sub-element path
        // (e.g. {@code MyClass.bar}) rather than the enclosing Class, so the
        // reverse index shows which property uses each referenced type.
        MutableList<platform.pure.metamodel.function.property.Property> properties = grammar._properties()
                .collect(p -> context.withCallerSubElement(p._name(),
                        () -> PropertyCompiler.compile(p, ownerGenericType, imports, model, context)))
                .select(Objects::nonNull);
        properties.forEach(p -> ((platform.pure.metamodel.function.property.PropertyImpl) p)._owner(result));

        result._properties(properties)
                ._generalizations(grammar._generalizations().isEmpty()
                        ? Lists.mutable.with(new platform.pure.metamodel.relationship.GeneralizationImpl(model)
                                ._general(_GenericType.buildUserDefinedGenericType((Type) model.getElement("platform::pure::metamodel::type::Any"), model))
                                ._specific(result))
                        : grammar._generalizations()
                                .collect(g -> GeneralizationCompiler.compile(g, result, imports, model, context))
                                .select(Objects::nonNull))
                ._stereotypes(grammar._stereotypes()
                        .collect(s -> AnnotationCompiler.resolveStereotype(s, imports, model, context))
                        .select(Objects::nonNull))
                ._taggedValues(grammar._taggedValues()
                        .collect(tv -> AnnotationCompiler.resolveTaggedValue(tv, imports, model, context))
                        .select(Objects::nonNull))
                ._classifierGenericType(
                        _GenericType.buildUserDefinedGenericType((Type) model.getElement("platform::pure::metamodel::type::Class"), model)
                                ._typeArguments(Lists.mutable.with(ownerGenericType)))
                ._sourceInformation(SourceInformationCompiler.compile(grammar._p_sourceInformation(), context.getSourceId(), model));

        // Compile type variables (e.g., Class Foo(x:Integer[1]))
        if (grammar._typeVariables() != null && grammar._typeVariables().notEmpty())
        {
            result._typeVariables(grammar._typeVariables()
                    .collect(v -> VariableCompiler.compileParameter(v, imports, model, context))
                    .select(Objects::nonNull));
        }

        if (grammar._constraints() != null && grammar._constraints().notEmpty())
        {
            result._constraints(grammar._constraints().collect(gc -> ConstraintCompiler.compile(gc, imports, model, context)));
        }

        MutableList<platform.pure.metamodel.function.property.QualifiedProperty> qualifiedProperties = grammar._qualifiedProperties()
                .collect(qp -> context.withCallerSubElement(qp._id(),
                        () -> QualifiedPropertyCompiler.compile(qp, ownerGenericType, imports, model, context)))
                .select(Objects::nonNull);
        qualifiedProperties.forEach(qp -> ((platform.pure.metamodel.function.property.QualifiedPropertyImpl) qp)._owner(result));
        // A qualified property declared again with the same parameters has the id of the first: nothing could
        // tell one from the other.
        grammar._qualifiedProperties().forEachWithIndex((qp, i) ->
        {
            if (grammar._qualifiedProperties().take(i).anySatisfy(earlier -> earlier._id().equals(qp._id())))
            {
                context.addError(new CompilationError(
                        "Qualified property '" + qp._name() + "' is declared more than once with the same parameters",
                        org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.structural.SourceInformationCompiler.compile(qp._p_sourceInformation(), context.getSourceId(), model)));
            }
        });
        result._qualifiedProperties(qualifiedProperties);

        context.enrichCurrentErrors("class '" + _G_PackageableElement.fullPath(grammar) + "'");
        return result;
    }

    /**
     * Third pass: resolve expression sequences in qualified properties
     * and validate return type/multiplicity compatibility.
     */
    public static platform.pure.metamodel.type.Class thirdPass(platform.pure.metamodel.type.Class cls, platform.pure.protocol.grammar.type.Class grammar,
                                  MutableList<String> imports, MetadataAccess model, CompilationContext context)
    {
        // Set in-scope type/multiplicity params so inner FunctionExpressions in qualified
        // properties can validate that unresolved params come from this class.
        context.compilerContextExtensions(PureLanguageCompilerContext.class).setEnclosingOwner(cls);

        // Push type variables into scope so they are visible in qualifiers and constraints
        if (cls._typeVariables() != null && cls._typeVariables().notEmpty())
        {
            context.compilerContextExtensions(PureLanguageCompilerContext.class).pushScope(Lists.mutable.withAll(cls._typeVariables()));
        }

        if (!_Type.hasConsistentOrder(cls, model))
        {
            context.addErrorWithoutContext(new CompilationError(
                    "The super types of class '" + _PackageableElement.path(cls) + "' are in contradicting orders: "
                            + cls._generalizations().collect(g -> _PackageableElement.path((platform.pure.metamodel.PackageableElement) _GenericType.type(g._general()))).makeString("'", "', '", "'"),
                    cls._sourceInformation()));
        }

        VarianceValidator.validate(cls, context);

        QualifiedPropertyCompiler.resolveAndValidate(cls._qualifiedProperties(), model, context);

        InheritedPropertyValidator.validateQualifiedProperties(cls, model, context);

        // Resolve constraint expression sequences
        if (grammar != null)
        {
            resolveClassConstraints(cls, grammar, imports, model, context);
        }

        // Resolve and validate default value lambdas on properties
        if (cls._properties() != null)
        {
            cls._properties().forEach(prop ->
            {
                // Any multiplicity can have a default: a property not given a value reads its default, and one
                // given a value, empty included, reads that value (testNewOptionalDefaultSetToEmptyIsEmpty).
                if (prop._defaultValue() != null)
                {
                    platform.pure.metamodel.function.LambdaFunction lambda = prop._defaultValue();
                    if (lambda._expressionSequence() != null && lambda._expressionSequence().notEmpty())
                    {
                        // Build a 'this' variable of the owning class type and push it into scope
                        GenericType ownerGenericType = cls._classifierGenericType() != null
                                && _GenericType.typeArguments(cls._classifierGenericType()) != null
                                && _GenericType.typeArguments(cls._classifierGenericType()).notEmpty()
                                ? _GenericType.typeArguments(cls._classifierGenericType()).getFirst()
                                : _GenericType.buildUserDefinedGenericType(cls, model);
                        platform.pure.metamodel.valuespecification.VariableExpressionImpl thisVar =
                                _VariableExpression.newVariableExpression(model)
                                        ._name("this")
                                        ._genericType(ownerGenericType)
                                        ._multiplicity((platform.pure.metamodel.multiplicity.Multiplicity)
                                                model.getElement("platform::pure::metamodel::multiplicity::PureOne"));
                        context.compilerContextExtensions(PureLanguageCompilerContext.class).pushScope(Lists.mutable.with(thisVar));

                        try
                        {
                            // Resolve expression sequence through the third-pass compiler: what the default refers
                            // to is referred to by the property (MyClass.bar), as in its compilation, not by the class.
                            lambda._expressionSequence(context.withCallerSubElement(prop._name(),
                                    () -> FunctionDefinitionResolver.resolveExpressionSequence(lambda._expressionSequence(), model, context)));
                            // A default is a function of the object it is read on: `this` is its parameter, so
                            // its type is {Owner[1]->V[1]} (Property.defaultValue in m3).
                            lambda._parameters(Lists.mutable.with(thisVar));
                            // The type variables of the class it reads are given to it with the object
                            lambda._openVariables(AtomicValueResolver.openVariables(lambda));
                            // Set the classifierGenericType on the lambda now that its body is resolved
                            lambda._classifierGenericType(_Lambda.getLambdaClassifierGenericType(model, lambda));
                        }
                        finally
                        {
                            context.compilerContextExtensions(PureLanguageCompilerContext.class).popScope();
                        }
                        // Validate type and multiplicity of the resolved default value
                        platform.pure.metamodel.valuespecification.ValueSpecification lastExpr =
                                lambda._expressionSequence().getLast();
                        platform.pure.metamodel.SourceInformation srcInfo =
                                prop._sourceInformation();

                        // Type check: the default must conform to the property's type, a subtype (Nil, the type
                        // of an empty default, included) as anywhere else (defaultValue_subtype).
                        if (lastExpr._genericType() != null && _GenericType.type(lastExpr._genericType()) != null
                                && prop._genericType() != null && _GenericType.type(prop._genericType()) != null)
                        {
                            if (!_GenericType.isCompatible(prop._genericType(), lastExpr._genericType(), context.compilerContextExtensions(PureLanguageCompilerContext.class).inScopeParamKeys(), model))
                            {
                                context.addError(new CompilationError(
                                        "Default value type mismatch: expected " + _GenericType.print(prop._genericType())
                                                + " but got " + _GenericType.print(lastExpr._genericType()),
                                        srcInfo));
                            }
                        }
                        // Multiplicity check
                        if (lastExpr._multiplicity() != null
                                && !_Multiplicity.subsumes(
                                        prop._multiplicity(), lastExpr._multiplicity(), context.compilerContextExtensions(PureLanguageCompilerContext.class).inScopeParamKeys()))
                        {
                            context.addError(new CompilationError(
                                    "Default value multiplicity mismatch: expected " + _Multiplicity.print(prop._multiplicity())
                                            + " but got " + _Multiplicity.print(lastExpr._multiplicity()),
                                    srcInfo));
                        }
                    }
                }
            });
        }

        InheritedPropertyValidator.validateProperties(cls, model, context);

        if (cls._typeVariables() != null && cls._typeVariables().notEmpty())
        {
            context.compilerContextExtensions(PureLanguageCompilerContext.class).popScope();
        }

        context.compilerContextExtensions(PureLanguageCompilerContext.class).clearEnclosingOwner();

        return cls;
    }

    private static void resolveClassConstraints(platform.pure.metamodel.type.Class cls, platform.pure.protocol.grammar.type.Class grammar,
                                                MutableList<String> imports, MetadataAccess model, CompilationContext context)
    {
        if (grammar._constraints() == null || grammar._constraints().isEmpty())
        {
            return;
        }

        GenericType ownerGenericType = cls._classifierGenericType() != null
                && _GenericType.typeArguments(cls._classifierGenericType()) != null
                && _GenericType.typeArguments(cls._classifierGenericType()).notEmpty()
                ? _GenericType.typeArguments(cls._classifierGenericType()).getFirst()
                : _GenericType.buildUserDefinedGenericType(cls, model);
        VariableExpressionImpl thisVar = _VariableExpression.newVariableExpression(model)
                ._name("this")
                ._genericType(ownerGenericType)
                ._multiplicity((platform.pure.metamodel.multiplicity.Multiplicity) model.getElement("platform::pure::metamodel::multiplicity::PureOne"));
        context.compilerContextExtensions(PureLanguageCompilerContext.class).pushScope(Lists.mutable.with(thisVar));

        try
        {
            // Type variables become extra lambda parameters so they are bound, not open
            MutableList<VariableExpression> parameters = Lists.mutable.with(thisVar);
            if (cls._typeVariables() != null)
            {
                parameters.addAll(cls._typeVariables());
            }
            ConstraintCompiler.resolveConstraints(cls._constraints(), parameters, model, context);
        }
        finally
        {
            context.compilerContextExtensions(PureLanguageCompilerContext.class).popScope();
        }
    }

}
