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

package org.finos.legend.pure.truffle.compiler.module.pdbModule.hooks;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Pure's Map functions, as far as the translated PDB reader uses them: an empty map, a map with one more entry,
 * and a lookup (the name index of a schema, built once when it is parsed). Pure Maps are immutable, so
 * {@link #put} gives a new map; the copy is fine for an index of a few hundred names built once. The Java
 * platform has its own, complete one: this tree does not depend on it.
 */
@SuppressWarnings({"rawtypes", "unchecked"})
public final class PureMap
{
    private PureMap()
    {
    }

    /** {@code newMap([])}: the empty map. Entries would be Pure Pairs, which this tree has no class for. */
    public static Map newMap(Object entries)
    {
        if (entries instanceof Iterable && ((Iterable) entries).iterator().hasNext())
        {
            throw new UnsupportedOperationException("newMap with entries is not supported in the PDB reader: start from an empty map and put");
        }
        return new LinkedHashMap();
    }

    public static Object get(Map m, Object key)
    {
        return m == null ? null : m.get(key);
    }

    public static Map put(Map m, Object key, Object value)
    {
        Map out = new LinkedHashMap(m);
        out.put(key, value);
        return out;
    }
}
