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

package org.finos.legend.pure.truffle.execution.natives.math;

/**
 * Unwrap helpers shared by specialized float-arithmetic nodes. Mirrors
 * {@link IntegerHelper} but for {@link Double}.
 */
final class FloatHelper
{
    /** The failure of a division that has no result: a zero divisor, where the type has no infinity. */
    @com.oracle.truffle.api.CompilerDirectives.TruffleBoundary
    public static ArithmeticException divisionByZero(Object dividend)
    {
        return new ArithmeticException("Cannot divide " + org.finos.legend.pure.truffle.execution.natives.string.ToStringNode.pureToString(dividend) + " by zero");
    }

    private FloatHelper()
    {
    }

    static double asDouble(Object v, String signature)
    {
        if (v instanceof Double d)
        {
            return d;
        }
        if (v instanceof Long l)
        {
            return l.doubleValue();
        }
        if (v instanceof Number n)
        {
            return numberToDouble(n);
        }
        throw new ClassCastException(signature + " expected Float, got: "
                + (v == null ? "null" : v.getClass().getName()));
    }

    // Graal sees BigDecimal.doubleValue here, which reaches BigInteger.squareKaratsuba, and that is
    // genuinely recursive: without a boundary it bails out with `Too deep inlining` (see BinaryNumberNode).
    @com.oracle.truffle.api.CompilerDirectives.TruffleBoundary
    private static double numberToDouble(Number n)
    {
        return n.doubleValue();
    }
}
