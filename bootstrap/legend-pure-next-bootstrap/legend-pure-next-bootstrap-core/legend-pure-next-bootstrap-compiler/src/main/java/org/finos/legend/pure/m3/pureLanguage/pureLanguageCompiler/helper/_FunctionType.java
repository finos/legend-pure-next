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

import platform.pure.metamodel.type.generics.GenericTypeValue;
import platform.pure.metamodel.Inferred;
import platform.pure.metamodel.multiplicity.Multiplicity;
import platform.pure.metamodel.multiplicity.MultiplicityParameter;
import platform.pure.metamodel.type.FunctionType;
import platform.pure.metamodel.type.FunctionTypeImpl;
import platform.pure.metamodel.type.generics.GenericType;
import platform.pure.metamodel.valuespecification.VariableExpression;
import platform.pure.metamodel.valuespecification.VariableExpressionImpl;
import platform.pure.metamodel.function.LambdaFunction;
import platform.pure.metamodel.function.LambdaFunctionImpl;
import platform.pure.metamodel.type.generics.TypeAndMultiplicityParametersOwner;
import platform.pure.metamodel.type.Type;
import platform.pure.metamodel.type.generics.TypeParameter;
import platform.pure.metamodel.type.generics.TypeParameterImpl;
import org.eclipse.collections.api.list.MutableList;
import org.eclipse.collections.api.set.MutableSet;
import org.eclipse.collections.impl.factory.Lists;
import org.eclipse.collections.impl.factory.Sets;
import org.finos.legend.pure.m3.module.MetadataAccess;
import org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.RenamedParametersBinding;
import org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.EnclosedParametersBinding;
import org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.ParametersBinding;
import org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.PlainParametersBinding;

/**
 * Utility methods for {@link FunctionType}.
 */
public final class _FunctionType
{
    private _FunctionType()
    {
    }

    /**
     * Create a new {@link FunctionTypeImpl} anchored at the canonical
     * {@code GenericType_FunctionType} UDPGT — matching Pure's
     * {@code ^FunctionType(...)} which goes through preferCanonicalAnchor.
     * The {@code (model)} ctor wires the canonical anchor; no explicit override.
     */
    public static FunctionTypeImpl newFunctionType(MetadataAccess model)
    {
        return new FunctionTypeImpl(model);
    }

    /**
     * Check whether {@code actual} FunctionType is compatible with {@code declared}.
     * Parameters are contravariant (input), return type is covariant (output).
     *
     * @param contravariant if true, the check is in a contravariant position (directions are flipped)
     */
    public static boolean isCompatible(FunctionType declared, FunctionType actual, boolean contravariant, MutableSet<String> inScope, MetadataAccess model)
    {
        int declaredParamCount = declared._parameters() != null ? declared._parameters().size() : 0;
        int actualParamCount = actual._parameters() != null ? actual._parameters().size() : 0;
        if (declaredParamCount != actualParamCount)
        {
            return false;
        }

        // Parameters of a function type itself: what is given for it works for whatever they are, so that they are as those
        // in scope; the ones of what is given are resolved, as an application would.
        if (hasOwnParameters(declared) || hasOwnParameters(actual))
        {
            FunctionType required = contravariant ? actual : declared;
            FunctionType given = contravariant ? declared : actual;
            MutableSet<String> fixed = Sets.mutable.withAll(inScope).withAll(ownTypeParamKeys(required)).withAll(required._multiplicityParameters().collect(_Multiplicity::scopeKey));
            return isCompatibleSignature(required, instantiate(given, required, fixed, model), false, fixed, model);
        }
        return isCompatibleSignature(declared, actual, contravariant, inScope, model);
    }

    private static boolean isCompatibleSignature(FunctionType declared, FunctionType actual, boolean contravariant, MutableSet<String> inScope, MetadataAccess model)
    {

        // Parameters are contravariant: flip direction
        if (declared._parameters() != null && actual._parameters() != null)
        {
            if (!declared._parameters().zip(actual._parameters()).allSatisfy(pair ->
            {
                VariableExpression declaredParam = pair.getOne();
                VariableExpression actualParam = pair.getTwo();
                if (declaredParam == null || actualParam == null)
                {
                    return true;
                }
                return _GenericType.isCompatible(declaredParam._genericType(), actualParam._genericType(), !contravariant, inScope, model)
                        && isCompatibleParameterMultiplicity(declaredParam._multiplicity(), actualParam._multiplicity(), !contravariant, inScope);
            }))
            {
                return false;
            }
        }

        // Return type and multiplicity: covariant
        return _GenericType.isCompatible(declared._returnType(), actual._returnType(), contravariant, inScope, model)
                && _Multiplicity.isCompatible(declared._returnMultiplicity(), actual._returnMultiplicity(), contravariant, inScope);
    }

    // A multiplicity parameter of the call stands for what the function given takes, functions sharing no multiplicity
    // included: a match takes arms of [0] and of [1].
    private static boolean isCompatibleParameterMultiplicity(Multiplicity declared, Multiplicity actual, boolean contravariant, MutableSet<String> inScope)
    {
        return declared instanceof MultiplicityParameter p && !inScope.contains(_Multiplicity.scopeKey(p))
                || _Multiplicity.isCompatible(declared, actual, contravariant, inScope);
    }

    /**
     * Find the most common FunctionType for a collection of FunctionTypes.
     * Respects variance:
     * <ul>
     *   <li>Parameter types are <b>contravariant</b> (greatest lower bound)</li>
     *   <li>Return type is <b>covariant</b> (least common ancestor)</li>
     * </ul>
     *
     * @param functionTypes the function types to unify
     * @return the common FunctionType, or {@code null} if they cannot be unified
     */
    public static FunctionType findCommonFunctionType(MutableList<FunctionType> functionTypes, MutableSet<String> inScope, MetadataAccess model)
    {
        if (functionTypes == null || functionTypes.isEmpty())
        {
            return null;
        }
        if (functionTypes.size() == 1)
        {
            return functionTypes.getFirst();
        }

        // All must have the same parameter count
        int paramCount = functionTypes.getFirst()._parameters() != null
                ? functionTypes.getFirst()._parameters().size() : 0;
        boolean allSameParamCount = functionTypes.allSatisfy(ft ->
                (ft._parameters() != null ? ft._parameters().size() : 0) == paramCount);
        if (!allSameParamCount)
        {
            return null;
        }
        return functionTypes.allSatisfy(_FunctionType::hasOwnParameters) ? findCommonGeneric(functionTypes, paramCount, inScope, model)
                : functionTypes.anySatisfy(_FunctionType::hasOwnParameters) ? findCommonOfMixed(functionTypes, paramCount, inScope, model)
                : findCommon(functionTypes, paramCount, inScope, model);
    }

    /**
     * Some have parameters of their own, others not: each of the first works as the others are used. {@code same<T>},
     * {@code {T[1]->T[1]}}, and {@code {String[1]->Integer[1]}} give {@code {String[1]->Any[1]}}, {@code same} giving a
     * {@code String} when it is given one.
     */
    private static FunctionType findCommonOfMixed(MutableList<FunctionType> functionTypes, int paramCount, MutableSet<String> inScope, MetadataAccess model)
    {
        // A parameter the others say nothing of fits only itself
        MutableSet<String> fixed = Sets.mutable.withAll(inScope).withAll(functionTypes.flatCollect(_FunctionType::ownParamKeys));
        FunctionType others = findCommonFunctionType(functionTypes.reject(_FunctionType::hasOwnParameters), inScope, model);
        return findCommon(functionTypes.collect(ft -> hasOwnParameters(ft) ? instantiate(ft, others, inScope, model) : ft), paramCount, fixed, model);
    }

    /**
     * What functions which all have parameters of their own have in common has parameters too: its first stands for what
     * each call gives the first of each of them, whatever its name, and so on. One which has none at its place in another
     * function fits only itself, as one of the function around does. {@code <T>{T[*]->T[*]}} and {@code <U>{U[*]->U[1]}}
     * give {@code <T>{T[*]->T[*]}}.
     */
    private static FunctionType findCommonGeneric(MutableList<FunctionType> functionTypes, int paramCount, MutableSet<String> inScope, MetadataAccess model)
    {
        FunctionType first = functionTypes.getFirst();
        FunctionTypeImpl own = newFunctionType(model)._sourceInformation(first._sourceInformation());
        copyParameters(first, own, own, model);
        own._typeParameters(own._typeParameters().take((int) functionTypes.collectInt(ft -> ft._typeParameters().size()).min()));
        own._multiplicityParameters(own._multiplicityParameters().take((int) functionTypes.collectInt(ft -> ft._multiplicityParameters().size()).min()));

        MutableSet<String> fixed = Sets.mutable.withAll(inScope).withAll(ownParamKeys(own)).withAll(functionTypes.flatCollect(_FunctionType::ownParamKeys));
        FunctionTypeImpl common = findCommon(functionTypes.collect(ft -> renamed(withoutOwnParameters(ft, model), ft, own, model)), paramCount, fixed, model);

        // Those nothing is left of say nothing
        MutableSet<String> types = collectReferencedTypeParameters(common).collect(tp -> _GenericType.scopeKey(tp._owner(), tp._name())).toSet();
        MutableSet<String> multiplicities = collectReferencedMultiplicityParameters(common).collect(_Multiplicity::scopeKey).toSet();
        return common
                ._typeParameters(own._typeParameters().select(tp -> types.contains(_GenericType.scopeKey(tp._owner(), tp._name()))))
                ._multiplicityParameters(own._multiplicityParameters().select(mp -> multiplicities.contains(_Multiplicity.scopeKey(mp))))
                ._sourceInformation(hasOwnParameters(common) ? own._sourceInformation() : null);
    }

    private static FunctionTypeImpl findCommon(MutableList<FunctionType> functionTypes, int paramCount, MutableSet<String> inScope, MetadataAccess model)
    {
        FunctionTypeImpl result = newFunctionType(model);

        // Unify parameter types (contravariant: GLB)
        if (paramCount > 0)
        {
            MutableList<VariableExpression> commonParams = Lists.mutable.empty();
            for (int i = 0; i < paramCount; i++)
            {
                final int idx = i;
                MutableList<GenericType> paramTypesAtPosition = functionTypes
                        .select(ft -> ft._parameters().get(idx) != null && ft._parameters().get(idx)._genericType() != null)
                        .collect(ft -> ft._parameters().get(idx)._genericType());

                // Use contravariant (GLB) for parameter types
                GenericType commonParamType = paramTypesAtPosition.notEmpty()
                        ? _GenericType.findCommonGenericType(paramTypesAtPosition, true, inScope, model)
                        : null;

                // What all of them accept (the narrowest): a function standing for each of them is called with nothing
                // else. When they accept nothing in common ([0] and [1], the arms of a match): [!]. Undefined when one of them is.
                MutableList<Multiplicity> paramMulsAtPosition = functionTypes
                        .select(ft -> ft._parameters().get(idx) != null && ft._parameters().get(idx)._multiplicity() != null)
                        .collect(ft -> ft._parameters().get(idx)._multiplicity());
                Multiplicity sharedParamMul = _Multiplicity.findSharedMultiplicity(paramMulsAtPosition, model);
                Multiplicity commonParamMul = sharedParamMul != null
                        ? sharedParamMul
                        : new platform.pure.metamodel.multiplicity.UndefinedMultiplicityImpl(model);

                String pName = functionTypes.getFirst()._parameters().get(idx) != null ? functionTypes.getFirst()._parameters().get(idx)._name() : null;
                VariableExpressionImpl param = _VariableExpression.newVariableExpression(model)
                        ._name(pName == null ? "" : pName); // unnamed source params stay unnamed on the wire
                // None known, as of the T of a function being called, which is not worked out yet: undefined, as the return
                // type below is. Types which share nothing (String and Integer) give Nil.
                param._genericType(commonParamType != null ? commonParamType : new platform.pure.metamodel.type.generics.UndefinedGenericTypeImpl(model));
                param._multiplicity(commonParamMul);
                commonParams.add(param);
            }
            result._parameters(commonParams);
        }

        // Unify return type (covariant: LCA)
        MutableList<GenericType> returnTypes = functionTypes
                .select(ft -> ft._returnType() != null)
                .collect(FunctionType::_returnType);
        if (returnTypes.notEmpty())
        {
            GenericType commonReturnType = _GenericType.findCommonGenericType(returnTypes, false, inScope, model);
            // A result which is not known, the body of its function being in error, leaves theirs not known.
            result._returnType(commonReturnType != null ? commonReturnType
                    : returnTypes.anySatisfy(t -> t instanceof platform.pure.metamodel.type.generics.CompilerNotSetGenericType) ? new platform.pure.metamodel.type.generics.CompilerNotSetGenericTypeImpl()
                    : new platform.pure.metamodel.type.generics.UndefinedGenericTypeImpl(model));
        }

        // Unify return multiplicity
        MutableList<Multiplicity> returnMuls = functionTypes
                .select(ft -> ft._returnMultiplicity() != null)
                .collect(FunctionType::_returnMultiplicity);
        if (returnMuls.notEmpty())
        {
            result._returnMultiplicity(_Multiplicity.findCommonMultiplicity(returnMuls, inScope, model));
        }

        return result;
    }

    /**
     * Print a FunctionType in Pure syntax, e.g. {@code {String[1], Integer[1]->Boolean[1]}}.
     */
    public static String print(FunctionType ft)
    {
        return print(ft, true);
    }

    /**
     * Print a FunctionType in Pure syntax, e.g. {@code {String[1], Integer[1]->Boolean[1]}}.
     *
     * @param ft       the function type to print
     * @param fullPath if true, use fully-qualified paths for types
     */
    public static String print(FunctionType ft, boolean fullPath)
    {
        StringBuilder sb = new StringBuilder(printOwnParameters(ft)).append("{");
        if (ft._parameters() != null && ft._parameters().notEmpty())
        {
            boolean first = true;
            for (var p : ft._parameters())
            {
                if (p == null)
                {
                    continue;
                }
                if (!first)
                {
                    sb.append(", ");
                }
                first = false;
                sb.append(_GenericType.print(p._genericType(), fullPath));
                sb.append(_Multiplicity.print(p._multiplicity()));
            }
        }
        sb.append("->");
        if (ft._returnType() != null)
        {
            sb.append(_GenericType.print(ft._returnType(), fullPath));
        }
        if (ft._returnMultiplicity() != null)
        {
            sb.append(_Multiplicity.print(ft._returnMultiplicity()));
        }
        sb.append('}');
        return sb.toString();
    }

    private static String printOwnParameters(FunctionType ft)
    {
        if (!hasOwnParameters(ft))
        {
            return "";
        }
        String multiplicities = ft._multiplicityParameters().isEmpty() ? "" : "|" + ft._multiplicityParameters().collect(platform.pure.metamodel.multiplicity.MultiplicityParameter::_name).makeString(",");
        return "<" + ft._typeParameters().collect(TypeParameter::_name).makeString(",") + multiplicities + ">";
    }

    /** Whether a function type has parameters of its own, resolved by each application: {@code <Z|y>{Z[y]->Z[y]}}. */
    static boolean hasOwnParameters(FunctionType ft)
    {
        return ft._typeParameters().notEmpty() || ft._multiplicityParameters().notEmpty();
    }

    public static boolean hasOwnParameters(LambdaFunction lambda)
    {
        return lambda._typeParameters().notEmpty() || lambda._multiplicityParameters().notEmpty();
    }

    /** Gives an owner copies of the type and multiplicity parameters of another one. */
    private static void copyParameters(TypeAndMultiplicityParametersOwner from, TypeAndMultiplicityParametersOwner to, TypeAndMultiplicityParametersOwner owner, MetadataAccess model)
    {
        to._typeParameters(from._typeParameters().collect(tp -> (TypeParameter) new TypeParameterImpl(model)._name(tp._name())._variance(tp._variance())._owner(owner)));
        to._multiplicityParameters(from._multiplicityParameters().collect(mp -> (platform.pure.metamodel.multiplicity.MultiplicityParameter) new platform.pure.metamodel.multiplicity.UserDefinedMultiplicityParameterImpl(model)._name(mp._name())._variance(mp._variance())._owner(owner)));
    }

    /**
     * What a lambda given for a function type has at the place of its parameters: those of the function type itself become
     * parameters of the lambda. For {@code <Z>{Z[1]->Any[*]}}, {@code {z | $z}} takes a {@code Z}, whatever it is.
     */
    public static FunctionType asSeenBy(FunctionType expected, LambdaFunction lambda, MetadataAccess model)
    {
        return hasOwnParameters(expected) ? renamed(withoutOwnParameters(expected, model), expected, lambda, model) : expected;
    }

    /**
     * The parameters of the function type a lambda is given for become its own. Their owner stands for the lambda, at the
     * same place: typing the body makes other copies of it.
     */
    public static void giveParameters(FunctionType expected, LambdaFunction lambda, MetadataAccess model)
    {
        copyParameters(expected, lambda, new LambdaFunctionImpl()
                ._classifierGenericType(_GenericType.buildInferredGenericType((Type) model.getElement("platform::pure::metamodel::function::LambdaFunction"), model))
                ._sourceInformation(lambda._sourceInformation()), model);
    }

    /** The type of a function with parameters of its own, written at a place: they become those of the function type. */
    static FunctionTypeImpl withParametersOf(TypeAndMultiplicityParametersOwner function, FunctionType ft, platform.pure.metamodel.SourceInformation at, MetadataAccess model)
    {
        FunctionTypeImpl result = newFunctionType(model)._sourceInformation(at);
        copyParameters(function, result, result, model);
        FunctionType renamed = renamed(ft, function, result, model);
        return result._parameters(renamed._parameters())._returnType(renamed._returnType())._returnMultiplicity(renamed._returnMultiplicity());
    }

    /**
     * The type of a function referred to at a place: the one of {@code same<Z>(z:Z[1]):Z[1]} is
     * {@code UserDefinedFunction<<Z>{Z[1]->Z[1]}>}, known without what {@code Z} is.
     */
    public static GenericType ofReference(platform.pure.metamodel.function.PackageableFunction function, GenericType type, platform.pure.metamodel.SourceInformation at, MetadataAccess model)
    {
        return function._typeParameters().isEmpty() && function._multiplicityParameters().isEmpty()
                || !(type instanceof GenericTypeValue value && value._typeArguments().size() == 1 && _GenericType.type(value._typeArguments().getFirst()) instanceof FunctionType ft)
                ? type
                : ((GenericTypeValue) _GenericType.asInferred(type, model))._typeArguments(Lists.mutable.with(_GenericType.buildUserDefinedGenericType(withParametersOf(function, ft, at, model), model)));
    }

    private static FunctionType renamed(FunctionType ft, TypeAndMultiplicityParametersOwner from, TypeAndMultiplicityParametersOwner to, MetadataAccess model)
    {
        GenericType resolved = makeAsConcreteAsPossible(_GenericType.buildUserDefinedGenericType(ft, model), ft, new RenamedParametersBinding(from, to, model), model);
        return resolved == null ? ft : (FunctionType) _GenericType.type(resolved);
    }

    /** Where a function type with parameters of its own is written, which tells them from those of another: a copy keeps it. */
    static platform.pure.metamodel.SourceInformation ownSourceInformation(FunctionType ft)
    {
        return hasOwnParameters(ft) ? ft._sourceInformation() : null;
    }

    private static MutableSet<String> ownTypeParamKeys(FunctionType ft)
    {
        return ft._typeParameters().collect(tp -> _GenericType.scopeKey(tp._owner(), tp._name())).toSet();
    }

    private static MutableSet<String> ownParamKeys(FunctionType ft)
    {
        return ownTypeParamKeys(ft).withAll(ft._multiplicityParameters().collect(mp -> _GenericType.scopeKey(mp._owner(), mp._name())));
    }

    private static FunctionType withoutOwnParameters(FunctionType ft, MetadataAccess model)
    {
        return newFunctionType(model)._parameters(ft._parameters())._returnType(ft._returnType())._returnMultiplicity(ft._returnMultiplicity());
    }

    /**
     * A function type as one other sees it: its parameters, which are not those of the function or class being compiled,
     * resolved to what the other has at their place.
     */
    private static FunctionType instantiate(FunctionType generic, FunctionType other, MutableSet<String> inScope, MetadataAccess model)
    {
        ParametersBinding bindings = PlainParametersBinding.inScope(inScope);
        FunctionType open = withoutOwnParameters(generic, model);
        collectTypeParameterBindings(open, other, bindings);
        collectReferencedTypeParameters(generic)
                .select(tp -> inScope.contains(_GenericType.scopeKey(tp._owner(), tp._name())))
                .forEach(tp -> bindings.typeBindings().remove(tp._name()));
        GenericType resolved = makeAsConcreteAsPossible(_GenericType.buildUserDefinedGenericType(open, model), open, bindings, model);
        return resolved == null ? open : (FunctionType) _GenericType.type(resolved);
    }

    /**
     * Check whether all parameter types and the return type of a FunctionType are concrete: parameters of its own are.
     */
    public static boolean isConcrete(FunctionType ft)
    {
        if (hasOwnParameters(ft))
        {
            return collectReferencedTypeParameters(ft).isEmpty();
        }
        if (ft._parameters() != null)
        {
            for (VariableExpression p : ft._parameters())
            {
                if (!_GenericType.isConcrete(p._genericType()))
                {
                    return false;
                }
            }
        }
        return _GenericType.isConcrete(ft._returnType());
    }

    /**
     * Collect type parameter bindings by matching two FunctionTypes structurally.
     * Parameters are matched positionally, plus return type and multiplicities.
     */
    public static void collectTypeParameterBindings(FunctionType paramFT, FunctionType argFT, ParametersBinding bindings)
    {
        // Match parameters positionally
        if (paramFT._parameters() != null && argFT._parameters() != null)
        {
            paramFT._parameters().zip(argFT._parameters()).forEach(pair ->
            {
                GenericType pGT = pair.getOne()._genericType();
                GenericType aGT = pair.getTwo()._genericType();
                if (pGT != null && aGT != null)
                {
                    _GenericType.collectTypeParameterBindings(pGT, aGT, bindings);
                }
                _Multiplicity.collectMultiplicityParameterBindings(pair.getOne()._multiplicity(), pair.getTwo()._multiplicity(), bindings);
            });
        }
        // Match return types
        if (paramFT._returnType() != null && argFT._returnType() != null)
        {
            _GenericType.collectTypeParameterBindings(paramFT._returnType(), argFT._returnType(), bindings);
        }
        // Match return multiplicities
        _Multiplicity.collectMultiplicityParameterBindings(paramFT._returnMultiplicity(), argFT._returnMultiplicity(), bindings);
    }

    /**
     * Reconcile inferred types in FunctionType parameters and return type.
     * Returns a new FunctionType if any parameter or return type was widened,
     * or the same {@code actualFT} reference if nothing changed.
     * <p>
     * Pure functional — no in-place mutation.
     * The caller is responsible for integrating the returned copy into the tree.
     */
    public static FunctionType reconcileInferred(FunctionType expectedFT, FunctionType actualFT, MutableSet<String> inScope, MetadataAccess model)
    {
        return new FunctionTypeImpl(model)._classifierGenericType(actualFT._classifierGenericType()).
                _typeParameters(actualFT._typeParameters())._multiplicityParameters(actualFT._multiplicityParameters())._sourceInformation(ownSourceInformation(actualFT)).
                _parameters(expectedFT._parameters().zip(actualFT._parameters())
                        .collect(pair -> {
                            VariableExpression ep = pair.getOne();
                            VariableExpression ap = pair.getTwo();
                            return new VariableExpressionImpl(model)
                                    ._classifierGenericType(ap._classifierGenericType())
                                    ._name(ap._name())
                                    ._sourceInformation(ap._sourceInformation())
                                    ._genericType(ap._genericType() instanceof Inferred
                                            && ep._genericType() != null
                                            && _GenericType.isCompatible(ep._genericType(), ap._genericType(), inScope, model) ? _GenericType.asInferred(ep._genericType(), model) : ap._genericType())
                                    ._multiplicity(ap._multiplicity() instanceof Inferred
                                            && ep._multiplicity() != null
                                            && _Multiplicity.subsumes(ep._multiplicity(), ap._multiplicity(), inScope) ? _Multiplicity.asInferred(ep._multiplicity(), model) : ap._multiplicity());
                        })).
                _returnType(_GenericType.reconcileInferred(expectedFT._returnType(), actualFT._returnType(), inScope, model)).
                _returnMultiplicity(actualFT._returnMultiplicity());
    }

    /**
     * Resolve type and multiplicity parameter references inside a FunctionType.
     * Returns a new GenericType wrapping the resolved FunctionType if anything changed,
     * or {@code null} if nothing changed.
     *
     * @param genericType the GenericType whose rawType is the FunctionType
     * @param ft          the FunctionType to resolve
     * @param outerBindings parameter bindings, which say nothing of the parameters of the function type itself
     * @param model       the model
     * @return resolved GenericType, or null if unchanged
     */
    public static GenericType makeAsConcreteAsPossible(GenericType genericType, FunctionType ft, ParametersBinding outerBindings, MetadataAccess model)
    {
        ParametersBinding bindings = hasOwnParameters(ft) ? new EnclosedParametersBinding(outerBindings, ownParamKeys(ft)) : outerBindings;
        boolean changed = false;

        // Resolve parameters
        MutableList<VariableExpression> resolvedParams = null;
        if (ft._parameters() != null)
        {
            resolvedParams = ft._parameters().collectWithIndex((p, index) ->
            {
                GenericType resolvedGT = p._genericType() != null ? _GenericType.makeAsConcreteAsPossible(p._genericType(), bindings, model) : p._genericType();
                Multiplicity resolvedMul = _Multiplicity.makeAsConcreteAsPossible(p._multiplicity(), bindings);
                if (resolvedGT != p._genericType() || resolvedMul != p._multiplicity())
                {
                    String pName = p._name();
                    return (VariableExpression) _VariableExpression.newVariableExpression(model)._name(pName == null ? "" : pName)._genericType(resolvedGT)._multiplicity(resolvedMul);
                }
                return p;
            });
            changed = !resolvedParams.equals(ft._parameters());
        }

        // Resolve return type and multiplicity
        GenericType resolvedReturnType = ft._returnType() != null ? _GenericType.makeAsConcreteAsPossible(ft._returnType(), bindings, model) : ft._returnType();
        Multiplicity resolvedReturnMul = _Multiplicity.makeAsConcreteAsPossible(ft._returnMultiplicity(), bindings);
        changed = changed || resolvedReturnType != ft._returnType() || resolvedReturnMul != ft._returnMultiplicity();

        if (changed)
        {
            FunctionTypeImpl newFT = newFunctionType(model)._typeParameters(ft._typeParameters())._multiplicityParameters(ft._multiplicityParameters())._sourceInformation(ownSourceInformation(ft));
            if (resolvedParams != null)
            {
                newFT._parameters(resolvedParams);
            }
            newFT._returnType(resolvedReturnType);
            newFT._returnMultiplicity(resolvedReturnMul);
            return new platform.pure.metamodel.type.generics.InferredGenericTypeImpl(model)._type(newFT)._typeArguments(_GenericType.typeArguments(genericType));
        }
        return null;
    }

    /** The type of a function, its type and multiplicity parameters without their owner: those a call to it resolves. */
    public static FunctionType withParametersOfNoOwner(FunctionType ft, MetadataAccess model)
    {
        ParametersBinding bindings = PlainParametersBinding.empty();
        collectReferencedTypeParameters(ft).distinctBy(TypeParameter::_name).forEach(tp ->
                bindings.addTypeBinding(tp, _GenericType.buildUserDefinedGenericType(new TypeParameterImpl(model)._name(tp._name()), model)));
        collectReferencedMultiplicityParameters(ft).distinctBy(platform.pure.metamodel.multiplicity.MultiplicityParameter::_name).forEach(mp ->
                bindings.addMultiplicityBinding(mp, _Multiplicity.newParameter(mp._name(), model)));
        GenericType resolved = makeAsConcreteAsPossible(_GenericType.buildUserDefinedGenericType(ft, model), ft, bindings, model);
        return resolved == null ? ft : (FunctionType) _GenericType.type(resolved);
    }

    /**
     * Collect type parameter names referenced in a FunctionType's parameters and return type.
     */
    public static MutableSet<String> collectReferencedTypeParameterNames(FunctionType ft)
    {
        return collectReferencedTypeParameters(ft).collect(TypeParameter::_name).toSet();
    }

    static MutableList<TypeParameter> collectReferencedTypeParameters(FunctionType ft)
    {
        MutableList<TypeParameter> names = Lists.mutable.empty();
        if (ft._parameters() != null)
        {
            ft._parameters().forEach(p -> { if (p != null) _GenericType.collectReferencedTypeParameters(p._genericType(), names); });
        }
        _GenericType.collectReferencedTypeParameters(ft._returnType(), names);
        MutableSet<String> own = ownTypeParamKeys(ft);
        return own.isEmpty() ? names : names.reject(tp -> own.contains(_GenericType.scopeKey(tp._owner(), tp._name())));
    }

    /**
     * Collect multiplicity parameter names referenced in a FunctionType's parameters and return type.
     */
    public static MutableSet<String> collectReferencedMultiplicityParameterNames(FunctionType ft)
    {
        return collectReferencedMultiplicityParameters(ft).collect(platform.pure.metamodel.multiplicity.MultiplicityParameter::_name).toSet();
    }

    static MutableList<platform.pure.metamodel.multiplicity.MultiplicityParameter> collectReferencedMultiplicityParameters(FunctionType ft)
    {
        MutableList<platform.pure.metamodel.multiplicity.MultiplicityParameter> names = Lists.mutable.empty();
        if (ft._parameters() != null)
        {
            ft._parameters().forEach(p ->
            {
                if (p != null)
                {
                    if (p._multiplicity() instanceof platform.pure.metamodel.multiplicity.MultiplicityParameter mp)
                    {
                        names.add(mp);
                    }
                    _GenericType.collectReferencedMultiplicityParameters(p._genericType(), names);
                }
            });
        }
        if (ft._returnMultiplicity() instanceof platform.pure.metamodel.multiplicity.MultiplicityParameter retMp)
        {
            names.add(retMp);
        }
        _GenericType.collectReferencedMultiplicityParameters(ft._returnType(), names);
        MutableSet<String> own = ft._multiplicityParameters().collect(mp -> _GenericType.scopeKey(mp._owner(), mp._name())).toSet();
        return own.isEmpty() ? names : names.reject(mp -> own.contains(_GenericType.scopeKey(mp._owner(), mp._name())));
    }
}
