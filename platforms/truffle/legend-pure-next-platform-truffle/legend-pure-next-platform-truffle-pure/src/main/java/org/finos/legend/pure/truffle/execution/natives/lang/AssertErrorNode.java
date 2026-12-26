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

package org.finos.legend.pure.truffle.execution.natives.lang;

import com.oracle.truffle.api.frame.VirtualFrame;
import com.oracle.truffle.api.nodes.NodeInfo;
import org.finos.legend.pure.truffle.execution.ast.PureException;
import org.finos.legend.pure.truffle.execution.ast.PureNode;
import org.finos.legend.pure.truffle.execution.ast.call.RawLambdaCallNode;
import org.finos.legend.pure.truffle.execution.natives.string.StringHelper;
import org.finos.legend.pure.truffle.execution.types.RawClosure;

/**
 * {@code assertError(Function<{->Any[*]}>[1], String[1], Integer[0..1], Integer[0..1]) : Boolean[1]}
 * -- asserts that the function throws an error containing the expected message.
 */
@NodeInfo(shortName = "assertError")
public final class AssertErrorNode extends PureNode
{
    private static final String SIG = "assertError_Function_1__String_1__Integer_$0_1$__Integer_$0_1$__Boolean_1_";

    @Child
    private PureNode fnArg;

    @Child
    private PureNode msgArg;

    @Child
    private PureNode lineArg;

    @Child
    private PureNode colArg;

    @Child
    private RawLambdaCallNode bodyCallNode = new RawLambdaCallNode();

    public AssertErrorNode(PureNode fnArg, PureNode msgArg, PureNode lineArg, PureNode colArg)
    {
        this.fnArg = fnArg;
        this.msgArg = msgArg;
        this.lineArg = lineArg;
        this.colArg = colArg;
    }

    @Override
    public Object executeGeneric(VirtualFrame frame)
    {
        Object fn = fnArg.executeGeneric(frame);
        String expectedMessage = StringHelper.asString(msgArg.executeGeneric(frame), SIG);
        Object line = lineArg == null ? null : lineArg.executeGeneric(frame);
        Object column = colArg == null ? null : colArg.executeGeneric(frame);
        return doAssertError(fn, expectedMessage, line, column);
    }

    @com.oracle.truffle.api.CompilerDirectives.TruffleBoundary
    private boolean doAssertError(Object rawFn, String expectedMessage, Object line, Object column)
    {
        Object fn = rawFn;
        try
        {
            // Execute the zero-arg function
            if (fn instanceof RawClosure rc)
            {
                bodyCallNode.call(rc);
            }
            else if (org.finos.legend.pure.truffle.compiler.helper._Any.pureTypeIs(fn,
                    "platform::pure::metamodel::function::LambdaFunction"))
            {
                // RawClosure accepts Object lambda — handles both typed
                // LambdaFunction (XPDBHelper) and PureDynamicObject post-flip.
                RawClosure closure = new RawClosure(fn, new Object[0], new String[0], null);
                bodyCallNode.call(closure);
            }
            else
            {
                throw new RuntimeException("assertError: argument is not a function");
            }
        }
        catch (Exception e)
        {
            // Bootstrap (Java direct) embeds the Pure stack trace into the
            // exception message via bootstrap NativeRegistry's wrap; Truffle stores it
            // in the polyglot frames instead. Append the formatted Pure stack
            // to actualMessage so cross-engine assertError tests can match
            // against the full `error\nPure stack trace:...` body on both
            // backends.
            String actualMessage = e.getMessage() != null ? e.getMessage() : "";
            if (!actualMessage.contains("\nPure stack trace:"))
            {
                String pureStack = org.finos.legend.pure.truffle.execution.PureStackFormatter.format(e, this);
                if (!pureStack.isEmpty())
                {
                    actualMessage = actualMessage + pureStack;
                }
            }
            if (!actualMessage.contains(expectedMessage))
            {
                throw new PureException.AssertionError(
                        "Expected error message containing: '" + expectedMessage
                                + "' but got: '" + actualMessage + "'", this);
            }
            String misplaced = notRaisedAt(actualMessage, position(line), position(column));
            if (misplaced != null)
            {
                throw new PureException.AssertionError(misplaced, this);
            }
            return true;
        }
        // Outside the try: this failure is not the error the function was expected to raise.
        // Pass `this` (the AssertErrorNode) as the location: it carries the Pure source section attached at
        // AST-build time via PureSourceHelper.withSource, so the throwing frame's `frame.getLocation()` returns
        // this node and stack-trace rendering can show the call site.
        throw new PureException.AssertionError("Expected error with message containing: '"
                + expectedMessage + "' but no error was thrown", this);
    }

    /** The position of the first frame of a trace, {@code (<file>:<line>c<column>)}. */
    private static final java.util.regex.Pattern RAISED_AT = java.util.regex.Pattern.compile("\\nPure stack trace:\\n    at [^\\n]*:(\\d+)c(\\d+)\\)(?:\\n|$)");

    /** Why an error, given as its message and trace, was not raised at this line and column (each null for any); null when it was. */
    private static String notRaisedAt(String error, Long line, Long column)
    {
        if (line == null && column == null)
        {
            return null;
        }
        java.util.regex.Matcher at = RAISED_AT.matcher(error);
        boolean found = at.find();
        return found && (line == null || line == Long.parseLong(at.group(1))) && (column == null || column == Long.parseLong(at.group(2))) ? null
                : "Expected the error at line " + (line == null ? "any" : line) + " column " + (column == null ? "any" : column) + " but got: '" + error + "'";
    }

    /** A line or column given as an Integer[0..1]. */
    private static Long position(Object value)
    {
        Object single = value instanceof org.finos.legend.pure.truffle.execution.types.PureSequence many ? many.isEmpty() ? null : many.getBoxed(0) : value;
        return single instanceof Number number ? Long.valueOf(number.longValue()) : null;
    }
}
