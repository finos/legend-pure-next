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

package org.finos.legend.pure.m3.module;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;

public class ProgressBarTest
{
    @Test
    public void theBarCountsTheStepsBelowItsLabel()
    {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        ProgressBar bar = ProgressBar.on(new PrintStream(bytes, true, StandardCharsets.UTF_8));
        bar.start("  Parsing (2 files)", 2);
        bar.tick("a.pure");
        bar.tick("b.pure");
        bar.finish();
        String printed = bytes.toString(StandardCharsets.UTF_8);
        Assertions.assertTrue(printed.startsWith("  Parsing (2 files)\n"), printed);
        Assertions.assertTrue(printed.contains("50%  (1/2)"), printed);
        Assertions.assertTrue(printed.contains("  a.pure"), printed);
        Assertions.assertTrue(printed.contains("100%  (2/2)"), printed);
    }

    /** Drawn a hundred times at most, whatever the number of steps. */
    @Test
    public void aStepIsDrawnWhenThePercentageChanges()
    {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        ProgressBar bar = ProgressBar.on(new PrintStream(bytes, true, StandardCharsets.UTF_8));
        bar.start("many", 1000);
        for (int i = 0; i < 1000; i++)
        {
            bar.tick("step");
        }
        Assertions.assertEquals(101, bytes.toString(StandardCharsets.UTF_8).split("%  \\(", -1).length - 1);
    }
}
