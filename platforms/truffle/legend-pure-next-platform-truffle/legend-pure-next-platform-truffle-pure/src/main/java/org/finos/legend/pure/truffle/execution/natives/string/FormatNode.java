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

package org.finos.legend.pure.truffle.execution.natives.string;

import com.oracle.truffle.api.frame.VirtualFrame;
import com.oracle.truffle.api.nodes.NodeInfo;
import org.finos.legend.pure.truffle.execution.ast.PureNode;
import org.finos.legend.pure.truffle.execution.natives.collection.CollectionHelper;
import org.finos.legend.pure.truffle.execution.types.PureDate;

/**
 * {@code format(String[1], Any[*]) : String[1]} -- printf-style formatting
 * with Pure format specifiers (%s, %d, %r, %f, %t, etc.).
 */
@NodeInfo(shortName = "format")
public final class FormatNode extends PureNode
{
    @Child
    private PureNode formatArg;

    @Child
    private PureNode argsArg;

    private final Object genericType;
    private final Object multiplicity;

    public FormatNode(PureNode formatArg, PureNode argsArg, Object genericType, Object multiplicity)
    {
        this.formatArg = formatArg;
        this.argsArg = argsArg;
        this.genericType = genericType;
        this.multiplicity = multiplicity;
    }

    @Override
    public Object executeGeneric(VirtualFrame frame)
    {
        Object fmt = formatArg.executeGeneric(frame);
        Object args = argsArg.executeGeneric(frame);
        return doFormat(fmt, args);
    }

    @com.oracle.truffle.api.CompilerDirectives.TruffleBoundary
    private static String doFormat(Object fmt, Object args)
    {
        String formatStr = StringHelper.asString(fmt, "format");
        int sz = CollectionHelper.size(args);
        Object[] rawArgs = new Object[sz];
        for (int i = 0; i < sz; i++)
        {
            Object item = CollectionHelper.at(args, i);
            rawArgs[i] = item;
            if (rawArgs[i] == null)
            {
                rawArgs[i] = "";
            }
        }
        return formatted(formatStr, java.util.Arrays.asList(rawArgs));
    }

    /**
     * The text with each of its formats replaced by the next value: {@code %s} its toString, {@code %r} its
     * representation, {@code %d} and {@code %05d} an integer, {@code %f} and {@code %.2f} a float, {@code %t} and
     * {@code %t{pattern}} a date, {@code %%} the character itself.
     */
    private static String formatted(String format, java.util.List<Object> args)
    {
        StringBuilder result = new StringBuilder();
        int used = 0;
        int i = 0;
        int at = format.indexOf('%');
        while (at >= 0 && at < format.length() - 1)
        {
            result.append(format, i, at);
            if (format.charAt(at + 1) == '%')
            {
                result.append('%');
                i = at + 2;
            }
            else
            {
                i = endOfFormat(format, at + 1);
                if (i < 0)
                {
                    throw new IllegalArgumentException("%" + format.charAt(at + 1) + " is not a format, in \"" + format + "\"");
                }
                if (used >= args.size())
                {
                    throw new IllegalArgumentException("Too few arguments passed to format function. Format expression \"" + format + "\", number of arguments [" + args.size() + "]");
                }
                result.append(formattedValue(format.substring(at + 1, i), args.get(used++)));
            }
            at = format.indexOf('%', i);
        }
        return result.append(format, i, format.length()).toString();
    }

    /** Where the format starting at `from`, after its `%`, ends; -1 when there is none. */
    private static int endOfFormat(String format, int from)
    {
        char kind = format.charAt(from);
        if (kind == 't')
        {
            int close = format.startsWith("{", from + 1) ? format.indexOf('}', from + 2) : -1;
            return close >= 0 ? close + 1 : from + 1;
        }
        if (kind != '.' && kind != '0')
        {
            return "srdf".indexOf(kind) >= 0 ? from + 1 : -1;
        }
        int end = from + 1;
        while (end < format.length() && format.charAt(end) >= '0' && format.charAt(end) <= '9')
        {
            end++;
        }
        return end > from + 1 && format.startsWith(kind == '.' ? "f" : "d", end) ? end + 1 : -1;
    }

    private static String formattedValue(String format, Object arg)
    {
        switch (format.charAt(0))
        {
            case 's':
                return pureToString(arg);
            case 'r':
                return toRepresentation(arg);
            case 't':
                return format.length() == 1 ? pureToString(arg) : formatDateWithPattern(arg, format.substring(2, format.length() - 1));
            default:
                if (!(arg instanceof Number number))
                {
                    throw new IllegalArgumentException("%" + format + " takes a number, got " + pureToString(arg));
                }
                return format.endsWith("d")
                        ? formattedInteger(number.longValue(), format.length() == 1 ? 0 : Integer.parseInt(format.substring(1, format.length() - 1)))
                        : formattedFloat(number.doubleValue(), format.length() == 1 ? -1 : Integer.parseInt(format.substring(1, format.length() - 1)));
        }
    }

    private static String formattedInteger(long value, int digits)
    {
        String text = Long.toString(value);
        String unsigned = value < 0 ? text.substring(1) : text;
        return (value < 0 ? "-" : "") + "0".repeat(Math.max(0, digits - unsigned.length())) + unsigned;
    }

    /** To so many decimals, a half rounded down; as toString prints it without. */
    private static String formattedFloat(double value, int decimals)
    {
        return decimals < 0 || !Double.isFinite(value)
                ? pureToString(value)
                : java.math.BigDecimal.valueOf(value).setScale(decimals, java.math.RoundingMode.HALF_DOWN).toPlainString();
    }

    @com.oracle.truffle.api.CompilerDirectives.TruffleBoundary
    private static String formatDateWithPattern(Object v, String pattern)
    {
        String dateStr = v instanceof PureDate pd ? pd.dateString() : pureToString(v);
        // Parse the Pure date string and format with the given pattern
        // Handle optional timezone prefix: [EST]pattern, [CET]pattern
        String tz = null;
        String actualPattern = pattern;
        if (actualPattern.startsWith("["))
        {
            int closeIdx = actualPattern.indexOf(']');
            if (closeIdx > 0)
            {
                tz = actualPattern.substring(1, closeIdx);
                actualPattern = actualPattern.substring(closeIdx + 1);
            }
        }
        try
        {
            java.time.temporal.TemporalAccessor parsed;
            if (dateStr.contains("T"))
            {
                // DateTime — parse flexibly
                java.time.format.DateTimeFormatter parser = new java.time.format.DateTimeFormatterBuilder()
                        .appendPattern("yyyy-MM-dd'T'HH:mm:ss")
                        .optionalStart().appendPattern(".SSS").optionalEnd()
                        .optionalStart().appendPattern("XXX").optionalEnd()
                        .parseDefaulting(java.time.temporal.ChronoField.OFFSET_SECONDS, 0)
                        .toFormatter();
                java.time.ZonedDateTime zdt = java.time.ZonedDateTime.parse(dateStr, parser);
                if (tz != null)
                {
                    zdt = zdt.withZoneSameInstant(java.time.ZoneId.of(tz, java.time.ZoneId.SHORT_IDS));
                }
                parsed = zdt;
            }
            else
            {
                // StrictDate
                parsed = java.time.LocalDate.parse(dateStr, java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd"));
            }
            // Convert Pure's "literal" (double quotes) to Java's 'literal' (single quotes)
            String javaPattern = actualPattern.replace('"', '\'');
            return java.time.format.DateTimeFormatter.ofPattern(javaPattern).format(parsed);
        }
        catch (Exception e)
        {
            return dateStr;
        }
    }

    @com.oracle.truffle.api.CompilerDirectives.TruffleBoundary
    private static String pureToString(Object v)
    {
        return ToStringNode.pureToString(v);
    }

    @com.oracle.truffle.api.CompilerDirectives.TruffleBoundary
    private static String toRepresentation(Object v)
    {
        if (v instanceof PureDate pd)
        {
            return "%" + ToStringNode.normalizeDateString(pd.dateString());
        }
        if (v instanceof String s)
        {
            // Date strings get % prefix, not quote wrapping
            if (ToStringNode.isDateString(s))
            {
                return "%" + ToStringNode.normalizeDateString(s);
            }
            return "'" + s.replace("\\", "\\\\").replace("'", "\\'") + "'";
        }
        // Pure-source form for enum values: "<EnumerationPath>.<ValueName>"
        // — toString returns just the value name, but %r renders the
        // qualified form so error messages show enum identity unambiguously.
        String enumPath = ToStringNode.enumQualifiedPath(v);
        if (enumPath != null)
        {
            return enumPath;
        }
        // Date representation: prefix with %
        String str = pureToString(v);
        if (ToStringNode.isDateString(str))
        {
            return "%" + str;
        }
        return str;
    }
}
