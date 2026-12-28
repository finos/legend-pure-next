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

package org.finos.legend.pure.truffle.execution.natives.collection;

import org.finos.legend.pure.truffle.execution.natives.NativeRegistry;

/**
 * Registers specialized Truffle nodes for the hot, no-lambda collection
 * natives — the ones that just inspect or reshape existing values without
 * invoking a user function. Lambda-driven natives ({@code map},
 * {@code filter}, {@code fold}, {@code exists}, {@code forAll}) stay on
 * the bridge until Phase 7, which needs {@code DirectCallNode} +
 * inline-cache plumbing to be worth doing.
 */
public final class CollectionNodeFactories
{
    private CollectionNodeFactories()
    {
    }

    public static void registerAll(NativeRegistry registry)
    {
        registry.register("platform::pure::functions::collection::size_Any_MANY__Integer_1_",
                (args, gt, mul, fe) -> new SizeNode(args[0]));
        registry.register("platform::pure::functions::collection::isEmpty_Any_MANY__Boolean_1_",
                (args, gt, mul, fe) -> new IsEmptyNode(args[0]));
        // [0..1] overload — semantics identical (size==0), declared native to
        // skip user-fn dispatch on the 18M+ calls per metamodel_factories compile.
        registry.register("platform::pure::functions::collection::isEmpty_Any_$0_1$__Boolean_1_",
                (args, gt, mul, fe) -> new IsEmptyNode(args[0]));
        registry.register("platform::pure::functions::collection::isNotEmpty_Any_MANY__Boolean_1_",
                (args, gt, mul, fe) -> new IsNotEmptyNode(args[0]));
        registry.register("platform::pure::functions::collection::isNotEmpty_Any_$0_1$__Boolean_1_",
                (args, gt, mul, fe) -> new IsNotEmptyNode(args[0]));
        registry.register("platform::pure::functions::collection::firstNonEmpty_Function_MANY__T_MANY_",
                (args, gt, mul, fe) -> new FirstNonEmptyNode(args[0]));
        registry.register("platform::pure::functions::lang::toOne_T_MANY__T_1_",
                (args, gt, mul, fe) -> new ToOneNode(args[0]));
        registry.register("platform::pure::functions::lang::toOne_T_MANY__String_1__T_1_",
                (args, gt, mul, fe) -> new ToOneWithMessageNode(args[0], args[1]));
        registry.register("platform::pure::functions::lang::toOneMany_T_MANY__T_$1_MANY$_",
                (args, gt, mul, fe) -> new ToOneManyNode(args[0]));
        registry.register("platform::pure::functions::lang::toOneMany_T_MANY__String_1__T_$1_MANY$_",
                (args, gt, mul, fe) -> new ToOneManyNode(args[0], args[1]));
        registry.register("platform::pure::functions::collection::at_T_MANY__Integer_1__T_1_",
                (args, gt, mul, fe) -> new AtNode(args[0], args[1]));
        registry.register("platform::pure::functions::collection::head_T_MANY__T_$0_1$_",
                (args, gt, mul, fe) -> new HeadNode(args[0], gt, mul));
        registry.register("platform::pure::functions::collection::last_T_MANY__T_$0_1$_",
                (args, gt, mul, fe) -> new LastNode(args[0], gt, mul));
        registry.register("platform::pure::functions::collection::concatenate_T_MANY__T_MANY__T_MANY_",
                (args, gt, mul, fe) -> new ConcatenateNode(args[0], args[1]));
        registry.register("platform::pure::functions::collection::init_T_MANY__T_MANY_",
                (args, gt, mul, fe) -> new InitNode(args[0]));
        registry.register("platform::pure::functions::collection::tail_T_MANY__T_MANY_",
                (args, gt, mul, fe) -> new TailNode(args[0]));
        registry.register("platform::pure::functions::collection::take_T_MANY__Integer_1__T_MANY_",
                (args, gt, mul, fe) -> new TakeNode(args[0], args[1]));
        registry.register("platform::pure::functions::collection::drop_T_MANY__Integer_1__T_MANY_",
                (args, gt, mul, fe) -> new DropNode(args[0], args[1]));
        registry.register("platform::pure::functions::collection::slice_T_MANY__Integer_1__Integer_1__T_MANY_",
                (args, gt, mul, fe) -> new SliceNode(args[0], args[1], args[2]));
        registry.register("platform::pure::functions::collection::reverse_T_m__T_m_",
                (args, gt, mul, fe) -> new ReverseNode(args[0]));
        registry.register("platform::pure::functions::collection::integerRange_Integer_1__Integer_1__Integer_1__Integer_MANY_",
                (args, gt, mul, fe) -> new RangeNode(args[0], args[1], args[2], gt));

        // add — append and insert-at-index
        registry.register("platform::pure::functions::collection::add_T_MANY__T_1__T_$1_MANY$_",
                (args, gt, mul, fe) -> new AddNode(args[0], args[1], null));
        registry.register("platform::pure::functions::collection::add_T_MANY__Integer_1__T_1__T_$1_MANY$_",
                (args, gt, mul, fe) -> new AddNode(args[0], args[1], args[2]));

        // indexOf (collection)
        registry.register("platform::pure::functions::collection::indexOf_T_MANY__T_1__Integer_1_",
                (args, gt, mul, fe) -> new IndexOfCollectionNode(args[0], args[1]));

        // removeAll — set difference
        registry.register("platform::pure::functions::collection::removeAll_T_MANY__T_MANY__T_MANY_",
                (args, gt, mul, fe) -> new RemoveAllNode(args[0], args[1]));

        // zip — pair two collections
        registry.register("platform::pure::functions::collection::zip_T_MANY__U_MANY__Pair_MANY_",
                (args, gt, mul, fe) -> new ZipNode(args[0], args[1]));

        // Lambda-driven natives
        registry.register("platform::pure::functions::collection::map_T_MANY__Function_1__V_MANY_",
                (args, gt, mul, fe) -> new MapNode(args[0], args[1], false));
        registry.register("platform::pure::functions::collection::map_T_m__Function_1__V_m_",
                (args, gt, mul, fe) -> new MapNode(args[0], args[1], true));
        registry.register("platform::pure::functions::collection::map_T_$0_1$__Function_1__V_$0_1$_",
                (args, gt, mul, fe) -> new MapOptionalNode(args[0], args[1]));
        registry.register("platform::pure::functions::collection::filter_T_MANY__Function_1__T_MANY_",
                (args, gt, mul, fe) -> new FilterNode(args[0], args[1]));
        registry.register("platform::pure::functions::collection::fold_T_MANY__Function_1__V_MANY__V_MANY_",
                (args, gt, mul, fe) -> new FoldNode(args[0], args[1], args[2]));
        registry.register("platform::pure::functions::collection::fold_T_MANY__Function_1__V_1__V_1_",
                (args, gt, mul, fe) -> new FoldNode(args[0], args[1], args[2]));
        registry.register("platform::pure::functions::collection::exists_T_MANY__Function_1__Boolean_1_",
                (args, gt, mul, fe) -> new ExistsNode(args[0], args[1]));
        registry.register("platform::pure::functions::collection::contains_Any_MANY__Any_1__Boolean_1_",
                (args, gt, mul, fe) -> new ContainsNode(args[0], args[1]));
        registry.register("platform::pure::functions::collection::forAll_T_MANY__Function_1__Boolean_1_",
                (args, gt, mul, fe) -> new ForAllNode(args[0], args[1]));
        registry.register("platform::pure::functions::collection::find_T_MANY__Function_1__T_$0_1$_",
                (args, gt, mul, fe) -> new FindNode(args[0], args[1]));

        // sort — with optional key/comparator lambdas
        registry.register("platform::pure::functions::collection::sort_T_m__Function_$0_1$__Function_$0_1$__T_m_",
                (args, gt, mul, fe) -> new SortNode(args[0], args[1], args[2]));

        // removeDuplicates — with optional key/equality functions
        registry.register("platform::pure::functions::collection::removeDuplicates_T_MANY__Function_$0_1$__Function_$0_1$__T_MANY_",
                (args, gt, mul, fe) -> new RemoveDuplicatesNode(args[0], args[1], args[2]));

        // groupBy — group by key function
        registry.register("platform::pure::functions::collection::groupBy_X_MANY__Function_1__Map_1_",
                (args, gt, mul, fe) -> new GroupByNode(args[0], args[1]));

        // ===== Map API =====
        registry.register("platform::pure::functions::collection::newMap_Pair_MANY__Map_1_",
                (args, gt, mul, fe) -> new NewMapNode("newMap_Pair_MANY__Map_1_", args[0], null));
        // A Pure map is immutable: replaceAll is a new map of the pairs, getIfAbsentPutWithKey stores nothing,
        // and a map keeps no statistics.
        registry.register("platform::pure::functions::collection::replaceAll_Map_1__Pair_MANY__Map_1_",
                (args, gt, mul, fe) -> new NewMapNode("replaceAll_Map_1__Pair_MANY__Map_1_", args[1], null));
        registry.register("platform::pure::functions::collection::getIfAbsentPutWithKey_Map_1__U_1__Function_1__V_$0_1$_",
                (args, gt, mul, fe) -> new MapGetIfAbsentPutWithKeyNode(args[0], args[1], args[2]));
        registry.register("platform::pure::functions::collection::getMapStats_Map_1__MapStats_$0_1$_",
                (args, gt, mul, fe) -> new MapStatsNode(args[0]));
        registry.register("platform::pure::functions::collection::newMap_Pair_MANY__Property_MANY__Map_1_",
                (args, gt, mul, fe) -> new NewMapNode("newMap_Pair_MANY__Property_MANY__Map_1_", args[0], args[1]));
        registry.register("platform::pure::functions::collection::put_Map_1__U_1__V_1__Map_1_",
                (args, gt, mul, fe) -> new MapPutNode(args[0], args[1], args[2]));
        registry.register("platform::pure::functions::collection::remove_Map_1__U_1__Map_1_",
                (args, gt, mul, fe) -> new MapRemoveNode(args[0], args[1]));
        registry.register("platform::pure::functions::collection::get_Map_1__U_1__V_$0_1$_",
                (args, gt, mul, fe) -> new MapGetNode(args[0], args[1]));
        registry.register("platform::pure::functions::collection::keys_Map_1__U_MANY_",
                (args, gt, mul, fe) -> new MapKeysNode(args[0]));
        registry.register("platform::pure::functions::collection::values_Map_1__V_MANY_",
                (args, gt, mul, fe) -> new MapValuesNode(args[0]));
        registry.register("platform::pure::functions::collection::keyValues_Map_1__Pair_MANY_",
                (args, gt, mul, fe) -> new MapKeyValuesNode(args[0]));
        registry.register("platform::pure::functions::collection::putAll_Map_1__Pair_MANY__Map_1_",
                (args, gt, mul, fe) -> new PutAllNode("putAll_Map_1__Pair_MANY__Map_1_", args[0], args[1]));
        registry.register("platform::pure::functions::collection::putAll_Map_1__Map_1__Map_1_",
                (args, gt, mul, fe) -> new PutAllNode("putAll_Map_1__Map_1__Map_1_", args[0], args[1]));
    }
}
