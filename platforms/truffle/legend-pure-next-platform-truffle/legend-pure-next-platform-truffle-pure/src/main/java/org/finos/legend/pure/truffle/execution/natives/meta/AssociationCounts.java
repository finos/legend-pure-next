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

package org.finos.legend.pure.truffle.execution.natives.meta;

import org.finos.legend.pure.truffle.compiler.helper._Any;
import org.finos.legend.pure.truffle.compiler.module.PureClassInfo;
import org.finos.legend.pure.truffle.execution.PureDynamicObject;
import org.finos.legend.pure.truffle.execution.types.PureSequence;

import java.util.ArrayList;
import java.util.List;

/** Whether the association properties of what {@code ^X(...)} made have as many values as they say. */
public final class AssociationCounts
{
    private AssociationCounts()
    {
    }

    public static void check(PureDynamicObject instance)
    {
        List<String> missing = new ArrayList<>();
        for (PureClassInfo.AssociationEnd end : instance.classInfo.associationEnds())
        {
            Object held = _Any.read(instance, end.name());
            long count = held == null ? 0 : held instanceof PureSequence values ? values.size() : 1;
            if (end.upper() != -1 && count > end.upper())
            {
                throw tooMany(instance, end, count);
            }
            if (count < end.lower() && !end.hasDefault())
            {
                missing.add("'" + end.name() + "' requires " + end.bounds() + (end.lower() == 1 && end.upper() == 1 ? " value" : " values") + ", got " + count);
            }
        }
        if (!missing.isEmpty())
        {
            throw new RuntimeException("Error instantiating class '" + simpleName(instance) + "'.  The following properties have multiplicity violations: "
                    + String.join(", ", missing));
        }
    }

    /** The end of one value named so, which another object is about to be given to; null when it is of several, or none. */
    static PureClassInfo.AssociationEnd ofOne(PureDynamicObject instance, String property)
    {
        for (PureClassInfo.AssociationEnd end : instance.classInfo.associationEnds())
        {
            if (end.name().equals(property))
            {
                return end.upper() == 1 ? end : null;
            }
        }
        return null;
    }

    static RuntimeException tooMany(PureDynamicObject instance, PureClassInfo.AssociationEnd end, long count)
    {
        return new RuntimeException("Error instantiating the type '" + simpleName(instance) + "'. The property '" + end.name()
                + "' has a multiplicity range of [" + end.bounds() + "] when the given list has a cardinality equal to " + count);
    }

    private static String simpleName(PureDynamicObject instance)
    {
        String path = instance.classInfo.purePath;
        return path.substring(path.lastIndexOf(':') + 1);
    }
}
