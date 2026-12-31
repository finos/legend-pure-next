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

package org.finos.legend.pure.truffle.execution;

import org.finos.legend.pure.truffle.compiler.module.PureClassInfo;
import org.finos.legend.pure.truffle.compiler.module.PureClassRegistry;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** An object holds one cell per property of its class, however many properties the other classes have. */
class PureDynamicObjectSlotsTest
{
    private static PureDynamicObject objectOf(PureClassInfo info)
    {
        return new PureDynamicObject(info, null, null, null);
    }

    @Test
    void anObjectHasOneCellPerPropertyOfItsClass()
    {
        PureClassRegistry.registerForTest("test::slots::Wide", "w1", "w2", "w3", "w4", "w5", "w6", "w7", "w8");
        PureClassInfo narrow = PureClassRegistry.registerForTest("test::slots::Narrow", "w8", "n1");
        assertEquals(2, objectOf(narrow).slots.length);
    }

    @Test
    void aPropertyIsReadWithTheSameSlotOnEveryClass()
    {
        PureDynamicObject one = objectOf(PureClassRegistry.registerForTest("test::slots::One", "shared", "ofOne"));
        PureDynamicObject other = objectOf(PureClassRegistry.registerForTest("test::slots::Other", "ofOther", "another", "shared"));
        int shared = PureClassRegistry.globalSlot("shared");
        one.writeSlot(shared, "a");
        other.writeSlot(shared, "b");
        other.writeProperty("ofOther", "c");
        assertEquals("a", one.readSlot(shared));
        assertEquals("b", other.readSlot(shared));
        assertEquals("b", other.readProperty("shared"));
        assertEquals("c", other.readSlot(PureClassRegistry.globalSlot("ofOther")));
    }

    @Test
    void aPropertyTheClassDoesNotHaveReadsAsAbsent()
    {
        PureDynamicObject object = objectOf(PureClassRegistry.registerForTest("test::slots::Without", "has"));
        object.writeProperty("has", "a");
        assertNull(object.readSlot(PureClassRegistry.globalSlot("hasNot")));
        assertEquals(PropertyAccessor.ABSENT, object.readProperty("hasNot"));
    }

    @Test
    void aPointerRefusesEveryPropertyButItsOwn()
    {
        PureDynamicObject pointer = objectOf(PureClassRegistry.registerForTest("platform::pure::metamodel::pointer::SlotsPointer", "path", "other"));
        pointer.writeProperty("path", "a::b");
        assertEquals("a::b", pointer.readSlot(PureClassRegistry.globalSlot("path")));
        assertThrows(IllegalStateException.class, () -> pointer.readSlot(PureClassRegistry.globalSlot("other")));
        assertThrows(IllegalStateException.class, () -> pointer.readSlot(PureClassRegistry.globalSlot("notOfThePointer")));
    }

    /** The first packages are written before the class Package is known. */
    @Test
    void aSlotWrittenBeforeItsClassIsKnownIsKept()
    {
        PureClassInfo info = PureClassRegistry.classInfoFor("test::slots::Late", null);
        PureDynamicObject early = objectOf(info);
        early.writeSlot(PureClassRegistry.globalSlot("second"), "kept");
        PureClassRegistry.registerForTest("test::slots::Late", "first", "second");
        assertEquals("kept", early.readProperty("second"));
        assertNull(early.readSlot(PureClassRegistry.globalSlot("first")));
        early.writeProperty("first", "written");
        assertEquals("written", early.readProperty("first"));
        assertEquals("kept", early.readProperty("second"));
        assertEquals(2, objectOf(info).slots.length);
    }
}
