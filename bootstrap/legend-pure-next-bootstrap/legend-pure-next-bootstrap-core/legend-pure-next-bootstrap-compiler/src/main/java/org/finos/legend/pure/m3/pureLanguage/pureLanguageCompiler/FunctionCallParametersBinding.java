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

package org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler;

import org.eclipse.collections.api.block.predicate.Predicate;
import platform.pure.metamodel.function.LambdaFunction;
import platform.pure.metamodel.type.generics.TypeAndMultiplicityParametersOwner;
import platform.pure.metamodel.PackageableElement;
import platform.pure.metamodel.multiplicity.Multiplicity;
import platform.pure.metamodel.multiplicity.MultiplicityParameter;
import platform.pure.metamodel.type.FunctionType;
import platform.pure.metamodel.type.generics.GenericType;
import platform.pure.metamodel.type.generics.GenericTypeValue;
import platform.pure.metamodel.type.generics.TypeParameter;
import platform.pure.metamodel.valuespecification.FunctionExpression;
import org.eclipse.collections.api.list.MutableList;
import org.eclipse.collections.api.map.MutableMap;
import org.eclipse.collections.api.set.MutableSet;
import org.eclipse.collections.impl.factory.Lists;
import org.finos.legend.pure.m3.module.MetadataAccess;
import org.finos.legend.pure.m3.pureLanguage.metadata.lazyFunctions.FunctionIndexEntry;
import org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.helper._FunctionType;
import org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.helper._GenericType;
import org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.helper._Multiplicity;
import org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.helper._PackageableElement;

import java.util.Map;

/**
 * Per-function-call binding store: what the call resolves the parameters of the function it calls to, and those of the
 * function types it is given ({@code <Z|y>{Function<{->Z[y]}>[1]->Z[y]}}). The parameters of the function or class being
 * compiled are given: no call resolves them.
 *
 * <p>Holds {@link #unify(MetadataAccess)}, since it has direct access to its bindings.</p>
 */
public class FunctionCallParametersBinding extends ParametersBinding
{
    private final FunctionExpression expr;
    private final FunctionIndexEntry entry;
    private final MutableMap<String, TypeParameter> ownTypeParams;
    private final MutableMap<String, MultiplicityParameter> ownMulParams;
    private final TypeAndMultiplicityParametersOwner enclosingOwner;
    private final MutableSet<String> inScopeParamKeys;


    FunctionCallParametersBinding(FunctionExpression expr, FunctionIndexEntry entry,
                                  ParametersBinding seed,
                                  TypeAndMultiplicityParametersOwner enclosingOwner,
                                  MutableSet<String> inScopeParamKeys)
    {
        this.expr = expr;
        this.entry = entry;
        this.ownTypeParams = entry._typeParameters() != null
                ? entry._typeParameters().toMap(TypeParameter::_name, tp -> tp)
                : org.eclipse.collections.impl.factory.Maps.mutable.empty();
        this.ownMulParams = entry._multiplicityParameters() != null
                ? entry._multiplicityParameters().toMap(MultiplicityParameter::_name, mp -> mp)
                : org.eclipse.collections.impl.factory.Maps.mutable.empty();
        this.enclosingOwner = enclosingOwner;
        this.inScopeParamKeys = inScopeParamKeys;

        // Copy seed bindings (pre-resolved type/mul params) into this.
        if (seed != null)
        {
            for (Map.Entry<String, MutableList<GenericType>> e : seed.typeBindings().entrySet())
            {
                this.typeBindings.put(e.getKey(), Lists.mutable.withAll(e.getValue()));
            }
            for (Map.Entry<String, MutableList<Multiplicity>> e : seed.multiplicityBindings().entrySet())
            {
                this.multiplicityBindings.put(e.getKey(), Lists.mutable.withAll(e.getValue()));
            }
        }
    }

    public FunctionExpression expr() { return expr; }
    public FunctionIndexEntry entry() { return entry; }
    public String functionPath() { return entry.fullPath(); }

    /**
     * The type of the function called. For a function calling itself, the parameters the call resolves are not those of
     * the function being compiled, which are given.
     */
    public FunctionType functionType(MetadataAccess model)
    {
        return enclosingOwner instanceof PackageableElement element && _PackageableElement.path(element).equals(entry.fullPath())
                ? _FunctionType.withParametersOfNoOwner(entry.functionType(), model)
                : entry.functionType();
    }

    public MutableMap<String, TypeParameter> ownTypeParams() { return ownTypeParams; }
    public MutableMap<String, MultiplicityParameter> ownMulParams() { return ownMulParams; }
    public MutableSet<String> ownTypeParamNames() { return ownTypeParams.keysView().toSet(); }
    public MutableSet<String> ownMulParamNames() { return ownMulParams.keysView().toSet(); }
    public TypeAndMultiplicityParametersOwner enclosingOwner() { return enclosingOwner; }

    @Override
    public MutableSet<String> inScopeParamKeys()
    {
        return inScopeParamKeys;
    }

    /**
     * One of the function/class being compiled is given: a call resolves its own, and those of the function types it is given.
     */
    @Override
    public void addTypeBinding(TypeParameter typeParam, GenericType argGT)
    {
        if (isGiven(typeParam._owner()))
        {
            return;
        }
        typeBindings.computeIfAbsent(bindingKey(typeParam._owner(), typeParam._name()),
                k -> org.eclipse.collections.impl.factory.Lists.mutable.empty()).add(argGT);
    }

    /** One of the function/class being compiled is given: see {@link #addTypeBinding}. */
    @Override
    public void addMultiplicityBinding(MultiplicityParameter mulParam, Multiplicity argMul)
    {
        if (isGiven(mulParam._owner()))
        {
            return;
        }
        multiplicityBindings.getIfAbsentPut(bindingKey(mulParam._owner(), mulParam._name()), Lists.mutable::empty).add(argMul);
    }

    /** None for one of the function/class being compiled, never the callee's own of the same name. */
    @Override
    public MutableList<GenericType> typeBindingsOf(TypeParameter typeParam)
    {
        String key = keyOf(typeParam);
        return key == null ? null : invariantTypeBindings.getIfAbsentValue(key, typeBindings.get(key));
    }

    @Override
    protected String keyOf(TypeParameter typeParam)
    {
        return isGiven(typeParam._owner()) ? null : bindingKey(typeParam._owner(), typeParam._name());
    }

    @Override
    protected String keyOf(MultiplicityParameter mulParam)
    {
        return isGiven(mulParam._owner()) ? null : bindingKey(mulParam._owner(), mulParam._name());
    }

    @Override
    public MutableList<Multiplicity> multiplicityBindingsOf(MultiplicityParameter mulParam)
    {
        String key = bindingKey(mulParam._owner(), mulParam._name());
        return invariantMultiplicityBindings.getIfAbsentValue(key, multiplicityBindings.get(key));
    }

    /**
     * The key a parameter is bound by: its name for one of the function called, its owner and its name for one of another
     * function: the K of groupBy, which gives aggColSpec the type it expects, is not the K of aggColSpec.
     */
    private String bindingKey(Object owner, String name)
    {
        String key = _GenericType.scopeKey(owner, name);
        return owner == null || key.equals(entry.fullPath() + "#" + name) ? name : key;
    }

    private boolean isGiven(Object owner)
    {
        // Those of a lambda are only known in its body: they are given in all of it
        return owner instanceof LambdaFunction || enclosingOwner != null && owner == enclosingOwner;
    }

    /**
     * Whether the call resolves one of its parameters to one of a function it is given, which means nothing outside of that
     * function: for {@code run<V>(f:Function<<Z>{Z[1]->V[1]}>[1])} given {@code {z | $z}}, {@code V} would be the {@code Z}
     * of the lambda. To know once they are unified.
     */
    public boolean resolvesToAParameterOfAnArgument()
    {
        // Its own are bound by their name
        return ownTypeParams.keysView().anySatisfy(name -> holdsAny(typeBindings.get(name), _GenericType::refersToParametersOfAFunctionType))
                || ownMulParams.keysView().anySatisfy(name -> holdsAny(multiplicityBindings.get(name), m -> m instanceof MultiplicityParameter p && p._owner() instanceof FunctionType));
    }

    private static <T> boolean holdsAny(MutableList<T> bindings, Predicate<T> refused)
    {
        return bindings != null && bindings.anySatisfy(refused);
    }

    /**
     * Unify parameters bound to multiple values by finding their common type/multiplicity.
     *
     * <ul>
     *   <li><b>Cross-match:</b> pairwise decompose multi-valued type param bindings to
     *       extract inner bindings. Bare type-param references are not used as templates.</li>
     *   <li><b>Transitive resolution:</b> resolve chains like V→Z→TPR_Person.</li>
     *   <li><b>Parameters of function types:</b> what refers to them has what they are bound to.</li>
     *   <li><b>Common-type reduction:</b> collapse multi-valued sets to a single value.</li>
     * </ul>
     */
    public void unify(MetadataAccess model)
    {
        // Cross-match: for type params with multiple bindings, compare them pairwise
        // to extract inner bindings (e.g. T→{List<V>, List<String>} → V=String).
        // Only structured types (with rawType) are used as templates.
        // Snapshot entries upfront — `collectTypeParameterBindings` calls back
        // into `addTypeBinding`, which mutates `typeBindings` (a UnifiedMap),
        // and iterating a UnifiedMap while it grows throws ArrayIndexOutOfBounds.
        java.util.List<MutableList<GenericType>> multiValuedSnapshot = new java.util.ArrayList<>();
        for (var entry : typeBindings.entrySet())
        {
            if (entry.getValue().size() > 1)
            {
                multiValuedSnapshot.add(Lists.mutable.withAll(entry.getValue()));
            }
        }
        for (MutableList<GenericType> values : multiValuedSnapshot)
        {
            for (int i = 0; i < values.size(); i++)
            {
                for (int j = i + 1; j < values.size(); j++)
                {
                    // 'addTypeBinding' called within collectTypeParameterBindings is dispatching to the proper context (this or EnclosingOwner).
                    _GenericType.collectTypeParameterBindings(values.get(i), values.get(j), this);
                    _GenericType.collectTypeParameterBindings(values.get(j), values.get(i), this);
                }
            }
        }

        // The same for the multiplicities of a function type itself: n→{y, [3]} → y=[3].
        multiplicityBindings.collect(Lists.mutable::withAll).toList().forEach(values -> values
                .selectInstancesOf(MultiplicityParameter.class)
                .select(own -> own._owner() instanceof FunctionType)
                .forEach(own -> values.reject(other -> other instanceof MultiplicityParameter p && p._owner() instanceof FunctionType)
                        .forEach(other -> addMultiplicityBinding(own, other))));

        // Transitive resolution: V→Z and Z→TPR_Person → V→TPR_Person.
        // Checks local bindings first, then enclosing owner's bindings.
        boolean changed = true;
        while (changed)
        {
            changed = false;
            for (var entry : typeBindings.entrySet())
            {
                if (entry.getValue().size() == 1)
                {
                    GenericType gt = entry.getValue().getFirst();
                    if (gt instanceof GenericTypeValue && _GenericType.type(gt) instanceof TypeParameter tp)
                    {
                        String targetName = tp._name();
                        MutableList<GenericType> targetBinding = isGiven(tp._owner()) ? null : typeBindings.get(bindingKey(tp._owner(), targetName));

                        if (targetBinding != null && targetBinding.size() == 1)
                        {
                            GenericType resolved = targetBinding.getFirst();
                            if (!(_GenericType.type(resolved) instanceof TypeParameter))
                            {
                                entry.getValue().clear();
                                entry.getValue().add(resolved);
                                changed = true;
                            }
                        }
                    }
                }
            }
        }

        // Transitive resolution for multiplicity parameters.
        changed = true;
        while (changed)
        {
            changed = false;
            for (var entry : multiplicityBindings.entrySet())
            {
                if (entry.getValue().size() == 1)
                {
                    Multiplicity mul = entry.getValue().getFirst();
                    if (mul instanceof MultiplicityParameter mulParam)
                    {
                        String targetName = mulParam._name();
                        MutableList<Multiplicity> targetBinding = isGiven(mulParam._owner()) ? null : multiplicityBindings.get(bindingKey(mulParam._owner(), targetName));
                        if (targetBinding != null && targetBinding.size() == 1)
                        {
                            Multiplicity resolved = targetBinding.getFirst();
                            if (!(resolved instanceof MultiplicityParameter))
                            {
                                entry.getValue().clear();
                                entry.getValue().add(resolved);
                                changed = true;
                            }
                        }
                    }
                }
            }
        }

        // The parameters of a function type itself are resolved by this call: what refers to them has what they are bound to,
        // before it is compared to the rest ({->Z[y]} and {->Boolean[1]} are the same once Z is Boolean and y is 1).
        for (var entry : typeBindings.entrySet())
        {
            entry.getValue().replaceAll(gt -> _GenericType.refersToParametersOfAFunctionType(gt) ? _GenericType.makeAsConcreteAsPossible(gt, this, model) : gt);
        }
        for (var entry : multiplicityBindings.entrySet())
        {
            entry.getValue().replaceAll(mul -> mul instanceof MultiplicityParameter mp && mp._owner() instanceof FunctionType ? _Multiplicity.makeAsConcreteAsPossible(mul, this) : mul);
        }

        // The argument of an invariant parameter decides: no other type will do.
        invariantTypeBindings.forEachKeyValue((key, types) ->
        {
            GenericType same = _GenericType.sameArgument(types, inScopeParamKeys(), model);
            if (same != null)
            {
                types.clear();
                types.add(same);
                typeBindings.put(key, Lists.mutable.with(same));
            }
        });

        invariantMultiplicityBindings.forEachKeyValue((key, multiplicities) ->
        {
            Multiplicity same = _Multiplicity.sameArgument(multiplicities, inScopeParamKeys(), model);
            if (same != null)
            {
                multiplicities.clear();
                multiplicities.add(same);
                multiplicityBindings.put(key, Lists.mutable.with(same));
            }
        });

        // Reduce multi-valued type bindings to their common type.
        for (var entry : typeBindings.entrySet())
        {
            if (entry.getValue().size() > 1)
            {
                GenericType common = _GenericType.findCommonGenericType(
                        Lists.mutable.withAll(entry.getValue()), inScopeParamKeys(), model);
                entry.getValue().clear();
                entry.getValue().add(common);
            }
        }
        for (var entry : multiplicityBindings.entrySet())
        {
            if (entry.getValue().size() > 1)
            {
                Multiplicity common = _Multiplicity.findCommonMultiplicity(
                        Lists.mutable.withAll(entry.getValue()), inScopeParamKeys(), model);
                entry.getValue().clear();
                entry.getValue().add(common);
            }
        }
    }
}
