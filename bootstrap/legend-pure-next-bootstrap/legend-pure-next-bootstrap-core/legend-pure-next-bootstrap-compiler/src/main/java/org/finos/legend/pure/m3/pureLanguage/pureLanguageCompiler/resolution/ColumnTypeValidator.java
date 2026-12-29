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

package org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.resolution;

import org.eclipse.collections.api.list.MutableList;
import org.eclipse.collections.api.set.ImmutableSet;
import org.eclipse.collections.impl.factory.Lists;
import org.eclipse.collections.impl.factory.Sets;
import org.finos.legend.pure.m3.module.sourceModule.topLevel.CompilationContext;
import org.finos.legend.pure.m3.module.sourceModule.topLevel.CompilationError;
import org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.helper._GenericType;
import org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.helper._PackageableElement;
import platform.pure.metamodel.function.LambdaFunction;
import platform.pure.metamodel.function.PackageableFunction;
import platform.pure.metamodel.relation.Column;
import platform.pure.metamodel.relation.RelationType;
import platform.pure.metamodel.type.generics.CompilerNotSetGenericType;
import platform.pure.metamodel.type.generics.GenericType;
import platform.pure.metamodel.type.generics.UndefinedGenericType;
import platform.pure.metamodel.valuespecification.AtomicValue;
import platform.pure.metamodel.valuespecification.Collection;
import platform.pure.metamodel.valuespecification.FunctionExpression;
import platform.pure.metamodel.valuespecification.ValueSpecification;

/**
 * Refuses a column nothing gives a type to: {@code ~a} takes its type from the relation it is used with, or says it
 * ({@code ~a:String[1]}). What gives it one can be anywhere in its statement, so a statement is checked once resolved.
 */
final class ColumnTypeValidator
{
    private static final String RELATION_PACKAGE = "platform::pure::functions::relation::";
    // What `~a` and `~[a, b]` are calls of, given the names and what holds the type of the columns.
    private static final ImmutableSet<String> COLUMN_FUNCTIONS = Sets.immutable.with(
            "colSpec_String_1__GenericTypeAndMultiplicityHolder_1__ColSpec_1_",
            "colSpecArray_String_MANY__GenericTypeAndMultiplicityHolder_1__ColSpecArray_1_");

    private ColumnTypeValidator()
    {
    }

    static void validate(ValueSpecification resolved, CompilationContext context)
    {
        switch (resolved)
        {
            case FunctionExpression call when isAColumn(call) ->
                    namesOf(call._parametersValues().get(0))
                            .reject(name -> hasAType((String) name._value(), call._parametersValues().get(1)._genericType()))
                            .forEach(name -> context.addError(new CompilationError("The type of the column '" + name._value() + "' is unknown", name._sourceInformation())));
            case FunctionExpression call when call._parametersValues() != null -> call._parametersValues().forEach(argument -> validate(argument, context));
            case Collection collection -> collection._values().forEach(value -> validate(value, context));
            case AtomicValue atomic when atomic._value() instanceof LambdaFunction lambda -> lambda._expressionSequence().forEach(statement -> validate(statement, context));
            default ->
            {
            }
        }
    }

    // The functions of the relation package, not others of the same name. The path is read of these only: reading it
    // counts as a reference to the packages it goes through.
    private static boolean isAColumn(FunctionExpression call)
    {
        return call._func() instanceof PackageableFunction function
                && COLUMN_FUNCTIONS.contains(function._name())
                && _PackageableElement.path(function).equals(RELATION_PACKAGE + function._name());
    }

    private static MutableList<AtomicValue> namesOf(ValueSpecification names)
    {
        MutableList<? extends ValueSpecification> values = names instanceof Collection collection ? collection._values() : Lists.mutable.with(names);
        return values.selectInstancesOf(AtomicValue.class).select(value -> value._value() instanceof String);
    }

    // The holder's type is not set while nothing has given one to its columns. One that is not a relation type
    // (a type parameter) is known.
    private static boolean hasAType(String column, GenericType holder)
    {
        return isSet(holder)
                && _GenericType.typeArguments(holder).anySatisfy(held -> !(_GenericType.type(held) instanceof RelationType relation) || relation._columns().anySatisfy(c -> isNamed(c, column) && isSet(c._genericType())));
    }

    private static boolean isNamed(Column column, String name)
    {
        return Boolean.TRUE.equals(column._nameWildCard()) || name.equals(column._name());
    }

    private static boolean isSet(GenericType type)
    {
        return type != null && !(type instanceof CompilerNotSetGenericType) && !(type instanceof UndefinedGenericType);
    }
}
