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
import org.eclipse.collections.api.block.predicate.Predicate;
import org.finos.legend.pure.m3.module.MetadataAccess;
import org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.ParametersBinding;
import org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.PlainParametersBinding;
import platform.pure.metamodel.multiplicity.ConcreteMultiplicity;
import platform.pure.metamodel.multiplicity.Multiplicity;
import platform.pure.metamodel.multiplicity.MultiplicityParameter;
import platform.pure.metamodel.multiplicity.NilMultiplicityImpl;
import platform.pure.metamodel.multiplicity.UndefinedMultiplicityImpl;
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
import platform.pure.protocol.grammar.Enum_Pointer;

/**
 * The variance of the type and multiplicity parameters of a class: {@code T} is covariant, {@code -T} contravariant,
 * {@code =T} invariant, and the same for {@code |m}, {@code |-m} and {@code |=m}.
 *
 * <p>The argument of an invariant parameter can be {@code ?}: a type or a multiplicity which is not known. Where the
 * parameter is resolved to it, what is given is an {@code Any} or a {@code [*]}, and nothing but a {@code Nil} or a
 * {@code [!]} can be taken.</p>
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
            return ofArgument(parameter._variance());
        }

        /** See {@link #ofArgument(TypeParameter)}. */
        public Position ofArgument(MultiplicityParameter parameter)
        {
            return ofArgument(parameter._variance());
        }

        private Position ofArgument(Variance variance)
        {
            return is(variance, INVARIANT) ? BOTH : is(variance, CONTRAVARIANT) ? opposite() : this;
        }

        public boolean allows(TypeParameter parameter)
        {
            return allows(parameter._variance());
        }

        public boolean allows(MultiplicityParameter parameter)
        {
            return allows(parameter._variance());
        }

        private boolean allows(Variance variance)
        {
            return is(variance, INVARIANT) || this == (is(variance, CONTRAVARIANT) ? TAKES : GIVES);
        }
    }

    private static final String CONTRAVARIANT = "Contravariant";
    private static final String INVARIANT = "Invariant";

    public static boolean isContravariant(TypeParameter typeParameter)
    {
        return is(typeParameter._variance(), CONTRAVARIANT);
    }

    public static boolean isContravariant(MultiplicityParameter multiplicityParameter)
    {
        return is(multiplicityParameter._variance(), CONTRAVARIANT);
    }

    public static boolean isInvariant(TypeParameter typeParameter)
    {
        return is(typeParameter._variance(), INVARIANT);
    }

    public static boolean isInvariant(MultiplicityParameter multiplicityParameter)
    {
        return is(multiplicityParameter._variance(), INVARIANT);
    }

    /** Covariant when it says nothing. */
    private static boolean is(Variance variance, String name)
    {
        return variance != null && name.equals(variance._name());
    }

    /** The variance written for a parameter. */
    public static Variance compile(Enum_Pointer written, MetadataAccess model)
    {
        return of(written == null ? "Covariant" : written._extraPointerValues().getFirst()._value(), model);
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

    /** The multiplicity parameters of the class a type is of. */
    static MutableList<MultiplicityParameter> multiplicityParametersOf(Type type)
    {
        return type instanceof Class cls && cls._multiplicityParameters() != null ? cls._multiplicityParameters() : Lists.mutable.empty();
    }

    /**
     * As {@link _GenericType#makeAsConcreteAsPossible}, for a type which is given (the one of a result), or taken (the one an
     * argument is expected to have): a parameter resolved to {@code ?} is replaced by what its position tells of it.
     */
    public static GenericType makeAsConcreteAsPossible(GenericType type, ParametersBinding bindings, Position position, MetadataAccess model)
    {
        return _GenericType.makeAsConcreteAsPossible(bindings.hasUnknown() ? withoutUnknown(type, bindings, position, model) : type, bindings, model);
    }

    /** The same for a multiplicity. */
    public static Multiplicity makeAsConcreteAsPossible(Multiplicity multiplicity, ParametersBinding bindings, Position position, MetadataAccess model)
    {
        return _Multiplicity.makeAsConcreteAsPossible(withoutUnknown(multiplicity, bindings, position, model), bindings);
    }

    private static Multiplicity withoutUnknown(Multiplicity multiplicity, ParametersBinding bindings, Position position, MetadataAccess model)
    {
        return multiplicity instanceof MultiplicityParameter mp && bindings.isUnknown(mp) ? unknownMultiplicity(position, model) : multiplicity;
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
            result._parameters(ft._parameters().collect(p -> (VariableExpression) ((VariableExpression) p._copy())._genericType(withoutUnknown(p._genericType(), bindings, position.opposite(), model))
                    ._multiplicity(withoutUnknown(p._multiplicity(), bindings, position.opposite(), model))));
            result._returnType(withoutUnknown(ft._returnType(), bindings, position, model))._returnMultiplicity(withoutUnknown(ft._returnMultiplicity(), bindings, position, model));
            return new InferredGenericTypeImpl(model)._type(result);
        }
        if (raw instanceof RelationType rt)
        {
            ParametersBinding here = PlainParametersBinding.empty();
            rt._columns().forEach(c -> _GenericType.collectReferencedTypeParameters(c._genericType()).select(bindings::isUnknown)
                    .forEach(tp -> here.typeBindings().put(tp._name(), Lists.mutable.with(unknown(position, model)))));
            rt._columns().forEach(c ->
            {
                if (c._multiplicity() instanceof MultiplicityParameter mp && bindings.isUnknown(mp))
                {
                    here.multiplicityBindings().put(mp._name(), Lists.mutable.with(unknownMultiplicity(position, model)));
                }
            });
            return here.typeBindings().isEmpty() && here.multiplicityBindings().isEmpty() ? type : _GenericType.makeAsConcreteAsPossible(type, here, model);
        }
        if (value._typeArguments().isEmpty() && value._multiplicityArguments().isEmpty())
        {
            return type;
        }
        MutableList<TypeParameter> declared = typeParametersOf(raw);
        MutableList<MultiplicityParameter> declaredMultiplicities = multiplicityParametersOf(raw);
        return new InferredGenericTypeImpl(model)._type(raw)
                ._typeArguments(value._typeArguments().collectWithIndex((argument, i) ->
                        withoutUnknown(argument, bindings, i < declared.size() ? position.ofArgument(declared.get(i)) : position, model)))
                ._multiplicityArguments(value._multiplicityArguments().collectWithIndex((argument, i) ->
                        withoutUnknown(argument, bindings, i < declaredMultiplicities.size() ? position.ofArgument(declaredMultiplicities.get(i)) : position, model)));
    }

    private static Multiplicity unknownMultiplicity(Position position, MetadataAccess model)
    {
        return switch (position)
        {
            case GIVES -> _Multiplicity.concreteMultiplicity(0, -1, model);
            case TAKES -> new NilMultiplicityImpl(model);
            case BOTH -> new UndefinedMultiplicityImpl(model);
        };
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
     * Whether a call resolves one of the parameters of the function to a type or a multiplicity which is not known where it
     * cannot: it has to be the one of a single value, that no other can be said to have. The parameter is the argument of an
     * invariant one once in the types of the function's own parameters, directly in the one of a parameter which takes one
     * value at most.
     */
    public static boolean hasMisplacedUnknown(FunctionType functionType, ParametersBinding bindings)
    {
        return bindings.hasUnknown()
                && (invariantArguments(functionType).anySatisfy(tp -> bindings.isUnknown(tp) && !isOfASingleValue(functionType, argument -> isParameter(argument, tp)))
                || invariantMultiplicityArguments(functionType).anySatisfy(mp -> bindings.isUnknown(mp) && !isOfASingleValue(functionType, argument -> isParameter(argument, mp))));
    }

    /** The bindings of a call already resolved, those of the arguments of invariant parameters known as such. */
    public static void markInvariantArguments(ParametersBinding bindings, FunctionType functionType)
    {
        invariantArguments(functionType).distinctBy(TypeParameter::_name).forEach(tp ->
        {
            MutableList<GenericType> bound = bindings.typeBindings().remove(tp._name());
            if (bound != null)
            {
                bindings.addInvariantTypeBinding(tp, bound.getFirst());
            }
        });
        invariantMultiplicityArguments(functionType).distinctBy(MultiplicityParameter::_name).forEach(mp ->
        {
            MutableList<Multiplicity> bound = bindings.multiplicityBindings().remove(mp._name());
            if (bound != null)
            {
                bindings.addInvariantMultiplicityBinding(mp, bound.getFirst());
            }
        });
    }

    /** The parameters of the function which are the argument of an invariant one in the types of its own parameters. */
    private static MutableList<TypeParameter> invariantArguments(FunctionType functionType)
    {
        return Lists.mutable.withAll(functionType._parameters()).flatCollect(p -> invariantArgumentsIn(p._genericType()))
                .selectInstancesOf(GenericTypeValue.class).collect(GenericTypeValue::_type).selectInstancesOf(TypeParameter.class);
    }

    /** See {@link #invariantArguments}. */
    private static MutableList<MultiplicityParameter> invariantMultiplicityArguments(FunctionType functionType)
    {
        return Lists.mutable.withAll(functionType._parameters()).flatCollect(p -> invariantArgumentsIn(p._genericType())).selectInstancesOf(MultiplicityParameter.class);
    }

    private static boolean isOfASingleValue(FunctionType functionType, Predicate<Object> isParameter)
    {
        return functionType._parameters().sumOfInt(p -> invariantArgumentsIn(p._genericType()).count(isParameter)) == 1
                && functionType._parameters().anySatisfy(p -> takesOneAtMost(p) && p._genericType() instanceof GenericTypeValue value && invariantArgumentsOf(value).anySatisfy(isParameter));
    }

    private static boolean takesOneAtMost(VariableExpression parameter)
    {
        Long upper = _Multiplicity.upperBound(parameter._multiplicity());
        return parameter._multiplicity() instanceof ConcreteMultiplicity && upper != null && upper <= 1;
    }

    /** The arguments a type gives for invariant parameters: types, then multiplicities. */
    private static MutableList<Object> invariantArgumentsOf(GenericTypeValue value)
    {
        MutableList<Object> types = typeParametersOf(value._type()).zip(value._typeArguments()).select(pair -> isInvariant(pair.getOne())).collect(pair -> (Object) pair.getTwo());
        return types.withAll(multiplicityParametersOf(value._type()).zip(value._multiplicityArguments()).select(pair -> isInvariant(pair.getOne())).collect(pair -> (Object) pair.getTwo()));
    }

    /** The same for a type and all those it is made of. */
    private static MutableList<Object> invariantArgumentsIn(GenericType type)
    {
        if (!(type instanceof GenericTypeValue value))
        {
            return Lists.mutable.empty();
        }
        if (value._type() instanceof FunctionType ft)
        {
            return Lists.mutable.withAll(ft._parameters()).flatCollect(p -> invariantArgumentsIn(p._genericType())).withAll(invariantArgumentsIn(ft._returnType()));
        }
        return invariantArgumentsOf(value).withAll(Lists.mutable.withAll(value._typeArguments()).flatCollect(_Variance::invariantArgumentsIn));
    }

    private static boolean isParameter(Object argument, TypeParameter typeParameter)
    {
        return argument instanceof GenericTypeValue value && value._type() instanceof TypeParameter tp
                && _GenericType.scopeKey(tp._owner(), tp._name()).equals(_GenericType.scopeKey(typeParameter._owner(), typeParameter._name()));
    }

    private static boolean isParameter(Object argument, MultiplicityParameter multiplicityParameter)
    {
        return argument instanceof MultiplicityParameter mp && _Multiplicity.scopeKey(mp).equals(_Multiplicity.scopeKey(multiplicityParameter));
    }
}
