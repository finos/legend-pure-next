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

package org.finos.legend.pure.truffle.execution.ast.literal;

import com.oracle.truffle.api.frame.VirtualFrame;
import com.oracle.truffle.api.nodes.ExplodeLoop;
import com.oracle.truffle.api.nodes.NodeInfo;
import com.oracle.truffle.api.profiles.BranchProfile;
import org.finos.legend.pure.truffle.execution.natives.collection.CollectionHelper;
import org.finos.legend.pure.truffle.execution.types.ObjectSequence;
import org.finos.legend.pure.truffle.execution.types.PureSequence;
import org.finos.legend.pure.truffle.execution.ast.PureNode;

/**
 * Evaluates child nodes and produces a raw PureSequence/ObjectSequence
 * (or PureSequence.EMPTY for empty, or a single scalar for size=1). A list holds
 * values, never lists: what each child holds goes in, none, one or several values.
 */
@NodeInfo(shortName = "collection")
public final class RawCollectionNode extends PureNode
{
    @Children
    private PureNode[] children;

    // Whether a value was ever something else than exactly one value.
    private final BranchProfile holdsList = BranchProfile.create();

    public int childCount() { return children.length; }

    public RawCollectionNode(PureNode[] children)
    {
        this.children = children;
    }

    @Override
    public Object executeGeneric(VirtualFrame frame)
    {
        if (children.length == 0)
        {
            return PureSequence.EMPTY;
        }
        if (children.length == 1)
        {
            return children[0].executeGeneric(frame);
        }
        Object[] values = evaluateChildren(frame);
        if (holdsOnlySingleValues(values))
        {
            return new ObjectSequence(values);
        }
        holdsList.enter();
        return flattened(values);
    }

    @ExplodeLoop
    private Object[] evaluateChildren(VirtualFrame frame)
    {
        Object[] values = new Object[children.length];
        for (int i = 0; i < children.length; i++)
        {
            values[i] = children[i].executeGeneric(frame);
        }
        return values;
    }

    @ExplodeLoop
    private boolean holdsOnlySingleValues(Object[] values)
    {
        for (int i = 0; i < children.length; i++)
        {
            if (values[i] == null || values[i] instanceof PureSequence)
            {
                return false;
            }
        }
        return true;
    }

    private static Object flattened(Object[] values)
    {
        int size = 0;
        for (Object value : values)
        {
            size += CollectionHelper.size(value);
        }
        Object[] held = new Object[size];
        int next = 0;
        for (Object value : values)
        {
            int count = CollectionHelper.size(value);
            for (int i = 0; i < count; i++)
            {
                held[next++] = CollectionHelper.at(value, i);
            }
        }
        return size == 0 ? PureSequence.EMPTY : new ObjectSequence(held);
    }
}
