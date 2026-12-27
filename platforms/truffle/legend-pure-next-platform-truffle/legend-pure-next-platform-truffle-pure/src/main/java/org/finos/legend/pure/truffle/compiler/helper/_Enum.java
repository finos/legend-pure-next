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

package org.finos.legend.pure.truffle.compiler.helper;

import org.finos.legend.pure.truffle.compiler.module.PureClassRegistry;

/** The values of enumerations. */
public final class _Enum
{
    private static final int SLOT_NAME = PureClassRegistry.globalSlot("name");

    private _Enum()
    {
    }

    public static boolean isValue(Object value)
    {
        return _Any.pureTypeIs(value, "platform::pure::metamodel::type::Enum");
    }

    /** The order of two values: by name. */
    public static int compare(Object a, Object b)
    {
        return String.valueOf(_Any.readBySlot(a, SLOT_NAME)).compareTo(String.valueOf(_Any.readBySlot(b, SLOT_NAME)));
    }
}
