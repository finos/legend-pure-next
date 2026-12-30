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

import org.eclipse.collections.api.factory.Lists;
import org.eclipse.collections.api.list.MutableList;
import org.finos.legend.pure.m3.module.sourceModule.topLevel.CompilationContext;
import org.finos.legend.pure.m3.module.sourceModule.topLevel.CompilationError;
import org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.helper._GenericType;
import org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.helper._GenericTypeOperation;
import org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.helper._Multiplicity;
import org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.helper._Variance;
import org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.helper._Variance.Position;
import platform.pure.metamodel.SourceInformation;
import platform.pure.metamodel.multiplicity.Multiplicity;
import platform.pure.metamodel.multiplicity.MultiplicityParameter;
import platform.pure.metamodel.relation.Column;
import platform.pure.metamodel.relation.GenericTypeOperation;
import platform.pure.metamodel.relation.RelationType;
import platform.pure.metamodel.type.Class;
import platform.pure.metamodel.type.FunctionType;
import platform.pure.metamodel.type.Type;
import platform.pure.metamodel.type.generics.GenericType;
import platform.pure.metamodel.type.generics.GenericTypeValue;
import platform.pure.metamodel.type.generics.TypeParameter;

/**
 * A class uses its parameters where their variance allows it: {@code Holder<Integer>} is a {@code Holder<Any>}, so that what
 * a {@code Holder<T>} says of {@code T} must stay true of a type above it. What gives a {@code T} can say so, what takes one
 * is for a contravariant parameter ({@code Consumer<-U>}), and an invariant one ({@code Both<=V>}) does both.
 *
 * <p>It is the same for a multiplicity parameter: {@code Source<|1>} is a {@code Source<|*>}, what takes an {@code m} is for a
 * contravariant one ({@code Takes<|-m>}), and an invariant one ({@code Step<|=m>}) does both.</p>
 */
public final class VarianceValidator
{
    private VarianceValidator()
    {
        // static utility
    }

    /** A parameter of the class found where its variance does not allow it, and how it is used there. */
    private record Misused(String kind, String name, String variance, Position position)
    {
    }

    public static void validate(Class cls, CompilationContext context)
    {
        if (cls._typeParameters().isEmpty() && cls._multiplicityParameters().isEmpty())
        {
            return;
        }
        cls._properties().forEach(p -> report(cls, p._genericType(), p._multiplicity(), Position.GIVES, "the type of property '" + p._name() + "'", p._sourceInformation(), context));
        cls._qualifiedProperties().forEach(qp ->
        {
            qp._parameters().reject(v -> "this".equals(v._name())).forEach(v ->
                    report(cls, v._genericType(), v._multiplicity(), Position.TAKES, "parameter '" + v._name() + "' of qualified property '" + qp._name() + "'", qp._sourceInformation(), context));
            report(cls, qp._genericType(), qp._multiplicity(), Position.GIVES, "the return type of qualified property '" + qp._name() + "'", qp._sourceInformation(), context);
        });
        cls._generalizations().forEach(g -> report(cls, g._general(), null, Position.GIVES, "the super type", cls._sourceInformation(), context));
    }

    private static void report(Class cls, GenericType type, Multiplicity multiplicity, Position position, String where, SourceInformation sourceInformation, CompilationContext context)
    {
        String printed = _GenericType.print(type) + (multiplicity == null ? "" : _Multiplicity.print(multiplicity));
        misused(cls, type, multiplicity, position).distinctBy(m -> m.kind() + m.name()).forEach(m -> context.addError(new CompilationError(
                m.kind() + " parameter '" + m.name() + "' of class '" + cls._name() + "' is " + m.variance() + " and is used as " + m.position().use()
                        + " in " + where + " (" + printed + ")", sourceInformation)));
    }

    private static MutableList<Misused> misused(Class cls, GenericType type, Multiplicity multiplicity, Position position)
    {
        return misused(cls, type, position).withAll(misused(cls, multiplicity, position));
    }

    private static MutableList<Misused> misused(Class cls, Multiplicity multiplicity, Position position)
    {
        return cls._multiplicityParameters().select(own -> own == multiplicity && !position.allows(own))
                .collect(own -> new Misused("Multiplicity", own._name(), _Variance.isContravariant(own) ? "contravariant" : "covariant", position)).toList();
    }

    private static MutableList<Misused> misused(Class cls, GenericType type, Position position)
    {
        if (type instanceof GenericTypeOperation operation)
        {
            // Of T-Z, the more columns Z has the fewer are left
            return misused(cls, operation._left(), position)
                    .withAll(misused(cls, operation._right(), _GenericTypeOperation.isDifference(operation) ? position.opposite() : position));
        }
        if (!(type instanceof GenericTypeValue value))
        {
            return Lists.mutable.empty();
        }
        Type raw = value._type();
        if (raw instanceof TypeParameter tp)
        {
            return cls._typeParameters().anySatisfy(own -> own == tp) && !position.allows(tp)
                    ? Lists.mutable.with(new Misused("Type", tp._name(), _Variance.isContravariant(tp) ? "contravariant" : "covariant", position))
                    : Lists.mutable.empty();
        }
        if (raw instanceof FunctionType ft)
        {
            return Lists.mutable.withAll(ft._parameters().flatCollect(p -> misused(cls, p._genericType(), p._multiplicity(), position.opposite())))
                    .withAll(misused(cls, ft._returnType(), ft._returnMultiplicity(), position));
        }
        if (raw instanceof RelationType rt)
        {
            return Lists.mutable.withAll(rt._columns()).flatCollect(c -> misused(cls, ((Column) c)._genericType(), ((Column) c)._multiplicity(), position));
        }
        MutableList<TypeParameter> declared = raw instanceof Class c && c._typeParameters() != null ? c._typeParameters() : Lists.mutable.empty();
        MutableList<Misused> result = Lists.mutable.empty();
        value._typeArguments().forEachWithIndex((argument, i) ->
                result.addAll(misused(cls, argument, i < declared.size() ? position.ofArgument(declared.get(i)) : position)));
        MutableList<MultiplicityParameter> declaredMultiplicities = raw instanceof Class c && c._multiplicityParameters() != null ? c._multiplicityParameters() : Lists.mutable.empty();
        value._multiplicityArguments().forEachWithIndex((argument, i) ->
                result.addAll(misused(cls, argument, i < declaredMultiplicities.size() ? position.ofArgument(declaredMultiplicities.get(i)) : position)));
        return result;
    }
}
