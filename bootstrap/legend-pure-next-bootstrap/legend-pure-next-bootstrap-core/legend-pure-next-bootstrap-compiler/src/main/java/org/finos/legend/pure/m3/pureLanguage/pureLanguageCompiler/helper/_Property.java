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

import platform.pure.metamodel.function.property.Property;
import platform.pure.metamodel.function.property.PropertyImpl;
import platform.pure.metamodel.multiplicity.Multiplicity;
import platform.pure.metamodel.type.Class;
import platform.pure.metamodel.type.generics.GenericType;
import platform.pure.metamodel.type.generics.GenericTypeValue;
import org.finos.legend.pure.m3.module.MetadataAccess;
import org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.ParametersBinding;

public class _Property
{
    /**
     * Create a new Property with resolved generic type and multiplicity.
     * Substitutes type parameters from the owner class with concrete type
     * arguments from the receiver's generic type.
     */
    public static Property resolveProperty(Property prop, GenericType receiverType, MetadataAccess model)
    {
        GenericType resolvedGenericType = prop._genericType();
        Multiplicity resolvedMultiplicity = prop._multiplicity();
        GenericType resolvedClassifierGenericType = prop._classifierGenericType();

        if (_GenericType.type(receiverType) instanceof Class ownerClass)
        {
            ParametersBinding bindings = _Class.buildBindingsFromGenericType(ownerClass, receiverType);
            if (!bindings.typeBindings().isEmpty() || !bindings.multiplicityBindings().isEmpty())
            {
                resolvedGenericType = _Variance.makeAsConcreteAsPossible(resolvedGenericType, bindings, _Variance.Position.GIVES, model);
                resolvedMultiplicity = _Variance.makeAsConcreteAsPossible(resolvedMultiplicity, bindings, _Variance.Position.GIVES, model);
                resolvedClassifierGenericType = _Variance.makeAsConcreteAsPossible(resolvedClassifierGenericType, bindings, _Variance.Position.GIVES, model);
            }
        }

        return new PropertyImpl((GenericTypeValue) resolvedClassifierGenericType)
                ._aggregation((platform.pure.metamodel.function.property.AggregationKind) org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.helper._Enumeration.resolveEnumValue("platform::pure::metamodel::function::property::AggregationKind", "None", model))
                ._name(prop._name())
                ._genericType(resolvedGenericType)
                ._multiplicity(resolvedMultiplicity)
                ._owner(prop._owner());
    }
}
