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

package org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.helper;

import platform.pure.metamodel.SourceInformation;
import platform.pure.metamodel.function.Function;
import platform.pure.metamodel.type.FunctionType;
import platform.pure.metamodel.type.Type;
import platform.pure.metamodel.type.generics.GenericType;
import platform.pure.metamodel.valuespecification.VariableExpression;
import org.eclipse.collections.api.list.ListIterable;
import org.eclipse.collections.api.list.MutableList;
import org.finos.legend.pure.m3.module.MetadataAccess;
import org.finos.legend.pure.m3.module.sourceModule.topLevel.CompilationContext;
import org.finos.legend.pure.m3.module.sourceModule.topLevel.CompilationError;
import org.finos.legend.pure.m3.pureLanguage.metadata.lazyFunctions.FunctionIndexEntry;
import org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.PureLanguageCompilerContext;

/**
 * Helper methods for {@link platform.pure.metamodel.function.Function}.
 */
public class _Function
{
    private _Function()
    {
        // static utility
    }

    /**
     * Resolve the {@code Function<T>} generic type for a given source generic type
     * by walking up the type hierarchy to {@code Function}.
     *
     * <p>For example, given {@code Property<Person, String|*>}, this resolves
     * through the generalization chain to return
     * {@code Function<FunctionType{Person[1]->String[*]}>}.
     *
     * @param genericType the source generic type to resolve
     * @param model       the compiled JavaCompiler (used to look up the Function type)
     * @return the resolved GenericType for Function, or {@code null} if Function
     *         is not in the source's hierarchy
     */
    public static FunctionType resolveFunctionType(GenericType genericType, MetadataAccess model)
    {
        Type functionType = (Type) model.getElement("platform::pure::metamodel::function::Function");
        return (FunctionType) _GenericType.type(_GenericType.typeArguments(_GenericType.resolveForTarget(genericType, functionType, model)).getFirst());
    }

    /**
     * Get the {@link FunctionType} for a function, preferring the cached type
     * from the {@link FunctionIndexEntry} (no element loading) when available,
     * falling back to {@link #resolveFunctionType} for other functions.
     */
    public static FunctionType getFunctionType(Function func, MetadataAccess model)
    {
        if (func instanceof FunctionIndexEntry fie)
        {
            return fie.functionType();
        }
        return resolveFunctionType(func._classifierGenericType(), model);
    }

    /** Reports each name given to more than one of the parameters of a function. */
    public static void validateDistinctNames(ListIterable<String> names, CompilationContext context, SourceInformation sourceInformation)
    {
        names.select(name -> names.count(name::equals) > 1).distinct()
                .forEach(name -> context.addError(new CompilationError("Duplicate parameter name '" + name + "'", sourceInformation)));
    }

    /** Reports each parameter of a lambda named as a variable it could read. */
    public static void validateNotDefined(MutableList<VariableExpression> params, CompilationContext context, SourceInformation sourceInformation)
    {
        params.select(param -> context.compilerContextExtensions(PureLanguageCompilerContext.class).resolveVariable(param._name()) != null)
                .forEach(param -> context.addError(new CompilationError("Variable '" + param._name() + "' is already defined", sourceInformation)));
    }
}
