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
import com.oracle.truffle.api.nodes.Node;
import org.finos.legend.pure.truffle.execution.PureLanguage;
import org.finos.legend.pure.truffle.execution.PropertyAccessor;
import org.finos.legend.pure.truffle.compiler.module.PureClassRegistry;
import org.finos.legend.pure.truffle.execution.PureDynamicObject;
import org.finos.legend.pure.truffle.execution.ast.PureException;
import org.finos.legend.pure.truffle.compiler.helper._PackageableElement;
import org.finos.legend.pure.truffle.execution.types.PureSequence;
import org.finos.legend.pure.truffle.execution.types.RawClosure;

/**
 * Helper for dynamic-name property reads ({@code execute(target, propName)} —
 * propName from a runtime expression) and bound-name reads (literal name
 * baked at AST-build time via {@link #PropertyReadNode(String)}).
 *
 * <p>Post custom-storage pivot, reads go through {@link PureDynamicObject#readProperty}
 * (slot lookup via {@code classInfo.slotIndex}) or the legacy
 * {@link PropertyAccessor#readProperty} for non-PDO targets like
 * {@link org.finos.legend.pure.truffle.execution.types.MapImpl}.</p>
 *
 * <p>{@link #ABSENT} is the sentinel returned by {@link #executeOrAbsent} for
 * "no such property on this class" — callers that need to distinguish that
 * from a present-but-null property use the {@code OrAbsent} variant.</p>
 */
public final class PropertyReadNode extends Node
{
    public static final Object ABSENT = PropertyAccessor.ABSENT;

    @CompilationFinal
    private final String boundName;

    /** Slot index when {@link #boundName} is set — global, baked once and
     *  valid for every PDO receiver. {@code -1} when not bound. */
    private final int boundSlot;

    public PropertyReadNode()
    {
        this.boundName = null;
        this.boundSlot = -1;
    }

    public PropertyReadNode(String propertyName)
    {
        this.boundName = propertyName;
        this.boundSlot = PureClassRegistry.globalSlot(propertyName);
    }

    /**
     * Read returning {@link org.finos.legend.pure.truffle.execution.types.PureSequence#EMPTY}
     * for "not present" or "unset". Uses the blind-slot fast path: even when
     * this receiver class doesn't declare the property, {@code slots[]} is
     * either out-of-range (returns null → normalized to EMPTY) or holds
     * null (unset → EMPTY) — both correct under "execute" semantics.
     */
    public Object execute(Object target, String propName)
    {
        if (boundName != null && target instanceof PureDynamicObject pdo)
        {
            Object v = pdo.readSlot(boundSlot);
            return v == null ? defaultOrEmpty(pdo, boundName) : v;
        }
        Object result = executeOrAbsent(target, propName);
        if (result == null && target instanceof PureDynamicObject pdo)
        {
            return defaultOrEmpty(pdo, boundName != null ? boundName : propName);
        }
        return result == ABSENT || result == null ? PureSequence.EMPTY : result;
    }

    /**
     * Read returning {@link #ABSENT} for "property not declared by this
     * receiver type". Callers (notably {@code RawPropertyAccessNode}'s
     * Enumeration fallback) rely on ABSENT to distinguish "missing
     * property" from "present but empty". A null slot is indistinguishable
     * from a real EMPTY value here — must verify the receiver class
     * actually declares the property via {@link PureDynamicObject#readProperty}.
     */
    public Object executeOrAbsent(Object target, String propName)
    {
        if (target == null)
        {
            return org.finos.legend.pure.truffle.execution.types.PureSequence.EMPTY;
        }
        if (target instanceof RawClosure rc)
        {
            target = rc.lambda();
            if (target == null) return ABSENT;
        }
        String name = (boundName != null) ? boundName : propName;
        if (target instanceof PureDynamicObject pdo)
        {
            return pdo.readProperty(name);
        }
        if (target instanceof PropertyAccessor pa)
        {
            return pa.readProperty(name);
        }
        refuseCollection(target, name, this);
        return ABSENT;
    }

    /**
     * Fails for a collection holding values: a property is read of one object, the compiler maps the read over anything
     * else. One getting here comes from a function that does not give the one value its type says.
     */
    @com.oracle.truffle.api.CompilerDirectives.TruffleBoundary
    static void refuseCollection(Object target, String property, Node location)
    {
        int size = target instanceof PureSequence sequence ? sequence.size() : target instanceof java.util.List<?> list ? list.size() : 0;
        if (size > 0)
        {
            throw new PureException("Cannot read the property '" + property + "' of a collection (size " + size + "): one object is expected", location);
        }
    }

    /** An unset property: its default value, computed for the object now, or EMPTY when it has none. */
    @com.oracle.truffle.api.CompilerDirectives.TruffleBoundary
    private static Object defaultOrEmpty(PureDynamicObject object, String property)
    {
        return org.finos.legend.pure.truffle.execution.PureLanguage.get(null).defaultValue(object, property);
    }
}
