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

package org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.elements;

import platform.pure.metamodel.function.property.Property;
import platform.pure.metamodel.function.property.PropertyImpl;
import platform.pure.metamodel.function.property.QualifiedProperty;
import platform.pure.metamodel.PackageableElement;
import platform.pure.metamodel.relationship.Association;
import platform.pure.metamodel.relationship.AssociationImpl;
import platform.pure.metamodel.type.Class;
import platform.pure.metamodel.type.Type;
import platform.pure.metamodel.type.generics.GenericType;
import org.eclipse.collections.api.factory.Lists;
import org.eclipse.collections.api.list.MutableList;
import org.finos.legend.pure.m3.module.MetadataAccess;
import org.finos.legend.pure.m3.module.sourceModule.topLevel.CompilationContext;
import org.finos.legend.pure.m3.module.sourceModule.topLevel.CompilationError;
import org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.helper._GenericType;
import org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.structural.AnnotationCompiler;
import org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.structural.PropertyCompiler;
import org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.structural.QualifiedPropertyCompiler;
import org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.structural.SourceInformationCompiler;
import org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.helper._G_PackageableElement;

import java.util.Objects;

/**
 * Handler for Association.
 */
public final class AssociationHandler
{
    private AssociationHandler()
    {
    }

    public static Association firstPass(platform.pure.protocol.grammar.relationship.Association grammar, MetadataAccess model, org.finos.legend.pure.m3.module.sourceModule.topLevel.CompilationContext context)
    {
        return new AssociationImpl(model)
                ._name(grammar._name());
    }

    public static Association secondPass(AssociationImpl result, platform.pure.protocol.grammar.relationship.Association grammar, MutableList<String> imports, MetadataAccess model, CompilationContext context)
    {
        if (grammar._properties().size() != 2)
        {
            context.addError(new CompilationError("Association '" + _G_PackageableElement.fullPath(grammar) + "' must have exactly 2 properties, found " + grammar._properties().size(), SourceInformationCompiler.compile(grammar._p_sourceInformation(), context.getSourceId(), model)));
            return result;
        }

        result._sourceInformation(SourceInformationCompiler.compile(grammar._p_sourceInformation(), context.getSourceId(), model));

        // Compile both properties without classifierGenericType first.
        // Push sub-element caller path so references in each property's
        // type attribute to {@code Assoc.propName} in the reverse index.
        MutableList<Property> ends = grammar._properties()
                .collect(p -> context.withCallerSubElement(p._name(),
                        () -> PropertyCompiler.compile(p, null, imports, model, context)))
                .select(Objects::nonNull);
        ends.forEach(p -> ((PropertyImpl) p)._owner(result));
        result._properties(ends);

        MutableList<Property> notClasses = ends.reject(p -> _GenericType.type(p._genericType()) instanceof Class);
        if (notClasses.notEmpty())
        {
            notClasses.forEach(p -> context.addError(new CompilationError("The end '" + p._name() + "' must be a class, found '" + printType(p._genericType(), context) + "'", p._sourceInformation())));
        }
        MutableList<Property> compiled = ends.reject(notClasses::contains);

        // Each property's owner is the other property's type
        if (compiled.size() == 2)
        {
            Type propertyType = (Type) model.getElement("platform::pure::metamodel::function::property::Property");
            setPropertyClassifierGenericType((PropertyImpl) compiled.get(0), compiled.get(1)._genericType(), propertyType, model);
            setPropertyClassifierGenericType((PropertyImpl) compiled.get(1), compiled.get(0)._genericType(), propertyType, model);
        }

        // Compile qualified properties — the QP owner is the owner of the first property,
        // which is the second property's type (the class that "owns" the first property)
        GenericType qpOwner = compiled.size() == 2 ? compiled.get(1)._genericType() : null;
        MutableList<QualifiedProperty> compiledQPs = grammar._qualifiedProperties()
                .select(qp -> qpOwner != null)
                .collect(qp -> context.withCallerSubElement(qp._id(),
                        () -> QualifiedPropertyCompiler.compile(qp, qpOwner, imports, model, context)))
                .select(Objects::nonNull);
        compiledQPs.forEach(qp -> ((platform.pure.metamodel.function.property.QualifiedPropertyImpl) qp)._owner(result));
        result._qualifiedProperties(compiledQPs);

        // Register association properties on their target classes
        if (compiled.size() == 2)
        {
            registerOnTargetClass(compiled.get(0), compiled.get(1)._genericType(), model);
            registerOnTargetClass(compiled.get(1), compiled.get(0)._genericType(), model);

            // Register qualified properties on the owner class
            if (qpOwner != null && _GenericType.type(qpOwner) instanceof Class ownerCls)
            {
                ownerCls._qualifiedPropertiesFromAssociations().addAll(compiledQPs.toList());
            }
        }

        // Resolve stereotypes and tagged values
        result._stereotypes(grammar._stereotypes()
                .collect(s -> AnnotationCompiler.resolveStereotype(s, imports, model, context))
                .select(Objects::nonNull));
        result._taggedValues(grammar._taggedValues()
                .collect(tv -> AnnotationCompiler.resolveTaggedValue(tv, imports, model, context))
                .select(Objects::nonNull));

        context.enrichCurrentErrors("association '" + _G_PackageableElement.fullPath(grammar) + "'");
        return result;
    }

    // An element of the same compilation gets its package once all are compiled: until then, only the context knows its path.
    private static String printType(GenericType genericType, CompilationContext context)
    {
        return _GenericType.type(genericType) instanceof PackageableElement element && element._package() == null && context.getResolvedPath(element) != null
                ? context.getResolvedPath(element)
                : _GenericType.print(genericType);
    }

    private static void setPropertyClassifierGenericType(PropertyImpl property, GenericType owner, Type propertyType, MetadataAccess model)
    {
        property._classifierGenericType(
                _GenericType.buildUserDefinedGenericType(propertyType, model)
                        ._typeArguments(Lists.mutable.with(owner, property._genericType()))
                        ._multiplicityArguments(Lists.mutable.with(property._multiplicity())));
    }

    /**
     * Third pass: resolve expression sequences in qualified properties
     * and validate return type/multiplicity compatibility.
     */
    public static Association thirdPass(Association assoc, MetadataAccess model, CompilationContext context)
    {
        InheritedPropertyValidator.validateAssociation(assoc, model, context);
        QualifiedPropertyCompiler.resolveAndValidate(assoc._qualifiedProperties(), model, context);
        return assoc;
    }

    /**
     * Register a property on its target class's {@code propertiesFromAssociations} list.
     * The target class is determined by the owner generic type (the other side of the association).
     */
    private static void registerOnTargetClass(Property property, GenericType ownerGT, MetadataAccess model)
    {
        if (ownerGT != null && _GenericType.type(ownerGT) instanceof Class targetCls)
        {
            targetCls._propertiesFromAssociations().add(property);
        }
    }

}
