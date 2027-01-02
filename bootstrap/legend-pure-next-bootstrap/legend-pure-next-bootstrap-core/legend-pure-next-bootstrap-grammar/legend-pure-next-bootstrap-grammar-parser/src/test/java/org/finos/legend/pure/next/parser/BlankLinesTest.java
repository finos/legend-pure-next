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

package org.finos.legend.pure.next.parser;

import org.antlr.v4.runtime.CharStreams;
import org.antlr.v4.runtime.CommonTokenStream;
import org.antlr.v4.runtime.atn.DecisionInfo;
import org.eclipse.collections.impl.utility.ArrayIterate;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** A literal of a language of its own (a #TDS table, a graph tree) is parsed below a blank line for each line above it: what
 * the parser reads grows with these lines, not with their square. */
public class BlankLinesTest
{
    private static final int LINES = 2000;

    @ParameterizedTest
    @ValueSource(strings = {"", "import a::*;", "###Pure", "###Pure\nimport a::*;"})
    public void testBlankLinesAreReadOnce(final String above)
    {
        assertReadOnce(above, "\n");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "import a::*;", "###Pure", "###Pure\nimport a::*;"})
    public void testLinesOfSpacesAreReadOnce(final String above)
    {
        assertReadOnce(above, "  \n");
    }

    private static void assertReadOnce(final String above, final String blankLine)
    {
        TopParser parser = new TopParser(new CommonTokenStream(new TopLexer(CharStreams.fromString(above + blankLine.repeat(LINES) + "Class a::B {}\n\nClass a::C {}\n"))));
        parser.setProfile(true);
        parser.document();
        Assertions.assertEquals(0, parser.getNumberOfSyntaxErrors());
        DecisionInfo[] decisions = parser.getParseInfo().getDecisionInfo();
        Assertions.assertEquals(0, ArrayIterate.sumOfInt(decisions, d -> d.ambiguities.size()));
        long read = ArrayIterate.sumOfLong(decisions, d -> d.SLL_TotalLook + d.LL_TotalLook);
        Assertions.assertTrue(read < 5L * blankLine.length() * LINES, "tokens read ahead: " + read);
    }
}
