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

import org.eclipse.collections.api.factory.Lists;
import org.eclipse.collections.api.list.MutableList;
import org.finos.legend.pure.m3.module.MetadataAccess;
import org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.ParametersBinding;
import org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.PlainParametersBinding;
import platform.pure.metamodel.multiplicity.ConcreteMultiplicity;
import platform.pure.metamodel.relation.RelationType;
import platform.pure.metamodel.type.Class;
import platform.pure.metamodel.type.FunctionType;
import platform.pure.metamodel.type.FunctionTypeImpl;
import platform.pure.metamodel.type.Type;
import platform.pure.metamodel.type.generics.GenericType;
import platform.pure.metamodel.type.generics.GenericTypeValue;
import platform.pure.metamodel.type.generics.InferredGenericTypeImpl;
import platform.pure.metamodel.type.generics.TypeParameter;
import platform.pure.metamodel.type.generics.UndefinedGenericTypeImpl;
import platform.pure.metamodel.type.generics.Variance;
import platform.pure.metamodel.valuespecification.VariableExpression;

/**
 * The variance of type parameters: {@code T} is covariant, {@code -T} contravariant, {@code =T} invariant.
 *
 * <p>The argument of an invariant parameter can be {@code ?}: a type which is not known. Where the parameter is resolved
 * to it, what is given of that type is an {@code Any}, and nothing but a {@code Nil} can be taken.</p>
 */
public final class _Variance
{
    private _Variance()
    {
        // static utility
    }

    /** Whether a value of a type is given, taken, or both. */
    public enum Position
    {
        GIVES("a covariant one"), TAKES("a contravariant one"), BOTH("an invariant one");

        private final String use;

        Position(String use)
        {
            this.use = use;
        }

        public String use()
        {
            return use;
        }

        public Position opposite()
        {
            return this == GIVES ? TAKES : this == TAKES ? GIVES : BOTH;
        }

        /** That of the argument of a parameter, for a class which is here. */
        public Position ofArgument(TypeParameter parameter)
        {
            return isInvariant(parameter) ? BOTH : isContravariant(parameter) ? opposite() : this;
        }

        public boolean allows(TypeParameter parameter)
        {
            return isInvariant(parameter) || this == (isContravariant(parameter) ? TAKES : GIVES);
        }
    }

    public static boolean isContravariant(TypeParameter typeParameter)
    {
        return is(typeParameter, "Contravariant");
    }

    public static boolean isInvariant(TypeParameter typeParameter)
    {
        return is(typeParameter, "Invariant");
    }

    private static boolean is(TypeParameter typeParameter, String variance)
    {
        return typeParameter._variance() != null && variance.equals(typeParameter._variance()._name());
    }

    public static Variance of(String name, MetadataAccess model)
    {
        return (Variance) _Enumeration.resolveEnumValue("platform::pure::metamodel::type::generics::Variance", name, model);
    }

    /** The type parameters of the class a type is of. */
    static MutableList<TypeParameter> typeParametersOf(Type type)
    {
        return type instanceof Class cls && cls._typeParameters() != null ? cls._typeParameters() : Lists.mutable.empty();
    }

    /**
     * As {@link _GenericType#makeAsConcreteAsPossible}, for a type which is given (the one of a result), or taken (the one an
     * argument is expected to have): a parameter resolved to {@code ?} is replaced by what its position tells of it.
     */
    public static GenericType makeAsConcreteAsPossible(GenericType type, ParametersBinding bindings, Position position, MetadataAccess model)
    {
        return _GenericType.makeAsConcreteAsPossible(bindings.hasUnknown() ? withoutUnknown(type, bindings, position, model) : type, bindings, model);
    }

    private static GenericType withoutUnknown(GenericType type, ParametersBinding bindings, Position position, MetadataAccess model)
    {
        if (!(type instanceof GenericTypeValue value) || value._type() == null)
        {
            return type;
        }
        Type raw = value._type();
        if (raw instanceof TypeParameter tp)
        {
            return bindings.isUnknown(tp) ? unknown(position, model) : type;
        }
        if (raw instanceof FunctionType ft)
        {
            FunctionTypeImpl result = _FunctionType.newFunctionType(model)._typeParameters(ft._typeParameters())._multiplicityParameters(ft._multiplicityParameters())._sourceInformation(_FunctionType.ownSourceInformation(ft));
            result._parameters(ft._parameters().collect(p -> (VariableExpression) ((VariableExpression) p._copy())._genericType(withoutUnknown(p._genericType(), bindings, position.opposite(), model))));
            result._returnType(withoutUnknown(ft._returnType(), bindings, position, model))._returnMultiplicity(ft._returnMultiplicity());
            return new InferredGenericTypeImpl(model)._type(result);
        }
        if (raw instanceof RelationType rt)
        {
            ParametersBinding here = PlainParametersBinding.empty();
            rt._columns().forEach(c -> _GenericType.collectReferencedTypeParameters(c._genericType()).select(bindings::isUnknown)
                    .forEach(tp -> here.typeBindings().put(tp._name(), Lists.mutable.with(unknown(position, model)))));
            return here.typeBindings().isEmpty() ? type : _GenericType.makeAsConcreteAsPossible(type, here, model);
        }
        if (value._typeArguments().isEmpty())
        {
            return type;
        }
        MutableList<TypeParameter> declared = typeParametersOf(raw);
        return new InferredGenericTypeImpl(model)._type(raw)
                ._typeArguments(value._typeArguments().collectWithIndex((argument, i) ->
                        withoutUnknown(argument, bindings, i < declared.size() ? position.ofArgument(declared.get(i)) : position, model)))
                ._multiplicityArguments(value._multiplicityArguments());
    }

    private static GenericType unknown(Position position, MetadataAccess model)
    {
        return switch (position)
        {
            case GIVES -> _GenericType.buildInferredGenericType(model.any(), model);
            case TAKES -> _GenericType.buildInferredGenericType(model.nil(), model);
            case BOTH -> new UndefinedGenericTypeImpl(model);
        };
    }

    /**
     * Whether a call can resolve a parameter of the function to a type which is not known: it is then the one of a single
     * value, that no other can be said to have. The parameter is the argument of an invariant one once in the types of the
     * function's own parameters, directly in the one of a parameter which takes one value at most.
     */
    public static boolean canBeUnknown(FunctionType functionType, TypeParameter typeParameter)
    {
        return functionType._parameters().sumOfInt(p -> invariantUses(p._genericType(), typeParameter)) == 1
                && functionType._parameters().anySatisfy(p -> takesOneAtMost(p) && isInvariantArgument(p._genericType(), typeParameter));
    }

    /** The parameters of the function which are the argument of an invariant one in the types of its own parameters. */
    public static MutableList<TypeParameter> invariantArguments(FunctionType functionType)
    {
        return Lists.mutable.withAll(functionType._parameters()).flatCollect(p -> _GenericType.collectReferencedTypeParameters(p._genericType()))
                .select(tp -> functionType._parameters().anySatisfy(p -> invariantUses(p._genericType(), tp) > 0));
    }

    private static boolean takesOneAtMost(VariableExpression parameter)
    {
        Long upper = _Multiplicity.upperBound(parameter._multiplicity());
        return parameter._multiplicity() instanceof ConcreteMultiplicity && upper != null && upper <= 1;
    }

    private static boolean isInvariantArgument(GenericType type, TypeParameter typeParameter)
    {
        return type instanceof GenericTypeValue value
                && typeParametersOf(value._type()).zip(value._typeArguments()).anySatisfy(pair -> isInvariant(pair.getOne()) && isParameter(pair.getTwo(), typeParameter));
    }

    private static int invariantUses(GenericType type, TypeParameter typeParameter)
    {
        if (!(type instanceof GenericTypeValue value))
        {
            return 0;
        }
        if (value._type() instanceof FunctionType ft)
        {
            return (int) ft._parameters().sumOfInt(p -> invariantUses(p._genericType(), typeParameter)) + invariantUses(ft._returnType(), typeParameter);
        }
        MutableList<TypeParameter> declared = typeParametersOf(value._type());
        return (int) value._typeArguments().zipWithIndex().sumOfInt(pair ->
                pair.getTwo() < declared.size() && isInvariant(declared.get(pair.getTwo())) && isParameter(pair.getOne(), typeParameter)
                        ? 1
                        : invariantUses(pair.getOne(), typeParameter));
    }

    private static boolean isParameter(GenericType type, TypeParameter typeParameter)
    {
        return type instanceof GenericTypeValue value && value._type() instanceof TypeParameter tp
                && _GenericType.scopeKey(tp._owner(), tp._name()).equals(_GenericType.scopeKey(typeParameter._owner(), typeParameter._name()));
    }
}
