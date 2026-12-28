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

package org.finos.legend.pure.truffle.execution.natives.meta;

import com.oracle.truffle.api.CompilerDirectives.TruffleBoundary;
import com.oracle.truffle.api.frame.VirtualFrame;
import com.oracle.truffle.api.nodes.NodeInfo;
import org.finos.legend.pure.truffle.compiler.module.MetadataAccess;
import org.finos.legend.pure.truffle.execution.ast.PureNode;
import org.finos.legend.pure.truffle.execution.natives.string.StringHelper;
import org.finos.legend.pure.truffle.execution.types.PureSequence;

/**
 * {@code moduleNameOfPath(String[1]) : String[0..1]}: the name of the module holding the element at a path.
 */
@NodeInfo(shortName = "moduleNameOfPath")
public final class ModuleNameOfPathNode extends PureNode
{
    @Child
    private PureNode path;

    public ModuleNameOfPathNode(PureNode path)
    {
        this.path = path;
    }

    @Override
    public Object executeGeneric(VirtualFrame frame)
    {
        return moduleName(StringHelper.asString(path.executeGeneric(frame), "moduleNameOfPath"), getResolver());
    }

    @TruffleBoundary
    private static Object moduleName(String path, MetadataAccess resolver)
    {
        String name = resolver == null ? null : resolver.moduleName(path);
        return name == null ? PureSequence.EMPTY : name;
    }
}
