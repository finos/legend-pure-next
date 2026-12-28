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

package org.finos.legend.pure.execution.natives.relation;

import java.util.List;
import java.util.Map;
import org.finos.legend.pure.execution.ValueSpecificationEvaluator;
import org.finos.legend.pure.execution._E_ValueSpecification;
import org.finos.legend.pure.execution.natives.NativeRegistry.LazyNativeImpl;
import org.finos.legend.pure.execution.natives.NativeRegistry.NativeImpl;
import org.finos.legend.pure.m3.module.MetadataAccess;
import platform.pure.metamodel.function.property.Property;
import platform.pure.metamodel.type.Class;

/**
 * The natives of {@code platform::pure::functions::relation}.
 */
public class RelationNatives
{
    public static void register(Map<String, NativeImpl> natives, Map<String, LazyNativeImpl> lazyNatives, MetadataAccess resolver)
    {
        // asRow(RelationRow<T>[1]) : T[1] — the row itself
        natives.put("platform::pure::functions::relation::asRow_RelationRow_1__T_1_", (args, eval, genericType, multiplicity) -> args.get(0));

        // eval(ColSpec<(?:Z)⊆T>[1], T[1]) : Z[0..1] — as $row.name, a call of the Pure columnValue($row, 'name')
        natives.put("platform::pure::functions::relation::eval_ColSpec_1__T_1__Z_$0_1$_", (args, eval, genericType, multiplicity) ->
        {
            Property name = ((Class) resolver.getElement("platform::pure::metamodel::relation::ColSpec"))._properties().detect(p -> "name".equals(p._name()));
            return eval.executeFunction(
                    _E_ValueSpecification.wrap(resolver.getElement(ValueSpecificationEvaluator.COLUMN_VALUE), null, null, resolver),
                    List.of(args.get(1), eval.executeFunction(_E_ValueSpecification.wrap(name, null, null, resolver), List.of(args.get(0)))));
        });
    }
}
