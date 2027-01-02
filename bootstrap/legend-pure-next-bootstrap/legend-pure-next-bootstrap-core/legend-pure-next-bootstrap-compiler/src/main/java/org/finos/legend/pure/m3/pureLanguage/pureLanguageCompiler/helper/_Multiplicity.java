// Copyright 2026 Goldman Sachs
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

import platform.pure.metamodel.multiplicity.ConcreteMultiplicity;
import platform.pure.metamodel.multiplicity.InferredAdHocMultiplicityImpl;
import platform.pure.metamodel.multiplicity.Multiplicity;
import platform.pure.metamodel.multiplicity.MultiplicityParameter;
import platform.pure.metamodel.multiplicity.MultiplicityValueImpl;
import platform.pure.metamodel.multiplicity.UserDefinedAdHocMultiplicityImpl;
import platform.pure.metamodel.type.generics.GenericType;
import org.eclipse.collections.api.factory.Sets;
import org.eclipse.collections.api.list.MutableList;
import org.eclipse.collections.api.set.MutableSet;
import org.finos.legend.pure.m3.module.MetadataAccess;
import org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.ParametersBinding;

/**
 * Helper methods for {@link Multiplicity}.
 */
public final class _Multiplicity
{
    private _Multiplicity()
    {
        // static utility
    }

    /**
     * Check whether the {@code general} multiplicity subsumes (is compatible with)
     * the {@code specific} multiplicity. In other words, a value whose actual
     * multiplicity is {@code specific} can be passed where {@code general} is expected.
     * <p>
     * A multiplicity parameter in scope may stand for any number of values: but itself, only {@code [*]} is above it, and
     * {@code [!]} below. Any other one is resolved by the call it belongs to: the check is skipped (returns {@code true}).
     *
     * @param general  the expected multiplicity (from the parameter declaration)
     * @param specific the actual multiplicity (from the argument at the call site)
     * @param inScope  the scope keys of the parameters of the function or class being compiled
     * @return true if {@code general} subsumes {@code specific}
     */
    public static boolean subsumes(Multiplicity general, Multiplicity specific, MutableSet<String> inScope)
    {
        if (general == null || specific == null
                || general instanceof platform.pure.metamodel.multiplicity.CompilerNotSetMultiplicity
                || specific instanceof platform.pure.metamodel.multiplicity.CompilerNotSetMultiplicity)
        {
            return true; // unknown / not set — skip
        }

        // Undefined multiplicities match only other undefined multiplicities.
        // CHECK BEFORE the MultiplicityParameter rule below: `?` means "user
        // did not specify this dimension" and is semantically distinct from
        // a parameter `m` (which means "user provided this slot"). Without
        // this order, a user-provided `m` matches a `?` slot, letting
        // overload-resolution pick a `<T|?>` cast variant when the user
        // explicitly wrote `cast(@T|m)` — and silently dropping the user's
        // multiplicity constraint.
        boolean generalUndefined = general instanceof platform.pure.metamodel.multiplicity.UndefinedMultiplicity;
        boolean specificUndefined = specific instanceof platform.pure.metamodel.multiplicity.UndefinedMultiplicity;
        if (generalUndefined || specificUndefined)
        {
            return generalUndefined == specificUndefined;
        }

        // No number of values is acceptable to `[!]`: it fits inside every multiplicity, and only itself fits inside it.
        if (general instanceof platform.pure.metamodel.multiplicity.NilMultiplicity || specific instanceof platform.pure.metamodel.multiplicity.NilMultiplicity)
        {
            return specific instanceof platform.pure.metamodel.multiplicity.NilMultiplicity;
        }

        boolean generalInScope = general instanceof MultiplicityParameter g && inScope.contains(scopeKey(g));
        boolean specificInScope = specific instanceof MultiplicityParameter s && inScope.contains(scopeKey(s));
        if (generalInScope && specificInScope)
        {
            return ((MultiplicityParameter) general)._name().equals(((MultiplicityParameter) specific)._name());
        }
        if (specificInScope && !(general instanceof MultiplicityParameter))
        {
            return isUniversal(general);
        }
        if (generalInScope && !(specific instanceof MultiplicityParameter))
        {
            return false;
        }

        // Any other parameter: resolved by the call it belongs to
        if (general instanceof MultiplicityParameter || specific instanceof MultiplicityParameter)
        {
            return true;
        }

        long generalLower = lowerBound(general);
        long specificLower = lowerBound(specific);
        Long generalUpper = upperBound(general);
        Long specificUpper = upperBound(specific);

        // general.lower must be <= specific.lower
        if (generalLower > specificLower)
        {
            return false;
        }

        // If general is unbounded, it subsumes everything
        if (generalUpper == null)
        {
            return true;
        }

        // If specific is unbounded but general is not, fail
        if (specificUpper == null)
        {
            return false;
        }

        // general.upper must be >= specific.upper
        return generalUpper >= specificUpper;
    }

    /** As {@link #subsumes(Multiplicity, Multiplicity, MutableSet)}, with no parameter in scope. */
    public static boolean subsumes(Multiplicity general, Multiplicity specific)
    {
        return subsumes(general, specific, Sets.mutable.empty());
    }

    /**
     * The key a multiplicity parameter is known by in a scope: the one of {@link _GenericType#scopeKey}, marked so that it
     * is not the one of a type parameter of the same name.
     */
    public static String scopeKey(MultiplicityParameter parameter)
    {
        return "|" + _GenericType.scopeKey(parameter._owner(), parameter._name());
    }

    /** The scope keys of parameters in scope: each one's own key, and its name. */
    public static MutableSet<String> scopeKeysOf(MutableList<MultiplicityParameter> parameters)
    {
        return parameters.collect(_Multiplicity::scopeKey).toSet().withAll(parameters.collect(p -> "|" + p._name()));
    }

    /** A parameter of a function, a covariant one: only those of a class have a mark. */
    public static platform.pure.metamodel.multiplicity.UserDefinedMultiplicityParameterImpl newParameter(String name, MetadataAccess model)
    {
        return new platform.pure.metamodel.multiplicity.UserDefinedMultiplicityParameterImpl(model)._name(name)._variance(_Variance.of("Covariant", model));
    }

    /**
     * Check multiplicity compatibility with variance awareness.
     * Mirrors {@link _GenericType#isCompatible(GenericType, GenericType, MetadataAccess)}.
     * <p>
     * When {@code contravariant} is false (covariant): declared must subsume actual.
     * When {@code contravariant} is true: actual must subsume declared.
     *
     * @param declared      the declared multiplicity
     * @param actual        the actual multiplicity
     * @param contravariant whether the context is contravariant
     * @return true if the multiplicities are compatible
     */
    public static boolean isCompatible(Multiplicity declared, Multiplicity actual, boolean contravariant, MutableSet<String> inScope)
    {
        return contravariant ? subsumes(actual, declared, inScope) : subsumes(declared, actual, inScope);
    }

    /** The same for the arguments of a parameter of a class, whose variance decides. */
    static boolean isCompatibleArgument(MultiplicityParameter parameter, Multiplicity declared, Multiplicity actual, boolean contravariant, MutableSet<String> inScope)
    {
        if (parameter != null && _Variance.isInvariant(parameter))
        {
            return contravariant ? isCompatibleInvariant(actual, declared, inScope) : isCompatibleInvariant(declared, actual, inScope);
        }
        return isCompatible(declared, actual, contravariant != (parameter != null && _Variance.isContravariant(parameter)), inScope);
    }

    /** The argument of an invariant parameter: a multiplicity fits itself only, and all fit the {@code ?} which stands for one not known. */
    private static boolean isCompatibleInvariant(Multiplicity expected, Multiplicity given, MutableSet<String> inScope)
    {
        return expected instanceof platform.pure.metamodel.multiplicity.UndefinedMultiplicity || subsumes(expected, given, inScope) && subsumes(given, expected, inScope);
    }

    /** The argument that values of a type have in common for an invariant parameter: {@code ?} if they do not all have the same. */
    public static Multiplicity sameArgument(MutableList<Multiplicity> arguments, MutableSet<String> inScope, MetadataAccess model)
    {
        if (arguments.anySatisfy(a -> a == null || a instanceof platform.pure.metamodel.multiplicity.CompilerNotSetMultiplicity))
        {
            return null;
        }
        return arguments.allSatisfy(a -> isCompatibleInvariant(arguments.getFirst(), a, inScope) && isCompatibleInvariant(a, arguments.getFirst(), inScope))
                ? arguments.getFirst()
                : new platform.pure.metamodel.multiplicity.UndefinedMultiplicityImpl(model);
    }

    /**
     * Returns true if the multiplicity is [*] (0..*) — the universal multiplicity
     * that subsumes all others.
     */
    public static boolean isUniversal(Multiplicity m)
    {
        return m instanceof ConcreteMultiplicity && lowerBound(m) == 0 && upperBound(m) == null;
    }

    /**
     * Return the lower bound of a multiplicity, defaulting to 0.
     */
    public static long lowerBound(Multiplicity m)
    {
        if (m instanceof ConcreteMultiplicity cm && cm._lowerBound() != null)
        {
            return cm._lowerBound()._value();
        }
        return 0;
    }

    /**
     * Return the upper bound of a multiplicity.
     * Uses Long.MAX_VALUE to represent an unlimited ('*') upper bound.
     */
    public static Long upperBound(Multiplicity m)
    {
        if (m instanceof ConcreteMultiplicity cm && cm._upperBound() != null)
        {
            return cm._upperBound()._value();
        }
        return null; // unbounded
    }

    /**
     * Check if a multiplicity is singular (upper bound is 1).
     */
    public static boolean isSingular(Multiplicity m)
    {
        Long upper = upperBound(m);
        return upper != null && upper <= 1;
    }

    /**
     * Format a multiplicity for display in error messages.
     */
    public static String print(Multiplicity m)
    {
        if (m == null)
        {
            return "[*]";
        }
        if (m instanceof MultiplicityParameter mp)
        {
            return "[" + mp._name() + "]";
        }
        if (m instanceof platform.pure.metamodel.multiplicity.UndefinedMultiplicity)
        {
            return "[?]";
        }
        if (m instanceof platform.pure.metamodel.multiplicity.NilMultiplicity)
        {
            return "[!]";
        }
        long lower = lowerBound(m);
        Long upper = upperBound(m);
        if (upper == null)
        {
            return lower == 0 ? "[*]" : "[" + lower + "..*]";
        }
        if (lower == upper)
        {
            return "[" + lower + "]";
        }
        return "[" + lower + ".." + upper + "]";
    }

    /**
     * Format a multiplicity without brackets, for use in type argument notation (e.g. {@code <T|1>}).
     */
    public static String printBare(Multiplicity m)
    {
        if (m == null)
        {
            return "*";
        }
        if (m instanceof MultiplicityParameter mp)
        {
            return mp._name();
        }
        if (m instanceof platform.pure.metamodel.multiplicity.UndefinedMultiplicity)
        {
            return "?";
        }
        if (m instanceof platform.pure.metamodel.multiplicity.NilMultiplicity)
        {
            return "!";
        }
        long lower = lowerBound(m);
        Long upper = upperBound(m);
        if (upper == null)
        {
            return lower == 0 ? "*" : lower + "..*";
        }
        if (upper == lower)
        {
            return String.valueOf(lower);
        }
        return lower + ".." + upper;
    }

    /**
     * Returns true if the Multiplicity is concrete — i.e. it has no
     * multiplicity parameter reference (e.g. {@code [1]}, {@code [*]} are
     * concrete, but {@code [m]} is not).
     */
    public static boolean isConcrete(Multiplicity multiplicity)
    {
        return multiplicity != null
                && !(multiplicity instanceof MultiplicityParameter)
                && !(multiplicity instanceof platform.pure.metamodel.multiplicity.CompilerNotSetMultiplicity);
    }

    /**
     * Returns true if the Multiplicity is concrete in the given context —
     * i.e. it has no multiplicity parameter, or its parameter is
     * an in-scope enclosing parameter (which is valid).
     *
     * @param multiplicity     the multiplicity to check
     * @param scopeMulParams   the scope keys of the multiplicity parameters in scope ({@link #scopeKey})
     */
    public static boolean isConcreteInContext(Multiplicity multiplicity, MutableSet<String> scopeMulParams)
    {
        if (multiplicity == null)
        {
            return false;
        }
        if (!(multiplicity instanceof MultiplicityParameter mp))
        {
            return true;
        }
        return scopeMulParams.contains(scopeKey(mp));
    }

    /**
     * Walk a parameter multiplicity and an argument multiplicity in parallel.
     * When the parameter side references a multiplicity parameter (e.g. {@code m}),
     * record the argument side's concrete multiplicity in the bindings map.
     *
     * @param paramMul the parameter's multiplicity
     * @param argMul   the argument's multiplicity
     * @param bindings the parameter bindings to store the collected bindings
     */
    public static void collectMultiplicityParameterBindings(
            Multiplicity paramMul,
            Multiplicity argMul,
            ParametersBinding bindings)
    {
        if (paramMul == null || argMul == null)
        {
            return;
        }
        // If the parameter side has a multiplicity parameter, bind it
        // (including binding to other multiplicity parameters for transitive resolution)
        if (paramMul instanceof MultiplicityParameter mp)
        {
            bindings.addMultiplicityBinding(mp, argMul);
        }
    }

    /**
     * Substitute a multiplicity parameter reference with its bound concrete
     * multiplicity from the provided bindings. If the multiplicity has a
     * parameter name and a binding exists for it, return the bound value.
     * Otherwise return the multiplicity as-is.
     *
     * @param multiplicity the multiplicity to make concrete
     * @param bindings     the parameter bindings with multiplicity mappings
     * @return a concrete multiplicity with the parameter substituted, or the original
     */
    public static Multiplicity makeAsConcreteAsPossible(
            Multiplicity multiplicity,
            ParametersBinding bindings)
    {
        if (multiplicity == null || bindings == null || bindings.multiplicityBindings().isEmpty())
        {
            return multiplicity;
        }
        if (multiplicity instanceof MultiplicityParameter mp)
        {
            MutableList<Multiplicity> boundMuls = bindings.multiplicityBindingsOf(mp);
            if (boundMuls != null && boundMuls.notEmpty())
            {
                // Use the first binding (all should be consistent if matching passed)
                return boundMuls.getFirst();
            }
        }
        return multiplicity;
    }

    /**
     * Create a concrete multiplicity with the given lower and upper bounds.
     * Convenience factory to avoid verbose inline construction.
     *
     * @param lower the lower bound
     * @param upper the upper bound (use a negative value for unbounded / {@code [*]})
     * @return a new concrete Multiplicity
     */
    public static Multiplicity concreteMultiplicity(long lower, long upper, MetadataAccess model)
    {
        UserDefinedAdHocMultiplicityImpl result = new UserDefinedAdHocMultiplicityImpl(model)
                ._lowerBound(new MultiplicityValueImpl(model)._value(lower));
        if (upper >= 0)
        {
            result._upperBound(new MultiplicityValueImpl(model)._value(upper));
        }
        return result;
    }

    /**
     * Mark a Multiplicity as inferred (compiler-resolved).
     * Returns the named InferredPackageableMultiplicity (InferredPureOne, etc.)
     * for well-known patterns, otherwise creates an InferredAdHocMultiplicityImpl.
     * MultiplicityParameter instances are returned as-is since they have no bounds.
     */
    public static Multiplicity asInferred(Multiplicity multiplicity, MetadataAccess model)
    {
        if (multiplicity == null || multiplicity instanceof platform.pure.metamodel.Inferred
                || multiplicity instanceof platform.pure.metamodel.multiplicity.CompilerNotSetMultiplicity
                || multiplicity instanceof platform.pure.metamodel.multiplicity.UndefinedMultiplicity
                || multiplicity instanceof platform.pure.metamodel.multiplicity.NilMultiplicity)
        {
            return multiplicity;
        }

        // Convert multiplicity parameters to their inferred counterpart
        if (multiplicity instanceof MultiplicityParameter mp)
        {
            if (multiplicity instanceof platform.pure.metamodel.Inferred)
            {
                return multiplicity;
            }
            return new platform.pure.metamodel.multiplicity.InferredMultiplicityParameterImpl(model)
                    ._variance(mp._variance())
                    ._name(mp._name())
                    ._owner(mp._owner());
        }

        // Try to return a named packageable inferred multiplicity for well-known patterns
        long lower = lowerBound(multiplicity);
        Long upper = upperBound(multiplicity);
        if (lower == 1 && upper != null && upper == 1)
        {
            return (Multiplicity) model.getElement("platform::pure::metamodel::multiplicity::InferredPureOne");
        }
        if (lower == 0 && upper != null && upper == 1)
        {
            return (Multiplicity) model.getElement("platform::pure::metamodel::multiplicity::InferredZeroOne");
        }
        if (lower == 0 && upper == null)
        {
            return (Multiplicity) model.getElement("platform::pure::metamodel::multiplicity::InferredZeroMany");
        }
        if (lower == 1 && upper == null)
        {
            return (Multiplicity) model.getElement("platform::pure::metamodel::multiplicity::InferredOneMany");
        }

        return copyBoundsInto(multiplicity, new InferredAdHocMultiplicityImpl(model), model);
    }

    private static Multiplicity copyBoundsInto(Multiplicity source, InferredAdHocMultiplicityImpl target, MetadataAccess model)
    {
        if (source instanceof ConcreteMultiplicity cm)
        {
            if (cm._lowerBound() != null)
            {
                target._lowerBound(new MultiplicityValueImpl(model)._value(cm._lowerBound()._value()));
            }
            if (cm._upperBound() != null)
            {
                target._upperBound(new MultiplicityValueImpl(model)._value(cm._upperBound()._value()));
            }
        }
        return target;
    }

    /**
     * Find the common (widest) multiplicity for a list of multiplicities.
     * Takes the minimum lower bound and maximum upper bound across all inputs. The same multiplicity parameter
     * given several times is what they have in common. {@code [!]} adds nothing to the others. One not known yet leaves
     * the answer not known.
     *
     * @param multiplicities the multiplicities to unify
     * @return the common multiplicity
     */
    public static Multiplicity findCommonMultiplicity(MutableList<Multiplicity> multiplicities, MetadataAccess model)
    {
        if (multiplicities == null || multiplicities.isEmpty())
        {
            return null;
        }
        if (multiplicities.size() == 1)
        {
            return multiplicities.getFirst();
        }
        Multiplicity notSet = multiplicities.detect(m -> m instanceof platform.pure.metamodel.multiplicity.CompilerNotSetMultiplicity);
        if (notSet != null)
        {
            return notSet;
        }
        if (multiplicities.anySatisfy(m -> m instanceof platform.pure.metamodel.multiplicity.NilMultiplicity))
        {
            MutableList<Multiplicity> others = multiplicities.reject(m -> m instanceof platform.pure.metamodel.multiplicity.NilMultiplicity);
            return others.isEmpty() ? multiplicities.getFirst() : findCommonMultiplicity(others, model);
        }
        if (multiplicities.allSatisfy(m -> m instanceof MultiplicityParameter)
                && multiplicities.collect(m -> _GenericType.scopeKey(((MultiplicityParameter) m)._owner(), ((MultiplicityParameter) m)._name())).distinct().size() == 1)
        {
            return multiplicities.getFirst();
        }
        long minLower = Long.MAX_VALUE;
        Long maxUpper = 0L;
        for (Multiplicity m : multiplicities)
        {
            long lower = lowerBound(m);
            Long upper = upperBound(m);
            minLower = Math.min(minLower, lower);
            maxUpper = (upper == null || maxUpper == null) ? null : Math.max(maxUpper, upper);
        }
        InferredAdHocMultiplicityImpl result = new InferredAdHocMultiplicityImpl(model);
        result._lowerBound(new MultiplicityValueImpl(model)._value(minLower));
        if (maxUpper != null)
        {
            result._upperBound(new MultiplicityValueImpl(model)._value(maxUpper));
        }
        return result;
    }

    /**
     * As {@link #findCommonMultiplicity(MutableList, MetadataAccess)} where parameters are in scope: one of a function
     * being called is not worked out yet, and leaves the answer not known.
     *
     * @param inScope the scope keys of the parameters of the function or class being compiled
     */
    public static Multiplicity findCommonMultiplicity(MutableList<Multiplicity> multiplicities, MutableSet<String> inScope, MetadataAccess model)
    {
        Multiplicity common = findCommonMultiplicity(multiplicities, model);
        return common instanceof ConcreteMultiplicity && multiplicities.anySatisfy(m -> isParameterOfACall(m, inScope))
                ? new platform.pure.metamodel.multiplicity.CompilerNotSetMultiplicityImpl()
                : common;
    }

    /**
     * Whether it is a parameter of a function (or class) other than the one being compiled. One of a function type, or of
     * a lambda, is not: each call of a value of that type resolves it.
     */
    private static boolean isParameterOfACall(Multiplicity multiplicity, MutableSet<String> inScope)
    {
        return multiplicity instanceof MultiplicityParameter parameter
                && parameter._owner() instanceof platform.pure.metamodel.PackageableElement
                && !inScope.contains(scopeKey(parameter));
    }

    /**
     * The multiplicity of the values of all of them together: what a collection literal holds. One that is not
     * concrete (a multiplicity parameter) holds any number of values.
     */
    public static Multiplicity sumOfMultiplicities(MutableList<Multiplicity> multiplicities, MetadataAccess model)
    {
        InferredAdHocMultiplicityImpl result = new InferredAdHocMultiplicityImpl(model);
        result._lowerBound(new MultiplicityValueImpl(model)._value(multiplicities.sumOfLong(_Multiplicity::lowerBound)));
        if (multiplicities.allSatisfy(m -> upperBound(m) != null))
        {
            result._upperBound(new MultiplicityValueImpl(model)._value(multiplicities.sumOfLong(_Multiplicity::upperBound)));
        }
        return result;
    }

    /**
     * The multiplicity every one of them allows (the narrowest): what the parameters of several functions all
     * accept, a function taking [*] taking [1] too. {@code [!]} when they share none ([0] and [1]). One not known yet
     * leaves the answer not known, and an undefined one (`?`) gives null; a parameter ([m]) has no bounds to compare:
     * it is shared with itself only.
     */
    public static Multiplicity findSharedMultiplicity(MutableList<Multiplicity> multiplicities, MetadataAccess model)
    {
        if (multiplicities == null || multiplicities.isEmpty())
        {
            return null;
        }
        if (multiplicities.size() == 1)
        {
            return multiplicities.getFirst();
        }
        Multiplicity notSet = multiplicities.detect(m -> m instanceof platform.pure.metamodel.multiplicity.CompilerNotSetMultiplicity);
        if (notSet != null)
        {
            return notSet;
        }
        if (multiplicities.anySatisfy(m -> m instanceof platform.pure.metamodel.multiplicity.UndefinedMultiplicity))
        {
            return null;
        }
        if (multiplicities.anySatisfy(m -> m instanceof platform.pure.metamodel.multiplicity.NilMultiplicity))
        {
            return new platform.pure.metamodel.multiplicity.NilMultiplicityImpl(model);
        }
        if (multiplicities.anySatisfy(m -> m instanceof MultiplicityParameter))
        {
            String key = multiplicities.getFirst() instanceof MultiplicityParameter first ? scopeKey(first) : null;
            return multiplicities.allSatisfy(m -> m instanceof MultiplicityParameter parameter && scopeKey(parameter).equals(key)) ? multiplicities.getFirst() : new platform.pure.metamodel.multiplicity.NilMultiplicityImpl(model);
        }
        long maxLower = multiplicities.collectLong(_Multiplicity::lowerBound).max();
        MutableList<Long> uppers = multiplicities.collect(_Multiplicity::upperBound).select(java.util.Objects::nonNull);
        Long minUpper = uppers.isEmpty() ? null : uppers.min();
        if (minUpper != null && maxLower > minUpper)
        {
            return new platform.pure.metamodel.multiplicity.NilMultiplicityImpl(model);
        }
        InferredAdHocMultiplicityImpl result = new InferredAdHocMultiplicityImpl(model);
        result._lowerBound(new MultiplicityValueImpl(model)._value(maxLower));
        if (minUpper != null)
        {
            result._upperBound(new MultiplicityValueImpl(model)._value(minUpper));
        }
        return result;
    }
}
