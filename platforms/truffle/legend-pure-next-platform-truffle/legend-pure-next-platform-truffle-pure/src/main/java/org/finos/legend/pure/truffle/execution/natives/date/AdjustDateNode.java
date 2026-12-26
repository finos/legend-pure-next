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

package org.finos.legend.pure.truffle.execution.natives.date;

import com.oracle.truffle.api.frame.VirtualFrame;
import com.oracle.truffle.api.nodes.NodeInfo;
import org.finos.legend.pure.truffle.execution.ast.PureNode;
import org.finos.legend.pure.truffle.execution.natives.math.IntegerHelper;
import org.finos.legend.pure.truffle.execution.types.PureDate;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/**
 * {@code adjust(Date[1], Integer[1], DurationUnit[1]) : Date[1]}
 * -- adds or subtracts a duration from a date.
 */
@NodeInfo(shortName = "adjustDate")
public final class AdjustDateNode extends PureNode
{
    private static final String SIG = "adjust_Date_1__Integer_1__DurationUnit_1__Date_1_";

    @Child
    private PureNode dateArg;

    @Child
    private PureNode amountArg;

    @Child
    private PureNode unitArg;

    public AdjustDateNode(PureNode dateArg, PureNode amountArg, PureNode unitArg)
    {
        this.dateArg = dateArg;
        this.amountArg = amountArg;
        this.unitArg = unitArg;
    }

    @Override
    public Object executeGeneric(VirtualFrame frame)
    {
        Object date = dateArg.executeGeneric(frame);
        Object amount = amountArg.executeGeneric(frame);
        Object unit = unitArg.executeGeneric(frame);
        return doAdjust(date, amount, unit);
    }

    @com.oracle.truffle.api.CompilerDirectives.TruffleBoundary
    private static PureDate doAdjust(Object date, Object amount, Object unit)
    {
        String dateStr = DateHelper.asDateString(date, SIG);
        long amt = IntegerHelper.asLong(amount, SIG);
        String unitName = DateDiffNode.resolveUnitName(unit);

        // Determine the input date kind for output preservation
        boolean isDateTime = date instanceof PureDate.DateTime || dateStr.contains("T");
        boolean isStrictDate = date instanceof PureDate.StrictDate;

        LocalDateTime ldt = DateHelper.parseDate(dateStr);

        if (dateStr.indexOf('T') < 0 && java.util.Set.of("HOURS", "MINUTES", "SECONDS", "MILLISECONDS", "MICROSECONDS", "NANOSECONDS").contains(unitName))
        {
            throw new IllegalArgumentException("Cannot adjust " + dateStr + " by " + unitName + ": it has no time");
        }
        LocalDateTime adjusted;
        try
        {
            adjusted = switch (unitName)
            {
                case "YEARS" -> ldt.plusYears(amt);
                case "MONTHS" -> ldt.plusMonths(amt);
                case "WEEKS" -> ldt.plusWeeks(amt);
                case "DAYS" -> ldt.plusDays(amt);
                case "HOURS" -> ldt.plusHours(amt);
                case "MINUTES" -> ldt.plusMinutes(amt);
                case "SECONDS" -> ldt.plusSeconds(amt);
                case "MILLISECONDS" -> ldt.plus(amt, java.time.temporal.ChronoUnit.MILLIS);
                case "MICROSECONDS" -> ldt.plus(amt, java.time.temporal.ChronoUnit.MICROS);
                case "NANOSECONDS" -> ldt.plusNanos(amt);
                default -> throw new RuntimeException("Unknown duration unit: " + unitName);
            };
        }
        catch (java.time.DateTimeException | ArithmeticException e)
        {
            throw new IllegalArgumentException("Cannot adjust " + dateStr + " by " + amt + " " + unitName + ": the year is out of range");
        }

        // Format back to Pure date format — preserve input granularity
        if (dateStr.contains("T"))
        {
            String datePart = String.format("%d-%02d-%02d", adjusted.getYear(), adjusted.getMonthValue(), adjusted.getDayOfMonth());
            String timePart = String.format("%02d:%02d:%02d", adjusted.getHour(), adjusted.getMinute(), adjusted.getSecond());
            if (dateStr.contains("."))
            {
                // Detect input fractional precision and preserve it
                int dotIdx = dateStr.indexOf('.');
                String inputFrac = dateStr.substring(dotIdx + 1);
                // Strip timezone suffix if present
                int tzIdx = inputFrac.indexOf('+');
                if (tzIdx < 0) tzIdx = inputFrac.indexOf('-');
                if (tzIdx < 0) tzIdx = inputFrac.indexOf('Z');
                if (tzIdx >= 0) inputFrac = inputFrac.substring(0, tzIdx);
                int fracDigits = inputFrac.length();

                long nanos = adjusted.getNano();
                String fracStr;
                if (fracDigits <= 3)
                {
                    fracStr = String.format(".%03d", nanos / 1_000_000);
                }
                else if (fracDigits <= 6)
                {
                    fracStr = String.format(".%06d", nanos / 1_000);
                }
                else
                {
                    fracStr = String.format(".%0" + fracDigits + "d",
                            nanos / (long) Math.pow(10, 9 - fracDigits));
                }
                return new PureDate.DateTime(datePart + "T" + timePart + fracStr);
            }
            return new PureDate.DateTime(datePart + "T" + timePart);
        }
        // Preserve year-only granularity; otherwise output full date
        String cleanDate = dateStr.startsWith("+") ? dateStr.substring(1) : dateStr;
        if (cleanDate.startsWith("-"))
        {
            cleanDate = cleanDate.substring(1);
        }
        long dashCount = cleanDate.chars().filter(c -> c == '-').count();
        if (dashCount == 0)
        {
            // Year-only: preserve if adjusting by years
            if ("YEARS".equals(unitName))
            {
                return new PureDate.PartialDate(String.valueOf(adjusted.getYear()));
            }
        }
        return isStrictDate
                ? new PureDate.StrictDate(String.format("%d-%02d-%02d", adjusted.getYear(), adjusted.getMonthValue(), adjusted.getDayOfMonth()))
                : new PureDate.PartialDate(String.format("%d-%02d-%02d", adjusted.getYear(), adjusted.getMonthValue(), adjusted.getDayOfMonth()));
    }
}
