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

package org.finos.legend.pure.truffle.execution.types;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

public class AppendSequenceTest
{
    @Test
    public void testAppendingLeavesTheOriginalAsItWas()
    {
        PureSequence one = AppendSequence.append(numbers(20), "a");
        PureSequence two = AppendSequence.append(one, numbers(3));
        Assertions.assertEquals(21, one.size());
        Assertions.assertEquals(24, two.size());
        Assertions.assertEquals("a", one.getBoxed(20));
        Assertions.assertEquals("a", two.getBoxed(20));
        Assertions.assertEquals(2, two.getBoxed(23));
        Assertions.assertThrows(IndexOutOfBoundsException.class, () -> one.getBoxed(21));
        Assertions.assertEquals(21, one.toBoxedArray().length);
    }

    @Test
    public void testTwoAppendsToTheSameSequenceDoNotMeet()
    {
        PureSequence base = AppendSequence.append(numbers(20), "base");
        PureSequence left = AppendSequence.append(base, "left");
        PureSequence right = AppendSequence.append(base, "right");
        Assertions.assertEquals("left", left.getBoxed(21));
        Assertions.assertEquals("right", right.getBoxed(21));
        Assertions.assertEquals(21, base.size());
    }

    @Test
    public void testNothingAndOneValue()
    {
        Assertions.assertTrue(AppendSequence.append(null, PureSequence.EMPTY).isEmpty());
        Assertions.assertEquals(new ObjectSequence(new Object[]{"a"}), AppendSequence.append(null, "a"));
        Assertions.assertEquals(new ObjectSequence(new Object[]{"a", "b"}), AppendSequence.append("a", "b"));
        PureSequence large = AppendSequence.append(numbers(20), "a");
        Assertions.assertEquals(large, AppendSequence.append(large, null));
    }

    @Test
    public void testEqualsAndHashCodeAreThoseOfTheValues()
    {
        PureSequence appended = AppendSequence.append(numbers(20), 20);
        Assertions.assertEquals(numbers(21), appended);
        Assertions.assertEquals(appended, numbers(21));
        Assertions.assertEquals(numbers(21).hashCode(), appended.hashCode());
    }

    @Test
    public void testAppendingManyCopiesLittle()
    {
        PureSequence appended = PureSequence.EMPTY;
        PureSequence before = appended;
        int copies = 0;
        for (int i = 0; i < 10000; i++)
        {
            before = appended;
            appended = AppendSequence.append(appended, i);
            copies += AppendSequence.shareStorage(before, appended) ? 0 : 1;
        }
        Assertions.assertEquals(numbers(10000), appended);
        Assertions.assertTrue(copies < 50, "copies: " + copies);
    }

    private static ObjectSequence numbers(int count)
    {
        Object[] values = new Object[count];
        for (int i = 0; i < count; i++)
        {
            values[i] = i;
        }
        return new ObjectSequence(values);
    }
}
