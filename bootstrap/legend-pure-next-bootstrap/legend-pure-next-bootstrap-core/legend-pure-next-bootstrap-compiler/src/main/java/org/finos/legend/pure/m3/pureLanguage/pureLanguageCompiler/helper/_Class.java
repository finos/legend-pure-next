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

import platform.pure.metamodel.SimplePropertyOwner;
import platform.pure.metamodel.function.property.Property;
import platform.pure.metamodel.function.property.QualifiedProperty;
import platform.pure.metamodel.type.Class;
import platform.pure.metamodel.type.Type;
import platform.pure.metamodel.type.generics.GenericType;
import org.eclipse.collections.api.LazyIterable;
import org.eclipse.collections.api.list.MutableList;
import org.eclipse.collections.impl.factory.Lists;
import org.finos.legend.pure.m3.module.MetadataAccess;
import org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.ParametersBinding;
import org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.PlainParametersBinding;
import org.jspecify.annotations.Nullable;

import java.util.Objects;

/**
 * Helpers for {@link Class} operations such as property lookup
 * across the inheritance hierarchy.
 */
public final class _Class
{
    private _Class()
    {
    }

    /**
     * Build a {@link ParametersBinding} by matching a class's declared type and
     * multiplicity parameters against the concrete type and multiplicity arguments
     * from a {@link GenericType}.
     * <p>
     * For example, given {@code Class<T>} and {@code Class<CC_Address>}, this
     * produces the binding {@code T → CC_Address}.
     */
    public static ParametersBinding buildBindingsFromGenericType(Class ownerClass, GenericType receiverType)
    {
        ParametersBinding bindings = PlainParametersBinding.empty();
        if (ownerClass._typeParameters().notEmpty())
        {
            ownerClass._typeParameters().zip(_GenericType.typeArguments(receiverType)).forEach(pair ->
            {
                if (_Variance.isInvariant(pair.getOne()))
                {
                    bindings.addInvariantTypeBinding(pair.getOne(), pair.getTwo());
                }
                else
                {
                    bindings.addTypeBinding(pair.getOne(), pair.getTwo());
                }
            });
        }
        if (ownerClass._multiplicityParameters().notEmpty())
        {
            ownerClass._multiplicityParameters().zip(_GenericType.multiplicityArguments(receiverType)).forEach(pair ->
            {
                if (_Variance.isInvariant(pair.getOne()))
                {
                    bindings.addInvariantMultiplicityBinding(pair.getOne(), pair.getTwo());
                }
                else
                {
                    bindings.addMultiplicityBinding(pair.getOne(), pair.getTwo());
                }
            });
        }
        return bindings;
    }

    /**
     * What the type and multiplicity parameters of {@code owner}, the class a property is declared in, are for {@code heir},
     * which inherits it: {@code T} is {@code String} for a {@code Text extends Holder<String>}.
     */
    public static ParametersBinding bindingsOfOwner(SimplePropertyOwner owner, Class heir, MetadataAccess model)
    {
        return bindingsOfOwner(owner, _GenericType.typeArguments(heir._classifierGenericType()).getFirst(), model);
    }

    /**
     * What they are for {@code heir}, a class with its arguments: {@code T} is {@code String} for a {@code Holder<String>}.
     */
    public static ParametersBinding bindingsOfOwner(SimplePropertyOwner owner, GenericType heir, MetadataAccess model)
    {
        GenericType seen = owner instanceof Class ownerClass ? _GenericType.resolveForTarget(heir, ownerClass, model) : null;
        return seen == null ? PlainParametersBinding.empty() : buildBindingsFromGenericType((Class) owner, seen);
    }

    /**
     * The property of that name a type declares, is given by an association, or inherits: that of the nearest of its super
     * types, in the order of its linearization.
     */
    public static @Nullable Property findProperty(SimplePropertyOwner owner, String name, MetadataAccess model)
    {
        Property own = ownProperty(owner, name);
        return own != null || !(owner instanceof Type type) ? own : findInheritedProperty(type, name, model);
    }

    /**
     * The property of that name a type inherits, whether or not it has one of its own.
     */
    public static @Nullable Property findInheritedProperty(Type type, String name, MetadataAccess model)
    {
        return _Type.linearize(type, model)
                .asLazy()
                .reject(t -> t == type)
                .selectInstancesOf(SimplePropertyOwner.class)
                .collect(owner -> ownProperty(owner, name))
                .detect(Objects::nonNull);
    }

    /**
     * The properties a class has, inherited ones included: of those of the same name, the nearest.
     */
    public static MutableList<Property> allProperties(Class cls, MetadataAccess model)
    {
        return _Type.linearize(cls, model)
                .selectInstancesOf(SimplePropertyOwner.class)
                .flatCollect(_Class::ownProperties)
                .distinctBy(Property::_name);
    }

    private static @Nullable Property ownProperty(SimplePropertyOwner owner, String name)
    {
        return ownProperties(owner).detect(p -> name.equals(p._name()));
    }

    private static LazyIterable<Property> ownProperties(SimplePropertyOwner owner)
    {
        LazyIterable<Property> declared = owner._properties() == null ? Lists.immutable.<Property>empty().asLazy() : owner._properties().asLazy().collect(p -> (Property) p);
        return owner instanceof Class cls && cls._propertiesFromAssociations() != null
                ? declared.concatenate(cls._propertiesFromAssociations().asLazy().collect(p -> (Property) p))
                : declared;
    }

    /**
     * The qualified properties of that name a class has, inherited ones included: the nearest first, in the order of its
     * linearization.
     */
    public static MutableList<QualifiedProperty> findQualifiedProperties(Class cls, String name, MetadataAccess model)
    {
        return allQualifiedProperties(cls, model).select(qp -> name.equals(qp._name()));
    }

    /**
     * The qualified properties a class has, inherited ones included, those they override too: the nearest first.
     */
    public static MutableList<QualifiedProperty> allQualifiedProperties(Class cls, MetadataAccess model)
    {
        return _Type.linearize(cls, model)
                .selectInstancesOf(Class.class)
                .flatCollect(_Class::ownQualifiedProperties);
    }

    /** What a class declares, then what associations give it, as {@link #ownProperties}. */
    private static LazyIterable<QualifiedProperty> ownQualifiedProperties(Class cls)
    {
        return Lists.immutable.with(cls._qualifiedProperties(), cls._qualifiedPropertiesFromAssociations()).asLazy()
                .select(Objects::nonNull)
                .flatCollect(qps -> qps.collect(qp -> (QualifiedProperty) qp));
    }
}
