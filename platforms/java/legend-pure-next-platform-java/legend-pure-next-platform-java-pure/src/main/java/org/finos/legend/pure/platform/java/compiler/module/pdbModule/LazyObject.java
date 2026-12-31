// Copyright 2026 Goldman Sachs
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

package org.finos.legend.pure.platform.java.compiler.module.pdbModule;

import org.eclipse.collections.api.factory.Lists;
import org.finos.legend.pure.m3.platform.pure.pdb.reader.FbsNode;

import java.util.List;

/**
 * An object read from a PDB: backed by a FlatBuffer node, each property decoded on first access and kept (by
 * {@link BuiltObject}, in the field of its generated class). {@code parent} is the object whose property holds this
 * one, which is what an AncestorRef (a back-reference up the write stack) resolves against.
 *
 * <p>A value set on it overrides the stored one, and a copy shares the node: a copy of a PDB element keeps reading
 * its other properties lazily.</p>
 */
public abstract class LazyObject extends BuiltObject
{
    PdbRuntime runtime;
    FbsNode node;
    /** The element path this object was read from, when it is a top-level element. */
    String elementPath;
    LazyObject parent;
    /** The object read from the PDB that this one is, or is a copy of: the two hold the same objects. */
    LazyObject original = this;

    @Override
    final List<Object> __decoded(String property)
    {
        return node == null ? Lists.fixedSize.empty() : org.finos.legend.pure.platform.java.runtime.PureCollections.mutable(runtime.read(this, property));
    }

    @Override
    final boolean __isBacked()
    {
        return node != null;
    }

    @Override
    final void __copyBackingInto(BuiltObject copy)
    {
        // A copy is of the same generated class: a LazyObject too.
        LazyObject lazy = (LazyObject) copy;
        lazy.runtime = runtime;
        lazy.node = node;
        lazy.parent = parent;
        lazy.original = original;
    }
}
