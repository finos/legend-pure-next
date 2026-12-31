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

import org.eclipse.collections.api.list.MutableList;
import org.eclipse.collections.impl.factory.Lists;
import org.eclipse.collections.impl.factory.Sets;
import org.finos.legend.pure.m3.module.MetadataAccess;
import org.finos.legend.pure.m3.module.sourceModule.topLevel.CompilationContext;
import org.finos.legend.pure.m3.module.sourceModule.topLevel.CompilationError;
import org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.PureLanguageCompilerContext;
import org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.helper._GenericType;
import org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.helper._PackageableElement;
import platform.pure.metamodel.PackageableElement;
import platform.pure.metamodel.SourceInformation;
import platform.pure.metamodel.type.Class;
import platform.pure.metamodel.type.PrimitiveType;
import platform.pure.metamodel.type.Type;
import platform.pure.metamodel.type.generics.GenericType;
import platform.pure.metamodel.valuespecification.VariableExpression;

/**
 * The values given to the type variables of a type ({@code Grid(3)}) are those it declares. A type extended needs them; one
 * only named does without: {@code Grid} is any of them. Mirrors typeVariableValuesValidator.pure.
 */
public final class TypeVariableValuesValidator
{
    private TypeVariableValuesValidator()
    {
        // static utility
    }

    /** A type written with these types of values, kept until the type variables of all types are known. */
    public record Use(Type type, MutableList<GenericType> given, SourceInformation sourceInformation)
    {
    }

    public static void validate(MetadataAccess model, CompilationContext context)
    {
        context.compilerContextExtensions(PureLanguageCompilerContext.class).typeVariableUses().forEach(use ->
        {
            MutableList<VariableExpression> variables = typeVariables(use.type());
            if (variables.size() != use.given().size())
            {
                context.addErrorWithoutContext(new CompilationError(numberMismatch(use.type(), use.given().size()), use.sourceInformation()));
            }
            else
            {
                variables.zip(use.given())
                        .select(pair -> pair.getOne()._genericType() != null && !_GenericType.isCompatible(pair.getOne()._genericType(), pair.getTwo(), Sets.mutable.empty(), model))
                        .forEach(pair -> context.addErrorWithoutContext(new CompilationError("The type variable '" + pair.getOne()._name() + "' of '" + _PackageableElement.path((PackageableElement) use.type())
                                + "' expects " + _GenericType.print(pair.getOne()._genericType()) + ", got " + _GenericType.print(pair.getTwo()), use.sourceInformation())));
            }
        });
    }

    public static String numberMismatch(Type type, int given)
    {
        MutableList<VariableExpression> variables = typeVariables(type);
        return "The type '" + _PackageableElement.path((PackageableElement) type) + "' expects " + variables.size() + " type variable value" + (variables.size() == 1 ? "" : "s")
                + (variables.isEmpty() ? "" : " (" + variables.collect(VariableExpression::_name).makeString(", ") + ")") + ", got " + given;
    }

    public static MutableList<VariableExpression> typeVariables(Type type)
    {
        MutableList<VariableExpression> variables = type instanceof Class cls ? cls._typeVariables() : type instanceof PrimitiveType primitive ? primitive._typeVariables() : null;
        return variables == null ? Lists.mutable.empty() : variables;
    }
}
