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

package org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.elements;

import org.eclipse.collections.api.list.MutableList;
import org.finos.legend.pure.m3.module.MetadataAccess;
import org.finos.legend.pure.m3.module.sourceModule.topLevel.CompilationContext;
import org.finos.legend.pure.m3.module.sourceModule.topLevel.CompilationError;
import org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.ParametersBinding;
import org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.PureLanguageCompilerContext;
import org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.helper._Class;
import org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.helper._GenericType;
import org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.helper._Multiplicity;
import org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.helper._PackageableElement;
import org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.helper._Variance;
import platform.pure.metamodel.function.property.Property;
import platform.pure.metamodel.function.property.QualifiedProperty;
import platform.pure.metamodel.multiplicity.Multiplicity;
import platform.pure.metamodel.relationship.Association;
import platform.pure.metamodel.type.Class;
import platform.pure.metamodel.type.generics.CompilerNotSetGenericType;
import platform.pure.metamodel.type.generics.GenericType;

/**
 * A class is also each of its super classes: the property it has of a name, its own or the one it inherits, must be what
 * every one of them says it is.
 */
final class InheritedPropertyValidator
{
    private InheritedPropertyValidator()
    {
        // static utility
    }

    /** What a property gives, as one of the direct super classes of a class says it. */
    private record Seen(String parent, GenericType type, Multiplicity multiplicity)
    {
        private String print()
        {
            return _GenericType.print(this.type) + _Multiplicity.print(this.multiplicity);
        }

        private String key()
        {
            return _GenericType.print(this.type, true) + _Multiplicity.print(this.multiplicity);
        }
    }

    /** A property can be written as well as read: all agree on its type and its multiplicity. */
    static void validateProperties(Class cls, MetadataAccess model, CompilationContext context)
    {
        MutableList<GenericType> parents = parents(cls);
        cls._properties().forEachWithIndex((prop, i) ->
        {
            if (cls._properties().take(i).anySatisfy(earlier -> earlier._name().equals(prop._name())))
            {
                addAlreadyThere(prop, cls, context);
            }
        });
        cls._properties().forEach(prop -> validateOverride(prop, parents, model, context));
        if (parents.size() > 1)
        {
            MutableList<String> own = cls._properties().collect(Property::_name).toList();
            parents.flatCollect(parent -> _Class.allProperties((Class) _GenericType.type(parent), model).collect(Property::_name))
                    .distinct()
                    .reject(own::contains)
                    .forEach(name ->
                    {
                        MutableList<Seen> different = parents.collect(parent -> seenProperty(parent, name, model)).select(seen -> seen != null).distinctBy(Seen::key);
                        if (different.size() > 1)
                        {
                            context.addErrorWithoutContext(new CompilationError("Property '" + name + "' is inherited with different types in class '" + _PackageableElement.path(cls) + "': " + print(different), cls._sourceInformation()));
                        }
                    });
        }
    }

    /** What an association gives a class is a property of it as any other: the only one of its name, and what the super classes say it is. */
    static void validateAssociation(Association association, MetadataAccess model, CompilationContext context)
    {
        MutableList<Property> ends = association._properties().toList();
        if (ends.size() == 2 && ends.allSatisfy(end -> _GenericType.type(end._genericType()) instanceof Class))
        {
            validateEnd(ends.get(0), ends.get(1)._genericType(), model, context);
            validateEnd(ends.get(1), ends.get(0)._genericType(), model, context);
        }
    }

    private static void validateEnd(Property end, GenericType owner, MetadataAccess model, CompilationContext context)
    {
        Class cls = (Class) _GenericType.type(owner);
        Property first = cls._properties().toList().withAll(cls._propertiesFromAssociations()).detect(p -> p._name().equals(end._name()));
        if (first != end)
        {
            addAlreadyThere(end, cls, context);
        }
        else
        {
            validateOverride(end, parents(cls), model, context);
        }
    }

    private static void addAlreadyThere(Property prop, Class cls, CompilationContext context)
    {
        context.addError(new CompilationError("Class '" + _PackageableElement.path(cls) + "' already has a property '" + prop._name() + "'", prop._sourceInformation()));
    }

    /** What the class has instead of the property it would inherit is of the same type. */
    private static void validateOverride(Property prop, MutableList<GenericType> parents, MetadataAccess model, CompilationContext context)
    {
        Seen own = new Seen(null, prop._genericType(), prop._multiplicity());
        parents.collect(parent -> seenProperty(parent, prop._name(), model))
                .select(seen -> seen != null && !seen.key().equals(own.key()))
                .distinctBy(Seen::key)
                .forEach(seen -> context.addError(new CompilationError("Property override variance mismatch for '" + prop._name() + "'. Overridden property has type '" + seen.print() + "', but overriding property has type '" + own.print() + "'. Simple property overrides must be strictly invariant in type and multiplicity.", prop._sourceInformation())));
    }

    /** A qualified property is only read: the one the class has may give less than the others say. */
    static void validateQualifiedProperties(Class cls, MetadataAccess model, CompilationContext context)
    {
        MutableList<GenericType> parents = parents(cls);
        cls._qualifiedProperties().forEach(qp ->
        {
            Seen own = new Seen(null, qp._genericType(), qp._multiplicity());
            String mismatch = "Qualified property override variance mismatch for '" + qp._name() + "' in class '" + cls._name() + "'. ";
            MutableList<Seen> overridden = parents.collect(parent -> seenQualifiedProperty(parent, qp._id(), model)).select(seen -> seen != null).distinctBy(Seen::key);
            overridden.forEach(seen ->
            {
                if (!givesNoMoreThan(own.type(), seen.type(), model, context))
                {
                    context.addError(new CompilationError(mismatch + "Return type is not covariant. Overridden property has return type '" + _GenericType.print(seen.type()) + "', but overriding property has return type '" + _GenericType.print(own.type()) + "'.", qp._sourceInformation()));
                }
                if (!givesNoMoreThan(own.multiplicity(), seen.multiplicity(), context))
                {
                    context.addError(new CompilationError(mismatch + "Return multiplicity is not subsumed. Overridden property has return multiplicity '" + _Multiplicity.print(seen.multiplicity()) + "', but overriding property has return multiplicity '" + _Multiplicity.print(own.multiplicity()) + "'.", qp._sourceInformation()));
                }
            });
        });
        if (parents.size() > 1)
        {
            MutableList<String> own = cls._qualifiedProperties().collect(QualifiedProperty::_id).toList();
            _Class.allQualifiedProperties(cls, model)
                    .distinctBy(QualifiedProperty::_id)
                    .reject(qp -> own.contains(qp._id()))
                    .forEach(nearest ->
                    {
                        MutableList<Seen> all = parents.collect(parent -> seenQualifiedProperty(parent, nearest._id(), model)).select(seen -> seen != null);
                        // The nearest of all the super classes is the nearest of one of the parents
                        Seen taken = parents.asLazy().select(parent -> qualifiedProperty(parent, nearest._id(), model) == nearest).collect(parent -> seenQualifiedProperty(parent, nearest._id(), model)).getFirst();
                        if (taken != null && !all.allSatisfy(seen -> givesNoMoreThan(taken.type(), seen.type(), model, context) && givesNoMoreThan(taken.multiplicity(), seen.multiplicity(), context)))
                        {
                            context.addErrorWithoutContext(new CompilationError("Qualified property '" + nearest._name() + "' is inherited with different types in class '" + _PackageableElement.path(cls) + "': " + print(all.distinctBy(Seen::key)), cls._sourceInformation()));
                        }
                    });
        }
    }

    private static MutableList<GenericType> parents(Class cls)
    {
        return cls._generalizations()
                .collect(g -> g._general())
                .select(general -> general != null && _GenericType.type(general) instanceof Class)
                .toList();
    }

    private static Seen seenProperty(GenericType parent, String name, MetadataAccess model)
    {
        Property property = _Class.findProperty((Class) _GenericType.type(parent), name, model);
        return property == null ? null : seen(parent, property._genericType(), property._multiplicity(), _Class.bindingsOfOwner(property._owner(), parent, model), model);
    }

    private static Seen seenQualifiedProperty(GenericType parent, String id, MetadataAccess model)
    {
        QualifiedProperty property = qualifiedProperty(parent, id, model);
        return property == null ? null : seen(parent, property._genericType(), property._multiplicity(), _Class.bindingsOfOwner(property._owner(), parent, model), model);
    }

    private static QualifiedProperty qualifiedProperty(GenericType parent, String id, MetadataAccess model)
    {
        return _Class.allQualifiedProperties((Class) _GenericType.type(parent), model).detect(qp -> id.equals(qp._id()));
    }

    /** None when the property has no type: that is reported where it is declared. */
    private static Seen seen(GenericType parent, GenericType type, Multiplicity multiplicity, ParametersBinding bindings, MetadataAccess model)
    {
        return type == null || multiplicity == null || type instanceof CompilerNotSetGenericType
                ? null
                : new Seen(_PackageableElement.path((Class) _GenericType.type(parent)),
                        _Variance.makeAsConcreteAsPossible(type, bindings, _Variance.Position.GIVES, model),
                        _Variance.makeAsConcreteAsPossible(multiplicity, bindings, _Variance.Position.GIVES, model));
    }

    private static boolean givesNoMoreThan(GenericType given, GenericType promised, MetadataAccess model, CompilationContext context)
    {
        return given == null || _GenericType.isCompatible(promised, given, context.compilerContextExtensions(PureLanguageCompilerContext.class).inScopeParamKeys(), model);
    }

    private static boolean givesNoMoreThan(Multiplicity given, Multiplicity promised, CompilationContext context)
    {
        return given == null || _Multiplicity.subsumes(promised, given, context.compilerContextExtensions(PureLanguageCompilerContext.class).inScopeParamKeys());
    }

    private static String print(MutableList<Seen> all)
    {
        return all.collect(seen -> "'" + seen.print() + "' from '" + seen.parent() + "'").makeString(", ");
    }
}
