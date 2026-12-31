// Copyright 2026 Goldman Sachs
// ©2026 JP Morgan Chase & Co. All rights reserved.
//
// Licensed under the Apache License, Version 2.0 (the "License");
// you may not use this file except in compliance with the License.
// You may obtain a copy of the License at
//
//      http://www.apache.org/licenses/LICENSE-2.0

package org.finos.legend.pure.truffle.execution;

import com.oracle.truffle.api.CompilerDirectives.TruffleBoundary;
import com.oracle.truffle.api.interop.TruffleObject;
import org.finos.legend.pure.truffle.execution.PropertyAccessor;
import org.finos.legend.pure.truffle.compiler.module.PureClassInfo;
import org.finos.legend.pure.truffle.compiler.module.PureClassRegistry;
import org.finos.legend.pure.truffle.compiler.module.MetadataAccess;
import org.finos.legend.pure.truffle.compiler.module.pdbModule.GenericFbDecoder;
import org.finos.legend.pure.truffle.execution.types.PureSequence;

import java.util.Arrays;

/**
 * Single object kind for all Pure-on-Truffle metamodel instances.
 *
 * <p>Storage is a hand-rolled {@code Object[] slots} array sized for the
 * Pure class's property count, indexed by the {@link PureClassInfo}'s
 * position of a slot. Replaces the
 * {@code DynamicObject}/{@code Shape}/{@code TriePropertyMap} path that
 * JFR pinned at ~35% of warm-time CPU.</p>
 *
 * <p>Read path under Graal PE (after AST-build slot resolution):
 * <pre>
 *   mov  rax, [pdo + slots_offset]   ; load slots field
 *   mov  rax, [rax + 16 + position*8] ; load the element
 * </pre>
 * with the position loaded from the class ({@link PureClassInfo#position}). Polymorphism-tolerant because the slot
 * index is constant per property name across every class. An array indexed by the slot itself would save that load, but
 * had 200 cells for 7 properties: a third of the memory a compile allocated.</p>
 *
 * <p>{@link #fb} carries an FB-backed source for lazy decode (PDB load
 * path). On first read of a property whose slot is {@link #LAZY},
 * the value is materialised via the schema-driven
 * {@link GenericFbDecoder} and
 * stored back in the slot.</p>
 */
public class PureDynamicObject implements PropertyAccessor, TruffleObject
{
    /** Per-class slot table — inheritance-preserved (subclass shares parent's
     *  slot indices for inherited properties). Resolved once per class at
     *  construction via {@link PureClassRegistry}. */
    public final PureClassInfo classInfo;

    /** Slot sentinel: "not yet materialised from the backing FlatBuffer".
     *  Distinct from {@code null}, which means a genuinely absent/unset
     *  value. Lives here because it is intrinsic to the slots encoding. */
    public static final Object LAZY = new Object();

    /** Per-instance property storage, indexed by {@link PureClassInfo#position}.
     *  Sized to {@code classInfo.slotCount} at construction. FB-backed
     *  instances start with every slot set to {@link #LAZY}
     *  (decode-on-first-read). Pure-built instances start with {@code null}
     *  in every slot. NON-final: a PDO constructed mid-bootstrap (its
     *  classInfo still populating — the BUILDING guard hands out partial
     *  info) sizes short; {@link #ensureSlotCapacity} grows it on the first
     *  write past the stale length once the SHARED classInfo has filled in. */
    public Object[] slots;

    /** FB-generated {@code XDef} struct (e.g. {@code PropertyDef}); null for Pure-built. */
    public final Object fb;

    /** Resolver for cross-element references in lazy decode (PointerRef, etc.). */
    public final Object resolver;

    /** Parent for {@code AncestorRef} resolution; null for top-level / Pure-built. */
    public final Object parent;

    /** The new/copy scope this instance was registered in as fresh, if any: runtime bookkeeping for the
     *  association immutability check (see {@link PureContext.FreshScope}), never a Pure value. */
    public PureContext.FreshScope freshScope;

    public PureDynamicObject(PureClassInfo classInfo, Object fb, Object resolver, Object parent)
    {
        this.classInfo = classInfo;
        this.slots = new Object[classInfo.slotCount()];
        if (fb != null && this.slots.length > 0)
        {
            // FB-backed: every property starts LAZY so the first read
            // triggers FB materialisation. Pure-built leaves slots null —
            // copy() relies on null to mean "unset", distinct from a set
            // value of {@link PureSequence#EMPTY}.
            Arrays.fill(this.slots, LAZY);
        }
        this.fb = fb;
        this.resolver = resolver;
        this.parent = parent;
    }

    /** Convenience accessor — the Pure-class path encoded in this instance. */
    public String purePath()
    {
        return classInfo.purePath;
    }

    /**
     * Direct slot read by index. Called from AST nodes that have resolved
     * the slot index at build time via {@link PureClassRegistry#globalSlot}
     * and stored it as a {@code final} int.
     *
     * <p>Returns {@code null} when this class doesn't declare a property at
     * {@code slotIdx}. Callers in Pure-semantic contexts treat null as
     * {@link PureSequence#EMPTY}.</p>
     */
    public Object readSlot(int slotIdx)
    {
        return shared(readOwnSlot(slotIdx));
    }

    /** The value at a position of {@link #slots}, for a walk over all of them. */
    public Object readAt(int position)
    {
        if (classInfo.pointer)
        {
            refuseUnresolvedPointer(classInfo.nameAt(position));
        }
        return shared(valueAt(position));
    }

    private static Object shared(Object v)
    {
        // A field's own collection read by an ordinary read is held by another from now on (IN_PLACE_UPDATE_ANALYSIS.md).
        if (v instanceof org.finos.legend.pure.truffle.execution.types.GrowableSequence own)
        {
            own.freeze();
        }
        return v;
    }

    /**
     * A slot read by a read the compiler proved holds the only reference to a field's collection: the collection
     * itself, which the reader may grow in place (pure/specification/IN_PLACE_UPDATE_ANALYSIS.md, Fields).
     */
    public Object readOwnSlot(int slotIdx)
    {
        // Pointer-access contract (see feature_pointerAccess.pure). Mirror
        // the readProperty check here because PropertyReadNode's bound-slot
        // fast path (compile-time-resolved slot index) calls readSlot
        // directly, bypassing readProperty. Matches the bootstrap
        // {@code PointerAccessGuard} rule: reading anything on a pointer
        // except its pointer-native slots ({@code path} on every pointer,
        // {@code element} on PropertyPointer/EnumPointer/TagPointer/…) means
        // a consumer skipped upstream resolution — throw.
        if (classInfo.pointer)
        {
            refuseUnresolvedPointer(slotIdx);
        }
        int position = classInfo.position(slotIdx);
        // A property the class does not have.
        return position < 0 ? null : valueAt(position);
    }

    private Object valueAt(int position)
    {
        if (position >= slots.length)
        {
            return materializeGrown(position);
        }
        Object v = slots[position];
        return v == LAZY ? materialize(position) : v;
    }

    // Boundary: inlined, its comparisons were a tenth of all the code compiled, a copy at every property read.
    @TruffleBoundary
    private void refuseUnresolvedPointer(int slot)
    {
        refuseUnresolvedPointer(org.finos.legend.pure.truffle.compiler.module.PureClassRegistry.nameOfGlobalSlot(slot));
    }

    private void refuseUnresolvedPointer(String name)
    {
        if (name != null && !isPointerNativeSlot(name))
        {
            throw new IllegalStateException(
                    "Unresolved pointer access: " + classInfo.purePath + "." + name
                            + " — pointer reached a non-pointer-native slot read. compile() should resolve every pointer via resolveAndReturnGraph before returning; check whether a producer skipped the boundary");
        }
    }

    /** Direct slot write by index. A growable collection stored so may be held by another: read-only from now on. */
    public void writeSlot(int slotIdx, Object value)
    {
        if (value instanceof org.finos.legend.pure.truffle.execution.types.GrowableSequence shared)
        {
            shared.freeze();
        }
        writeOwnSlot(slotIdx, value);
    }

    /** A slot write of a value the compiler proved updatableInPlace: a growable collection is kept as this object's own. */
    public void writeOwnSlot(int slotIdx, Object value)
    {
        int position = classInfo.position(slotIdx);
        if (position < 0)
        {
            position = classInfo.positionToWrite(slotIdx);
        }
        ensureSlotCapacity(position);
        slots[position] = value;
    }

    /** Every collection this object holds as its own, read-only from now on: a copy now holds them too. */
    public void freezeSequences()
    {
        for (Object v : slots)
        {
            if (v instanceof org.finos.legend.pure.truffle.execution.types.GrowableSequence own)
            {
                own.freeze();
            }
        }
    }

    /**
     * Grow {@link #slots} when a write targets a position past the stale length
     * of a mid-bootstrap-constructed PDO (see the {@link #slots} javadoc).
     * Grown cells start LAZY for FB-backed instances so later reads still
     * materialise from the FlatBuffer instead of reading a false null.
     */
    private void ensureSlotCapacity(int position)
    {
        if (position >= slots.length)
        {
            growSlots(position);
        }
    }

    @TruffleBoundary
    private void growSlots(int position)
    {
        int newLength = Math.max(classInfo.slotCount(), position + 1);
        Object[] grown = Arrays.copyOf(slots, newLength);
        if (fb != null)
        {
            Arrays.fill(grown, slots.length, newLength, LAZY);
        }
        slots = grown;
    }

    @TruffleBoundary
    private Object materializeGrown(int position)
    {
        // Bootstrap-cycle: this PDO was constructed before its class was
        // known. Grow slots[] and decode it once, like any LAZY slot:
        // decoding on every read was a quarter of a module compile, the
        // base-PDB metadata being built this way.
        if (fb == null || classInfo.nameAt(position) == null)
        {
            return null;
        }
        ensureSlotCapacity(position);
        return materialize(position);
    }

    @TruffleBoundary
    private Object materialize(int position)
    {
        // No name: a position that is not a property's (see nameAt).
        String name = classInfo.nameAt(position);
        if (name == null)
        {
            slots[position] = null;
            return null;
        }
        Object decoded = decodeFromFb(name);
        if (decoded == PropertyAccessor.ABSENT) decoded = null;
        slots[position] = decoded;
        return decoded;
    }

    @Override
    public Object readProperty(String name)
    {
        // Pointer-access contract (see feature_pointerAccess.pure) — see
        // readSlot for the rationale and pointer-native whitelist.
        if (classInfo.pointer && !isPointerNativeSlot(name))
        {
            throw new IllegalStateException(
                    "Unresolved pointer access: " + classInfo.purePath + "." + name
                            + " — pointer reached a non-pointer-native slot read. compile() should resolve every pointer via resolveAndReturnGraph before returning; check whether a producer skipped the boundary");
        }
        int slot = classInfo.slotIndex(name);
        if (slot >= 0 && classInfo.position(slot) < slots.length)
        {
            return readSlot(slot);
        }
        if (fb == null)
        {
            return PropertyAccessor.ABSENT;
        }
        // Decoded once and kept: every read of a property is the same collection (is.pure).
        Object kept = decodedWithoutSlot == null ? null : decodedWithoutSlot.get(name);
        if (kept != null)
        {
            return kept;
        }
        Object decoded = decodeFromFb(name);
        if (decoded != null && decoded != PropertyAccessor.ABSENT)
        {
            if (decodedWithoutSlot == null)
            {
                decodedWithoutSlot = new java.util.HashMap<>();
            }
            decodedWithoutSlot.put(name, decoded);
        }
        return decoded;
    }

    /** What this object decoded from its buffer for names it has no slot for, kept once read. */
    private java.util.Map<String, Object> decodedWithoutSlot;
    /** The default values computed for this object's unset properties, kept once read (a copy computes its own). */
    private java.util.Map<String, Object> defaults;

    /** Forget the defaults kept: this object is being changed by a copy expression, and a copy computes its own. */
    public void forgetKeptDefaults()
    {
        defaults = null;
    }

    /** The default value computed for an unset property of this object, once read; null before. */
    public Object keptDefault(String property)
    {
        return defaults == null ? null : defaults.get(property);
    }

    /** Keep the default value computed for an unset property of this object: every read is then the same (is.pure). */
    public void keepDefault(String property, Object value)
    {
        if (defaults == null)
        {
            defaults = new java.util.HashMap<>();
        }
        defaults.put(property, value);
    }

    // Slots readable on a pointer without tripping the strict guard.
    //   - `path` / `element`: pointer-native identity per m3.pure pointer
    //     hierarchy (`path` on TempCompilerPointer; `element` on
    //     PropertyPointer / QualifiedPropertyPointer / ColumnPointer /
    //     TagPointer / StereotypePointer / EnumPointer).
    //   - `classifierGenericType`: framework-required for every dispatch
    //     (match / genericType / subtypeOf). Reading it on a pointer
    //     returns whatever the producer set; a pointer with no CGT reads
    //     null and downstream getRawValueType correctly falls back to Any.
    //     Denying it would force every dispatch site to special-case
    //     pointers, which defeats the dispatch layer's purpose.
    //   - `generalizations`: framework-required for subtypeOf / linearization
    //     walks. A pointer's instance has no real ancestors at the Pure-data
    //     level (its hierarchy is metaclass-level, walked separately), so
    //     reading empty here gives the semantically correct answer (pointer
    //     IS its own type, no ancestor walk needed). Truffle's match
    //     dispatch goes through subtypeOf for every arm — bootstrap dodges
    //     it via Java instanceof on per-class generated impls — so the
    //     trip-on-pointer fires for Truffle uniquely. Silent-empty matches
    //     the pre-strict-guard working behavior here.
    private static boolean isPointerNativeSlot(String slotName)
    {
        return "path".equals(slotName)
                || "element".equals(slotName)
                || "classifierGenericType".equals(slotName)
                || "generalizations".equals(slotName);
    }

    @Override
    public void writeProperty(String name, Object value)
    {
        int slot = classInfo.slotIndex(name);
        if (slot < 0)
        {
            throw new IllegalArgumentException("writeProperty: " + classInfo.purePath
                    + " has no property '" + name + "'");
        }
        Class<?> paramType = classInfo.propTypes().get(name);
        if (paramType != null)
        {
            value = PropertyCoercion.coerce(value, paramType);
        }
        writeSlot(slot, value);
    }

    private Object decodeFromFb(String name)
    {
        if (fb == null) return null;
        // NOTE: no `fb instanceof PropertyAccessor` legacy branch here. The
        // XPDBHelper backings it served are gone, and keeping it is not just
        // dead code: with PureDynamicObject as (almost) the only remaining
        // PropertyAccessor implementor, partial evaluation devirtualizes the
        // readProperty call and inlines the phantom readSlot→decodeFromFb→
        // readProperty cycle to unbounded depth (observed: parser-mapping
        // functions bailing GraphTooBig at any cap; at a 1M cap the bailout
        // became "Too deep inlining ... recursive inlining", 331 levels).
        // Direct call — the schema-driven decoder is the ONE decode
        // implementation (the per-class Decoder registry it replaced served
        // the 74 generated helpers, all retired). Also the simplest shape
        // for partial evaluation: a static call into a @TruffleBoundary.
        return GenericFbDecoder.decode(
                name, fb, (MetadataAccess) resolver, this);
    }

    @Override
    @TruffleBoundary
    public boolean equals(Object o)
    {
        if (this == o) return true;
        if (!(o instanceof PureDynamicObject other)) return false;
        if (classInfo != other.classInfo) return false;
        String[] keys = classInfo.equalityKeys();
        if (keys == null || keys.length == 0) return false;
        for (String k : keys)
        {
            if (!java.util.Objects.equals(readProperty(k), other.readProperty(k))) return false;
        }
        return true;
    }

    @Override
    @TruffleBoundary
    public int hashCode()
    {
        String[] keys = classInfo.equalityKeys();
        if (keys == null || keys.length == 0) return System.identityHashCode(this);
        int h = 1;
        for (String k : keys)
        {
            Object v = readProperty(k);
            // Only primitive-typed equality keys contribute, matching the
            // original XPDBHelper hashCode that filtered to String/Number/Boolean
            // to avoid recursive self-references.
            if (v instanceof String || v instanceof Number || v instanceof Boolean)
            {
                h = 31 * h + v.hashCode();
            }
        }
        return h;
    }
}
