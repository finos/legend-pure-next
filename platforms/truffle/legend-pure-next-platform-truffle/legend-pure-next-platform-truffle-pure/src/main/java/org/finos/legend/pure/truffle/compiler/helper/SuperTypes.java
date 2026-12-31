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

package org.finos.legend.pure.truffle.compiler.helper;

import org.eclipse.collections.api.block.function.Function;
import org.eclipse.collections.api.factory.Lists;
import org.eclipse.collections.api.list.MutableList;

/**
 * The order the super types of a type are looked at in, the one the compiler has (C3). Types are compared by identity: the
 * equality of a type walks its structure.
 */
public final class SuperTypes
{
    private SuperTypes()
    {
        // static utility
    }

    /** `type` and its super types, the nearest first; `parentsOf` gives the direct ones, in the order they are written. */
    @com.oracle.truffle.api.CompilerDirectives.TruffleBoundary
    public static MutableList<Object> linearize(Object type, Function<Object, MutableList<Object>> parentsOf)
    {
        MutableList<Object> parents = parentsOf.valueOf(type);
        MutableList<Object> result = Lists.mutable.with(type);
        MutableList<MutableList<Object>> orders = parents.collect(parent -> linearize(parent, parentsOf));
        if (parents.size() < 2)
        {
            return orders.isEmpty() ? result : result.withAll(orders.getFirst());
        }
        MutableList<MutableList<Object>> left = orders.with(parents);
        while (left.notEmpty())
        {
            MutableList<MutableList<Object>> current = left;
            // The first no other order has further on; orders which contradict each other are refused by the compiler
            Object next = current.collect(MutableList::getFirst)
                    .detectIfNone(head -> current.noneSatisfy(order -> order.drop(1).anySatisfy(t -> t == head)), () -> current.getFirst().getFirst());
            result.add(next);
            left = current.collect(order -> order.reject(t -> t == next)).select(MutableList::notEmpty);
        }
        return result;
    }
}
