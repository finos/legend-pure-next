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
import platform.pure.metamodel.type.generics.GenericType;
import platform.pure.metamodel.type.generics.TypeParameter;
import org.eclipse.collections.api.map.MutableMap;
import org.eclipse.collections.api.list.MutableList;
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
 *   <li>{@link EnclosingOwnerParametersBinding} — the root scope, adds bindings locally.</li>
 *   <li>{@link FunctionCallParametersBinding} — per-call scope, routes bindings by owner
 *       to the enclosing owner during cross-match unification.</li>
 *   <li>{@link PlainParametersBinding} — no owner, no routing; for temporary
 *       accumulation and snapshots ({@link #copy()}).</li>
 * </ul>
 * </p>
 */
public abstract class ParametersBinding
{
    // In binding order, as the Pure compiler's: it is the order of the resolved parameters a PDB holds.
    protected final MutableMap<String, MutableList<GenericType>> typeBindings = MapAdapter.adapt(new LinkedHashMap<>());
    protected final MutableMap<String, MutableList<Multiplicity>> multiplicityBindings = MapAdapter.adapt(new LinkedHashMap<>());

    /**
     * What a type parameter is bound to, where it lives: here, by its name. A call routes one of the
     * function/class enclosing it to the enclosing owner ({@link FunctionCallParametersBinding}).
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

    public MutableMap<String, MutableList<GenericType>> typeBindings()
    {
        return this.typeBindings;
    }

    public MutableMap<String, MutableList<Multiplicity>> multiplicityBindings()
    {
        return this.multiplicityBindings;
    }

    /**
     * Add a type parameter binding. {@link EnclosingOwnerParametersBinding} adds locally;
     * {@link FunctionCallParametersBinding} may route to the enclosing owner
     * during cross-match unification.
     */
    public abstract void addTypeBinding(TypeParameter typeParam, GenericType argGT);

    /**
     * Add a multiplicity parameter binding, locally; {@link FunctionCallParametersBinding} routes one
     * owned by the enclosing function/class to the enclosing owner, as it does a type parameter's.
     */
    public void addMultiplicityBinding(MultiplicityParameter mulParam, Multiplicity argMul)
    {
        multiplicityBindings.getIfAbsentPut(mulParam._name(), org.eclipse.collections.impl.factory.Lists.mutable::empty).add(argMul);
    }

    /**
     * Create a plain data-only copy of this binding set (no routing).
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
        return result;
    }

    /** Goes back to the bindings as they were when copied. */
    public void restore(ParametersBinding earlier)
    {
        clear();
        earlier.typeBindings.forEachKeyValue((name, types) -> typeBindings.put(name, org.eclipse.collections.impl.factory.Lists.mutable.withAll(types)));
        earlier.multiplicityBindings.forEachKeyValue((name, multiplicities) -> multiplicityBindings.put(name, org.eclipse.collections.impl.factory.Lists.mutable.withAll(multiplicities)));
    }

    /**
     * Forgets the bindings: what one statement of an owner's body binds its parameters to is that
     * statement's own, not the next one's.
     */
    public void clear()
    {
        typeBindings.clear();
        multiplicityBindings.clear();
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
