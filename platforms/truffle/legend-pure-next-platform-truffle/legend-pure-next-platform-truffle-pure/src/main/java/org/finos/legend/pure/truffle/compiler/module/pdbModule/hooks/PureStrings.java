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

package org.finos.legend.pure.truffle.compiler.module.pdbModule.hooks;

import org.eclipse.collections.api.list.MutableList;
import org.eclipse.collections.impl.factory.Lists;

/**
 * The text functions the generated PDB reader calls: copies of the Java platform's PureStrings, which Truffle does not
 * depend on. Keep them in step.
 */
public final class PureStrings
{
    private PureStrings()
    {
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

    /** {@code split(s, token)}: the token is literal text, and empty texts are kept; by nothing, the characters. */
    public static MutableList<String> split(String s, String token)
    {
        if (!token.isEmpty())
        {
            return splitAround(s, token);
        }
        MutableList<String> characters = Lists.mutable.withInitialCapacity(s.length());
        for (int i = 0; i < s.length(); i++)
        {
            characters.add(s.substring(i, i + 1));
        }
        return characters;
    }

    /** The parts of {@code s} around each {@code token}, a literal text of one character or more: no regular expression is built. */
    private static MutableList<String> splitAround(String s, String token)
    {
        MutableList<String> parts = Lists.mutable.empty();
        int start = 0;
        for (int end = s.indexOf(token); end >= 0; end = s.indexOf(token, start))
        {
            parts.add(s.substring(start, end));
            start = end + token.length();
        }
        parts.add(s.substring(start));
        return parts;
    }
}
