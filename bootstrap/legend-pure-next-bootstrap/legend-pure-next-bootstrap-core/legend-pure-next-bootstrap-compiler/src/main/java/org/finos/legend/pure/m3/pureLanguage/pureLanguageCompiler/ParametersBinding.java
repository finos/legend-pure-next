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

import platform.pure.metamodel.multiplicity.Multiplicity;
import platform.pure.metamodel.multiplicity.MultiplicityParameter;
import platform.pure.metamodel.multiplicity.UndefinedMultiplicity;
import platform.pure.metamodel.type.generics.GenericType;
import platform.pure.metamodel.type.generics.TypeParameter;
import platform.pure.metamodel.type.generics.UndefinedGenericType;
import org.eclipse.collections.api.map.MutableMap;
import org.eclipse.collections.api.list.MutableList;
import org.eclipse.collections.api.set.MutableSet;
import org.eclipse.collections.impl.factory.Sets;
import org.eclipse.collections.impl.map.mutable.MapAdapter;
import org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.helper._GenericType;
import org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.helper._Multiplicity;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Groups type parameter bindings and multiplicity parameter bindings
 * collected during function signature matching.
 *
 * <p>This is an abstract base class. Concrete subtypes:
 * <ul>
 *   <li>{@link FunctionCallParametersBinding} — per call, keyed by the owner of a parameter and its name.</li>
 *   <li>{@link PlainParametersBinding} — keyed by name; for temporary
 *       accumulation and snapshots ({@link #copy()}).</li>
 * </ul>
 * </p>
 */
public abstract class ParametersBinding
{
    // In binding order, as the Pure compiler's: it is the order of the resolved parameters a PDB holds.
    protected final MutableMap<String, MutableList<GenericType>> typeBindings = MapAdapter.adapt(new LinkedHashMap<>());
    protected final MutableMap<String, MutableList<Multiplicity>> multiplicityBindings = MapAdapter.adapt(new LinkedHashMap<>());
    // Those of the type bindings which are the arguments of invariant parameters: no other type will do, so that they decide.
    protected final MutableMap<String, MutableList<GenericType>> invariantTypeBindings = MapAdapter.adapt(new LinkedHashMap<>());

    protected final MutableMap<String, MutableList<Multiplicity>> invariantMultiplicityBindings = MapAdapter.adapt(new LinkedHashMap<>());

    /**
     * What a type parameter is bound to: here, by its name. A call tells those of the same name apart by their owner
     * ({@link FunctionCallParametersBinding}).
     */
    public MutableList<GenericType> typeBindingsOf(TypeParameter typeParam)
    {
        return this.typeBindings.get(typeParam._name());
    }

    /** What a multiplicity parameter is bound to: see {@link #typeBindingsOf}. */
    public MutableList<Multiplicity> multiplicityBindingsOf(MultiplicityParameter mulParam)
    {
        return this.multiplicityBindings.get(mulParam._name());
    }

    /** The scope keys ({@link _GenericType#scopeKey}) of the type parameters of the function or class being compiled. */
    public MutableSet<String> inScopeParamKeys()
    {
        return Sets.mutable.empty();
    }

    public MutableMap<String, MutableList<GenericType>> typeBindings()
    {
        return this.typeBindings;
    }

    public MutableMap<String, MutableList<Multiplicity>> multiplicityBindings()
    {
        return this.multiplicityBindings;
    }

    /** Add a type parameter binding: a call leaves out those of the function/class being compiled. */
    public abstract void addTypeBinding(TypeParameter typeParam, GenericType argGT);

    /** Add the binding of a type parameter which is the argument of an invariant one: {@code ?} if its type is not known. */
    public void addInvariantTypeBinding(TypeParameter typeParam, GenericType argGT)
    {
        addTypeBinding(typeParam, argGT);
        String key = keyOf(typeParam);
        if (key != null)
        {
            invariantTypeBindings.getIfAbsentPut(key, org.eclipse.collections.impl.factory.Lists.mutable::empty).add(argGT);
        }
    }

    /** The same for a multiplicity parameter. */
    public void addInvariantMultiplicityBinding(MultiplicityParameter mulParam, Multiplicity argMul)
    {
        addMultiplicityBinding(mulParam, argMul);
        String key = keyOf(mulParam);
        if (key != null)
        {
            invariantMultiplicityBindings.getIfAbsentPut(key, org.eclipse.collections.impl.factory.Lists.mutable::empty).add(argMul);
        }
    }

    /** What a type parameter is bound by: null for one that is not to be. */
    protected String keyOf(TypeParameter typeParam)
    {
        return typeParam._name();
    }

    /** What a multiplicity parameter is bound by: see {@link #keyOf(TypeParameter)}. */
    protected String keyOf(MultiplicityParameter mulParam)
    {
        return mulParam._name();
    }

    /** Whether a type parameter is the argument of an invariant one, of a type which is not known. */
    public boolean isUnknown(TypeParameter typeParam)
    {
        String key = keyOf(typeParam);
        return key != null && isUnknown(invariantTypeBindings.get(key));
    }

    /** The same for a multiplicity parameter. */
    public boolean isUnknown(MultiplicityParameter mulParam)
    {
        String key = keyOf(mulParam);
        return key != null && isUnknownMultiplicity(invariantMultiplicityBindings.get(key));
    }

    public boolean hasUnknown()
    {
        return invariantTypeBindings.anySatisfy(ParametersBinding::isUnknown) || invariantMultiplicityBindings.anySatisfy(ParametersBinding::isUnknownMultiplicity);
    }

    private static boolean isUnknownMultiplicity(MutableList<Multiplicity> multiplicities)
    {
        return multiplicities != null && multiplicities.anySatisfy(m -> m instanceof UndefinedMultiplicity);
    }

    private static boolean isUnknown(MutableList<GenericType> types)
    {
        return types != null && types.anySatisfy(t -> t instanceof UndefinedGenericType);
    }

    /** Leaves out the parameters of a type or a multiplicity which is not known: it tells nothing of them. */
    public void removeUnknown()
    {
        MutableList<String> unknown = invariantTypeBindings.keysView().select(k -> isUnknown(invariantTypeBindings.get(k))).toList();
        unknown.forEach(k ->
        {
            typeBindings.remove(k);
            invariantTypeBindings.remove(k);
        });
        invariantMultiplicityBindings.keysView().select(k -> isUnknownMultiplicity(invariantMultiplicityBindings.get(k))).toList().forEach(k ->
        {
            multiplicityBindings.remove(k);
            invariantMultiplicityBindings.remove(k);
        });
    }

    /** Add a multiplicity parameter binding: see {@link #addTypeBinding}. */
    public void addMultiplicityBinding(MultiplicityParameter mulParam, Multiplicity argMul)
    {
        multiplicityBindings.getIfAbsentPut(mulParam._name(), org.eclipse.collections.impl.factory.Lists.mutable::empty).add(argMul);
    }

    /**
     * Create a plain data-only copy of this binding set.
     * Used to snapshot bindings for validation or rollback.
     */
    public ParametersBinding copy()
    {
        PlainParametersBinding result = PlainParametersBinding.empty();
        for (Map.Entry<String, MutableList<GenericType>> e : typeBindings.entrySet())
        {
            result.typeBindings.put(e.getKey(), org.eclipse.collections.impl.factory.Lists.mutable.withAll(e.getValue()));
        }
        for (Map.Entry<String, MutableList<Multiplicity>> e : multiplicityBindings.entrySet())
        {
            result.multiplicityBindings.put(e.getKey(), org.eclipse.collections.impl.factory.Lists.mutable.withAll(e.getValue()));
        }
        invariantTypeBindings.forEachKeyValue((name, types) -> result.invariantTypeBindings.put(name, org.eclipse.collections.impl.factory.Lists.mutable.withAll(types)));
        invariantMultiplicityBindings.forEachKeyValue((name, multiplicities) -> result.invariantMultiplicityBindings.put(name, org.eclipse.collections.impl.factory.Lists.mutable.withAll(multiplicities)));
        return result;
    }

    /** Goes back to the bindings as they were when copied. */
    public void restore(ParametersBinding earlier)
    {
        typeBindings.clear();
        multiplicityBindings.clear();
        invariantTypeBindings.clear();
        invariantMultiplicityBindings.clear();
        earlier.invariantMultiplicityBindings.forEachKeyValue((name, multiplicities) -> invariantMultiplicityBindings.put(name, org.eclipse.collections.impl.factory.Lists.mutable.withAll(multiplicities)));
        earlier.invariantTypeBindings.forEachKeyValue((name, types) -> invariantTypeBindings.put(name, org.eclipse.collections.impl.factory.Lists.mutable.withAll(types)));
        earlier.typeBindings.forEachKeyValue((name, types) -> typeBindings.put(name, org.eclipse.collections.impl.factory.Lists.mutable.withAll(types)));
        earlier.multiplicityBindings.forEachKeyValue((name, multiplicities) -> multiplicityBindings.put(name, org.eclipse.collections.impl.factory.Lists.mutable.withAll(multiplicities)));
    }

    @Override
    public String toString()
    {
        StringBuilder sb = new StringBuilder("{");
        boolean first = true;
        for (Map.Entry<String, MutableList<GenericType>> e : typeBindings.entrySet())
        {
            if (!first)
            {
                sb.append(", ");
            }
            first = false;
            sb.append(e.getKey()).append("=");
            sb.append(e.getValue().collect(gt -> gt instanceof platform.pure.metamodel.Inferred ? "#" + _GenericType.print(gt) + "#" : _GenericType.print(gt)).makeString("/"));
        }
        if (!multiplicityBindings.isEmpty())
        {
            if (!typeBindings.isEmpty())
            {
                sb.append(" | ");
            }
            boolean firstMul = true;
            for (Map.Entry<String, MutableList<Multiplicity>> e : multiplicityBindings.entrySet())
            {
                if (!firstMul)
                {
                    sb.append(", ");
                }
                firstMul = false;
                sb.append(e.getKey()).append("=");
                sb.append(e.getValue().collect(m -> m instanceof platform.pure.metamodel.Inferred ? "#" + _Multiplicity.print(m) + "#" : _Multiplicity.print(m)).makeString("/"));
            }
        }
        sb.append("}");
        return sb.toString();
    }
}
