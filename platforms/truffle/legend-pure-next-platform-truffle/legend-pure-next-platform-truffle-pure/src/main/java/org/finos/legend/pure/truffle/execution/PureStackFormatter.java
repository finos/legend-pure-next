// Copyright 2026 Goldman Sachs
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

package org.finos.legend.pure.truffle.execution;

import com.oracle.truffle.api.TruffleStackTrace;
import com.oracle.truffle.api.TruffleStackTraceElement;
import com.oracle.truffle.api.nodes.Node;
import com.oracle.truffle.api.nodes.RootNode;
import com.oracle.truffle.api.source.SourceSection;
import org.finos.legend.pure.truffle.execution.ast.InlinesLambdas;

import java.util.List;

/**
 * Renders the Pure-language call stack from a Truffle-side exception.
 *
 * <p>{@code PureException extends AbstractTruffleException} attaches the
 * throwing {@link Node} as the exception's location, and Truffle records
 * polyglot frames as the exception unwinds. Without invoking
 * {@link TruffleStackTrace#getStackTrace}, the JVM's default uncaught-exception
 * handler only prints Java frames — losing the {@code file:line:col} of the
 * Pure call chain that actually produced the error. Centralising the
 * formatting here means every Pure-throws-during-execute path (compile,
 * test runner, …) renders the stack identically.</p>
 */
public final class PureStackFormatter
{
    private PureStackFormatter()
    {
    }

    /**
     * Walk to the innermost cause, ask Truffle for its polyglot stack, and
     * format each frame as {@code "  at <fnName> (<sourceFile>:<line>:<col>)"}.
     * Returns an empty string when the throwable has no recorded Truffle
     * frames (e.g. a plain Java RuntimeException with no Pure context).
     */
    public static String format(Throwable e)
    {
        return format(e, null);
    }

    /** Same as {@link #format(Throwable)}, for an exception {@code catching} caught: see {@link #frames(Throwable, Node)}. */
    public static String format(Throwable e, Node catching)
    {
        java.util.List<String> frames = frames(e, catching);
        if (frames.isEmpty()) return "";
        StringBuilder sb = new StringBuilder("\nPure stack trace:");
        for (String frame : frames)
        {
            sb.append("\n    at ").append(frame);
        }
        return sb.toString();
    }

    /**
     * Same as {@link #format} but returns the frames as a list — one entry
     * per Pure function or lambda, formatted as {@code "<fnName> (<sourceId>:<line>c<col>)"}.
     * Innermost-first. Empty list when no Truffle frames are recorded.
     *
     * <p>Used by {@code tryEval} to populate {@code Error.stack} as
     * {@code String[*]} so callers can iterate frames without re-parsing.</p>
     */
    public static java.util.List<String> frames(Throwable e)
    {
        return frames(e, null);
    }

    /**
     * Same as {@link #frames(Throwable)}, for an exception {@code catching} caught: the frame of the function it is in
     * is still running, so Truffle has no call to place it at. It is placed at {@code catching}.
     */
    public static java.util.List<String> frames(Throwable e, Node catching)
    {
        Throwable inner = e;
        // a PureException knows its place, its cause does not
        while (!(inner instanceof org.finos.legend.pure.truffle.execution.ast.PureException) && inner.getCause() != null && inner.getCause() != inner)
        {
            inner = inner.getCause();
        }
        try
        {
            List<TruffleStackTraceElement> rawFrames = TruffleStackTrace.getStackTrace(inner);
            if (rawFrames == null || rawFrames.isEmpty()) return java.util.List.of();
            java.util.List<String> out = new java.util.ArrayList<>(rawFrames.size());
            RootNode running = catching == null ? null : catching.getRootNode();
            for (TruffleStackTraceElement frame : rawFrames)
            {
                boolean caught = running != null && !out.isEmpty() && frame.getLocation() == null && frame.getTarget().getRootNode() == running;
                addFrame(out, frame, caught ? catching : frame.getLocation());
                running = caught ? null : running;
            }
            return out;
        }
        catch (Exception ignored)
        {
            return java.util.List.of();
        }
    }

    /**
     * The lines of one Truffle frame, innermost first: the function's, after one for each lambda the failure was in
     * whose body runs within it (see {@link InlinesLambdas}).
     */
    private static void addFrame(java.util.List<String> out, TruffleStackTraceElement frame, Node location)
    {
        RootNode rootNode = frame.getTarget().getRootNode();
        // The nearest position from the failure up to the lambda or the function it is written in
        SourceSection section = null;
        for (Node node = location; node != null && node != rootNode; node = node.getParent())
        {
            section = section == null ? node.getSourceSection() : section;
            if (node.getParent() instanceof InlinesLambdas owner && owner.isLambdaBody(node))
            {
                out.add(line("lambda", section));
                section = null;
            }
        }
        String name = rootNode == null || rootNode.getName() == null ? "?" : rootNode.getName();
        // A lambda's RootNode is named `lambda@<sourceId>:<line>:<col>`: the other hosts write `lambda`, and the
        // position says where it is.
        out.add(line(name.startsWith("lambda@") ? "lambda" : name, section == null && rootNode != null ? rootNode.getSourceSection() : section));
    }

    // Column separator `c`: what every host writes, and the IDE's stack-link regex (`at <fn> (<sourceId>:<line>c<col>)`) reads.
    private static String line(String name, SourceSection section)
    {
        return section == null || section.getSource() == null
                ? name
                : name + " (" + section.getSource().getName() + ":" + section.getStartLine() + "c" + section.getStartColumn() + ")";
    }
}
