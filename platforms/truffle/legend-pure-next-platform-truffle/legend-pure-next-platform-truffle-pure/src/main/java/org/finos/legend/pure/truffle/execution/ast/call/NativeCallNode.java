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
import com.oracle.truffle.api.CompilerDirectives.TruffleBoundary;
import com.oracle.truffle.api.TruffleStackTrace;
import com.oracle.truffle.api.TruffleStackTraceElement;
import com.oracle.truffle.api.exception.AbstractTruffleException;
import com.oracle.truffle.api.frame.VirtualFrame;
import com.oracle.truffle.api.nodes.ControlFlowException;
import com.oracle.truffle.api.nodes.NodeInfo;
import org.finos.legend.pure.truffle.execution.ast.PureException;
import org.finos.legend.pure.truffle.execution.ast.PureNode;

import java.util.List;

/**
 * The call of a native. A Java exception the native lets through ({@code Long.parseLong}'s, say) says nothing of
 * where it was raised, and its frame would be placed at the start of the function making the call: it is raised again
 * as a {@link PureException} placed at the call. This one place does it for every native.
 */
@NodeInfo(shortName = "nativeCall")
public final class NativeCallNode extends PureNode
{
    @Child
    private PureNode call;

    public NativeCallNode(PureNode call)
    {
        this.call = call;
    }

    @Override
    public Object executeGeneric(VirtualFrame frame)
    {
        try
        {
            return call.executeGeneric(frame);
        }
        catch (RuntimeException e)
        {
            // Not compiled: an exception ends the run or a test, and each call would carry the code for it.
            CompilerDirectives.transferToInterpreter();
            throw placed(e);
        }
    }

    @Override
    public boolean executeBoolean(VirtualFrame frame)
    {
        try
        {
            return call.executeBoolean(frame);
        }
        catch (RuntimeException e)
        {
            // Not compiled: an exception ends the run or a test, and each call would carry the code for it.
            CompilerDirectives.transferToInterpreter();
            throw placed(e);
        }
    }

    @Override
    public long executeLong(VirtualFrame frame)
    {
        try
        {
            return call.executeLong(frame);
        }
        catch (RuntimeException e)
        {
            // Not compiled: an exception ends the run or a test, and each call would carry the code for it.
            CompilerDirectives.transferToInterpreter();
            throw placed(e);
        }
    }

    @Override
    public double executeDouble(VirtualFrame frame)
    {
        try
        {
            return call.executeDouble(frame);
        }
        catch (RuntimeException e)
        {
            // Not compiled: an exception ends the run or a test, and each call would carry the code for it.
            CompilerDirectives.transferToInterpreter();
            throw placed(e);
        }
    }

    /**
     * An exception that came through a function the native called (the lambda of a {@code map}) has the frames of that
     * function: it is left as it is, as another one would start at this call.
     */
    @TruffleBoundary
    private RuntimeException placed(RuntimeException e)
    {
        if (e instanceof AbstractTruffleException || e instanceof ControlFlowException)
        {
            return e;
        }
        List<TruffleStackTraceElement> frames = TruffleStackTrace.getStackTrace(e);
        boolean raisedHere = frames == null || frames.isEmpty() || frames.get(0).getTarget() == getRootNode().getCallTarget();
        return raisedHere ? new PureException(e.getMessage() == null ? e.toString() : e.getMessage(), e, this) : e;
    }
}
