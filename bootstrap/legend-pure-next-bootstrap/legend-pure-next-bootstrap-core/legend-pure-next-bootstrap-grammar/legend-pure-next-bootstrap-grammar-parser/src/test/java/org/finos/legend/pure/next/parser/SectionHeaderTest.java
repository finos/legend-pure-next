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

import org.eclipse.collections.api.factory.Lists;
import org.finos.legend.pure.next.parser.pureLanguage.PureLanguageParser;
import org.finos.legend.pure.next.parser.topLevel.TopLevelParser;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** What follows a section header on its line. No fixture: an editor would remove the spaces. */
public class SectionHeaderTest
{
    @ParameterizedTest
    @ValueSource(strings = {"###Pure", "###Pure ", "###Pure \t ", "###Pure // the classes"})
    public void testHeader(final String header)
    {
        platform.pure.protocol.PureFile file = TopLevelParser.parse(header + "\nClass a::B {}\n", "testFile", Lists.mutable.with(new PureLanguageParser()));
        Assertions.assertEquals(1, file._sections().size());
        platform.pure.protocol.Section section = file._sections().getFirst();
        Assertions.assertEquals("Pure", section._parserName());
        Assertions.assertEquals(1, section._elements().size());
    }
}
