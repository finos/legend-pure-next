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
package org.finos.legend.pure.execution;

import org.eclipse.collections.api.list.MutableList;
import org.finos.legend.pure.m3.module.MetadataAccess;
import org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.helper._GenericType;
import platform.pure.metamodel.type.generics.GenericType;
import platform.pure.metamodel.valuespecification.CollectionImpl;
import platform.pure.metamodel.valuespecification.ValueSpecification;

/**
 * A collection this interpreter built (CollectionNatives.makeCollection), whose generic type, the common type of its
 * values, is computed when it is first asked for: most collections are built, read and dropped without it ever being.
 * A type set on it (as a list grown in place is restamped) is the one it has.
 */
public final class TypedOnDemandCollection extends CollectionImpl
{
    private final MetadataAccess resolver;
    private boolean typed;

    public TypedOnDemandCollection(MetadataAccess resolver)
    {
        super(resolver);
        this.resolver = resolver;
    }

    @Override
    public GenericType _genericType()
    {
        if (!this.typed)
        {
            MutableList<GenericType> elementTypes = _values().collect(ValueSpecification::_genericType).select(gt -> gt != null);
            _genericType(elementTypes.notEmpty()
                    ? _GenericType.findCommonGenericType(elementTypes, this.resolver)
                    : (GenericType) this.resolver.getElement(
                            "platform::pure::metamodel::type::generics::optimization::GenericType_platform_pure_metamodel_type_Nil"));
        }
        return super._genericType();
    }

    @Override
    public CollectionImpl _genericType(GenericType value)
    {
        this.typed = true;
        return super._genericType(value);
    }

    /** The copy reads the type as a field: it is computed first. */
    @Override
    public CollectionImpl _copy()
    {
        _genericType();
        return super._copy();
    }
}
