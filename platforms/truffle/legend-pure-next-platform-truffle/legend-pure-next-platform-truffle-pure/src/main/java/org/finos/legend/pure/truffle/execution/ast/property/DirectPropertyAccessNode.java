// Copyright 2026 Goldman Sachs
// ©2026 JP Morgan Chase & Co. All rights reserved.
//
// Licensed under the Apache License, Version 2.0 (the "License");
// you may not use this file except in compliance with the License.
// You may obtain a copy of the License at
//
//      http://www.apache.org/licenses/LICENSE-2.0

package org.finos.legend.pure.truffle.execution.ast.property;

import com.oracle.truffle.api.CompilerDirectives.CompilationFinal;
import com.oracle.truffle.api.frame.VirtualFrame;
import com.oracle.truffle.api.nodes.NodeInfo;
import org.finos.legend.pure.truffle.execution.PropertyAccessor;
import org.finos.legend.pure.truffle.compiler.module.PureClassInfo;
import org.finos.legend.pure.truffle.compiler.module.PureClassRegistry;
import org.finos.legend.pure.truffle.execution.PureDynamicObject;
import org.finos.legend.pure.truffle.execution.types.PureSequence;
import org.finos.legend.pure.truffle.execution.ast.PureNode;
import org.finos.legend.pure.truffle.execution.types.RawClosure;

/**
 * Direct {@code $obj.foo} property access — emitted by
 * {@code PureASTBuilder.lowerPropertyAccess} for non-QP, non-enum property
 * reads. Folds to a constant-indexed array load under Graal PE:
 * <pre>
 *   mov rax, [pdo + slots_offset]
 *   mov rax, [rax + 16 + slotIdx*8]
 * </pre>
 *
 * <p>The slot index is baked at AST-build time via
 * {@link PureClassRegistry#globalSlot(String)} — slot indices are <b>global</b>
 * (every class with property "foo" stores it at the same slot N), so resolving
 * once at AST construction yields a constant valid for every receiver subclass.
 * That constant is stored {@code final}, which lets PE fold the array offset
 * to a literal in the compiled method.</p>
 *
 * <p>{@link RawClosure} unwrap remains a runtime-representation bridge — Pure
 * compiler types lambdas as {@code FunctionDefinition} but at runtime a
 * captured lambda is wrapped in {@code RawClosure} which isn't itself a PDO.</p>
 */
@NodeInfo(shortName = "directPropAccess")
public final class DirectPropertyAccessNode extends PureNode
{
    @Child
    private PureNode targetNode;

    @CompilationFinal
    private final String propertyName;

    /** Slot index — global, baked at AST build. {@link PureClassInfo} guarantees
     *  inheritance-preserved indices, so this int is valid for every subclass
     *  receiver. {@code final} so PE folds the array offset to a literal. */
    private final int slot;

    /**
     * Whether this read holds the only reference to the field's collection (pure/specification/IN_PLACE_UPDATE_ANALYSIS.md,
     * Fields), as AddNode reads it: COPY, IN_PLACE, or the slot of a parameter's flag. Then it reads the object's own
     * collection without making it read-only.
     */
    @CompilationFinal
    private final int updatableInPlace;

    public DirectPropertyAccessNode(PureNode targetNode, String propertyName)
    {
        this(targetNode, propertyName, org.finos.legend.pure.truffle.execution.natives.collection.AddNode.COPY);
    }

    public DirectPropertyAccessNode(PureNode targetNode, String propertyName, int updatableInPlace)
    {
        this.targetNode = targetNode;
        this.propertyName = propertyName;
        this.slot = PureClassRegistry.globalSlot(propertyName);
        this.updatableInPlace = updatableInPlace;
    }

    @Override
    public Object executeGeneric(VirtualFrame frame)
    {
        Object target = targetNode.executeGeneric(frame);
        if (target instanceof PureDynamicObject pdo)
        {
            // The mode first: an ordinary read folds this away entirely.
            if (updatableInPlace != org.finos.legend.pure.truffle.execution.natives.collection.AddNode.COPY
                    && (updatableInPlace == org.finos.legend.pure.truffle.execution.natives.collection.AddNode.IN_PLACE || frame.getValue(updatableInPlace) == Boolean.TRUE))
            {
                Object own = pdo.readOwnSlot(slot);
                if (own != null)
                {
                    return own;
                }
            }
            Object v = pdo.readSlot(slot);
            return v == null ? defaultOrEmpty(pdo) : v;
        }
        return slowPath(target);
    }

    @com.oracle.truffle.api.CompilerDirectives.TruffleBoundary
    private Object slowPath(Object target)
    {
        if (target == null || (target instanceof PureSequence ps && ps.isEmpty()))
        {
            return PureSequence.EMPTY;
        }
        if (target instanceof RawClosure rc)
        {
            Object inner = rc.lambda();
            if (inner instanceof PureDynamicObject pdo)
            {
                Object v = pdo.readSlot(slot);
                return v == null ? defaultOrEmpty(pdo) : v;
            }
            target = inner;
        }
        if (target instanceof PropertyAccessor pa)
        {
            Object v = pa.readProperty(propertyName);
            return v == null || v == PropertyAccessor.ABSENT ? PureSequence.EMPTY : v;
        }
        PropertyReadNode.refuseCollection(target, propertyName, this);
        return PureSequence.EMPTY;
    }

    /** An unset property: its default value, computed for the object now, or EMPTY when it has none. */
    @com.oracle.truffle.api.CompilerDirectives.TruffleBoundary
    private Object defaultOrEmpty(PureDynamicObject object)
    {
        return org.finos.legend.pure.truffle.execution.PureLanguage.get(this).defaultValue(object, propertyName);
    }
}
