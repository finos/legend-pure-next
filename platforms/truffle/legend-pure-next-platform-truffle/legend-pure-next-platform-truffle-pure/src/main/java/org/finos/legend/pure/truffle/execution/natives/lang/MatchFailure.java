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

package org.finos.legend.pure.truffle.execution.natives.lang;

import com.oracle.truffle.api.CompilerDirectives.TruffleBoundary;
import org.finos.legend.pure.truffle.compiler.helper._PackageableElement;
import org.finos.legend.pure.truffle.compiler.module.MetadataAccess;
import org.finos.legend.pure.truffle.execution.natives.collection.CollectionHelper;
import org.finos.legend.pure.truffle.execution.natives.meta.MetaHelper;
import org.finos.legend.pure.truffle.execution.natives.string.ToStringNode;
import org.finos.legend.pure.truffle.execution.types.PureSequence;

/**
 * What a match no branch takes fails with: the value and its type ({@code Match failure: 42 instanceOf Integer}),
 * between brackets when there is not exactly one.
 */
final class MatchFailure
{
    private MatchFailure()
    {
    }

    @TruffleBoundary
    static RuntimeException of(Object value, MetadataAccess resolver)
    {
        if (value != null && !(value instanceof PureSequence))
        {
            return new RuntimeException("Match failure: " + describe(value, resolver));
        }
        int size = value == null ? 0 : CollectionHelper.size(value);
        if (size == 1)
        {
            return new RuntimeException("Match failure: " + describe(CollectionHelper.at(value, 0), resolver));
        }
        StringBuilder values = new StringBuilder("Match failure: [");
        for (int i = 0; i < size; i++)
        {
            values.append(i == 0 ? "" : ", ").append(describe(CollectionHelper.at(value, i), resolver));
        }
        return new RuntimeException(values.append("]").toString());
    }

    private static String describe(Object value, MetadataAccess resolver)
    {
        String path = _PackageableElement.path(MetaHelper.getRawValueType(value, resolver), resolver);
        return ToStringNode.pureToString(value) + " instanceOf " + (path == null ? "Any" : path.substring(path.lastIndexOf(':') + 1));
    }
}
