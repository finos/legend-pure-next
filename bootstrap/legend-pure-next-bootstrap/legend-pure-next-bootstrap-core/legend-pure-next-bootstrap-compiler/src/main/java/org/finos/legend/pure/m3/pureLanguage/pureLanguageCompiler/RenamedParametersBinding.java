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

import org.eclipse.collections.api.factory.Lists;
import org.eclipse.collections.api.list.MutableList;
import org.eclipse.collections.api.map.MutableMap;
import org.finos.legend.pure.m3.module.MetadataAccess;
import org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.helper._GenericType;
import platform.pure.metamodel.multiplicity.Multiplicity;
import platform.pure.metamodel.multiplicity.MultiplicityParameter;
import platform.pure.metamodel.type.generics.GenericType;
import platform.pure.metamodel.type.generics.TypeAndMultiplicityParametersOwner;
import platform.pure.metamodel.type.generics.TypeParameter;

/**
 * Gives the parameters of an owner to another one which has the same ({@code Z} of the function type a lambda is given for
 * is {@code Z} of the lambda): those of any other owner, of the same name or not, stay as they are.
 */
public class RenamedParametersBinding extends ParametersBinding
{
    private final MutableMap<String, MutableList<GenericType>> types;
    private final MutableMap<String, MutableList<Multiplicity>> multiplicities;

    public RenamedParametersBinding(TypeAndMultiplicityParametersOwner from, TypeAndMultiplicityParametersOwner to, MetadataAccess model)
    {
        this.types = from._typeParameters().zip(to._typeParameters()).toMap(
                pair -> _GenericType.scopeKey(pair.getOne()._owner(), pair.getOne()._name()),
                pair -> Lists.mutable.with((GenericType) _GenericType.buildUserDefinedGenericType(pair.getTwo(), model)));
        this.multiplicities = from._multiplicityParameters().zip(to._multiplicityParameters()).toMap(
                pair -> _GenericType.scopeKey(pair.getOne()._owner(), pair.getOne()._name()),
                pair -> Lists.mutable.with((Multiplicity) pair.getTwo()));
    }

    @Override
    public MutableList<GenericType> typeBindingsOf(TypeParameter typeParam)
    {
        return this.types.get(_GenericType.scopeKey(typeParam._owner(), typeParam._name()));
    }

    @Override
    public MutableList<Multiplicity> multiplicityBindingsOf(MultiplicityParameter mulParam)
    {
        return this.multiplicities.get(_GenericType.scopeKey(mulParam._owner(), mulParam._name()));
    }

    @Override
    public MutableMap<String, MutableList<GenericType>> typeBindings()
    {
        return this.types;
    }

    @Override
    public MutableMap<String, MutableList<Multiplicity>> multiplicityBindings()
    {
        return this.multiplicities;
    }

    @Override
    public void addTypeBinding(TypeParameter typeParam, GenericType argGT)
    {
        throw new UnsupportedOperationException("The parameters renamed are given once");
    }
}
