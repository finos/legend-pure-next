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
import org.finos.legend.pure.truffle.execution.ast.PureNode;
import org.finos.legend.pure.truffle.execution.natives.string.StringHelper;
import org.finos.legend.pure.truffle.compiler.module.MetadataAccess;
import org.finos.legend.pure.truffle.compiler.module.ModuleRegistry;
import org.finos.legend.pure.truffle.execution.types.ObjectSequence;
import org.finos.legend.pure.truffle.execution.types.PureSequence;

import java.util.List;

/**
 * {@code findFunctionsByName(name:String[1]) : PackageableFunction<Any>[*]}: the functions of that short name, whatever
 * the number of their parameters, from the registry's function index.
 */
@NodeInfo(shortName = "findFunctionsByName")
public final class FindFunctionsByNameNode extends PureNode
{
    private static final String SIG = "findFunctionsByName_String_1__PackageableFunction_MANY_";

    @Child
    private PureNode nameNode;

    public FindFunctionsByNameNode(PureNode nameNode)
    {
        this.nameNode = nameNode;
    }

    @Override
    public Object executeGeneric(VirtualFrame frame)
    {
        return findFunctions(StringHelper.asString(nameNode.executeGeneric(frame), SIG), getResolver());
    }

    @TruffleBoundary
    private static Object findFunctions(String name, MetadataAccess resolver)
    {
        if (!(resolver instanceof ModuleRegistry registry))
        {
            throw new IllegalStateException("findFunctionsByName requires a ModuleRegistry resolver, got " + (resolver == null ? "null" : resolver.getClass().getName()));
        }
        List<Object> matches = registry.functionsByName(name);
        return matches.isEmpty() ? PureSequence.EMPTY : new ObjectSequence(matches.toArray());
    }
}
