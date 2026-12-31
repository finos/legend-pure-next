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

package org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.structural;

import platform.pure.metamodel.constraint.Constraint;
import platform.pure.metamodel.constraint.ConstraintImpl;
import platform.pure.metamodel.function.FunctionDefinition;
import platform.pure.metamodel.function.LambdaFunctionImpl;
import platform.pure.metamodel.valuespecification.VariableExpression;
import platform.pure.protocol.grammar.function.LambdaFunction;
import org.eclipse.collections.api.factory.Lists;
import org.eclipse.collections.api.list.MutableList;
import org.finos.legend.pure.m3.module.MetadataAccess;
import org.finos.legend.pure.m3.module.sourceModule.topLevel.CompilationContext;
import platform.pure.metamodel.type.generics.GenericTypeValue;
import org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.helper._Lambda;
import org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.resolution.FunctionDefinitionResolver;

/**
 * Shared compilation utilities for constraints on types (Class, PrimitiveType, etc.).
 */
public final class ConstraintCompiler
{
    private ConstraintCompiler()
    {
    }

    /**
     * Compile a constraint, the types its expressions name included. The expressions are resolved in the third pass, when all
     * functions are available ({@link #resolveConstraints}).
     */
    public static Constraint compile(platform.pure.protocol.grammar.constraint.Constraint grammarConstraint, MutableList<String> imports, MetadataAccess model, CompilationContext context)
    {
        ConstraintImpl c = new ConstraintImpl(model);
        if (grammarConstraint._name() != null)
        {
            c._name(grammarConstraint._name());
        }
        if (grammarConstraint._owner() != null)
        {
            c._owner(grammarConstraint._owner());
        }
        if (grammarConstraint._externalId() != null)
        {
            c._externalId(grammarConstraint._externalId());
        }
        if (grammarConstraint._enforcementLevel() != null)
        {
            c._enforcementLevel(grammarConstraint._enforcementLevel());
        }
        if (grammarConstraint._p_sourceInformation() != null)
        {
            c._sourceInformation(SourceInformationCompiler.compile(grammarConstraint._p_sourceInformation(), context.getSourceId(), model));
        }
        if (grammarConstraint._functionDefinition() instanceof LambdaFunction lambda)
        {
            c._functionDefinition(LambdaCompiler.compile(lambda, imports, model, context));
        }
        if (grammarConstraint._messageFunction() instanceof LambdaFunction lambda)
        {
            c._messageFunction(LambdaCompiler.compile(lambda, imports, model, context));
        }
        return c;
    }

    /**
     * Resolve the expressions of constraints, in the third pass: functions of the variables they can read.
     */
    public static void resolveConstraints(MutableList<Constraint> constraints, MutableList<VariableExpression> parameters, MetadataAccess model, CompilationContext context)
    {
        // The constraint name is part of the caller path, so that references
        // resolved inside the constraint body attribute to
        // {@code Owner.constraintName} in the reverse index.
        constraints.forEach(constraint -> context.withCallerSubElement(constraint._name(), () ->
        {
            resolve(constraint._functionDefinition(), parameters, model, context);
            resolve(constraint._messageFunction(), parameters, model, context);
            return null;
        }));
    }

    private static void resolve(FunctionDefinition function, MutableList<VariableExpression> parameters, MetadataAccess model, CompilationContext context)
    {
        if (function instanceof LambdaFunctionImpl lambda)
        {
            lambda._parameters(Lists.mutable.withAll(parameters).withAll(lambda._parameters()));
            lambda._expressionSequence(FunctionDefinitionResolver.resolveExpressionSequence(lambda._expressionSequence(), model, context));
            lambda._classifierGenericType((GenericTypeValue) _Lambda.getLambdaClassifierGenericType(model, lambda));
        }
    }
}
