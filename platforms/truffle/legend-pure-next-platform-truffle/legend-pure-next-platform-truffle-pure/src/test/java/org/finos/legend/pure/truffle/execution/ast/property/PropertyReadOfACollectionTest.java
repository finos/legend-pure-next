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

package org.finos.legend.pure.truffle.execution.ast.property;

import com.oracle.truffle.api.frame.VirtualFrame;
import org.finos.legend.pure.truffle.execution.ast.PureException;
import org.finos.legend.pure.truffle.execution.ast.PureNode;
import org.finos.legend.pure.truffle.execution.types.ObjectSequence;
import org.finos.legend.pure.truffle.execution.types.PureSequence;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * A property is read of one object: the compiler maps the read over anything else. A collection getting there comes from
 * a function that does not give the one value its type says, which must not go unseen.
 */
class PropertyReadOfACollectionTest
{
    private static final String MESSAGE = "Cannot read the property 'value' of a collection (size 1): one object is expected";
    private static final PureSequence ONE_VALUE_COLLECTION = new ObjectSequence(new Object[]{"a"});

    @Test
    void aDirectReadOfACollectionFails()
    {
        DirectPropertyAccessNode read = new DirectPropertyAccessNode(giving(ONE_VALUE_COLLECTION), "value");
        assertEquals(MESSAGE, assertThrows(PureException.class, () -> read.executeGeneric(null)).getMessage());
    }

    @Test
    void aReadByNameOfACollectionFails()
    {
        assertEquals(MESSAGE, assertThrows(PureException.class, () -> new PropertyReadNode("value").execute(ONE_VALUE_COLLECTION, "value")).getMessage());
        assertEquals(MESSAGE, assertThrows(PureException.class, () -> new PropertyReadNode().execute(ONE_VALUE_COLLECTION, "value")).getMessage());
    }

    @Test
    void aReadOfNothingGivesNothing()
    {
        assertSame(PureSequence.EMPTY, new DirectPropertyAccessNode(giving(PureSequence.EMPTY), "value").executeGeneric(null));
        assertSame(PureSequence.EMPTY, new PropertyReadNode("value").execute(PureSequence.EMPTY, "value"));
    }

    private static PureNode giving(Object value)
    {
        return new PureNode()
        {
            @Override
            public Object executeGeneric(VirtualFrame frame)
            {
                return value;
            }
        };
    }
}
