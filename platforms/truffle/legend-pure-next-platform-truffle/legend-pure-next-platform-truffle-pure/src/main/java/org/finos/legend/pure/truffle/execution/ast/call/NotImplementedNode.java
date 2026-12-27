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

package org.finos.legend.pure.truffle.execution.ast.call;

import com.oracle.truffle.api.CompilerDirectives;
import com.oracle.truffle.api.frame.VirtualFrame;
import org.finos.legend.pure.truffle.execution.PureASTBuilder;
import org.finos.legend.pure.truffle.execution.ast.PureNode;

/** The call of a native Truffle has no node for: it fails when it is made. */
public final class NotImplementedNode extends PureNode
{
    private final String id;

    public NotImplementedNode(String id)
    {
        this.id = id;
    }

    @Override
    public Object executeGeneric(VirtualFrame frame)
    {
        CompilerDirectives.transferToInterpreter();
        throw PureASTBuilder.notImplemented(id);
    }
}
