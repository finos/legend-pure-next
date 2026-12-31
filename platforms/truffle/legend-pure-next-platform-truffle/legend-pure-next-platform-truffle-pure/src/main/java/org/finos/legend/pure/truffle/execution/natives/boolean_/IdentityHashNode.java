// ©2026 JP Morgan Chase & Co. All rights reserved.
//
// Licensed under the Apache License, Version 2.0 (the "License");
// you may not use this file except in compliance with the License.
// You may obtain a copy of the License at
//
//     http://www.apache.org/licenses/LICENSE-2.0
//
// Unless required by applicable law or agreed to in writing, software
// distributed under the License is distributed on an "AS IS" BASIS,
// WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
// See the License for the specific language governing permissions and
// limitations under the License.

package org.finos.legend.pure.truffle.execution.natives.boolean_;

import com.oracle.truffle.api.CompilerDirectives.TruffleBoundary;
import com.oracle.truffle.api.frame.VirtualFrame;
import com.oracle.truffle.api.nodes.NodeInfo;
import org.finos.legend.pure.truffle.compiler.helper._Any;
import org.finos.legend.pure.truffle.compiler.module.PureClassRegistry;
import org.finos.legend.pure.truffle.execution.ast.PureNode;

/**
 * {@code identityHash(Any[1]) : Integer[1]} -- a number equal for the values that {@code is} holds to be the same: a
 * primitive by its value, an enum value by its name, anything else by its identity.
 */
@NodeInfo(shortName = "identityHash")
public final class IdentityHashNode extends PureNode
{
    private static final int SLOT_NAME = PureClassRegistry.globalSlot("name");

    @Child
    private PureNode value;

    public IdentityHashNode(PureNode value)
    {
        this.value = value;
    }

    @Override
    public long executeLong(VirtualFrame frame)
    {
        return hash(value.executeGeneric(frame));
    }

    @Override
    public Object executeGeneric(VirtualFrame frame)
    {
        return executeLong(frame);
    }

    @TruffleBoundary
    private static long hash(Object given)
    {
        Object v = IsNode.normalize(given);
        if (v instanceof Number || v instanceof String || v instanceof Boolean)
        {
            return v.hashCode();
        }
        return _Any.pureTypeIs(v, "platform::pure::metamodel::type::Enum")
                ? _Any.readBySlot(v, SLOT_NAME).hashCode()
                : System.identityHashCode(v);
    }
}
