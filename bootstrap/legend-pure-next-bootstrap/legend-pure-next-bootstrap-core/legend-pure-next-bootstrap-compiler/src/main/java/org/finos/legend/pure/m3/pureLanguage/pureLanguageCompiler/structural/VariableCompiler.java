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

import platform.pure.metamodel.type.generics.GenericType;
import platform.pure.metamodel.valuespecification.VariableExpression;
import org.eclipse.collections.api.list.MutableList;
import platform.pure.metamodel.type.Type;
import org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.helper._GenericType;
import org.finos.legend.pure.m3.module.MetadataAccess;
import org.finos.legend.pure.m3.module.sourceModule.topLevel.CompilationContext;
import org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.helper._VariableExpression;

/**
 * Compiles a grammar-level {@link platform.pure.protocol.grammar.valuespecification.VariableExpression}
 * into a metamodel-level {@link VariableExpression}, resolving the parameter's
 * generic type and multiplicity.
 */
public final class VariableCompiler
{
    private VariableCompiler()
    {
    }

    /**
     * Compile a grammar VariableExpression (function parameter) into a metamodel VariableExpression.
     * Returns null if the parameter's type cannot be resolved.
     *
     * @param grammarParam the grammar-level variable expression to compile
     * @param imports      import package paths from the enclosing section
     * @param model        the compiled JavaCompiler used for element lookup
     * @param context      the compilation context for error collection
     * @return a fully resolved metamodel VariableExpression, of type Any if its own is unresolvable
     */
    public static VariableExpression compileParameter(platform.pure.protocol.grammar.valuespecification.VariableExpression grammarParam, MutableList<String> imports, MetadataAccess model, CompilationContext context)
    {
        int errorsBefore = context.currentErrorCount();
        GenericType genericType = GenericTypeCompiler.compile(grammarParam._genericType(), imports, model, context);
        if (genericType == null)
        {
            // Anonymous params (inner FunctionType slots like `{X[1]->Y[1]}`) carry
            // no name — skip the `parameter '<name>'` clause for them so the
            // type-not-found error doesn't end up with a bogus `in parameter ''`.
            if (grammarParam._name() != null && !grammarParam._name().isEmpty())
            {
                context.enrichCurrentErrorsFrom(errorsBefore, "parameter '" + grammarParam._name() + "'");
            }
            genericType = _GenericType.buildUserDefinedGenericType((Type) model.getElement("platform::pure::metamodel::type::Any"), model);
        }
        return _VariableExpression.newVariableExpression(model)
                ._name(grammarParam._name() != null ? grammarParam._name() : "")
                ._genericType(genericType)
                ._multiplicity(MultiplicityCompiler.compile(grammarParam._multiplicity(), model, context));
    }
}
