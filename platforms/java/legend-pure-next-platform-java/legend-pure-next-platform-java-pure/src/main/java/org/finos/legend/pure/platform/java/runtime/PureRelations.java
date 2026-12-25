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

package org.finos.legend.pure.platform.java.runtime;

import org.finos.legend.pure.platform.java.compiler.module.pdbModule.PureObject;

/**
 * Relation values in translated code. A row ({@code $row.col}'s receiver) is a {@link Row}: the relation
 * runtime's tables hand out rows implementing it.
 */
public final class PureRelations
{
    /** A row of a relation: its value in a column, by the column's name. */
    public interface Row
    {
        Object get(String column);
    }

    private static final String TDS = "platform::extensions::pure::tds::metamodel::TDS";

    private PureRelations()
    {
    }

    /** {@code size(Relation<T>[1]):Integer[1]}: the relation's row count. */
    public static long size(Object relation)
    {
        return table(relation).rowCount();
    }

    /** The table {@code relation} is: a TDS literal's, read from its text. */
    private static RelationTable table(Object relation)
    {
        if (relation instanceof RelationTable table)
        {
            return table;
        }
        if (relation instanceof PureObject object && TDS.equals(object._purePath()))
        {
            return RelationTable.fromTdsCsv((String) object.__values("csv").get(0));
        }
        throw new IllegalArgumentException("not a relation the relation natives can run: "
                + (relation == null ? "nothing" : relation instanceof PureObject object ? object._purePath() : relation.getClass().getName()));
    }

    public static Object columnValue(Object row, String column)
    {
        if (row instanceof Row r)
        {
            return r.get(column);
        }
        throw new IllegalArgumentException("Column read '" + column + "' on a value that is not a relation row: "
                + (row == null ? "null" : row.getClass().getName()));
    }
}
