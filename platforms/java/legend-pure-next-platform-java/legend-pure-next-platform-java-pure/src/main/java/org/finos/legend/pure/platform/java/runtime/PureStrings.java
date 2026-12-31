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

import org.eclipse.collections.impl.list.mutable.FastList;
import org.finos.legend.pure.platform.java.compiler.module.pdbModule.PureObject;

import java.math.BigDecimal;
import java.time.temporal.Temporal;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Pure's string functions translated code calls: {@code toString}, {@code toRepresentation} and {@code print}'s
 * forms of a value (as the JS runtime prints them), {@code chunk}, and the regexp functions.
 */
public final class PureStrings
{
    private PureStrings()
    {
    }

    /** The failure of every native that reads a value from a text it cannot read: the one of parseInteger. */
    static NumberFormatException unreadable(String text)
    {
        return new NumberFormatException("For input string: \"" + text + "\"");
    }

    /** The characters of a text from `start` up to `end`, both within it. */
    public static String substring(String s, long start, long end)
    {
        if (start < 0 || start > end || end > s.length())
        {
            throw new IndexOutOfBoundsException("substring [" + start + ", " + end + ") out of bounds for a String of " + s.length() + " character(s)");
        }
        return s.substring((int) start, (int) end);
    }

    public static String substring(String s, long start)
    {
        return substring(s, start, s.length());
    }

    public static double parseFloat(String text)
    {
        try
        {
            return Double.parseDouble(text.trim());
        }
        catch (NumberFormatException e)
        {
            throw unreadable(text.trim());
        }
    }

    /** A Decimal, with the scale it is written with; the suffix of a literal (d, D) is accepted. */
    public static java.math.BigDecimal parseDecimal(String text)
    {
        try
        {
            return new java.math.BigDecimal(text.trim().replaceFirst("[dD]$", ""));
        }
        catch (NumberFormatException e)
        {
            throw unreadable(text.trim());
        }
    }

    /** {@code toString}: a Float as Pure prints one, a Pair as {@code <first, second>}, an element as its name. */
    public static String toString(Object v)
    {
        String number = numberString(v);
        if (number != null)
        {
            return number;
        }
        if (v instanceof Map.Entry)
        {
            return "<" + ((Map.Entry<?, ?>) v).getKey() + ", " + ((Map.Entry<?, ?>) v).getValue() + ">";
        }
        String name = elementName(v);
        return name != null ? name : String.valueOf(v);
    }

    /**
     * {@code toRepresentation}: Pure literal syntax, as the JS runtime's __toRepresentation — a String
     * single-quoted with \ ' newline tab and CR escaped, a date with its `%`, a Float as Pure prints one.
     */
    public static String toRepresentation(Object v)
    {
        if (v == null)
        {
            return "";
        }
        if (v instanceof String)
        {
            return "'" + ((String) v).replace("\\", "\\\\").replace("'", "\\'").replace("\n", "\\n").replace("\t", "\\t").replace("\r", "\\r") + "'";
        }
        if (v instanceof Temporal || v.getClass().getSimpleName().equals("PureDate"))
        {
            return "%" + v;
        }
        String number = numberString(v);
        return number != null ? number : String.valueOf(v);
    }

    /**
     * {@code print(value)}: written to standard output, and returned. The format follows the JS runtime's
     * __pureFormat: a collection prints one element per line (empty prints nothing), a String prints bare at the
     * top level and quoted when nested, a Float as Pure prints one, and an instance as its class name followed
     * by one indented {@code property: value} line per non-empty property.
     */
    public static String print(Object v)
    {
        return PureOut.write(printed(v, 0));
    }

    private static String printed(Object v, int depth)
    {
        if (v == null)
        {
            return "";
        }
        if (v instanceof List)
        {
            List<String> parts = FastList.newList();
            for (Object e : (List<?>) v)
            {
                parts.add(printed(e, depth));
            }
            return String.join("\n", parts);
        }
        if (v instanceof String)
        {
            return depth == 0 ? (String) v : "'" + v + "'";
        }
        String number = numberString(v);
        if (number != null)
        {
            return number;
        }
        if (v instanceof org.finos.legend.pure.platform.java.compiler.module.pdbModule.PureEnumConstant constant)
        {
            return constant.name();
        }
        if (v instanceof Enum)
        {
            return ((Enum<?>) v).name();
        }
        if (v instanceof PureObject)
        {
            return printedInstance((PureObject) v, depth);
        }
        return String.valueOf(v);
    }

    private static String printedInstance(PureObject lo, int depth)
    {
        String path = lo._purePath();
        StringBuilder sb = new StringBuilder(path.substring(path.lastIndexOf(':') + 1));
        for (String pn : lo._propertyNames())
        {
            List<Object> fvs = pn.equals("classifierGenericType") || pn.equals("elementOverride") ? List.of() : lo.__values(pn);
            if (!fvs.isEmpty())
            {
                Object fv = fvs.size() == 1 ? fvs.get(0) : fvs;
                sb.append('\n').append("  ".repeat(depth + 1)).append(pn).append(": ").append(printed(fv, depth + 1));
            }
        }
        return sb.toString();
    }

    /**
     * A Decimal in plain notation; a Float as Pure prints one, matching the JS runtime's __floatStr: an
     * integral value keeps one fractional digit (134210000.0), an exponent form is expanded to plain notation
     * (0.000000013421, never 1.3421E-8), and NaN / Infinity print as-is (BigDecimal would throw on them).
     * Null for anything else.
     */
    static String numberString(Object v)
    {
        if (v instanceof BigDecimal)
        {
            return ((BigDecimal) v).toPlainString();
        }
        if (!(v instanceof Double))
        {
            return null;
        }
        double d = (Double) v;
        if (Double.isNaN(d) || Double.isInfinite(d))
        {
            return Double.toString(d);
        }
        String s = new BigDecimal(Double.toString(d)).stripTrailingZeros().toPlainString();
        return s.contains(".") ? s : s + ".0";
    }

    /**
     * A packageable element prints as its name: {@code STR_Person->toString()} is 'STR_Person', not the debug
     * form an object prints. The package tells an element apart from an instance that merely has a name.
     */
    private static String elementName(Object v)
    {
        if (v instanceof PureObject && !((PureObject) v).__values("package").isEmpty() && !((PureObject) v).__values("name").isEmpty())
        {
            return String.valueOf(((PureObject) v).__values("name").get(0));
        }
        return null;
    }

    /** {@code chunk(s, size)}: consecutive pieces of {@code size} characters, the last possibly shorter. */
    public static org.eclipse.collections.api.list.MutableList<String> chunk(String s, long size)
    {
        if (size < 1)
        {
            throw new IllegalArgumentException("chunk size must be at least 1, got " + size);
        }
        int sz = (int) Math.min(size, Math.max(s.length(), 1));
        List<String> out = FastList.newList();
        for (int i = 0; i < s.length(); i += sz)
        {
            out.add(s.substring(i, Math.min(i + sz, s.length())));
        }
        return org.finos.legend.pure.platform.java.runtime.PureCollections.mutable(out);
    }

    /**
     * The java.util.regex flags of a {@code RegexpParameter[1..*]} value, read by name as the other platforms do:
     * CASE_INSENSITIVE, MULTILINE, NON_NEWLINE_SENSITIVE (dot matches a newline); CASE_SENSITIVE sets none.
     */
    public static int regexpFlags(Object parameters)
    {
        List<?> values = parameters instanceof List<?> list ? list : List.of(parameters);
        return org.eclipse.collections.impl.factory.Lists.adapt(values)
                .collect(v -> v instanceof Enum<?> e ? e.name() : String.valueOf(v))
                .injectInto(0, (int flags, String name) -> flags | switch (name)
                {
                    case "CASE_INSENSITIVE" -> Pattern.CASE_INSENSITIVE;
                    case "MULTILINE" -> Pattern.MULTILINE;
                    case "NON_NEWLINE_SENSITIVE" -> Pattern.DOTALL;
                    default -> 0;
                });
    }

    /** {@code split(s, token)}: the token is literal text, and empty texts are kept; by nothing, the characters. */
    public static org.eclipse.collections.api.list.MutableList<String> split(String s, String token)
    {
        if (!token.isEmpty())
        {
            return splitAround(s, token);
        }
        org.eclipse.collections.api.list.MutableList<String> characters = org.eclipse.collections.impl.factory.Lists.mutable.withInitialCapacity(s.length());
        for (int i = 0; i < s.length(); i++)
        {
            characters.add(s.substring(i, i + 1));
        }
        return characters;
    }

    /** The parts of {@code s} around each {@code token}, a literal text of one character or more: no regular expression is built. */
    private static org.eclipse.collections.api.list.MutableList<String> splitAround(String s, String token)
    {
        org.eclipse.collections.api.list.MutableList<String> parts = org.eclipse.collections.impl.factory.Lists.mutable.empty();
        int start = 0;
        for (int end = s.indexOf(token); end >= 0; end = s.indexOf(token, start))
        {
            parts.add(s.substring(start, end));
            start = end + token.length();
        }
        parts.add(s.substring(start));
        return parts;
    }

    /** {@code matches(s, regex)}: the whole of {@code s}. */
    public static boolean matches(String s, String regex)
    {
        return pattern(regex, 0).matcher(s).matches();
    }

    /** {@code regexpLike(s, regex, parameters)}: some part of {@code s}. */
    public static boolean regexpLike(String s, String regex, int flags)
    {
        return pattern(regex, flags).matcher(s).find();
    }

    private static Pattern pattern(String regex, int flags)
    {
        try
        {
            return Pattern.compile(regex, flags);
        }
        catch (java.util.regex.PatternSyntaxException e)
        {
            throw new IllegalArgumentException("\"" + regex + "\" is not a regular expression");
        }
    }

    /** The successive matches of {@code regex} in {@code s}, read lazily. */
    private static org.eclipse.collections.api.LazyIterable<java.util.regex.MatchResult> matches(String s, String regex, int flags)
    {
        Matcher m = pattern(regex, flags).matcher(s);
        return org.eclipse.collections.impl.utility.LazyIterate.adapt(() -> new java.util.Iterator<java.util.regex.MatchResult>()
        {
            private Boolean found;

            @Override
            public boolean hasNext()
            {
                if (found == null)
                {
                    found = m.find();
                }
                return found;
            }

            @Override
            public java.util.regex.MatchResult next()
            {
                if (!hasNext())
                {
                    throw new java.util.NoSuchElementException();
                }
                found = null;
                return m.toMatchResult();
            }
        });
    }

    /** {@code regexpIndexOf(s, regex, group, parameters)}: where the first match (of {@code group}) starts, or -1. */
    public static long regexpIndexOf(String s, String regex, long group, int flags)
    {
        Matcher m = pattern(regex, flags).matcher(s);
        return m.find() ? m.start((int) group) : -1;
    }

    /** {@code regexpCount(s, regex, parameters)}: the number of non-overlapping matches. */
    public static long regexpCount(String s, String regex, int flags)
    {
        return matches(s, regex, flags).size();
    }

    /** {@code regexpReplace(s, regex, replacement, replaceAll, parameters)}. */
    public static String regexpReplace(String s, String regex, String replacement, boolean replaceAll, int flags)
    {
        Matcher m = pattern(regex, flags).matcher(s);
        return replaceAll ? m.replaceAll(replacement) : m.replaceFirst(replacement);
    }

    /**
     * {@code regexpExtract(s, regex, extractAll, group, parameters)}: every match (of {@code group}), or the first
     * one; a group that did not take part in a match contributes nothing.
     */
    public static org.eclipse.collections.api.list.MutableList<String> regexpExtract(String s, String regex, boolean extractAll, long group, int flags)
    {
        return matches(s, regex, flags)
                .take(extractAll ? Integer.MAX_VALUE : 1)
                .collect(match -> match.group((int) group))
                .select(java.util.Objects::nonNull)
                .toList();
    }
}
