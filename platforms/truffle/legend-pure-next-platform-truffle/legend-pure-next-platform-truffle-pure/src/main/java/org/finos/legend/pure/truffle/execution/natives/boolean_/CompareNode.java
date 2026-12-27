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

package org.finos.legend.pure.truffle.execution.natives.boolean_;

import com.oracle.truffle.api.frame.VirtualFrame;
import com.oracle.truffle.api.nodes.NodeInfo;
import org.finos.legend.pure.truffle.execution.ast.PureNode;
import org.finos.legend.pure.truffle.execution.types.PureDate;

/**
 * {@code compare(T[1], T[1]) : Integer[1]}.
 *
 * <p>Compares two values and returns {@code -1}, {@code 0}, or {@code 1}.
 * For numbers, converts both to {@link java.math.BigDecimal} and uses
 * {@code compareTo}. For dates, normalizes and compares as strings.
 * For all other types, uses string representation comparison.</p>
 */
@NodeInfo(shortName = "compare")
public final class CompareNode extends PureNode
{
    @Child
    private PureNode left;

    @Child
    private PureNode right;

    private final Object genericType;
    private final Object multiplicity;

    public CompareNode(PureNode left, PureNode right, Object genericType, Object multiplicity)
    {
        this.left = left;
        this.right = right;
        this.genericType = genericType;
        this.multiplicity = multiplicity;
    }

    @Override
    public Object executeGeneric(VirtualFrame frame)
    {
        Object a = left.executeGeneric(frame);
        Object b = right.executeGeneric(frame);
        return compare(a, b);
    }

    @com.oracle.truffle.api.CompilerDirectives.TruffleBoundary
    public static long compare(Object rawA, Object rawB)
    {
        // Normalize: if one side is PureDate and the other is a date-like String, treat both as dates
        if (rawA instanceof PureDate && rawB instanceof String s && org.finos.legend.pure.truffle.execution.natives.string.ToStringNode.isDateString(s))
        {
            rawB = PureDate.of(s, s.contains("T") ? "DateTime" : "Date");
        }
        else if (rawB instanceof PureDate && rawA instanceof String s && org.finos.legend.pure.truffle.execution.natives.string.ToStringNode.isDateString(s))
        {
            rawA = PureDate.of(s, s.contains("T") ? "DateTime" : "Date");
        }
        if (rawA instanceof PureDate pdA && rawB instanceof PureDate pdB)
        {
            try
            {
                java.time.LocalDateTime dtA = org.finos.legend.pure.truffle.execution.natives.date.DateHelper.parseDate(pdA.dateString());
                java.time.LocalDateTime dtB = org.finos.legend.pure.truffle.execution.natives.date.DateHelper.parseDate(pdB.dateString());
                return (long) Math.signum(dtA.compareTo(dtB));
            }
            catch (Exception e)
            {
                // Fallback: try numeric year comparison for large years
                try
                {
                    long yearA = Long.parseLong(pdA.dateString().split("-")[0]);
                    long yearB = Long.parseLong(pdB.dateString().split("-")[0]);
                    if (yearA != yearB) return (long) Math.signum(yearA - yearB);
                }
                catch (NumberFormatException ignored) {}
                return (long) Math.signum(pdA.dateString().compareTo(pdB.dateString()));
            }
        }
        // Mixed types: PureDate vs non-PureDate — compare by class name
        if (rawA instanceof PureDate || rawB instanceof PureDate)
        {
            String classA = rawA instanceof PureDate ? "Date" : rawA.getClass().getName();
            String classB = rawB instanceof PureDate ? "Date" : rawB.getClass().getName();
            return (long) Math.signum(classA.compareTo(classB));
        }

        Object a = rawA;
        Object b = rawB;

        // Number comparison
        if (a instanceof Number nA && b instanceof Number nB)
        {
            java.math.BigDecimal bdA = a instanceof java.math.BigDecimal
                    ? (java.math.BigDecimal) a
                    : new java.math.BigDecimal(a.toString());
            java.math.BigDecimal bdB = b instanceof java.math.BigDecimal
                    ? (java.math.BigDecimal) b
                    : new java.math.BigDecimal(b.toString());
            return (long) Math.signum(bdA.compareTo(bdB));
        }

        // Text, even one written like a date: dates are PureDate, above
        if (a instanceof String sA && b instanceof String sB)
        {
            return (long) Math.signum(sA.compareTo(sB));
        }

        if (org.finos.legend.pure.truffle.compiler.helper._Enum.isValue(a) && org.finos.legend.pure.truffle.compiler.helper._Enum.isValue(b))
        {
            return (long) Math.signum(org.finos.legend.pure.truffle.compiler.helper._Enum.compare(a, b));
        }

        // Different types: compare by type name first for consistent ordering
        if (a != null && b != null && !a.getClass().equals(b.getClass()))
        {
            int typeCmp = a.getClass().getName().compareTo(b.getClass().getName());
            if (typeCmp != 0)
            {
                return (long) Math.signum(typeCmp);
            }
        }
        // Same type fallback: string representation
        return (long) Math.signum(String.valueOf(a).compareTo(String.valueOf(b)));
    }
}
