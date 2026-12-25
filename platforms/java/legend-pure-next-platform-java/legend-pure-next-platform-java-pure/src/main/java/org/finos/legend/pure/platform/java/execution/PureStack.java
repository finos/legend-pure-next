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

package org.finos.legend.pure.platform.java.execution;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The Pure call stack behind a host exception, read back off the Java stack.
 *
 * <p>Translated code keeps the Pure path in the class name (the inverse of
 * {@link Execute#className}), so the FUNCTION of each frame costs nothing to
 * recover. The POSITION comes from a table the translator emits beside each
 * generated class — {@code Foo.java.pos}, mapping a generated Java line to the
 * Pure position the code on it came from — because a {@link StackTraceElement}
 * carries a line and no column, and one Pure expression is emitted as a nested
 * Java expression spanning several lines. A frame whose class has no table (a
 * function translated at run time, which is compiled in memory and has nowhere
 * to put one) is rendered unpositioned.</p>
 *
 * <p>Used at the same boundary the other hosts use — the {@code assertError}
 * catch — never at the throw site.</p>
 */
public final class PureStack
{
    /** Where the translator roots generated element classes (see Execute.className). */
    private static final String GENERATED_PREFIX = "org.finos.legend.pure.m3.";

    /**
     * Position tables by class name, parsed on first use. A miss is cached as an
     * empty map: a class without a table is the normal case for anything compiled
     * at run time, and it must not re-read the classpath on every frame.
     */
    private static final Map<String, Map<Integer, List<Position>>> TABLES = new ConcurrentHashMap<>();

    /** One marker of a table row: a Pure position, and how many lambda bodies its code sits in. */
    private record Position(String at, int lambdaDepth)
    {
    }

    private PureStack()
    {
    }

    /**
     * {@code t}'s message with its Pure stack trace appended, or the bare
     * message when no Pure frame is recognisable. Never null.
     */
    public static String describe(Throwable t)
    {
        String message = t == null || t.getMessage() == null ? "" : t.getMessage();
        List<String> frames = frames(t);
        if (frames.isEmpty())
        {
            return message;
        }
        StringBuilder text = new StringBuilder(message).append("\nPure stack trace:");
        for (String frame : frames)
        {
            text.append("\n    at ").append(frame);
        }
        return text.toString();
    }

    /**
     * The Pure functions on {@code t}'s stack, innermost first. Empty when none
     * are recognisable — a host-only failure, which is reported as-is.
     */
    public static org.eclipse.collections.api.list.MutableList<String> frames(Throwable t)
    {
        List<String> frames = new ArrayList<>();
        if (t == null)
        {
            return org.finos.legend.pure.platform.java.runtime.PureCollections.mutable(frames);
        }
        // The frames that matter are where the error arose, not where it was
        // rewrapped — the same innermost-cause walk Truffle's formatter does.
        Throwable inner = t;
        while (inner.getCause() != null && inner.getCause() != inner)
        {
            inner = inner.getCause();
        }
        for (StackTraceElement element : inner.getStackTrace())
        {
            String frame = pureFrame(element);
            // A single Pure call can leave several host frames (a bridge method,
            // a lambda body and its enclosing function), so collapse repeats.
            if (frame != null && (frames.isEmpty() || !frames.get(frames.size() - 1).equals(frame)))
            {
                frames.add(frame);
            }
        }
        return org.finos.legend.pure.platform.java.runtime.PureCollections.mutable(frames);
    }

    /** The Pure function a host frame belongs to, or null when it is not one. */
    private static String pureFrame(StackTraceElement element)
    {
        String className = element.getClassName();
        if (!className.startsWith(GENERATED_PREFIX))
        {
            return null;
        }
        int lastDot = className.lastIndexOf('.');
        String simpleName = className.substring(lastDot + 1);
        int nested = simpleName.indexOf('$');
        String outer = nested < 0 ? simpleName : simpleName.substring(0, nested);
        // The functions of a file are the methods of ONE class, named `_<file>`: the function is the method. A
        // function with a class of its own (a native) is told from the generated classes and interfaces of Pure
        // TYPES, whose property accessors would otherwise bury the call stack, by its mangled signature: its
        // parameter and return parts are always separated by `__`.
        boolean ofAFile = outer.startsWith("_");
        if (!ofAFile && !outer.contains("__"))
        {
            return null;
        }
        String function = ofAFile ? functionName(methodOfFunction(element.getMethodName())) : functionName(outer);
        String path = className.substring(GENERATED_PREFIX.length(), lastDot + 1).replace(".", "::") + function;
        // A lambda frame is named just `lambda`, as the other three hosts name it:
        // the enclosing function is the frame below it, so repeating it here would
        // diverge from the text they all emit.
        // A lambda body is a Java lambda's method, or a method of the class nested in the function's for a lambda
        // that is a value (PureLambdaValue): the translator nests nothing else in a function's class.
        boolean lambda = element.getMethodName().startsWith("lambda$") || nested >= 0;
        String named = lambda ? "lambda" : path;
        String position = positionOf(className.substring(0, lastDot + 1) + outer, element.getLineNumber(), lambda);
        return position == null ? named : named + " (" + position + ")";
    }

    /**
     * The Pure position the given line of a generated class came from, as
     * {@code file.pure:61c7}, or null when it is not recorded.
     */
    private static String positionOf(String className, int javaLine, boolean inLambda)
    {
        // A line can hold a call taking a lambda and that lambda's body: a lambda's frame takes the deepest marker,
        // a method's the outermost (the first, left to right).
        List<Position> positions = TABLES.computeIfAbsent(className, PureStack::readTable).get(javaLine);
        if (positions == null || positions.isEmpty())
        {
            return null;
        }
        // maxBy and minBy keep the first of equals: left to right on the line
        String raw = (inLambda
                ? org.eclipse.collections.impl.factory.Lists.adapt(positions).maxBy(Position::lambdaDepth)
                : org.eclipse.collections.impl.factory.Lists.adapt(positions).minBy(Position::lambdaDepth)).at();
        // The table stores `sourceId:line:column`; a frame reads `sourceId:lineCcolumn`.
        // Split from the RIGHT, because a sourceId is a path and may hold a colon.
        int column = raw.lastIndexOf(':');
        return column <= 0 ? raw : raw.substring(0, column) + 'c' + raw.substring(column + 1);
    }

    /** One class's table, empty when it has none. */
    private static Map<Integer, List<Position>> readTable(String className)
    {
        Map<Integer, List<Position>> table = new HashMap<>();
        String resource = '/' + className.replace('.', '/') + ".java.pos";
        try (InputStream in = PureStack.class.getResourceAsStream(resource))
        {
            if (in == null)
            {
                return table;
            }
            BufferedReader lines = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
            for (String line = lines.readLine(); line != null; line = lines.readLine())
            {
                // `<javaLine>\t<position>\t<lambdaDepth>`; a row without a depth is at depth 0
                String[] cells = line.split("\t");
                if (cells.length >= 2)
                {
                    table.computeIfAbsent(Integer.parseInt(cells[0]), k -> new ArrayList<>())
                            .add(new Position(cells[1], cells.length > 2 ? Integer.parseInt(cells[2]) : 0));
                }
            }
        }
        catch (Exception e)
        {
            // A stack trace is a diagnostic: an unreadable or malformed table
            // must never replace the error being reported with its own.
            return table;
        }
        return table;
    }

    /** What the translator adds to a function's method for a shape of call: `_m_one`, `UpdatingInPlace`. */
    private static final java.util.regex.Pattern METHOD_VARIANT = java.util.regex.Pattern.compile("(UpdatingInPlace)?((_[A-Za-z0-9]+)+_one)?$");

    /** The method a function is by itself: {@code foldUpdatingInPlace_m_one} is {@code fold}. */
    private static String methodOfFunction(String methodName)
    {
        return METHOD_VARIANT.matcher(methodName).replaceFirst("");
    }

    /**
     * A mangled class name without its signature:
     * {@code runPCTTests_String_1__String_1__String_1_} is {@code runPCTTests}.
     * The signature begins at the first `_` that introduces a type — either the
     * `__` before a no-parameter function's return type, or `_` then the type's
     * capital. A Pure function whose own name contained `_` followed by a capital
     * would be cut short; none does today, and a wrong name is a cosmetic fault
     * in a diagnostic, not a behavioural one.
     */
    private static String functionName(String simpleName)
    {
        for (int i = 0; i + 1 < simpleName.length(); i++)
        {
            char next = simpleName.charAt(i + 1);
            if (simpleName.charAt(i) == '_' && (next == '_' || Character.isUpperCase(next)))
            {
                return simpleName.substring(0, i);
            }
        }
        return simpleName;
    }
}
