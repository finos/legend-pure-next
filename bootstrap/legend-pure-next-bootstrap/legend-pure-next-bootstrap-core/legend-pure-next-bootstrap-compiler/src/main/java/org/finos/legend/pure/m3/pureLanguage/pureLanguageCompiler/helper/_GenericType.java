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

import platform.pure.metamodel.Inferred;
import platform.pure.metamodel.PackageableElement;
import platform.pure.metamodel.multiplicity.Multiplicity;
import platform.pure.metamodel.multiplicity.MultiplicityParameter;
import platform.pure.metamodel.relation.GenericTypeOperation;
import platform.pure.metamodel.relation.RelationType;
import platform.pure.metamodel.relationship.Generalization;
import platform.pure.metamodel.type.Class;
import platform.pure.metamodel.type.FunctionType;
import platform.pure.metamodel.type.Type;
import platform.pure.metamodel.type.generics.GenericType;
import platform.pure.metamodel.type.generics.GenericTypeValue;
import platform.pure.metamodel.type.generics.InferredGenericTypeImpl;
import platform.pure.metamodel.function.LambdaFunction;
import org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.resolution.valueSpecification.AtomicValueResolver;
import platform.pure.metamodel.type.generics.TypeParameter;
import platform.pure.metamodel.type.generics.UndefinedGenericType;
import platform.pure.metamodel.type.generics.UndefinedGenericTypeImpl;
import platform.pure.metamodel.type.generics.UserDefinedGenericTypeImpl;
import platform.pure.metamodel.type.generics.CompilerNotSetGenericType;
import org.eclipse.collections.api.list.MutableList;
import org.eclipse.collections.api.set.MutableSet;
import org.eclipse.collections.impl.factory.Lists;
import org.eclipse.collections.impl.factory.Sets;
import org.finos.legend.pure.m3.module.MetadataAccess;
import org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.ParametersBinding;
import org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.PlainParametersBinding;

/**
 * Helper methods for {@link GenericType}.
 */
public class _GenericType
{
    private _GenericType()
    {
        // static utility
    }

    /**
     * Extract the raw {@link Type} from a {@link GenericType}, requiring it to be a {@link GenericTypeValue}.
     */
    public static Type type(GenericType genericType)
    {
        return switch (genericType)
        {
            case CompilerNotSetGenericType notSet -> null;
            case UndefinedGenericType undefined -> null;
            case GenericTypeOperation gto -> null;
            case GenericTypeValue gtv -> gtv._type();
            default -> throw new IllegalArgumentException("Expected GenericTypeValue, got: " + genericType.getClass());
        };
    }

    public static UserDefinedGenericTypeImpl buildUserDefinedGenericType(platform.pure.metamodel.type.Type rawType, MetadataAccess model)
    {
        // Always create a fresh UDGT (callers may add typeArguments). The
        // canonical anchor is set as the classifier so chain bottoms at the
        // canonical UDPGT (`GenericType_UserDefinedGenericType`). Note: this
        // helper is for "I want a UDGT wrapping rawType" — for "I want the
        // canonical PackageableGenericType for rawType" use the platform-level
        // `^Type(...)` syntax (Pure) or `new XxxImpl(model)` ctor (Java),
        // which anchor at `GenericType_<TypeName>` UDPGT directly.
        platform.pure.metamodel.type.generics.UserDefinedGenericTypeImpl gt = new platform.pure.metamodel.type.generics.UserDefinedGenericTypeImpl();
        if (rawType != null)
        {
            gt._type(rawType);
        }
        gt._classifierGenericType((platform.pure.metamodel.type.generics.GenericTypeValue)
                model.getElement("platform::pure::metamodel::type::generics::optimization::GenericType_platform_pure_metamodel_type_generics_UserDefinedGenericType"));
        return gt;
    }

    public static platform.pure.metamodel.type.generics.InferredGenericTypeImpl buildInferredGenericType(platform.pure.metamodel.type.Type rawType, MetadataAccess model)
    {
        // Pure auto-derives _classifierGenericType when constructing via
        // ^InferredGenericType(...); Java's `new InferredGenericTypeImpl()`
        // doesn't. Anchor on the canonical UDPGT for InferredGenericType so
        // both compilers' classifier chains bottom out the same way.
        platform.pure.metamodel.type.generics.InferredGenericTypeImpl gt = new platform.pure.metamodel.type.generics.InferredGenericTypeImpl();
        if (rawType != null)
        {
            gt._type(rawType);
        }
        gt._classifierGenericType((platform.pure.metamodel.type.generics.GenericTypeValue)
                model.getElement("platform::pure::metamodel::type::generics::optimization::GenericType_platform_pure_metamodel_type_generics_InferredGenericType"));
        return gt;
    }

    /**
     * Extract the type arguments from a {@link GenericType}, requiring it to be a {@link GenericTypeValue}.
     */
    public static MutableList<GenericType> typeArguments(GenericType genericType)
    {
        return switch (genericType)
        {
            case CompilerNotSetGenericType notSet -> Lists.mutable.empty();
            case UndefinedGenericType undefined -> Lists.mutable.empty();
            case GenericTypeOperation gto -> Lists.mutable.empty();
            case GenericTypeValue gtv -> gtv._typeArguments();
            default -> throw new IllegalArgumentException("Expected GenericTypeValue, got: " + genericType.getClass());
        };
    }

    /**
     * Extract the multiplicity arguments from a {@link GenericType}, requiring it to be a {@link GenericTypeValue}.
     */
    public static MutableList<Multiplicity> multiplicityArguments(GenericType genericType)
    {
        return switch (genericType)
        {
            case CompilerNotSetGenericType notSet -> Lists.mutable.empty();
            case UndefinedGenericType undefined -> Lists.mutable.empty();
            case GenericTypeOperation gto -> Lists.mutable.empty();
            case GenericTypeValue gtv -> gtv._multiplicityArguments();
            default -> throw new IllegalArgumentException("Expected GenericTypeValue, got: " + genericType.getClass());
        };
    }

    /**
     * What is wrong with the number of arguments given to a type: a class takes one for each of its parameters.
     *
     * @param path the path of the type, which it does not know itself before its package is set
     * @return the message, or {@code null} when each parameter has its argument
     */
    public static String argumentsMismatch(Type rawType, String path, int typeArguments, int multiplicityArguments)
    {
        if (!(rawType instanceof Class cls))
        {
            return null;
        }
        MutableList<String> types = cls._typeParameters() == null ? Lists.mutable.empty() : cls._typeParameters().collect(TypeParameter::_name);
        if (types.size() != typeArguments)
        {
            return argumentsMismatch(path, "type", types, typeArguments);
        }
        MutableList<String> multiplicities = cls._multiplicityParameters() == null ? Lists.mutable.empty() : cls._multiplicityParameters().collect(platform.pure.metamodel.multiplicity.MultiplicityParameter::_name);
        return multiplicities.size() == multiplicityArguments ? null : argumentsMismatch(path, "multiplicity", multiplicities, multiplicityArguments);
    }

    private static String argumentsMismatch(String path, String kind, MutableList<String> parameters, int given)
    {
        return "The class '" + path + "' expects " + parameters.size() + " " + kind + " argument" + (parameters.size() == 1 ? "" : "s")
                + (parameters.isEmpty() ? "" : " (" + parameters.makeString(", ") + ")") + ", got " + given;
    }

    /**
     * Find the closest common GenericType (Lowest Common Ancestor) for a list
     * of GenericTypes. Uses C3 linearization to walk each type's hierarchy and
     * finds the first type that appears in all linearizations.
     *
     * <p>When recursively unifying type arguments, the variance of each type
     * parameter position is considered:
     * <ul>
     *   <li><b>Covariant</b> (default): finds the LCA (toward Any)</li>
     *   <li><b>Contravariant</b> ({@code -T}):
     *       finds the GLB (toward Nil)</li>
     * </ul>
     *
     * @param genericTypes the list of generic types to unify
     * @return the closest common GenericType, or {@code null} if the list is empty
     * or any element has a null rawType
     */
    public static GenericType findCommonGenericType(MutableList<GenericType> genericTypes, MetadataAccess model)
    {
        return findCommonGenericType(genericTypes, false, model);
    }

    private static boolean isTypeParameterIn(GenericTypeValue genericType, MutableSet<String> inScope)
    {
        return genericType._type() instanceof TypeParameter tp && inScope.contains(scopeKey(tp._owner(), tp._name()));
    }

    /**
     * What types have in common when some are type parameters: Nil adds nothing to the values of the others, nor Any to
     * what functions take. The others are the same one, or they share only Any (Nil for what functions take).
     */
    private static GenericType commonWithTypeParameters(MutableList<GenericTypeValue> genericTypes, boolean contravariant, MetadataAccess model)
    {
        Type any = (Type) model.getElement("platform::pure::metamodel::type::Any");
        Type nil = (Type) model.getElement("platform::pure::metamodel::type::Nil");
        MutableList<GenericTypeValue> others = genericTypes.reject(gt -> gt._type() == (contravariant ? any : nil));
        return others.allSatisfy(gt -> isSame(others.getFirst(), gt))
                ? others.getFirst()
                : buildInferredGenericType(contravariant ? nil : any, model);
    }

    /**
     * Find the closest common GenericType for a list of GenericTypes.
     *
     * @param genericTypes  the list of generic types to unify
     * @param contravariant if true, uses greatest lower bound (toward Nil)
     *                      instead of least common ancestor (toward Any)
     * @return the closest common GenericType, or {@code Any} if the list is empty
     */
    public static GenericType findCommonGenericType(MutableList<GenericType> genericTypes, boolean contravariant, MetadataAccess model)
    {
        return findCommonGenericType(genericTypes, contravariant, Sets.mutable.empty(), model);
    }

    /**
     * As {@link #findCommonGenericType(MutableList, MetadataAccess)}: a type parameter in scope, of the function or class
     * being compiled, may stand for anything; one of a function being called is not worked out yet, and says nothing.
     *
     * @param inScope the scope keys ({@link #scopeKey}) of the type parameters of the function or class being compiled
     */
    public static GenericType findCommonGenericType(MutableList<GenericType> genericTypes, MutableSet<String> inScope, MetadataAccess model)
    {
        return findCommonGenericType(genericTypes, false, inScope, model);
    }

    static GenericType findCommonGenericType(MutableList<GenericType> genericTypes, boolean contravariant, MutableSet<String> inScope, MetadataAccess model)
    {
        if (genericTypes == null || genericTypes.isEmpty())
        {
            // Empty list: return Nil (bottom of hierarchy, subtype of everything)
            return buildInferredGenericType((Type) model.getElement("platform::pure::metamodel::type::Nil"), model);
        }

        // Types not known yet (T, T+V), or any (?), are in common when they are the same.
        MutableList<GenericType> nonNull = genericTypes.select(gt -> gt != null);
        MutableList<GenericTypeValue> nonNullValues = nonNull.selectInstancesOf(GenericTypeValue.class);
        if (nonNull.notEmpty()
                && (nonNull.getFirst() instanceof GenericTypeOperation || nonNull.getFirst() instanceof UndefinedGenericType || nonNull.getFirst() instanceof GenericTypeValue first && first._type() instanceof TypeParameter)
                && nonNull.allSatisfy(gt -> isSame(nonNull.getFirst(), gt)))
        {
            return nonNull.getFirst();
        }

        // A type parameter in scope has only itself in common with another type, whatever it stands for.
        if (nonNullValues.anySatisfy(gt -> isTypeParameterIn(gt, inScope)))
        {
            return commonWithTypeParameters(
                    nonNullValues.select(gt -> gt._type() != null && !(gt._type() instanceof TypeParameter) || isTypeParameterIn(gt, inScope)),
                    contravariant, model);
        }

        // Collect raw types, skipping nulls and TypeParameter references
        MutableList<Type> rawTypes = nonNullValues
                .select(gt -> gt._type() != null && !(gt._type() instanceof TypeParameter))
                .collect(GenericTypeValue::_type);

        if (rawTypes.isEmpty())
        {
            return null;
        }

        // If all raw types are RelationType instances, use structural unification
        MutableList<platform.pure.metamodel.relation.RelationType> rawRelationTypes = rawTypes
                .selectInstancesOf(platform.pure.metamodel.relation.RelationType.class);
        if (rawRelationTypes.size() == rawTypes.size() && rawRelationTypes.notEmpty())
        {
            return buildInferredGenericType(
                    _RelationType.findCommonRelationType(rawRelationTypes, contravariant, inScope, model), model);
        }

        // If all raw types are FunctionType instances, use structural unification
        MutableList<FunctionType> rawFunctionTypes = rawTypes
                .selectInstancesOf(FunctionType.class);
        if (rawFunctionTypes.size() == rawTypes.size() && rawFunctionTypes.notEmpty())
        {
            FunctionType common = _FunctionType.findCommonFunctionType(rawFunctionTypes, inScope, model);
            // Of different numbers of parameters, they have no function type in common
            return _GenericType.buildInferredGenericType(common != null ? common : contravariant ? model.nil() : model.any(), model);
        }

        GenericType narrowest = contravariant ? narrowest(nonNullValues, inScope, model) : null;
        if (narrowest != null)
        {
            return narrowest;
        }

        Type commonType = _Type.findCommonType(rawTypes, contravariant, model);

        // Build a GenericType wrapping the common rawType.
        InferredGenericTypeImpl result = _GenericType.buildInferredGenericType(commonType, model);

        // Collect projected GenericTypes at the common-type level.
        // If all inputs already have the same raw type, use their type args directly.
        // Otherwise, project each input onto the common type via resolveForTarget.
        MutableList<GenericType> projected;
        if (rawTypes.allSatisfy(t -> t == commonType))
        {
            projected = nonNull;  // already filtered above
        }
        else
        {
            projected = Lists.mutable.empty();
            for (GenericType gt : nonNull)
            {
                GenericType p = resolveForTarget(gt, commonType, model);
                if (p != null)
                {
                    projected.add(p);
                }
            }
        }

        // Unify type arguments from the projected GenericTypes
        MutableList<GenericTypeValue> projectedValues = projected.selectInstancesOf(GenericTypeValue.class);
        if (contravariant && sharesNoValue(projectedValues, commonType, inScope, model))
        {
            return buildInferredGenericType(model.nil(), model);
        }
        MutableList<GenericTypeValue> withArgs = projectedValues.select(gt -> gt._typeArguments() != null && gt._typeArguments().notEmpty());
        if (withArgs.size() == projectedValues.size() && withArgs.notEmpty())
        {
            int argCount = withArgs.getFirst()._typeArguments().size();
            if (withArgs.allSatisfy(gt -> gt._typeArguments().size() == argCount) && argCount > 0)
            {
                // Get type parameters from the common type to determine variance
                MutableList<TypeParameter> typeParams = (commonType instanceof Class cls && cls._typeParameters() != null)
                        ? cls._typeParameters()
                        : Lists.mutable.empty();

                // Recursively find common type for each type argument position
                MutableList<GenericType> commonArgs = Lists.mutable.empty();
                for (int i = 0; i < argCount; i++)
                {
                    final int idx = i;
                    MutableList<GenericType> argsAtPosition = withArgs.collect(gt -> gt._typeArguments().get(idx));

                    // Check variance: contravariant → GLB, covariant → LCA, an invariant one has the type they all have
                    boolean argContravariant = contravariant != (idx < typeParams.size()
                            && _Variance.isContravariant(typeParams.get(idx)));

                    GenericType commonArg = idx < typeParams.size() && _Variance.isInvariant(typeParams.get(idx))
                            ? commonArgumentOfInvariant(argsAtPosition, contravariant, inScope, model)
                            : findCommonGenericType(argsAtPosition, argContravariant, inScope, model);
                    // One not known yet stays so: without it, the type would pass for a complete one.
                    commonArgs.add(commonArg != null ? commonArg : new platform.pure.metamodel.type.generics.CompilerNotSetGenericTypeImpl());
                }
                result._typeArguments(commonArgs);
            }
        }

        MutableList<MultiplicityParameter> multiplicityParams = _Variance.multiplicityParametersOf(commonType);
        MutableList<MutableList<Multiplicity>> multiplicities = projectedValues.collect(gt -> gt._multiplicityArguments() == null ? Lists.mutable.empty() : gt._multiplicityArguments());
        if (multiplicities.notEmpty() && multiplicities.allSatisfy(m -> m.size() == multiplicities.getFirst().size()))
        {
            result._multiplicityArguments(multiplicities.getFirst().collectWithIndex((m, i) -> commonMultiplicityArgument(i < multiplicityParams.size() ? multiplicityParams.get(i) : null, multiplicities.collect(l -> l.get(i)), contravariant, inScope, model)));
        }

        return result;
    }

    /**
     * Of types of different classes which functions take, the one which fits all the others, if any: what takes a
     * {@code Number} and what takes an {@code Integer} both take an {@code Integer}. Any adds nothing to the others.
     */
    private static GenericType narrowest(MutableList<GenericTypeValue> genericTypes, MutableSet<String> inScope, MetadataAccess model)
    {
        MutableList<GenericTypeValue> known = genericTypes.select(gt -> gt._type() != null && !(gt._type() instanceof TypeParameter));
        MutableList<GenericTypeValue> others = known.reject(gt -> gt._type() == model.any());
        if (others.isEmpty() || known.allSatisfy(gt -> gt._type() == known.getFirst()._type()))
        {
            return null;
        }
        return others.size() < known.size()
                ? findCommonGenericType(others.collect(gt -> (GenericType) gt), true, inScope, model)
                : known.detect(gt -> known.allSatisfy(other -> isCompatible(other, gt, false, inScope, model)));
    }

    /**
     * What types have in common for an invariant parameter: {@code ?} if they do not all have the same argument. For what
     * functions take, one taking any ({@code ?}) takes what the others do.
     */
    private static GenericType commonArgumentOfInvariant(MutableList<GenericType> arguments, boolean contravariant, MutableSet<String> inScope, MetadataAccess model)
    {
        MutableList<GenericType> decisive = contravariant ? arguments.reject(a -> a instanceof UndefinedGenericType) : Lists.mutable.empty();
        return sameArgument(decisive.isEmpty() ? arguments : decisive, inScope, model);
    }

    private static Multiplicity commonMultiplicityOfInvariant(MutableList<Multiplicity> arguments, boolean contravariant, MutableSet<String> inScope, MetadataAccess model)
    {
        MutableList<Multiplicity> decisive = contravariant ? arguments.reject(a -> a instanceof platform.pure.metamodel.multiplicity.UndefinedMultiplicity) : Lists.mutable.empty();
        return _Multiplicity.sameArgument(decisive.isEmpty() ? arguments : decisive, inScope, model);
    }

    /**
     * Whether no value is of all these types of one class: they have different arguments for an invariant parameter, and
     * nothing is both a {@code Box<String>} and a {@code Box<Integer>}.
     */
    private static boolean sharesNoValue(MutableList<GenericTypeValue> values, Type common, MutableSet<String> inScope, MetadataAccess model)
    {
        MutableList<TypeParameter> types = common instanceof Class cls && cls._typeParameters() != null ? cls._typeParameters() : Lists.mutable.empty();
        MutableList<MultiplicityParameter> multiplicities = _Variance.multiplicityParametersOf(common);
        return values.allSatisfy(v -> v._typeArguments() != null && v._typeArguments().size() == types.size())
                && types.collectWithIndex((p, i) -> _Variance.isInvariant(p) && haveNoTypeInCommon(values.collect(v -> v._typeArguments().get(i)), inScope, model)).contains(true)
                || values.allSatisfy(v -> v._multiplicityArguments() != null && v._multiplicityArguments().size() == multiplicities.size())
                && multiplicities.collectWithIndex((p, i) -> _Variance.isInvariant(p) && haveNoMultiplicityInCommon(values.collect(v -> v._multiplicityArguments().get(i)), inScope, model)).contains(true);
    }

    private static boolean haveNoTypeInCommon(MutableList<GenericType> arguments, MutableSet<String> inScope, MetadataAccess model)
    {
        return arguments.anySatisfy(a -> !(a instanceof UndefinedGenericType)) && commonArgumentOfInvariant(arguments, true, inScope, model) instanceof UndefinedGenericType;
    }

    private static boolean haveNoMultiplicityInCommon(MutableList<Multiplicity> arguments, MutableSet<String> inScope, MetadataAccess model)
    {
        return arguments.anySatisfy(a -> !(a instanceof platform.pure.metamodel.multiplicity.UndefinedMultiplicity)) && commonMultiplicityOfInvariant(arguments, true, inScope, model) instanceof platform.pure.metamodel.multiplicity.UndefinedMultiplicity;
    }

    /** What the arguments given for a multiplicity parameter of a class have in common: one not known leaves it not known. */
    private static Multiplicity commonMultiplicityArgument(MultiplicityParameter declared, MutableList<Multiplicity> arguments, boolean contravariant, MutableSet<String> inScope, MetadataAccess model)
    {
        if (declared != null && _Variance.isInvariant(declared))
        {
            Multiplicity same = commonMultiplicityOfInvariant(arguments, contravariant, inScope, model);
            return same != null ? same : new platform.pure.metamodel.multiplicity.CompilerNotSetMultiplicityImpl();
        }
        Multiplicity unknown = arguments.detect(m -> m instanceof platform.pure.metamodel.multiplicity.CompilerNotSetMultiplicity || m instanceof platform.pure.metamodel.multiplicity.UndefinedMultiplicity);
        if (unknown != null)
        {
            return unknown;
        }
        return contravariant != (declared != null && _Variance.isContravariant(declared)) ? _Multiplicity.findSharedMultiplicity(arguments, model) : _Multiplicity.findCommonMultiplicity(arguments, inScope, model);
    }

    /**
     * Return a human-readable string representation of a GenericType,
     * including type arguments and type parameters.
     *
     * @param genericType the generic type to print
     * @param fullPath    if true, use fully-qualified paths; if false, use short names
     */
    public static String print(GenericType genericType, boolean fullPath)
    {
        if (genericType == null)
        {
            return "Unknown";
        }
        StringBuilder sb = new StringBuilder();
        printTo(genericType, fullPath, sb);
        return sb.toString();
    }

    /**
     * Convenience overload using full paths.
     */
    public static String print(GenericType genericType)
    {
        return print(genericType, true);
    }

    static void printTo(GenericType genericType, boolean fullPath, StringBuilder sb)
    {
        if (genericType == null)
        {
            sb.append("Unknown");
            return;
        }

        switch (genericType)
        {
            case CompilerNotSetGenericType notSet ->
            {
                sb.append("NotSet");
                return;
            }
            case UndefinedGenericType undefined ->
            {
                sb.append("?");
                return;
            }
            case GenericTypeOperation gto ->
            {
                _GenericTypeOperation.printTo(gto, fullPath, sb);
                return;
            }
            case GenericTypeValue gtv ->
            {
                printGenericTypeValue(gtv, fullPath, sb);
                return;
            }
            default -> throw new IllegalArgumentException("Unexpected GenericType: " + genericType.getClass());
        }
    }

    private static void printGenericTypeValue(GenericTypeValue genericType, boolean fullPath, StringBuilder sb)
    {
        if (genericType._type() instanceof TypeParameter tp)
        {
            sb.append(tp._name());
            return;
        }

        Type rawType = genericType._type();

        if (rawType instanceof platform.pure.metamodel.type.FunctionType ft)
        {
            sb.append(_FunctionType.print(ft, fullPath));
            return;
        }

        if (rawType instanceof platform.pure.metamodel.relation.RelationType rt)
        {
            sb.append(_RelationType.print(rt, fullPath));
            return;
        }

        if (rawType instanceof PackageableElement pe)
        {
            if (fullPath)
            {
                String path = _PackageableElement.path(pe);
                if (path != null && (path.startsWith("platform::pure::metamodel::") || path.startsWith("platform::pure::functions::")))
                {
                    // Use simple name for well-known TTL metamodel types
                    String name = pe._name();
                    sb.append(name != null && !name.isEmpty() ? name : rawType.getClass().getSimpleName());
                }
                else
                {
                    sb.append(path != null && !path.isEmpty() ? path : rawType.getClass().getSimpleName());
                }
            }
            else
            {
                String name = pe._name();
                sb.append(name != null && !name.isEmpty() ? name : rawType.getClass().getSimpleName());
            }
        }
        else
        {
            sb.append(rawType.getClass().getSimpleName());
        }

        boolean hasTypeArgs = genericType._typeArguments() != null && genericType._typeArguments().notEmpty();
        boolean hasMulArgs = genericType._multiplicityArguments() != null && genericType._multiplicityArguments().notEmpty();
        if (hasTypeArgs || hasMulArgs)
        {
            sb.append('<');
            if (hasTypeArgs)
            {
                boolean first = true;
                for (GenericType arg : genericType._typeArguments())
                {
                    if (!first)
                    {
                        sb.append(", ");
                    }
                    first = false;
                    printTo(arg, fullPath, sb);
                }
            }
            if (hasMulArgs)
            {
                for (platform.pure.metamodel.multiplicity.Multiplicity mul : genericType._multiplicityArguments())
                {
                    sb.append('|');
                    sb.append(_Multiplicity.printBare(mul));
                }
            }
            sb.append('>');
        }
    }

    /**
     * Recursively walk a parameter {@link GenericType} and an argument
     * {@link GenericType} in parallel. When the parameter side references
     * a {@code TypeParameter}, record the argument side's {@code rawType}
     * in the bindings. When both sides have {@code typeArguments},
     * recurse into them positionally. When both sides have a
     * {@code FunctionType} as rawType, also recurse into the function
     * parameters and return type, collecting multiplicity parameter bindings
     * alongside type bindings.
     *
     * @param paramGT  the parameter's generic type
     * @param argGT    the argument's generic type
     * @param bindings the parameter bindings to store the collected type and multiplicity bindings
     */
    /**
     * Returns true iff the GenericType is fully concrete — i.e. it has no type-parameter
     * references anywhere in its structure (rawType, typeArguments, FunctionType params/return).
     * A GenericType is non-concrete if its {@code _type()} is a {@code TypeParameter}.
     */
    public static boolean isConcrete(GenericType genericType)
    {
        if (genericType == null || genericType instanceof CompilerNotSetGenericType)
        {
            return false;
        }
        return switch (genericType)
        {
            case CompilerNotSetGenericType notSet -> false;
            case UndefinedGenericType undefined -> true;
            case GenericTypeOperation gto -> _GenericTypeOperation.isConcrete(gto);
            case GenericTypeValue gtv ->
            {
                // Type-parameter reference: e.g. K, T
                if (gtv._type() instanceof TypeParameter)
                {
                    yield false;
                }
                // Recurse into FunctionType parameters and return type
                if (gtv._type() instanceof FunctionType ft)
                {
                    if (!_FunctionType.isConcrete(ft))
                    {
                        yield false;
                    }
                }
                // Recurse into RelationType column types
                if (gtv._type() instanceof platform.pure.metamodel.relation.RelationType rt)
                {
                    if (!_RelationType.isConcrete(rt))
                    {
                        yield false;
                    }
                }
                // Recurse into type arguments (e.g. List<K>)
                if (gtv._typeArguments() != null)
                {
                    for (GenericType arg : gtv._typeArguments())
                    {
                        if (!isConcrete(arg))
                        {
                            yield false;
                        }
                    }
                }
                yield true;
            }
            default -> throw new IllegalArgumentException("Unexpected GenericType: " + genericType.getClass());
        };
    }

    /**
     * Replace all TypeParameter references in a GenericType tree with UndefinedGenericType, and all
     * MultiplicityParameter references with UndefinedMultiplicity.
     * Used when a PackageableElement is referenced as a value (e.g., {@code instanceOf(List)}) —
     * the element's classifierGenericType has intrinsic type params (e.g., {@code Class<List<T>>})
     * that are not bound by the call site and should be treated as wildcards.
     */
    public static GenericType withUndefinedParameters(GenericType genericType, MetadataAccess model)
    {
        if (genericType == null)
        {
            return null;
        }
        if (genericType instanceof GenericTypeValue gtv)
        {
            if (gtv._type() instanceof TypeParameter)
            {
                return new UndefinedGenericTypeImpl(model);
            }
            if (namesParameters(gtv))
            {
                InferredGenericTypeImpl inferred = (InferredGenericTypeImpl) asInferred(genericType, model);
                if (gtv._typeArguments() != null)
                {
                    inferred._typeArguments(gtv._typeArguments().collect(arg -> withUndefinedParameters(arg, model)));
                }
                if (gtv._multiplicityArguments() != null)
                {
                    inferred._multiplicityArguments(gtv._multiplicityArguments().collect(m -> m instanceof platform.pure.metamodel.multiplicity.MultiplicityParameter ? new platform.pure.metamodel.multiplicity.UndefinedMultiplicityImpl(model) : m));
                }
                return inferred;
            }
        }
        return genericType;
    }


    /** Whether a type parameter or a multiplicity parameter is among the arguments of the type, at any depth. */
    private static boolean namesParameters(GenericTypeValue gtv)
    {
        return (gtv._typeArguments() != null && gtv._typeArguments().anySatisfy(arg -> !isConcrete(arg) || (arg instanceof GenericTypeValue v && namesParameters(v))))
                || (gtv._multiplicityArguments() != null && gtv._multiplicityArguments().anySatisfy(m -> m instanceof platform.pure.metamodel.multiplicity.MultiplicityParameter));
    }

    /**
     * Returns true if the GenericType is concrete in the given context —
     * i.e. it is fully concrete, or any type parameter references it contains
     * are in-scope enclosing parameters (which is valid).
     *
     * @param genericType     the generic type to check
     * @param scopeTypeParams the scope keys of the type parameters in scope ({@link #scopeKey})
     */
    public static boolean isConcreteInContext(GenericType genericType, MutableSet<String> scopeTypeParams)
    {
        if (isConcrete(genericType))
        {
            return true;
        }
        MutableSet<String> referencedParams = collectReferencedTypeParameterKeys(genericType);
        // If no type params were found but isConcrete was false, the type has
        // structural incompleteness (e.g. null rawType) — not concrete in any context.
        return referencedParams.notEmpty() && scopeTypeParams.containsAll(referencedParams);
    }

    /**
     * The key a type or multiplicity parameter is known by in a scope (see {@link #isConcreteInContext}): its
     * owner's and its name, so that a callee's {@code T} is not taken for its caller's; its name alone when it
     * has no owner. A scope holds both forms of each parameter in it, so that an ownerless reference is in
     * scope by its name.
     */
    public static String scopeKey(Object owner, String name)
    {
        return owner == null ? name : ownerKey(owner) + "#" + name;
    }

    /** The scope keys of parameters in scope: each one's own key, and its name. */
    public static MutableSet<String> scopeKeysOf(MutableList<? extends Object> owners, MutableList<String> names)
    {
        MutableSet<String> keys = Sets.mutable.withAll(names);
        owners.forEachWithIndex((owner, i) -> keys.add(scopeKey(owner, names.get(i))));
        return keys;
    }

    /** The scope keys of the type parameters of a function or class: none without one. */
    public static MutableSet<String> typeParamKeysOf(platform.pure.metamodel.type.generics.TypeAndMultiplicityParametersOwner owner)
    {
        MutableList<TypeParameter> params = owner == null ? null : owner._typeParameters();
        return params == null ? Sets.mutable.empty() : scopeKeysOf(params.collect(TypeParameter::_owner), params.collect(TypeParameter::_name));
    }

    // An owner by its path (a function or class: one canonical key however many instances stand for it), a lambda by its
    // position (typing it makes copies), else by identity.
    private static String ownerKey(Object owner)
    {
        return owner instanceof PackageableElement pe
                ? _PackageableElement.path(pe)
                : "@" + (owner instanceof LambdaFunction lambda && lambda._sourceInformation() != null
                        ? AtomicValueResolver.positionKey(lambda._sourceInformation())
                        : System.identityHashCode(owner));
    }

    /**
     * Recursively collect all type parameter names referenced within a GenericType.
     * For example, for {@code MyClass<T>}, this returns {@code {"T"}}.
     */
    public static MutableSet<String> collectReferencedTypeParameterNames(GenericType genericType)
    {
        return collectReferencedTypeParameters(genericType).collect(TypeParameter::_name).toSet();
    }

    /**
     * Whether two types are the same one, known or not: a type parameter is by its owner and its name (the {@code T} of a
     * function is not the {@code T} of another), an operation by its sides, a relation type by its columns.
     */
    public static boolean isSame(GenericType left, GenericType right)
    {
        if (left instanceof GenericTypeOperation l && right instanceof GenericTypeOperation r)
        {
            return l._operationType()._name().equals(r._operationType()._name()) && isSame(l._left(), r._left()) && isSame(l._right(), r._right());
        }
        if (left instanceof GenericTypeValue l && right instanceof GenericTypeValue r)
        {
            return isSameType(l._type(), r._type())
                    && l._typeArguments().size() == r._typeArguments().size()
                    && l._typeArguments().zip(r._typeArguments()).allSatisfy(p -> isSame(p.getOne(), p.getTwo()));
        }
        return left instanceof UndefinedGenericType && right instanceof UndefinedGenericType;
    }

    private static boolean isSameType(Type left, Type right)
    {
        if (left instanceof TypeParameter l && right instanceof TypeParameter r)
        {
            return scopeKey(l._owner(), l._name()).equals(scopeKey(r._owner(), r._name()));
        }
        if (left instanceof platform.pure.metamodel.relation.RelationType l && right instanceof platform.pure.metamodel.relation.RelationType r)
        {
            return l._columns().size() == r._columns().size()
                    && l._columns().zip(r._columns()).allSatisfy(p -> p.getOne()._name().equals(p.getTwo()._name())
                            && isSame(p.getOne()._genericType(), p.getTwo()._genericType())
                            && _Multiplicity.subsumes(p.getOne()._multiplicity(), p.getTwo()._multiplicity())
                            && _Multiplicity.subsumes(p.getTwo()._multiplicity(), p.getOne()._multiplicity()));
        }
        return left != null && right != null && ownerKey(left).equals(ownerKey(right));
    }

    /** The scope keys ({@link #scopeKey}) of the type parameters referenced within a GenericType. */
    public static MutableSet<String> collectReferencedTypeParameterKeys(GenericType genericType)
    {
        return collectReferencedTypeParameters(genericType).collect(tp -> scopeKey(tp._owner(), tp._name())).toSet();
    }

    /** Whether a type refers to parameters that a function type has of its own, outside of it. */
    public static boolean refersToParametersOfAFunctionType(GenericType genericType)
    {
        MutableList<platform.pure.metamodel.multiplicity.MultiplicityParameter> multiplicities = Lists.mutable.empty();
        collectReferencedMultiplicityParameters(genericType, multiplicities);
        return collectReferencedTypeParameters(genericType).anySatisfy(tp -> tp._owner() instanceof FunctionType)
                || multiplicities.anySatisfy(mp -> mp._owner() instanceof FunctionType);
    }

    public static MutableList<TypeParameter> collectReferencedTypeParameters(GenericType genericType)
    {
        MutableList<TypeParameter> params = Lists.mutable.empty();
        collectReferencedTypeParameters(genericType, params);
        return params;
    }

    static void collectReferencedTypeParameters(GenericType genericType, MutableList<TypeParameter> names)
    {
        if (genericType == null)
        {
            return;
        }
        switch (genericType)
        {
            case CompilerNotSetGenericType notSet -> { /* no-op */ }
            case UndefinedGenericType undefined ->
            { /* no-op */ }
            case GenericTypeOperation gto -> _GenericTypeOperation.collectReferencedTypeParameters(gto, names);
            case GenericTypeValue gtv ->
            {
                if (gtv._type() instanceof TypeParameter tp)
                {
                    names.add(tp);
                }
                if (gtv._type() instanceof FunctionType ft)
                {
                    names.addAll(_FunctionType.collectReferencedTypeParameters(ft));
                }
                if (gtv._type() instanceof platform.pure.metamodel.relation.RelationType rt)
                {
                    names.addAll(_RelationType.collectReferencedTypeParameters(rt));
                }
                if (gtv._typeArguments() != null)
                {
                    gtv._typeArguments().forEach(arg -> collectReferencedTypeParameters(arg, names));
                }
            }
            default -> throw new IllegalArgumentException("Unexpected GenericType: " + genericType.getClass());
        }
    }

    /**
     * Recursively collect all multiplicity parameter names referenced
     * within a GenericType (including nested FunctionTypes and typeArguments).
     */
    public static MutableSet<String> collectReferencedMultiplicityParameterNames(GenericType genericType)
    {
        return collectReferencedMultiplicityParameters(genericType).collect(platform.pure.metamodel.multiplicity.MultiplicityParameter::_name).toSet();
    }

    static MutableList<platform.pure.metamodel.multiplicity.MultiplicityParameter> collectReferencedMultiplicityParameters(GenericType genericType)
    {
        MutableList<platform.pure.metamodel.multiplicity.MultiplicityParameter> params = Lists.mutable.empty();
        collectReferencedMultiplicityParameters(genericType, params);
        return params;
    }

    static void collectReferencedMultiplicityParameters(GenericType genericType, MutableList<platform.pure.metamodel.multiplicity.MultiplicityParameter> names)
    {
        if (genericType == null)
        {
            return;
        }
        switch (genericType)
        {
            case CompilerNotSetGenericType notSet -> { /* no-op */ }
            case UndefinedGenericType undefined -> { /* no-op */ }
            case GenericTypeOperation gto ->
            {
                collectReferencedMultiplicityParameters(gto._left(), names);
                collectReferencedMultiplicityParameters(gto._right(), names);
            }
            case GenericTypeValue gtv ->
            {
                if (gtv._type() instanceof FunctionType ft)
                {
                    names.addAll(_FunctionType.collectReferencedMultiplicityParameters(ft));
                }
                if (gtv._type() instanceof platform.pure.metamodel.relation.RelationType rt)
                {
                    names.addAll(_RelationType.collectReferencedMultiplicityParameters(rt));
                }
                if (gtv._typeArguments() != null)
                {
                    gtv._typeArguments().forEach(arg -> collectReferencedMultiplicityParameters(arg, names));
                }
                if (gtv._multiplicityArguments() != null)
                {
                    gtv._multiplicityArguments().forEach(mul ->
                    {
                        if (mul instanceof platform.pure.metamodel.multiplicity.MultiplicityParameter mp)
                        {
                            names.add(mp);
                        }
                    });
                }
            }
            default -> throw new IllegalArgumentException("Unexpected GenericType: " + genericType.getClass());
        }
    }

    public static void collectTypeParameterBindings(GenericType paramGT, GenericType argGT, ParametersBinding bindings)
    {
        if (paramGT == null || argGT == null)
        {
            return;
        }

        switch (paramGT)
        {
            case CompilerNotSetGenericType notSet -> { /* no-op */ }
            case UndefinedGenericType undefined -> { /* no-op: undefined wildcard doesn't bind */ }
            case GenericTypeOperation gto ->
            {
                _GenericTypeOperation.collectTypeParameterBindings(gto, argGT, bindings);
            }
            case GenericTypeValue paramV ->
            {
                // If the parameter side is a type parameter reference, bind it
                if (paramV._type() instanceof TypeParameter tp)
                {
                    bindings.addTypeBinding(tp, argGT);
                    return;
                }

                // For structural type matching, argGT must also be a value
                if (argGT instanceof GenericTypeValue argV)
                {
                    // If both sides have FunctionType as rawType, recurse into parameters and return type
                    if (paramV._type() instanceof FunctionType paramFT && argV._type() instanceof FunctionType argFT)
                    {
                        _FunctionType.collectTypeParameterBindings(paramFT, argFT, bindings);
                    }

                    // If both sides have RelationType as rawType, match columns
                    if (paramV._type() instanceof platform.pure.metamodel.relation.RelationType paramRT
                            && argV._type() instanceof platform.pure.metamodel.relation.RelationType argRT)
                    {
                        _RelationType.collectTypeParameterBindings(paramRT, argRT, bindings);
                    }

                    // Recurse into typeArguments positionally
                    MutableList<GenericType> paramTypeArgs = paramV._typeArguments();
                    MutableList<GenericType> argTypeArgs = argV._typeArguments();
                    if (paramTypeArgs != null && argTypeArgs != null)
                    {
                        MutableList<TypeParameter> declared = _Variance.typeParametersOf(paramV._type());
                        paramTypeArgs.zip(argTypeArgs).forEachWithIndex((pair, i) ->
                        {
                            if (i < declared.size() && _Variance.isInvariant(declared.get(i)) && pair.getTwo() != null
                                    && pair.getOne() instanceof GenericTypeValue argument && argument._type() instanceof TypeParameter tp)
                            {
                                bindings.addInvariantTypeBinding(tp, pair.getTwo());
                            }
                            else if (pair.getOne() != null && pair.getTwo() != null)
                            {
                                collectTypeParameterBindings(pair.getOne(), pair.getTwo(), bindings);
                            }
                        });
                    }

                    // Recurse into multiplicityArguments positionally
                    MutableList<Multiplicity> paramMulArgs = paramV._multiplicityArguments();
                    MutableList<Multiplicity> argMulArgs = argV._multiplicityArguments();
                    if (paramMulArgs != null && argMulArgs != null)
                    {
                        MutableList<MultiplicityParameter> declaredMuls = _Variance.multiplicityParametersOf(paramV._type());
                        paramMulArgs.zip(argMulArgs).forEachWithIndex((pair, i) ->
                        {
                            if (i < declaredMuls.size() && _Variance.isInvariant(declaredMuls.get(i)) && pair.getTwo() != null
                                    && pair.getOne() instanceof MultiplicityParameter mp)
                            {
                                bindings.addInvariantMultiplicityBinding(mp, pair.getTwo());
                            }
                            else
                            {
                                _Multiplicity.collectMultiplicityParameterBindings(pair.getOne(), pair.getTwo(), bindings);
                            }
                        });
                    }
                }
            }
            default -> throw new IllegalArgumentException("Unexpected GenericType: " + paramGT.getClass());
        }
    }

    /**
     * Recursively substitute type parameter and multiplicity parameter
     * references in a {@link GenericType} tree using the provided bindings.
     * If the generic type itself references a type parameter, replace it
     * with the bound concrete type. If it has type arguments, recurse into
     * each one. If the rawType is a {@code FunctionType}, also resolve
     * multiplicity parameters on its parameters and return type.
     *
     * @param genericType the generic type to make concrete
     * @param bindings    the parameter bindings with type and multiplicity mappings
     * @return a concrete generic type with all resolvable parameters substituted
     */
    public static GenericType makeAsConcreteAsPossible(GenericType genericType, ParametersBinding bindings, MetadataAccess model)
    {
        return switch (genericType)
        {
            case CompilerNotSetGenericType notSet -> genericType;
            case UndefinedGenericType undefined -> genericType;
            case GenericTypeOperation gto -> _GenericTypeOperation.makeAsConcreteAsPossible(gto, bindings, model);
            case GenericTypeValue gtv ->
            {
                // If this is a type parameter reference, substitute it
                if (gtv._type() instanceof TypeParameter tp)
                {
                    MutableList<GenericType> boundTypes = bindings.typeBindingsOf(tp);
                    if (boundTypes != null && boundTypes.notEmpty())
                    {
                        // a type parameter it is bound to tells nothing of it, unless in scope: the others do (V bound to K and to
                        // Pair2<String, Integer> is Pair2<String, Integer>, not their common Pair2)
                        MutableList<GenericType> informative = boundTypes.reject(b -> b instanceof GenericTypeValue bv && bv._type() instanceof TypeParameter && !isTypeParameterIn(bv, bindings.inScopeParamKeys()));
                        MutableList<GenericType> used = informative.isEmpty() ? boundTypes : informative;
                        yield used.size() == 1
                                ? used.getFirst()
                                : findCommonGenericType(Lists.mutable.withAll(used), bindings.inScopeParamKeys(), model);
                    }
                    yield genericType; // unresolved — return as-is
                }

                // If rawType is a FunctionType, resolve type and multiplicity parameters inside it
                if (gtv._type() instanceof FunctionType ft)
                {
                    GenericType resolved = _FunctionType.makeAsConcreteAsPossible(genericType, ft, bindings, model);
                    if (resolved != null)
                    {
                        yield resolved;
                    }
                }

                // If rawType is a RelationType, resolve type parameters in column types
                if (gtv._type() instanceof platform.pure.metamodel.relation.RelationType rt)
                {
                    GenericType resolved = _RelationType.makeAsConcreteAsPossible(rt, bindings, model);
                    if (resolved != null)
                    {
                        yield resolved;
                    }
                }

                // If there are type arguments or multiplicity arguments, resolve them
                MutableList<GenericType> typeArgs = gtv._typeArguments();
                MutableList<Multiplicity> mulArgs = gtv._multiplicityArguments();
                MutableList<GenericType> resolvedTypeArgs = null;
                MutableList<Multiplicity> resolvedMulArgs = null;
                boolean changed = false;

                if (typeArgs != null && typeArgs.notEmpty())
                {
                    resolvedTypeArgs = typeArgs.collect(arg -> makeAsConcreteAsPossible(arg, bindings, model));
                    changed = !resolvedTypeArgs.equals(typeArgs);
                }

                if (mulArgs != null && mulArgs.notEmpty())
                {
                    resolvedMulArgs = mulArgs.collect(m -> _Multiplicity.makeAsConcreteAsPossible(m, bindings));
                    changed = changed || !resolvedMulArgs.equals(mulArgs);
                }

                if (changed)
                {
                    InferredGenericTypeImpl result = buildInferredGenericType(gtv._type(), model);
                    if (resolvedTypeArgs != null)
                    {
                        result._typeArguments(resolvedTypeArgs);
                    }
                    if (resolvedMulArgs != null)
                    {
                        result._multiplicityArguments(resolvedMulArgs);
                    }
                    yield result;
                }

                yield genericType;
            }
            default -> throw new IllegalArgumentException("Unexpected GenericType: " + genericType.getClass());
        };
    }



    /**
     * Mark a GenericType as inferred (compiler-resolved).
     * If it is already an {@code Inferred} instance, return as-is.
     */
    public static GenericType asInferred(GenericType gt, MetadataAccess model)
    {
        if (gt == null || gt instanceof CompilerNotSetGenericType || gt instanceof Inferred || gt instanceof GenericTypeOperation || gt instanceof UndefinedGenericType)
        {
            return gt;
        }
        return switch (gt)
        {
            case GenericTypeValue gtv -> copyInto(gtv, buildInferredGenericType(null, model));
            default -> throw new IllegalArgumentException("Expected GenericTypeValue, got: " + gt.getClass());
        };
    }

    private static GenericType copyInto(GenericTypeValue source, InferredGenericTypeImpl target)
    {
        target._type(source._type());
        if (source._typeArguments() != null)
        {
            target._typeArguments(source._typeArguments());
        }
        if (source._multiplicityArguments() != null)
        {
            target._multiplicityArguments(source._multiplicityArguments());
        }
        return target;
    }

    /**
     * Resolve a source {@link GenericType} for a target type by walking
     * the generalization hierarchy. Supports both directions:
     * <ul>
     *   <li><b>Upward</b> (target is a supertype): walks up from source,
     *       substituting type and multiplicity parameters at each step.</li>
     *   <li><b>Downward</b> (target is a subtype): builds a template for the
     *       target's type parameters, resolves it UP to the source's level,
     *       collects bindings by unification, and applies them.</li>
     * </ul>
     *
     * <p>Upward example: given {@code Property<Person, String|*>} and target
     * {@code Function}, resolves to {@code Function<{Person[1]->String[*]}>}.
     *
     * <p>Downward example: given {@code Function<{Person[1]->String[*]}>} and target
     * {@code Property}, resolves to {@code Property<Person, String|*>}.
     *
     * @param sourceGenericType the concrete generic type to resolve from
     * @param targetType        the target type to resolve to (super or sub)
     * @return the resolved GenericType for the target type, or {@code null}
     *         if the target is not in the source's hierarchy
     */
    public static GenericType resolveForTarget(GenericType sourceGenericType, Type targetType, MetadataAccess model)
    {
        if (sourceGenericType == null || targetType == null)
        {
            return null;
        }

        return switch (sourceGenericType)
        {
            case GenericTypeValue src ->
            {
                Type sourceType = src._type();
                if (sourceType == null)
                {
                    yield null;
                }

                // Base case: already at the target type
                if (sourceType == targetType)
                {
                    yield sourceGenericType;
                }

                // Build bindings from the source type's declared parameters to the
                // source GenericType's concrete arguments
                ParametersBinding bindings = PlainParametersBinding.empty();

                if (sourceType instanceof Class cls)
                {
                    // Type parameter bindings: T → concrete type arg
                    cls._typeParameters().zip(src._typeArguments())
                            .forEach(pair -> bindings.typeBindings()
                                    .computeIfAbsent(pair.getOne()._name(), k -> Lists.mutable.empty())
                                    .add(pair.getTwo()));

                    // Multiplicity parameter bindings: m → concrete multiplicity arg
                    if (src._multiplicityArguments() != null)
                    {
                        cls._multiplicityParameters().zip(src._multiplicityArguments())
                                .forEach(pair -> bindings.multiplicityBindings()
                                        .computeIfAbsent(pair.getOne()._name(), k -> Lists.mutable.empty())
                                        .add(pair.getTwo()));
                    }
                }

                // Determine direction by comparing source and target in the hierarchy
                if (_Type.linearize(sourceType, model).contains(targetType))
                {
                    // Upward: target is a supertype of source — walk generalizations
                    if (sourceType._generalizations() != null)
                    {
                        for (Generalization gen : sourceType._generalizations())
                        {
                            GenericType generalGT = gen._general();
                            if (!(generalGT instanceof GenericTypeValue generalV) || generalV._type() == null)
                            {
                                continue;
                            }

                            // Pick the generalization branch that leads to the target
                            if (_Type.linearize(generalV._type(), model).contains(targetType))
                            {
                                // Substitute the current bindings into the generalization's GenericType
                                GenericType resolvedGT = makeAsConcreteAsPossible(generalGT, bindings, model);
                                // Recurse to continue up the hierarchy
                                yield resolveForTarget(resolvedGT, targetType, model);
                            }
                        }
                    }
                }
                // Downward: target is a subtype of source
                // Build a template for targetType with its type params as placeholders,
                // resolve it UP to sourceType, unify with source, apply bindings.
                else if (targetType instanceof Class targetCls
                        && _Type.linearize(targetType, model).contains(sourceType))
                {
                    MutableList<GenericType> templateTypeArgs = targetCls._typeParameters() != null
                            ? targetCls._typeParameters().collect(tp -> buildUserDefinedGenericType(tp, model))
                            : null;
                    MutableList<Multiplicity> templateMulArgs = targetCls._multiplicityParameters() != null
                            ? targetCls._multiplicityParameters().collect(mp -> (Multiplicity) mp)
                            : null;

                    platform.pure.metamodel.type.generics.UserDefinedGenericTypeImpl templateGT =
                            new platform.pure.metamodel.type.generics.UserDefinedGenericTypeImpl(model);
                    templateGT._type(targetType);
                    templateGT._typeArguments(templateTypeArgs);
                    templateGT._multiplicityArguments(templateMulArgs);

                    // Resolve the template UP to the source's raw type
                    GenericType resolvedTemplate = resolveForTarget(templateGT, sourceType, model);
                    if (resolvedTemplate != null)
                    {
                        // Collect bindings: unify the resolved template with the source
                        ParametersBinding downBindings = PlainParametersBinding.empty();
                        collectTypeParameterBindings(resolvedTemplate, sourceGenericType, downBindings);
                        // Collect multiplicity bindings from multiplicityArguments
                        if (resolvedTemplate instanceof GenericTypeValue resolvedV
                                && resolvedV._multiplicityArguments() != null
                                && src._multiplicityArguments() != null)
                        {
                            resolvedV._multiplicityArguments().zip(src._multiplicityArguments()).forEach(pair ->
                                    _Multiplicity.collectMultiplicityParameterBindings(pair.getOne(), pair.getTwo(), downBindings));
                        }
                        // Apply bindings to produce the concrete GenericType at the target level
                        yield makeAsConcreteAsPossible(templateGT, downBindings, model);
                    }
                }

                yield null;
            }
            case CompilerNotSetGenericType notSet -> null;
            case UndefinedGenericType undefined -> null;
            case GenericTypeOperation gto -> null;
            default -> throw new IllegalArgumentException("Expected GenericTypeValue, got: " + sourceGenericType.getClass());
        };
    }

    /**
     * Check whether {@code actual} is compatible with {@code declared}.
     * The actual type must be a subtype of the declared type (covariant at the top level).
     *
     * <p>When recursing into type arguments, the variance for each position
     * is determined by the corresponding {@code TypeParameter._variance()}
     * on the declared type's class definition.</p>
     *
     * @param declared the expected generic type
     * @param actual   the actual generic type
     * @return true if actual is compatible with declared
     */
    public static boolean isCompatible(GenericType declared, GenericType actual, MetadataAccess model)
    {
        return isCompatible(declared, actual, false, Sets.mutable.empty(), model);
    }

    /**
     * As {@link #isCompatible(GenericType, GenericType, MetadataAccess)}, where a type parameter in scope may stand for
     * anything: but itself, only Any is above it, and Nil below.
     *
     * @param inScope the scope keys ({@link #scopeKey}) of the type parameters of the function or class being compiled
     */
    public static boolean isCompatible(GenericType declared, GenericType actual, MutableSet<String> inScope, MetadataAccess model)
    {
        return isCompatible(declared, actual, false, inScope, model);
    }

    /** The argument of an invariant parameter: a type fits itself only, and all fit the {@code ?} which stands for one not known. */
    private static boolean isCompatibleInvariant(GenericType expected, GenericType given, MutableSet<String> inScope, MetadataAccess model)
    {
        if (expected instanceof UndefinedGenericType || given instanceof UndefinedGenericType)
        {
            return expected instanceof UndefinedGenericType;
        }
        return isCompatible(expected, given, false, inScope, model) && isCompatible(expected, given, true, inScope, model);
    }

    /** The argument that values of a type have in common for an invariant parameter: {@code ?} if they do not all have the same. */
    public static GenericType sameArgument(MutableList<GenericType> arguments, MutableSet<String> inScope, MetadataAccess model)
    {
        if (arguments.anySatisfy(a -> a == null || a instanceof CompilerNotSetGenericType))
        {
            return null;
        }
        return arguments.allSatisfy(a -> isCompatibleInvariant(arguments.getFirst(), a, inScope, model) && isCompatibleInvariant(a, arguments.getFirst(), inScope, model))
                ? arguments.getFirst()
                : new UndefinedGenericTypeImpl(model);
    }

    /**
     * Check whether {@code actual} is compatible with {@code declared}.
     *
     * @param declared      the expected generic type
     * @param actual        the actual generic type
     * @param contravariant if true, the check is in a contravariant position (subtype direction is flipped)
     * @return true if actual is compatible with declared
     */
    static boolean isCompatible(GenericType declared, GenericType actual, boolean contravariant, MutableSet<String> inScope, MetadataAccess model)
    {
        if (declared == null || actual == null)
        {
            return false;
        }
        // Any is above every type, an operation on types not known yet included
        if ((contravariant ? actual : declared) instanceof GenericTypeValue above && above._type() != null && _Type.isTopType(above._type()))
        {
            return true;
        }

        // GenericTypeOperation dispatch
        if (declared instanceof GenericTypeOperation declaredOp)
        {
            return _GenericTypeOperation.isCompatible(declaredOp, actual, contravariant, inScope, model);
        }
        if (actual instanceof GenericTypeOperation actualOp)
        {
            // `?` matches only `?`, as below
            return !(declared instanceof UndefinedGenericType) && _GenericTypeOperation.isCompatible(actualOp, declared, !contravariant, inScope, model);
        }

        // CompilerNotSetGenericType — not set yet, skip compatibility check
        if (declared instanceof CompilerNotSetGenericType || actual instanceof CompilerNotSetGenericType)
        {
            return true;
        }

        // UndefinedGenericType matches only other UndefinedGenericType
        boolean declaredUndefined = declared instanceof UndefinedGenericType;
        boolean actualUndefined = actual instanceof UndefinedGenericType;
        if (declaredUndefined || actualUndefined)
        {
            return declaredUndefined == actualUndefined;
        }

        // Both must be GenericTypeValue at this point
        if (!(declared instanceof GenericTypeValue declaredV) || !(actual instanceof GenericTypeValue actualV))
        {
            throw new IllegalArgumentException("Expected GenericTypeValue, got declared=" + declared.getClass() + ", actual=" + actual.getClass());
        }

        // Unresolved type parameters — assume compatible
        if (declaredV._type() == null || actualV._type() == null)
        {
            return true;
        }

        Type declaredType = declaredV._type();
        Type actualType = actualV._type();

        // A type parameter in scope may stand for anything: but itself, only Any is above it, and Nil below.
        if (!(declaredType instanceof TypeParameter) && isTypeParameterIn(actualV, inScope))
        {
            return contravariant ? _Type.isBottomType(declaredType) : _Type.isTopType(declaredType);
        }
        if (!(actualType instanceof TypeParameter) && isTypeParameterIn(declaredV, inScope))
        {
            return contravariant ? _Type.isTopType(actualType) : _Type.isBottomType(actualType);
        }

        // TypeParameter compatibility: same name = compatible; one-sided TypeParameter = assume compatible
        if (declaredType instanceof TypeParameter declaredTP)
        {
            if (actualType instanceof TypeParameter actualTP)
            {
                return declaredTP._name().equals(actualTP._name());
            }
            return true;
        }
        if (actualType instanceof TypeParameter)
        {
            return true;
        }

        // FunctionTypes are structural
        if (declaredType instanceof FunctionType declaredFT && actualType instanceof FunctionType actualFT)
        {
            return _FunctionType.isCompatible(declaredFT, actualFT, contravariant, inScope, model);
        }

        // RelationTypes are structural
        if (declaredType instanceof platform.pure.metamodel.relation.RelationType declaredRT
                && actualType instanceof platform.pure.metamodel.relation.RelationType actualRT)
        {
            return _RelationType.isCompatible(declaredRT, actualRT, contravariant, inScope, model);
        }

        boolean rawCompatible;
        if (!contravariant)
        {
            rawCompatible = _Type.subtypeOf(actualType, declaredType, model);
        }
        else
        {
            rawCompatible = _Type.subtypeOf(declaredType, actualType, model);
        }

        if (!rawCompatible)
        {
            return false;
        }

        // The narrower type is seen as the wider one: Q<String> is a P<String, String>, when Q<X> extends P<X, X>
        Type common = contravariant ? actualType : declaredType;
        GenericType seenDeclared = contravariant && declaredType != actualType ? resolveForTarget(declared, common, model) : declared;
        GenericType resolvedActual = !contravariant && declaredType != actualType ? resolveForTarget(actual, common, model) : actual;

        if (resolvedActual == null || !(seenDeclared instanceof GenericTypeValue resolvedDeclaredV))
        {
            return true;
        }

        if (resolvedActual instanceof GenericTypeValue resolvedActualV
                && resolvedDeclaredV._typeArguments().notEmpty() && resolvedActualV._typeArguments().notEmpty())
        {
            if (resolvedDeclaredV._typeArguments().size() != resolvedActualV._typeArguments().size())
            {
                return false;
            }

            MutableList<TypeParameter> typeParams = (common instanceof Class cls && cls._typeParameters() != null)
                    ? cls._typeParameters()
                    : null;

            for (int i = 0; i < resolvedDeclaredV._typeArguments().size(); i++)
            {
                boolean argContravariant = contravariant;
                if (typeParams != null && i < typeParams.size() && _Variance.isInvariant(typeParams.get(i)))
                {
                    GenericType declaredArg = resolvedDeclaredV._typeArguments().get(i);
                    GenericType actualArg = resolvedActualV._typeArguments().get(i);
                    if (!isCompatibleInvariant(contravariant ? actualArg : declaredArg, contravariant ? declaredArg : actualArg, inScope, model))
                    {
                        return false;
                    }
                    continue;
                }
                if (typeParams != null && i < typeParams.size())
                {
                    if (_Variance.isContravariant(typeParams.get(i)))
                    {
                        argContravariant = !argContravariant;
                    }
                }

                if (!isCompatible(resolvedDeclaredV._typeArguments().get(i), resolvedActualV._typeArguments().get(i), argContravariant, inScope, model))
                {
                    return false;
                }
            }
        }

        // Check multiplicity arguments
        if (resolvedDeclaredV._multiplicityArguments() != null && resolvedDeclaredV._multiplicityArguments().notEmpty())
        {
            MutableList<Multiplicity> actualMulArgs = resolvedActual instanceof GenericTypeValue resolvedActualV2
                    ? resolvedActualV2._multiplicityArguments()
                    : null;
            if (actualMulArgs != null && actualMulArgs.notEmpty())
            {
                if (resolvedDeclaredV._multiplicityArguments().size() != actualMulArgs.size())
                {
                    return false;
                }
                MutableList<MultiplicityParameter> multiplicityParams = _Variance.multiplicityParametersOf(common);
                return resolvedDeclaredV._multiplicityArguments().zip(actualMulArgs).zipWithIndex().allSatisfy(indexed ->
                        _Multiplicity.isCompatibleArgument(indexed.getTwo() < multiplicityParams.size() ? multiplicityParams.get(indexed.getTwo()) : null,
                                indexed.getOne().getOne(), indexed.getOne().getTwo(), contravariant, inScope));
            }
        }

        return true;
    }


    /**
     * Walk two GenericTypes in parallel and widen any {@link Inferred} types and multiplicities
     * in {@code actual} to match {@code expected}. This reconciles stale compiler-computed
     * values (e.g. from pre-unification lambda resolution) with the expected values
     * /**
     * Reconcile inferred types by walking expected and actual generic types in parallel.
     * Returns a new GenericType if any nested FunctionType, RelationType, GenericTypeOperation,
     * or typeArgument was widened, or the same {@code actual} reference if nothing changed.
     * <p>
     * When expected and actual have different raw types (e.g. {@code Function<{FT}>} vs
     * {@code Property<Nil, Any|*>}), the expected is resolved down to the actual's raw type
     * level using {@link #resolveForTarget} so that type arguments align correctly.
     * <p>
     * Pure functional — no in-place mutation.
     * The caller is responsible for integrating the returned copy into the tree.
     */
    public static GenericType reconcileInferred(GenericType expected, GenericType actual, MutableSet<String> inScope, MetadataAccess model)
    {
        // GenericTypeOperations: recurse into left and right
        if (expected instanceof GenericTypeOperation expectedOp && actual instanceof GenericTypeOperation actualOp)
        {
            return _GenericTypeOperation.reconcileInferred(expectedOp, actualOp, inScope, model);
        }

        if (expected instanceof GenericTypeValue expectedV && actual instanceof GenericTypeValue actualV)
        {
            Type expectedType = expectedV._type();
            Type actualType = actualV._type();

            // When raw types differ (e.g. Function vs Property), resolve expected
            // to the actual's raw type level so type arguments align.
            if (expectedType != actualType)
            {
                GenericType resolvedExpected = resolveForTarget(expected, actualType, model);
                if (resolvedExpected != null)
                {
                    return reconcileInferred(resolvedExpected, actual, inScope, model);
                }
                // Can't resolve — return actual unchanged
                return actual;
            }

            Type newType = actualType;

            // FunctionTypes: reconcile param and return types/multiplicities
            if (expectedType instanceof FunctionType expectedFT && actualType instanceof FunctionType actualFT)
            {
                newType = _FunctionType.reconcileInferred(expectedFT, actualFT, inScope, model);
            }

            // RelationTypes: reconcile column types/multiplicities
            if (expectedType instanceof RelationType expectedRT && actualType instanceof RelationType actualRT)
            {
                newType = _RelationType.reconcileInferred(expectedRT, actualRT, inScope, model);
            }

            // Paired only when both sides have every argument, as the Pure reconcileInferred does: a raw expected
            // type (a binding that lost them, `G` for `G<?>`) keeps the arguments of the actual, which a zip would
            // drop (valueSpecification/atomicValue/element/classWithTypeParameterThroughLambdaCall).
            MutableList<GenericType> reconciledArgs = expectedV._typeArguments().size() == actualV._typeArguments().size()
                    ? expectedV._typeArguments().zip(actualV._typeArguments()).collect(pair -> reconcileInferred(pair.getOne(), pair.getTwo(), inScope, model))
                    : actualV._typeArguments();
            MutableList<Multiplicity> reconciledMulArgs = actualV._multiplicityArguments();
            // Canonical-anchor preservation: when the rebuild would produce a
            // leaf GT (no type/mult/typeVar args) wrapping a named PE rawType
            // with a `GenericType_<name>` UDPGT-PE in core.pdb, return that
            // canonical anchor. Mirrors the platform-level preferCanonicalAnchor
            // applied by `new()` and `copy()` natives — this closes the lambda
            // classifier's canonical drift exposed by
            // `function/lambda/canonicalAnchor.pure`. Skipped for Inferred to
            // preserve the inferred-marker semantics.
            if (!(actual instanceof Inferred)
                    && (reconciledArgs == null || reconciledArgs.isEmpty())
                    && (reconciledMulArgs == null || reconciledMulArgs.isEmpty())
                    && (actualV._typeVariableValues() == null || actualV._typeVariableValues().isEmpty())
                    && newType instanceof PackageableElement pe)
            {
                String typePath = _PackageableElement.path(pe);
                if (typePath != null && !typePath.isEmpty())
                {
                    Object canonical = model.getElement("platform::pure::metamodel::type::generics::optimization::GenericType_"
                            + typePath.replace("::", "_"));
                    if (canonical instanceof GenericTypeValue canonicalGT && canonicalGT._type() == newType)
                    {
                        return canonicalGT;
                    }
                }
            }
            GenericTypeValue base = actual instanceof Inferred
                    ? buildInferredGenericType(newType, model)
                    : buildUserDefinedGenericType(newType, model);
            return base
                    ._typeArguments(reconciledArgs)
                    ._multiplicityArguments(reconciledMulArgs)
                    ._typeVariableValues(actualV._typeVariableValues());
        }
        return actual;
    }

}
