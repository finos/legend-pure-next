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

import platform.pure.metamodel.Inferred;
import platform.pure.metamodel.multiplicity.Multiplicity;
import platform.pure.metamodel.relation.Column;
import platform.pure.metamodel.relation.RelationType;
import platform.pure.metamodel.relation.RelationTypeImpl;
import platform.pure.metamodel.type.Type;
import platform.pure.metamodel.type.generics.GenericType;
import platform.pure.metamodel.type.generics.UserDefinedGenericTypeImpl;
import platform.pure.metamodel.type.generics.TypeParameter;
import org.eclipse.collections.api.list.MutableList;
import org.eclipse.collections.api.set.MutableSet;
import org.eclipse.collections.impl.factory.Lists;
import org.eclipse.collections.impl.factory.Sets;
import org.finos.legend.pure.m3.module.MetadataAccess;
import org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.ParametersBinding;

/**
 * Helper methods for {@link RelationType}.
 */
public class _RelationType
{
    private _RelationType()
    {
        // static utility
    }

    /**
     * Return a human-readable string for a {@link RelationType},
     * e.g. {@code (name:String[1], age:Integer[0..1])}.
     *
     * @param rt       the relation type to print
     * @param fullPath if true, use fully-qualified type names in columns
     * @return the formatted string
     */
    public static String print(RelationType rt, boolean fullPath)
    {
        StringBuilder sb = new StringBuilder();
        sb.append('(');
        boolean first = true;
        if (rt._columns() != null)
        {
            for (Column col : rt._columns())
            {
                if (!first)
                {
                    sb.append(", ");
                }
                first = false;
                if (col._nameWildCard() != null && col._nameWildCard())
                {
                    sb.append('?');
                }
                else
                {
                    sb.append(col._name());
                }
                sb.append(':');
                if (col._genericType() != null)
                {
                    sb.append(_GenericType.print(col._genericType(), fullPath));
                }
                if (col._multiplicity() != null)
                {
                    sb.append(_Multiplicity.print(col._multiplicity()));
                }
            }
        }
        sb.append(')');
        return sb.toString();
    }

    /**
     * Check whether {@code actual} is structurally compatible with {@code declared}.
     * Every column in declared must have a matching column (by name) in actual
     * with compatible type and multiplicity.
     *
     * @param declared      the expected relation type
     * @param actual        the actual relation type
     * @param contravariant if true, the check is in a contravariant position
     * @return true if actual is compatible with declared
     */
    public static boolean isCompatible(RelationType declared, RelationType actual, boolean contravariant, MutableSet<String> inScope, MetadataAccess model)
    {
        if (declared._columns() == null || actual._columns() == null)
        {
            return true;
        }
        for (Column declaredCol : declared._columns())
        {
            // Skip wildcard columns — they're structural templates, not named columns
            if (declaredCol._nameWildCard() != null && declaredCol._nameWildCard())
            {
                continue;
            }
            Column actualCol = actual._columns()
                    .detect(c -> declaredCol._name().equals(c._name()));
            if (actualCol == null)
            {
                return false;
            }
            // Check type compatibility (covariant: actual column type must be subtype of declared)
            if (declaredCol._genericType() != null && actualCol._genericType() != null)
            {
                if (!_GenericType.isCompatible(declaredCol._genericType(), actualCol._genericType(), contravariant, inScope, model))
                {
                    return false;
                }
            }
            // Check multiplicity compatibility
            if (declaredCol._multiplicity() != null && actualCol._multiplicity() != null)
            {
                if (!_Multiplicity.isCompatible(declaredCol._multiplicity(), actualCol._multiplicity(), contravariant, inScope))
                {
                    return false;
                }
            }
        }
        return true;
    }

    /**
     * Find the common type for a list of RelationTypes.
     * Returns a RelationType (common columns) or Any/Nil (no common columns).
     */
    public static platform.pure.metamodel.type.Type findCommonRelationType(MutableList<RelationType> relationTypes, MetadataAccess model)
    {
        return findCommonRelationType(relationTypes, false, Sets.mutable.empty(), model);
    }

    /**
     * Find the common type for a list of RelationTypes.
     * The result contains the intersection of column names, with each
     * column's type and multiplicity unified across all inputs.
     * When no common columns exist, returns Any (covariant) or Nil (contravariant).
     *
     * @param relationTypes the relation types to unify
     * @param contravariant if true, uses GLB (toward Nil) instead of LCA (toward Any)
     * @return RelationType if common columns exist, Any/Nil otherwise, null if input is empty
     */
    public static Type findCommonRelationType(MutableList<RelationType> relationTypes, boolean contravariant, MutableSet<String> inScope, MetadataAccess model)
    {
        if (relationTypes == null || relationTypes.isEmpty())
        {
            return null;
        }
        if (relationTypes.size() == 1)
        {
            return relationTypes.getFirst();
        }

        // Find common column names (intersection)
        MutableSet<String> commonNames = Sets.mutable.withAll(
                relationTypes.getFirst()._columns().collect(Column::_name));
        for (int i = 1; i < relationTypes.size(); i++)
        {
            MutableSet<String> names = Sets.mutable.withAll(
                    relationTypes.get(i)._columns().collect(Column::_name));
            commonNames.retainAll(names);
        }

        if (commonNames.isEmpty())
        {
            return contravariant ? model.nil() : model.any();
        }

        // For each common column, find the common type and multiplicity
        RelationTypeImpl result = new RelationTypeImpl();
        GenericType ownerGT = _GenericType.buildUserDefinedGenericType(result, model);

        // in the first relation's order (a set's is arbitrary): the columns as written
        MutableList<Column> commonColumns = Lists.mutable.empty();
        for (String colName : relationTypes.getFirst()._columns().collect(Column::_name).select(commonNames::contains))
        {
            MutableList<GenericType> colTypes = Lists.mutable.empty();
            MutableList<Multiplicity> colMuls = Lists.mutable.empty();
            for (RelationType rt : relationTypes)
            {
                Column col = rt._columns().detect(c -> colName.equals(c._name()));
                if (col != null)
                {
                    if (col._genericType() != null)
                    {
                        colTypes.add(col._genericType());
                    }
                    if (col._multiplicity() != null)
                    {
                        colMuls.add(col._multiplicity());
                    }
                }
            }
            GenericType commonType = colTypes.notEmpty() ? _GenericType.findCommonGenericType(colTypes, false, inScope, model) : null;
            Multiplicity commonMul = colMuls.notEmpty() ? _Multiplicity.findCommonMultiplicity(colMuls, inScope, model) : null;
            commonColumns.add(_Column.build(colName, ownerGT, commonType, commonMul, false, model));
        }

        return result
                ._columns(commonColumns)
                ._classifierGenericType(
                    _GenericType.buildUserDefinedGenericType((Type) model.getElement("platform::pure::metamodel::relation::RelationType"), model)
                            ._typeArguments(Lists.mutable.with(ownerGT))
                );
    }

    /**
     * Check whether all column types in a RelationType are concrete.
     */
    public static boolean isConcrete(RelationType rt)
    {
        if (rt._columns() != null)
        {
            for (Column col : rt._columns())
            {
                if (!_GenericType.isConcrete(col._genericType()))
                {
                    return false;
                }
            }
        }
        return true;
    }

    /**
     * Collect type and multiplicity parameter bindings from matching two RelationTypes.
     * Matches wildcard columns {@code (?:K[m])} in the parameter side against
     * concrete columns in the argument side, binding both K (type) and m (multiplicity).
     */
    public static void collectTypeParameterBindings(RelationType paramRT, RelationType argRT, ParametersBinding bindings)
    {
        if (paramRT._columns() == null || argRT._columns() == null)
        {
            return;
        }
        for (Column paramCol : paramRT._columns())
        {
            if (paramCol._nameWildCard() != null && paramCol._nameWildCard())
            {
                // Wildcard column (?:K[m]): bind K and m from the first arg column
                Column argCol = argRT._columns().getFirst();
                if (argCol != null)
                {
                    if (paramCol._genericType() != null)
                    {
                        _GenericType.collectTypeParameterBindings(paramCol._genericType(), argCol._genericType(), bindings);
                    }
                    // Bind multiplicity parameter (m) from the concrete column's multiplicity
                    _Multiplicity.collectMultiplicityParameterBindings(paramCol._multiplicity(), argCol._multiplicity(), bindings);
                }
            }
        }
    }

    /**
     * Reconcile inferred types in RelationType columns by name.
     * Returns a new RelationType with columns widened where applicable.
     * <p>
     * Pure functional — no in-place mutation.
     * The caller is responsible for integrating the returned copy into the tree.
     */
    public static RelationType reconcileInferred(platform.pure.metamodel.relation.RelationType expectedRT,
                                                 platform.pure.metamodel.relation.RelationType actualRT,
                                                 MutableSet<String> inScope,
                                                 MetadataAccess model)
    {
        if (expectedRT._columns() == null || actualRT._columns() == null)
        {
            return actualRT;
        }

        return new RelationTypeImpl()
                    ._classifierGenericType(actualRT._classifierGenericType())
                    ._columns(expectedRT._columns().zip(actualRT._columns())
                            .collect(pair ->
                            {
                                Column expectedCol = pair.getOne();
                                Column actualCol = pair.getTwo();
                                return new platform.pure.metamodel.relation.ColumnImpl()
                                        ._classifierGenericType( actualCol._classifierGenericType())
                                        ._name(actualCol._name())
                                        ._nameWildCard(actualCol._nameWildCard())
                                        ._genericType(_GenericType.reconcileInferred(expectedCol._genericType(),
                                                actualCol._genericType() instanceof Inferred
                                                        && expectedCol._genericType() != null
                                                        && _GenericType.isCompatible(expectedCol._genericType(), actualCol._genericType(), inScope, model)
                                                        ? _GenericType.asInferred(expectedCol._genericType(), model)
                                                        : actualCol._genericType(),
                                                inScope,
                                                model))
                                        ._multiplicity(actualCol._multiplicity() instanceof Inferred
                                                && expectedCol._multiplicity() != null
                                                && _Multiplicity.subsumes(expectedCol._multiplicity(), actualCol._multiplicity(), inScope)
                                                ? _Multiplicity.asInferred(expectedCol._multiplicity(), model)
                                                : actualCol._multiplicity());
                            }));
    }

    /**
     * Resolve type parameter references in RelationType column types.
     * Returns a new GenericType wrapping the resolved RelationType if anything changed,
     * or {@code null} if nothing changed.
     * <p>
     * This handles the case where a RelationType has wildcard columns like {@code (?:K)},
     * and K is bound in the bindings. The resolved output will have the concrete type
     * substituted for K.
     *
     * @param rt       the RelationType to resolve
     * @param bindings parameter bindings
     * @param model    the model
     * @return resolved GenericType, or null if unchanged
     */
    public static GenericType makeAsConcreteAsPossible(RelationType rt, ParametersBinding bindings, MetadataAccess model)
    {
        if (rt._columns() == null || rt._columns().isEmpty())
        {
            return null;
        }

        boolean changed = false;
        MutableList<Column> resolvedColumns = Lists.mutable.empty();
        for (Column col : rt._columns())
        {
            GenericType colGT = col._genericType();
            GenericType resolvedColGT = colGT != null ? _GenericType.makeAsConcreteAsPossible(colGT, bindings, model) : colGT;
            Multiplicity colMul = col._multiplicity();
            Multiplicity resolvedColMul = colMul != null ? _Multiplicity.makeAsConcreteAsPossible(colMul, bindings) : colMul;
            if (resolvedColGT != colGT || resolvedColMul != colMul)
            {
                changed = true;
                Multiplicity finalMul = resolvedColMul != null ? resolvedColMul
                        : new platform.pure.metamodel.multiplicity.UserDefinedAdHocMultiplicityImpl(model)
                          ._lowerBound(new platform.pure.metamodel.multiplicity.MultiplicityValueImpl(model)._value(1L))
                          ._upperBound(new platform.pure.metamodel.multiplicity.MultiplicityValueImpl(model)._value(1L));
                RelationTypeImpl tempRT = new RelationTypeImpl();
                GenericType tempOwnerGT = _GenericType.buildUserDefinedGenericType(tempRT, model);
                resolvedColumns.add(_Column.build(col._name(), tempOwnerGT, resolvedColGT != null ? resolvedColGT : colGT, finalMul,
                        col._nameWildCard() != null && col._nameWildCard(), model));
            }
            else
            {
                resolvedColumns.add(col);
            }
        }
        if (changed)
        {
            RelationTypeImpl newRT = new RelationTypeImpl();
            GenericType newOwnerGT = new platform.pure.metamodel.type.generics.InferredGenericTypeImpl(model)._type(newRT);
            MutableList<Column> rebuiltColumns = Lists.mutable.empty();
            for (Column col : resolvedColumns)
            {
                rebuiltColumns.add(_Column.build(col._name(), newOwnerGT, col._genericType(),
                        col._multiplicity(), col._nameWildCard() != null && col._nameWildCard(), model));
            }
            newRT._columns(rebuiltColumns)
                 ._classifierGenericType(
                        _GenericType.buildUserDefinedGenericType((Type) model.getElement("platform::pure::metamodel::relation::RelationType"), model)
                                ._typeArguments(Lists.mutable.with(newOwnerGT))
                 );
            return newOwnerGT;
        }
        return null;
    }

    /**
     * Collect type parameter names referenced in RelationType column types.
     */
    public static MutableSet<String> collectReferencedTypeParameterNames(RelationType rt)
    {
        return collectReferencedTypeParameters(rt).collect(TypeParameter::_name).toSet();
    }

    static MutableList<TypeParameter> collectReferencedTypeParameters(RelationType rt)
    {
        MutableList<TypeParameter> names = Lists.mutable.empty();
        if (rt._columns() != null)
        {
            rt._columns().forEach(col -> _GenericType.collectReferencedTypeParameters(col._genericType(), names));
        }
        return names;
    }

    /**
     * Collect multiplicity parameter names referenced in RelationType column types and multiplicities.
     */
    public static MutableSet<String> collectReferencedMultiplicityParameterNames(RelationType rt)
    {
        return collectReferencedMultiplicityParameters(rt).collect(platform.pure.metamodel.multiplicity.MultiplicityParameter::_name).toSet();
    }

    static MutableList<platform.pure.metamodel.multiplicity.MultiplicityParameter> collectReferencedMultiplicityParameters(RelationType rt)
    {
        MutableList<platform.pure.metamodel.multiplicity.MultiplicityParameter> names = Lists.mutable.empty();
        if (rt._columns() != null)
        {
            rt._columns().forEach(col ->
            {
                _GenericType.collectReferencedMultiplicityParameters(col._genericType(), names);
                if (col._multiplicity() instanceof platform.pure.metamodel.multiplicity.MultiplicityParameter mp)
                {
                    names.add(mp);
                }
            });
        }
        return names;
    }
}
