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

package org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.structural;

import platform.pure.metamodel.function.NativeFunction;
import platform.pure.metamodel.function.PackageableFunction;
import platform.pure.metamodel.type.Type;
import org.eclipse.collections.api.factory.Lists;
import org.eclipse.collections.api.list.MutableList;
import org.finos.legend.pure.m3.module.MetadataAccess;
import org.finos.legend.pure.m3.module.sourceModule.topLevel.CompilationContext;
import org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.PureLanguageCompilerContext;
import org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.helper._Function;
import org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.helper._FunctionType;
import org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.helper._GenericType;
import org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.helper._G_PackageableElement;

import java.util.Objects;

/**
 * Shared compilation logic for all {@link PackageableFunction} subtypes
 * (UserDefinedFunction, NativeFunction).
 */
public final class PackageableFunctionCompiler
{
    private PackageableFunctionCompiler()
    {
    }

    /**
     * Compile the common parts of a PackageableFunction: parameters,
     * return type, return multiplicity, type parameters, multiplicity parameters,
     * stereotypes, and tagged values.
     */
    public static PackageableFunction compileShared(
            PackageableFunction result,
            platform.pure.protocol.grammar.function.PackageableFunction grammar,
            MutableList<String> imports,
            MetadataAccess model,
            CompilationContext context)
    {
            result._typeParameters(grammar._typeParameters()
                        .collect(tp -> GenericTypeCompiler.compileTypeParameter(tp, result, model))
                        .select(Objects::nonNull))
                   ._multiplicityParameters(grammar._multiplicityParameters()
                        .<platform.pure.metamodel.multiplicity.MultiplicityParameter>collect(mp -> MultiplicityCompiler.compileMultiplicityParameter(mp, result, model))
                        .select(Objects::nonNull));

        // Register declared type/multiplicity params in scope so GenericTypeCompiler
        // reuses the same TypeParameter/MultiplicityParameter objects for references
        PureLanguageCompilerContext plcc = context.compilerContextExtensions(PureLanguageCompilerContext.class);
        plcc.setEnclosingOwner(result);

        _Function.validateDistinctNames(grammar._parameters().collect(p -> p._name()), context, SourceInformationCompiler.compile(grammar._p_sourceInformation(), context.getSourceId(), model));

        result._parameters(grammar._parameters()
                        .collect(p -> VariableCompiler.compileParameter(p, imports, model, context))
                        .select(Objects::nonNull));

        result._returnGenericType(GenericTypeCompiler.compileOrAny(grammar._returnGenericType(), imports, model, context))
              ._returnMultiplicity(MultiplicityCompiler.compile(grammar._returnMultiplicity(), model, context))
              ._sourceInformation(SourceInformationCompiler.compile(grammar._p_sourceInformation(), context.getSourceId(), model))
              ._classifierGenericType(
                  _GenericType.buildUserDefinedGenericType((Type) model.getElement(
                                result instanceof NativeFunction ? "platform::pure::metamodel::function::NativeFunction"
                                        : "platform::pure::metamodel::function::UserDefinedFunction"), model)
                        ._typeArguments(Lists.mutable.with(
                                _GenericType.buildUserDefinedGenericType(
                                        _FunctionType.newFunctionType(model)
                                                ._parameters(result._parameters())
                                                ._returnType(result._returnGenericType())
                                                ._returnMultiplicity(result._returnMultiplicity()), model))));

        return result;
    }

    /**
     * Compute the fully-qualified path for a grammar PackageableFunction.
     */
    public static String fullPath(platform.pure.protocol.grammar.function.PackageableFunction grammar)
    {
        return _G_PackageableElement.fullPath(grammar);
    }
}

