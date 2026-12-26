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

import com.oracle.truffle.api.frame.VirtualFrame;
import com.oracle.truffle.api.nodes.NodeInfo;
import org.finos.legend.pure.truffle.execution.ast.PureNode;

import java.math.BigDecimal;

/**
 * Truffle node for {@code rem_Number_1__Number_1__Number_1_}.
 * If both operands are Long, returns {@code long % long};
 * otherwise uses BigDecimal remainder and returns the result as double.
 */
@NodeInfo(shortName = "remNum")
public final class RemNumberNode extends PureNode
{
    private static final String SIG = "rem_Number_1__Number_1__Number_1_";

    @Child
    private PureNode left;

    @Child
    private PureNode right;

    public RemNumberNode(PureNode left, PureNode right)
    {
        this.left = left;
        this.right = right;
    }

    @Override
    public Object executeGeneric(VirtualFrame frame)
    {
        Object rawA = left.executeGeneric(frame);
        Object rawB = right.executeGeneric(frame);
        Long la = asLongOrNull(rawA);
        Long lb = asLongOrNull(rawB);
        if (la != null && lb != null)
        {
            if (lb == 0)
            {
                com.oracle.truffle.api.CompilerDirectives.transferToInterpreter();
                throw FloatHelper.divisionByZero(rawA);
            }
            return la % lb;
        }
        double a = FloatHelper.asDouble(rawA, SIG);
        double b = FloatHelper.asDouble(rawB, SIG);
        if (b == 0)
        {
            com.oracle.truffle.api.CompilerDirectives.transferToInterpreter();
            throw FloatHelper.divisionByZero(rawA);
        }
        return Double.isFinite(a) && Double.isFinite(b) ? bigDecimalRemainder(a, b) : a % b;
    }

    @com.oracle.truffle.api.CompilerDirectives.TruffleBoundary
    private static double bigDecimalRemainder(double a, double b)
    {
        // BigDecimal.remainder reaches BigInteger.pow / squareKaratsuba which
        // is genuinely recursive (`squareKaratsuba` → `square` →
        // `squareKaratsuba`). Without this boundary Graal inlines ~490 levels
        // and bails out with `PermanentBailoutException: Too deep inlining`.
        return BigDecimal.valueOf(a).remainder(BigDecimal.valueOf(b)).doubleValue();
    }

    @com.oracle.truffle.api.CompilerDirectives.TruffleBoundary
    private static Long asLongOrNull(Object v)
    {
        if (v instanceof Long l)
        {
            return l;
        }
        return null;
    }
}
