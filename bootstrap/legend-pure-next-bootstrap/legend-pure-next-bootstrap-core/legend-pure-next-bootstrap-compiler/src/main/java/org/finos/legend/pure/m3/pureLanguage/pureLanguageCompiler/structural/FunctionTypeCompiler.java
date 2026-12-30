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

import org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.PureLanguageCompilerContext;
import platform.pure.metamodel.multiplicity.UserDefinedMultiplicityParameterImpl;
import platform.pure.metamodel.multiplicity.MultiplicityParameter;
import platform.pure.metamodel.type.FunctionType;
import platform.pure.metamodel.type.FunctionTypeImpl;
import org.eclipse.collections.api.list.MutableList;
import org.finos.legend.pure.m3.module.MetadataAccess;
import org.finos.legend.pure.m3.module.sourceModule.topLevel.CompilationContext;
import org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.helper._FunctionType;

/**
 * Compiles a grammar-level {@link platform.pure.protocol.grammar.type.FunctionType}
 * into a metamodel-level {@link FunctionType}.
 */
public final class FunctionTypeCompiler
{
    private FunctionTypeCompiler()
    {
    }

    /**
     * Compile a grammar-level {@link platform.pure.protocol.grammar.type.FunctionType}
     * into a metamodel-level {@link FunctionType}.
     */
    public static FunctionType compile(platform.pure.protocol.grammar.type.FunctionType ft, MutableList<String> imports, MetadataAccess model, CompilationContext context)
    {
        FunctionTypeImpl result = _FunctionType.newFunctionType(model);
        if (ft._typeParameters().isEmpty() && ft._multiplicityParameters().isEmpty())
        {
            return compileSignature(ft, result, imports, model, context);
        }
        // The parameters of its own, resolved by each application of the function: they hide those of the same name of
        // the function or class being compiled.
        result._sourceInformation(SourceInformationCompiler.compile(ft._p_sourceInformation(), context.getSourceId(), model));
        result._typeParameters(ft._typeParameters().collect(tp -> GenericTypeCompiler.compileTypeParameter(tp, result, model)));
        result._multiplicityParameters(ft._multiplicityParameters().collect(mp -> (MultiplicityParameter) new UserDefinedMultiplicityParameterImpl(model)._name(mp._name())._owner(result)));
        PureLanguageCompilerContext plcc = context.compilerContextExtensions(PureLanguageCompilerContext.class);
        plcc.pushFunctionTypeOwner(result);
        try
        {
            return compileSignature(ft, result, imports, model, context);
        }
        finally
        {
            plcc.popFunctionTypeOwner();
        }
    }

    private static FunctionType compileSignature(platform.pure.protocol.grammar.type.FunctionType ft, FunctionTypeImpl result, MutableList<String> imports, MetadataAccess model, CompilationContext context)
    {
        if (ft._returnType() != null)
        {
            result._returnType(GenericTypeCompiler.compileOrAny(ft._returnType(), imports, model, context));
        }
        if (ft._returnMultiplicity() != null)
        {
            result._returnMultiplicity(MultiplicityCompiler.compile(ft._returnMultiplicity(), model, context));
        }
        if (ft._parameters() != null && ft._parameters().notEmpty())
        {
            result._parameters(ft._parameters().collect(ve ->
                    VariableCompiler.compileParameter(ve, imports, model, context)));
        }
        return result;
    }
}
