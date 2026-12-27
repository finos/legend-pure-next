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

public final class StringHelper
{
    private StringHelper()
    {
    }

    /** The failure of every native that reads a value from a text it cannot read: the one of parseInteger. */
    @com.oracle.truffle.api.CompilerDirectives.TruffleBoundary
    public static NumberFormatException unreadable(String text)
    {
        return new NumberFormatException("For input string: \"" + text + "\"");
    }

    // @TruffleBoundary — recursive over PureSequence and falls through to
    // ToStringNode.pureToString (already a boundary). The recursion through
    // sequences was inlining ~3000 deep and tripping the budget. Cheap to
    // call past a boundary; not on a hot inner loop.
    @com.oracle.truffle.api.CompilerDirectives.TruffleBoundary
    public static String asString(Object v, String signature)
    {
        if (v instanceof String s)
        {
            return s;
        }
        if (v == null)
        {
            return "";
        }
        // PureSequence — join all elements as strings (including empty)
        if (v instanceof org.finos.legend.pure.truffle.execution.types.PureSequence seq)
        {
            if (seq.isEmpty())
            {
                return "";
            }
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < seq.size(); i++)
            {
                sb.append(asString(seq.getBoxed(i), signature));
            }
            return sb.toString();
        }
        // Any other type — use toString
        return ToStringNode.pureToString(v);
    }
}
