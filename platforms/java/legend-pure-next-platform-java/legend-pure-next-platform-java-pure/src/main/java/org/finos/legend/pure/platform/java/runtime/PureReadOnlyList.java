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

import org.eclipse.collections.api.list.MutableList;
import org.eclipse.collections.impl.list.mutable.AbstractMutableList;

import java.util.Collection;
import java.util.RandomAccess;

/**
 * A Pure collection that is not a list someone built: a view of one, or values computed as they are read. All a
 * subclass says is how many values there are and what the value at an index is; everything a collection does
 * (Eclipse Collections' {@code MutableList}, a {@code RichIterable}) follows from those two.
 *
 * <p>Read-only, as every Pure value is: the methods of {@code MutableList} that would change it throw. It is not
 * growable either ({@link PureCollections#isGrowable}), so code the compiler proved may update its collection in
 * place takes its own copy of one of these first.</p>
 */
public abstract class PureReadOnlyList<T> extends AbstractMutableList<T> implements RandomAccess
{
    @Override
    public abstract int size();

    @Override
    public abstract T get(int index);

    private static UnsupportedOperationException readOnly()
    {
        return new UnsupportedOperationException("A Pure collection is read-only");
    }

    @Override
    public MutableList<T> clone()
    {
        return this;
    }

    @Override
    public boolean add(T value)
    {
        throw readOnly();
    }

    @Override
    public void add(int index, T value)
    {
        throw readOnly();
    }

    @Override
    public boolean addAll(int index, Collection<? extends T> values)
    {
        throw readOnly();
    }

    @Override
    public T set(int index, T value)
    {
        throw readOnly();
    }

    @Override
    public T remove(int index)
    {
        throw readOnly();
    }

    @Override
    public void clear()
    {
        throw readOnly();
    }
}
