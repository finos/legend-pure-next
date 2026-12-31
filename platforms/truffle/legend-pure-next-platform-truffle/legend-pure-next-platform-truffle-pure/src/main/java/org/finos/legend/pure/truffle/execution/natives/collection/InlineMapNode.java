// Copyright 2026 Goldman Sachs
// ©2026 JP Morgan Chase & Co. All rights reserved.
//
// Licensed under the Apache License, Version 2.0 (the "License");
// you may not use this file except in compliance with the License.
// You may obtain a copy of the License at
//
//      http://www.apache.org/licenses/LICENSE-2.0

package org.finos.legend.pure.truffle.execution.natives.collection;

import com.oracle.truffle.api.CompilerDirectives.CompilationFinal;
import com.oracle.truffle.api.Truffle;
import com.oracle.truffle.api.frame.FrameDescriptor;
import com.oracle.truffle.api.frame.VirtualFrame;
import com.oracle.truffle.api.nodes.ExplodeLoop;
import com.oracle.truffle.api.nodes.NodeInfo;
import org.finos.legend.pure.truffle.execution.ast.PureNode;
import org.finos.legend.pure.truffle.execution.types.ObjectSequence;
import org.finos.legend.pure.truffle.execution.types.PureSequence;

/** {@code map} with body inlined as {@code @Child}. Subframe pattern —
 *  see {@link InlineFoldNode}. Collects per-iter results into an
 *  {@link ObjectSequence}. Element results may themselves be sequences
 *  ({@code [m]} multiplicity case); those are flattened into the output. */
@NodeInfo(shortName = "inlineMap")
public final class InlineMapNode extends PureNode implements org.finos.legend.pure.truffle.execution.ast.InlinesLambdas
{
    @Child private PureNode collection;
    @Children private final PureNode[] body;
    @CompilationFinal private final FrameDescriptor lambdaDescriptor;
    @CompilationFinal private final int elemSlot;
    @CompilationFinal(dimensions = 1) private final int[] callerSlots;
    @CompilationFinal(dimensions = 1) private final int[] lambdaSlots;
    /** The element parameter's flag, set when the list alone holds its elements; -1 otherwise. */
    @CompilationFinal private final int elementFlagSlot;

    /** The map of {@code [m]}: the image of one value is one value, not a collection of it. */
    private final boolean keepsMultiplicity;

    private static final Object[] EMPTY_ARGS = new Object[0];

    public InlineMapNode(PureNode collection, PureNode[] body,
                         FrameDescriptor lambdaDescriptor, int elemSlot,
                         int[] callerSlots, int[] lambdaSlots, int elementFlagSlot, boolean keepsMultiplicity)
    {
        this.collection = collection;
        this.body = body;
        this.lambdaDescriptor = lambdaDescriptor;
        this.elemSlot = elemSlot;
        this.callerSlots = callerSlots;
        this.lambdaSlots = lambdaSlots;
        this.elementFlagSlot = elementFlagSlot;
        this.keepsMultiplicity = keepsMultiplicity;
    }

    @Override
    public Object executeGeneric(VirtualFrame frame)
    {
        Object col = collection.executeGeneric(frame);
        int sz = CollectionHelper.size(col);
        if (sz == 0) return PureSequence.EMPTY;
        VirtualFrame sub = Truffle.getRuntime().createVirtualFrame(EMPTY_ARGS, lambdaDescriptor);
        bindCaptures(frame, sub);
        boolean isOneValue = keepsMultiplicity && CollectionHelper.isOneValue(col);
        java.util.ArrayList<Object> out = new java.util.ArrayList<>(sz);
        for (int i = 0; i < sz; i++)
        {
            sub.setObject(elemSlot, CollectionHelper.at(col, i));
            if (elementFlagSlot >= 0)
            {
                sub.setObject(elementFlagSlot, Boolean.TRUE);
            }
            Object result = null;
            for (int b = 0; b < body.length; b++)
            {
                result = body[b].executeGeneric(sub);
            }
            // Here rather than before the loop: the JIT copies the body at each place that runs it.
            if (isOneValue) return result;
            if (result == null) continue;
            if (result instanceof PureSequence ps)
            {
                for (int k = 0; k < ps.size(); k++) add(out, ps.getBoxed(k));
            }
            else
            {
                add(out, result);
            }
        }
        return sequence(out);
    }

    @com.oracle.truffle.api.CompilerDirectives.TruffleBoundary
    static void add(java.util.ArrayList<Object> values, Object value)
    {
        values.add(value);
    }

    @com.oracle.truffle.api.CompilerDirectives.TruffleBoundary
    static PureSequence sequence(java.util.ArrayList<Object> values)
    {
        return new ObjectSequence(values.toArray());
    }

    @ExplodeLoop
    private void bindCaptures(VirtualFrame from, VirtualFrame to)
    {
        for (int i = 0; i < callerSlots.length; i++)
        {
            to.setObject(lambdaSlots[i], from.getObject(callerSlots[i]));
        }
    }

    @Override
    public boolean isLambdaBody(com.oracle.truffle.api.nodes.Node child)
    {
        return child != collection;
    }
}
