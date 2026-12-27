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

package org.finos.legend.pure.truffle.execution.natives.math;

import com.oracle.truffle.api.CompilerDirectives.TruffleBoundary;

import java.math.BigDecimal;

/**
 * The order of two numbers of any kind. Integers are compared as such: a {@code double} holds one to 53 bits
 * only, and two distinct ones beyond would be equal.
 */
final class NumberOrder
{
    private NumberOrder()
    {
    }

    static boolean lessThan(Object left, Object right, String signature)
    {
        if (left instanceof Long l && right instanceof Long r)
        {
            return l < r;
        }
        if (left instanceof BigDecimal || right instanceof BigDecimal)
        {
            return compareDecimals(left, right) < 0;
        }
        return FloatHelper.asDouble(left, signature) < FloatHelper.asDouble(right, signature);
    }

    static boolean lessThanEqual(Object left, Object right, String signature)
    {
        if (left instanceof Long l && right instanceof Long r)
        {
            return l <= r;
        }
        if (left instanceof BigDecimal || right instanceof BigDecimal)
        {
            return compareDecimals(left, right) <= 0;
        }
        return FloatHelper.asDouble(left, signature) <= FloatHelper.asDouble(right, signature);
    }

    @TruffleBoundary
    private static int compareDecimals(Object left, Object right)
    {
        return decimal(left).compareTo(decimal(right));
    }

    private static BigDecimal decimal(Object value)
    {
        return value instanceof BigDecimal decimal ? decimal : new BigDecimal(value.toString());
    }
}
