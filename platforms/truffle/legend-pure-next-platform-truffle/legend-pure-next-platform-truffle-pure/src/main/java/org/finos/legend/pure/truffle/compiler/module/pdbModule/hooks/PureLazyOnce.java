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

import org.eclipse.collections.api.block.procedure.Procedure;
import org.eclipse.collections.api.list.MutableList;
import org.eclipse.collections.impl.lazy.AbstractLazyIterable;
import org.eclipse.collections.impl.list.mutable.FastList;

import java.util.Iterator;
import java.util.NoSuchElementException;

/**
 * A lazy collection that computes each of its values once: what a {@code let} bound to a lazy chain holds. Values
 * are computed as far as they are read and kept, so a second read, or a read stopped early and taken up again,
 * computes nothing twice and gives the same instances. Read as a whole ({@link #forced}) it is the list it stands
 * for. Not for use across threads.
 */
public final class PureLazyOnce<T> extends AbstractLazyIterable<T>
{
    private final MutableList<T> computed = FastList.newList();
    // What is left to compute; null once all of it is.
    private Iterator<T> remaining;

    public PureLazyOnce(Iterable<T> source)
    {
        this.remaining = source.iterator();
    }

    /** The whole of it, as a list: the values already computed, then the rest. */
    public MutableList<T> forced()
    {
        if (this.remaining != null)
        {
            Iterator<T> rest = this.remaining;
            this.remaining = null;
            rest.forEachRemaining(this.computed::add);
        }
        return this.computed;
    }

    private boolean has(int index)
    {
        if (index < this.computed.size())
        {
            return true;
        }
        if (this.remaining == null || !this.remaining.hasNext())
        {
            this.remaining = null;
            return false;
        }
        this.computed.add(this.remaining.next());
        return true;
    }

    @Override
    public Iterator<T> iterator()
    {
        return new Iterator<T>()
        {
            private int next;

            @Override
            public boolean hasNext()
            {
                return PureLazyOnce.this.has(this.next);
            }

            @Override
            public T next()
            {
                if (!hasNext())
                {
                    throw new NoSuchElementException();
                }
                return PureLazyOnce.this.computed.get(this.next++);
            }
        };
    }

    @Override
    public void each(Procedure<? super T> procedure)
    {
        forced().each(procedure);
    }

    @Override
    public int size()
    {
        return forced().size();
    }

    @Override
    public boolean isEmpty()
    {
        return !has(0);
    }

    @Override
    public T getFirst()
    {
        return has(0) ? this.computed.get(0) : null;
    }

    @Override
    public T getLast()
    {
        return forced().getLast();
    }

    @Override
    public MutableList<T> toList()
    {
        return forced();
    }
}
