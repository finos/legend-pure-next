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

package org.finos.legend.pure.truffle.execution.natives.relation;

import com.oracle.truffle.api.CompilerDirectives;
import com.oracle.truffle.api.frame.VirtualFrame;
import com.oracle.truffle.api.nodes.NodeInfo;
import org.finos.legend.pure.truffle.compiler.helper._Any;
import org.finos.legend.pure.truffle.compiler.module.PureClassRegistry;
import org.finos.legend.pure.truffle.execution.PureASTBuilder;
import org.finos.legend.pure.truffle.execution.ast.PureNode;
import org.finos.legend.pure.truffle.execution.ast.call.RawUserFunctionCallNode;

/**
 * {@code eval(ColSpec<(?:Z)⊆T>[1], T[1]) : Z[0..1]}: as {@code $row.name}, a call of the Pure
 * {@code columnValue($row, 'name')}, with the name the column has.
 */
@NodeInfo(shortName = "columnEval")
public final class ColumnEvalNode extends PureNode
{
    @Child
    private PureNode col;

    @Child
    private PureNode row;

    @Child
    private RawUserFunctionCallNode call;

    public ColumnEvalNode(PureNode col, PureNode row)
    {
        this.col = col;
        this.row = row;
    }

    @Override
    public Object executeGeneric(VirtualFrame frame)
    {
        if (call == null)
        {
            CompilerDirectives.transferToInterpreterAndInvalidate();
            call = insert(new RawUserFunctionCallNode(getResolver().getElement(PureASTBuilder.COLUMN_VALUE),
                    new PureNode[]{row, new ColumnNameNode(col)}));
        }
        return call.executeGeneric(frame);
    }

    private static final class ColumnNameNode extends PureNode
    {
        private static final int SLOT_NAME = PureClassRegistry.globalSlot("name");

        @Child
        private PureNode col;

        private ColumnNameNode(PureNode col)
        {
            this.col = col;
        }

        @Override
        public Object executeGeneric(VirtualFrame frame)
        {
            return _Any.readBySlot(col.executeGeneric(frame), SLOT_NAME);
        }
    }
}
