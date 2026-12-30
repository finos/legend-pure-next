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

import org.eclipse.collections.api.list.MutableList;
import org.eclipse.collections.api.map.MutableMap;
import org.eclipse.collections.api.set.MutableSet;
import org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.helper._GenericType;
import platform.pure.metamodel.multiplicity.Multiplicity;
import platform.pure.metamodel.multiplicity.MultiplicityParameter;
import platform.pure.metamodel.type.generics.GenericType;
import platform.pure.metamodel.type.generics.TypeParameter;

/**
 * The bindings as they are inside a function type with parameters of its own ({@code <Z|y>{Z[y]->Z[y]}}): those
 * parameters are bound by nothing there, each application of the function resolving them anew.
 */
public class EnclosedParametersBinding extends ParametersBinding
{
    private final ParametersBinding outer;
    private final MutableSet<String> own;

    /** @param own the scope keys ({@link _GenericType#scopeKey}) of the parameters of the function type */
    public EnclosedParametersBinding(ParametersBinding outer, MutableSet<String> own)
    {
        this.outer = outer;
        this.own = own;
    }

    @Override
    public MutableList<GenericType> typeBindingsOf(TypeParameter typeParam)
    {
        return own.contains(_GenericType.scopeKey(typeParam._owner(), typeParam._name())) ? null : outer.typeBindingsOf(typeParam);
    }

    @Override
    public MutableList<Multiplicity> multiplicityBindingsOf(MultiplicityParameter mulParam)
    {
        return own.contains(_GenericType.scopeKey(mulParam._owner(), mulParam._name())) ? null : outer.multiplicityBindingsOf(mulParam);
    }

    @Override
    public MutableSet<String> inScopeTypeParamKeys()
    {
        return outer.inScopeTypeParamKeys();
    }

    @Override
    public MutableMap<String, MutableList<GenericType>> typeBindings()
    {
        return outer.typeBindings();
    }

    @Override
    public MutableMap<String, MutableList<Multiplicity>> multiplicityBindings()
    {
        return outer.multiplicityBindings();
    }

    @Override
    public void addTypeBinding(TypeParameter typeParam, GenericType argGT)
    {
        outer.addTypeBinding(typeParam, argGT);
    }

    @Override
    public void addMultiplicityBinding(MultiplicityParameter mulParam, Multiplicity argMul)
    {
        outer.addMultiplicityBinding(mulParam, argMul);
    }
}
