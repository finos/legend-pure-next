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

package org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.resolution.valueSpecification;

import platform.pure.metamodel.multiplicity.ConcreteMultiplicity;
import platform.pure.metamodel.multiplicity.Multiplicity;
import platform.pure.metamodel.multiplicity.MultiplicityParameter;
import platform.pure.metamodel.valuespecification.Collection;
import platform.pure.metamodel.valuespecification.ValueSpecification;
import org.eclipse.collections.api.list.MutableList;
import org.finos.legend.pure.m3.module.MetadataAccess;
import org.finos.legend.pure.m3.module.sourceModule.topLevel.CompilationContext;
import org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.PureLanguageCompilerContext;
import org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.helper._GenericType;
import org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.helper._Multiplicity;

public class CollectionResolver
{
    public static Collection resolveCollection(Collection col, MetadataAccess model, CompilationContext context)
    {
        MutableList<ValueSpecification> vs = col._values().collect(x -> ValueSpecificationResolver.resolve(x, model, context));
        return (Collection) ((Collection) col._copy())
                ._values(vs)
                ._multiplicity(multiplicityOfLiteral(col, vs, model))
                ._genericType(_GenericType.asInferred(_GenericType.findCommonGenericTypeOfList(vs.collect(ValueSpecification::_genericType), context.compilerContextExtensions(PureLanguageCompilerContext.class).inScopeTypeParamKeys(), model), model));
    }

    /**
     * {@code [$a, $many]} holds what each of its values holds: as many values as written only when each is exactly
     * one. The parser counted those written, which stands until every value is resolved.
     */
    private static Multiplicity multiplicityOfLiteral(Collection col, MutableList<ValueSpecification> values, MetadataAccess model)
    {
        MutableList<Multiplicity> held = values.collect(ValueSpecification::_multiplicity);
        if (!held.allSatisfy(m -> m instanceof ConcreteMultiplicity || m instanceof MultiplicityParameter)
                || held.allSatisfy(m -> _Multiplicity.lowerBound(m) == 1 && Long.valueOf(1).equals(_Multiplicity.upperBound(m))))
        {
            return col._multiplicity();
        }
        return held.size() == 1
                ? _Multiplicity.asInferred(held.getFirst(), model)
                : _Multiplicity.sumOfMultiplicities(held, model);
    }
}
