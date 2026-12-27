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

/**
 * {@code fold} specialization with the lambda body inlined as a
 * {@code @Child}. The body executes against a fresh sub-frame built from
 * the lambda's own {@link FrameDescriptor} — Truffle PE virtualizes the
 * sub-frame when it doesn't escape, so the slot writes become Java
 * locals in the JIT'd hot loop.
 *
 * <p>No CallTarget, no Object[] args alloc, no per-iter
 * {@code OptimizedCallTarget.callBoundary}. The body's
 * {@code FrameVariableReadNode}s use the lambda's own slot indices, so
 * we reuse the body as already lowered for the lambda's normal CallTarget
 * path — no re-lowering, no slot-override stack.</p>
 */
@NodeInfo(shortName = "inlineFold")
public final class InlineFoldNode extends PureNode implements org.finos.legend.pure.truffle.execution.ast.InlinesLambdas
{
    @Child private PureNode collection;
    @Child private PureNode seed;
    @Children private final PureNode[] body;

    @CompilationFinal private final FrameDescriptor lambdaDescriptor;
    @CompilationFinal private final int elemSlot;
    @CompilationFinal private final int accSlot;

    /** Lambda open-var slot (in lambda's descriptor) paired with the
     *  caller-frame slot it sources from. Bound once before the loop. */
    @CompilationFinal(dimensions = 1) private final int[] callerSlots;
    @CompilationFinal(dimensions = 1) private final int[] lambdaSlots;

    private static final Object[] EMPTY_ARGS = new Object[0];

    /**
     * Updatability of the accumulator (pure/specification/IN_PLACE_UPDATE_ANALYSIS.md): the lambda-frame slot of its flag (-1 when
     * the body reads none); whether the start value is updatable in place (AddNode's COPY, IN_PLACE, or a caller-frame flag slot);
     * whether a step's result is updatable in place, or is whenever its accumulator was.
     */
    @CompilationFinal private final int accFlagSlot;
    @CompilationFinal private final int elementFlagSlot;
    @CompilationFinal private final int seedUpdatableInPlace;
    @CompilationFinal private final boolean stepResultUpdatableInPlace;
    @CompilationFinal private final boolean stepResultUpdatableInPlaceIfAccumulator;

    public InlineFoldNode(PureNode collection,
                          PureNode seed,
                          PureNode[] body,
                          FrameDescriptor lambdaDescriptor,
                          int elemSlot,
                          int accSlot,
                          int[] callerSlots,
                          int[] lambdaSlots)
    {
        this(collection, seed, body, lambdaDescriptor, elemSlot, accSlot, callerSlots, lambdaSlots, -1, AddNode.COPY, false, false, -1);
    }

    public InlineFoldNode(PureNode collection,
                          PureNode seed,
                          PureNode[] body,
                          FrameDescriptor lambdaDescriptor,
                          int elemSlot,
                          int accSlot,
                          int[] callerSlots,
                          int[] lambdaSlots,
                          int accFlagSlot,
                          int seedUpdatableInPlace,
                          boolean stepResultUpdatableInPlace,
                          boolean stepResultUpdatableInPlaceIfAccumulator,
                          int elementFlagSlot)
    {
        this.accFlagSlot = accFlagSlot;
        this.elementFlagSlot = elementFlagSlot;
        this.seedUpdatableInPlace = seedUpdatableInPlace;
        this.stepResultUpdatableInPlace = stepResultUpdatableInPlace;
        this.stepResultUpdatableInPlaceIfAccumulator = stepResultUpdatableInPlaceIfAccumulator;
        this.collection = collection;
        this.seed = seed;
        this.body = body;
        this.lambdaDescriptor = lambdaDescriptor;
        this.elemSlot = elemSlot;
        this.accSlot = accSlot;
        this.callerSlots = callerSlots;
        this.lambdaSlots = lambdaSlots;
    }

    @Override
    public Object executeGeneric(VirtualFrame frame)
    {
        Object col = collection.executeGeneric(frame);
        int sz = CollectionHelper.size(col);
        Object acc = seed.executeGeneric(frame);
        if (sz == 0)
        {
            return acc;
        }
        VirtualFrame sub = Truffle.getRuntime().createVirtualFrame(EMPTY_ARGS, lambdaDescriptor);
        bindCaptures(frame, sub);
        boolean updatableInPlace = seedUpdatableInPlace == AddNode.IN_PLACE || seedUpdatableInPlace >= 0 && frame.getValue(seedUpdatableInPlace) == Boolean.TRUE;
        for (int i = 0; i < sz; i++)
        {
            sub.setObject(elemSlot, CollectionHelper.at(col, i));
            sub.setObject(accSlot, acc);
            if (elementFlagSlot >= 0)
            {
                sub.setObject(elementFlagSlot, Boolean.TRUE);
            }
            if (accFlagSlot >= 0)
            {
                sub.setObject(accFlagSlot, updatableInPlace);
                updatableInPlace = stepResultUpdatableInPlace || stepResultUpdatableInPlaceIfAccumulator && updatableInPlace;
            }
            Object result = null;
            for (int b = 0; b < body.length; b++)
            {
                result = body[b].executeGeneric(sub);
            }
            acc = result;
        }
        return acc;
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
        return child != collection && child != seed;
    }
}
