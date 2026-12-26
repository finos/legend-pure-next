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

package org.finos.legend.pure.platform.java.runtime;

import org.finos.legend.pure.platform.java.compiler.module.pdbModule.PureObject;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeFormatterBuilder;
import java.time.temporal.ChronoField;
import java.time.temporal.Temporal;
import java.time.temporal.TemporalAccessor;
import java.util.List;
import java.util.Map;

/**
 * Pure's {@code format} ({@code %s %d %f %.2f %05d %r %t{pattern}}, {@code %%}) and the {@code toString} /
 * {@code toRepresentation} forms it prints values with.
 */
public final class PureFormat
{
    private static final String PAIR = "platform::pure::functions::collection::Pair";
    private static final String LIST = "platform::pure::functions::collection::List";

    private PureFormat()
    {
    }

    public static String format(String formatStr, Object args)
    {
        List<?> list = asList(args);
        Object[] rawArgs = new Object[list.size()];
        for (int i = 0; i < rawArgs.length; i++)
        {
            rawArgs[i] = list.get(i) == null ? "" : list.get(i);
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
                return str(arg);
            case 'r':
                return repr(arg);
            case 't':
                return format.length() == 1 ? str(arg) : formatDate(arg, format.substring(2, format.length() - 1));
            default:
                if (!(arg instanceof Number number))
                {
                    throw new IllegalArgumentException("%" + format + " takes a number, got " + str(arg));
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
                ? str(value)
                : java.math.BigDecimal.valueOf(value).setScale(decimals, java.math.RoundingMode.HALF_DOWN).toPlainString();
    }

    static Object field(Object o, String name)
    {
        try
        {
            Field f = o.getClass().getField(name);
            f.setAccessible(true);
            return f.get(o);
        }
        catch (ReflectiveOperationException e)
        {
            return null;
        }
    }

    /** A value as {@code toString} prints it. */
    public static String str(Object v)
    {
        if (v == null)
        {
            return "";
        }
        if (v instanceof String)
        {
            return (String) v;
        }
        if (v instanceof Double)
        {
            return doubleString((Double) v);
        }
        if (v instanceof Map.Entry)
        {
            return "<" + str(((Map.Entry<?, ?>) v).getKey()) + ", " + str(((Map.Entry<?, ?>) v).getValue()) + ">";
        }
        if (v instanceof org.finos.legend.pure.platform.java.compiler.module.pdbModule.PureEnumConstant constant)
        {
            return constant.name();
        }
        if (v instanceof Enum)
        {
            return ((Enum<?>) v).name();
        }
        String purePath = v instanceof PureObject ? ((PureObject) v)._purePath() : "";
        if (purePath.equals(PAIR))
        {
            PureObject pair = (PureObject) v;
            return "<" + str(first(pair.__values("first"))) + ", " + str(first(pair.__values("second"))) + ">";
        }
        if (purePath.equals(LIST) || v instanceof List)
        {
            return listString(asList(purePath.equals(LIST) ? ((PureObject) v).__values("values") : v));
        }
        if (v instanceof PureObject)
        {
            PureObject lo = (PureObject) v;
            // A packageable element prints as its name (`STR_Person->toString()`); an instance that merely HAS a
            // name property does not, so the package decides.
            if (!lo.__values("package").isEmpty() && !lo.__values("name").isEmpty())
            {
                return String.valueOf(lo.__values("name").get(0));
            }
        }
        return String.valueOf(v);
    }

    /** A value as {@code toRepresentation} prints it: strings quoted, dates with their `%`, enum values by path. */
    static String repr(Object v)
    {
        if (v instanceof String)
        {
            return "'" + ((String) v).replace("\\", "\\\\").replace("'", "\\'") + "'";
        }
        if (v.getClass().getSimpleName().equals("PureDate") || v instanceof Temporal)
        {
            return "%" + v;
        }
        if (v instanceof org.finos.legend.pure.platform.java.compiler.module.pdbModule.PureEnumConstant constant)
        {
            return constant._purePath() + "." + constant.name();
        }
        if (v instanceof Enum)
        {
            try
            {
                Method m = v.getClass().getMethod("_purePath");
                m.setAccessible(true);
                return m.invoke(v) + "." + ((Enum<?>) v).name();
            }
            catch (ReflectiveOperationException e)
            {
                return ((Enum<?>) v).name();
            }
        }
        return str(v);
    }

    /** {@code %t{pattern}}: a date in a java.time pattern, `[zone]` in front converting a date-time to that zone. */
    static String formatDate(Object v, String pattern)
    {
        String dateStr = str(v);
        String tz = null;
        String actualPattern = pattern;
        if (actualPattern.startsWith("[") && actualPattern.indexOf(']') > 0)
        {
            tz = actualPattern.substring(1, actualPattern.indexOf(']'));
            actualPattern = actualPattern.substring(actualPattern.indexOf(']') + 1);
        }
        try
        {
            TemporalAccessor parsed;
            if (dateStr.contains("T"))
            {
                DateTimeFormatter parser = new DateTimeFormatterBuilder()
                        .appendPattern("yyyy-MM-dd'T'HH:mm:ss")
                        .optionalStart().appendPattern(".SSS").optionalEnd()
                        .optionalStart().appendPattern("XXX").optionalEnd()
                        .parseDefaulting(ChronoField.OFFSET_SECONDS, 0)
                        .toFormatter();
                ZonedDateTime zdt = ZonedDateTime.parse(dateStr, parser);
                parsed = tz == null ? zdt : zdt.withZoneSameInstant(ZoneId.of(tz, ZoneId.SHORT_IDS));
            }
            else
            {
                parsed = LocalDate.parse(dateStr, DateTimeFormatter.ofPattern("yyyy-MM-dd"));
            }
            return DateTimeFormatter.ofPattern(actualPattern.replace('"', '\'')).format(parsed);
        }
        catch (RuntimeException e)
        {
            return dateStr;
        }
    }

    private static String doubleString(double d)
    {
        if (Double.isNaN(d) || Double.isInfinite(d))
        {
            return Double.toString(d);
        }
        String s = new BigDecimal(Double.toString(d)).stripTrailingZeros().toPlainString();
        return s.contains(".") ? s : s + ".0";
    }

    private static String listString(List<?> elements)
    {
        StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < elements.size(); i++)
        {
            if (i > 0)
            {
                sb.append(", ");
            }
            sb.append(str(elements.get(i)));
        }
        return sb.append(']').toString();
    }

    private static List<?> asList(Object v)
    {
        return PureValues.list(v);
    }

    private static Object first(List<?> values)
    {
        return values.isEmpty() ? null : values.get(0);
    }

    private static boolean isDigit(char c)
    {
        return c >= '0' && c <= '9';
    }
}
