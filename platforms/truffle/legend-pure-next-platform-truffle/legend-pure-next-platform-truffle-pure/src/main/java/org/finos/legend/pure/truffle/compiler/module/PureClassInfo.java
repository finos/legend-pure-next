// Copyright 2026 Goldman Sachs
// ©2026 JP Morgan Chase & Co. All rights reserved.
//
// Licensed under the Apache License, Version 2.0 (the "License");
// you may not use this file except in compliance with the License.
// You may obtain a copy of the License at
//
//      http://www.apache.org/licenses/LICENSE-2.0

package org.finos.legend.pure.truffle.compiler.module;

import java.util.concurrent.ConcurrentHashMap;

/**
 * Per–Pure-class slot layout.
 *
 * <p>Slot indices are <b>globally consistent</b>: each property name has
 * exactly one slot index across the entire program, assigned by
 * {@link PureClassRegistry#globalSlot} on first encounter. So if {@code "name"}
 * is at slot 5, every class that has a {@code "name"} property stores it at
 * slot 5. Subclasses thus share their parents' slot indices for inherited
 * properties — a polymorphic call site reading {@code "name"} on a static type
 * {@code A} works for every subtype of {@code A} that has {@code "name"},
 * because all of them use slot 5.</p>
 *
 * <p>An object only has cells for the properties of its class: a slot index
 * is not an index in its {@code slots[]} but is turned into one by
 * {@link #position}. The positions follow the order of the slot indices.</p>
 */
public final class PureClassInfo
{
    public final String purePath;

    /** The number of cells of an instance: one per property (own + inherited). */
    private volatile int slotCount = 0;

    /** Slot index → position in an instance's {@code slots[]} plus one, 0 (or past the end) when the class has none.
     *  Never changed once set, but replaced by a longer one; a position given is never taken back. */
    private volatile short[] positionBySlot = new short[0];

    /** An instance is a pointer: of its properties, only its own may be read before it is resolved. */
    public final boolean pointer;

    /** Name → slot index for properties this class declares (own + inherited).
     *  Indices are global — shared across all classes that have the same
     *  property name. */
    private final ConcurrentHashMap<String, Integer> slotByName = new ConcurrentHashMap<>();

    /** Position → property name, null for a position given before the class was known to a slot it turned out not to
     *  have. Used by {@link PureDynamicObject#materialize} to look up the name for FB decode. */
    private volatile String[] nameByPosition = EMPTY_NAMES;

    private volatile String[] propertyNames = EMPTY_NAMES;
    private volatile java.util.Map<String, Class<?>> propTypes = java.util.Map.of();
    private volatile String[] equalityKeys = EMPTY_NAMES;
    private volatile AssociationEnd[] associationEnds = new AssociationEnd[0];
    private volatile boolean populated = false;

    /** A property the class has from an association (own + inherited); {@code upper} is -1 when there is no upper bound. */
    public record AssociationEnd(String name, long lower, long upper, boolean hasDefault)
    {
        public String bounds()
        {
            return lower == upper ? String.valueOf(lower) : lower + ".." + (upper == -1 ? "*" : upper);
        }
    }

    private static final String[] EMPTY_NAMES = new String[0];

    PureClassInfo(String purePath)
    {
        this.purePath = purePath;
        this.pointer = purePath != null && purePath.startsWith("platform::pure::metamodel::pointer::");
    }

    /** Before {@link #populate}, which is what lets the class be read. */
    void associationEnds(AssociationEnd[] ends) { this.associationEnds = ends; }

    synchronized void populate(String[] propertyNames, java.util.Map<String, Integer> globalSlots,
                  java.util.Map<String, Class<?>> propTypes, String[] equalityKeys)
    {
        for (String n : propertyNames)
        {
            Integer idx = globalSlots.get(n);
            if (idx != null) slotByName.put(n, idx);
        }
        int[] slots = slotByName.values().stream().mapToInt(Integer::intValue).sorted().toArray();
        for (int slot : slots) positionToWrite(slot);
        String[] names = new String[slotCount];
        for (var e : slotByName.entrySet()) names[position(e.getValue())] = e.getKey();
        this.nameByPosition = names;
        this.propertyNames = propertyNames;
        this.propTypes = propTypes;
        this.equalityKeys = equalityKeys != null ? equalityKeys : EMPTY_NAMES;
        this.populated = true;
    }

    boolean isPopulated() { return populated; }

    /** Slot-array size for this class's PDO instances. */
    public int slotCount() { return slotCount; }

    /** Where an instance holds the property of this slot index, -1 when the class does not have it. */
    public int position(int slot)
    {
        short[] positions = positionBySlot;
        return slot < positions.length ? positions[slot] - 1 : -1;
    }

    /** The same, giving the slot a position when it has none: the first packages are written before the class Package
     *  is known. */
    @com.oracle.truffle.api.CompilerDirectives.TruffleBoundary
    public synchronized int positionToWrite(int slot)
    {
        int position = position(slot);
        if (position < 0)
        {
            position = slotCount;
            short[] positions = java.util.Arrays.copyOf(positionBySlot, Math.max(positionBySlot.length, slot + 1));
            positions[slot] = (short) (position + 1);
            slotCount = position + 1;
            positionBySlot = positions;
        }
        return position;
    }

    /** Flat list of property names this class declares (own + inherited).
     *  Used for serialisation / debugging. */
    public String[] propertyNames() { return propertyNames; }

    /** The property name at a position of an instance, null when it has none: the class is not known yet, or does not
     *  have the property written there before it was. */
    public String nameAt(int position)
    {
        String[] names = nameByPosition;
        return position < names.length ? names[position] : null;
    }

    public java.util.Map<String, Class<?>> propTypes() { return propTypes; }

    public String[] equalityKeys() { return equalityKeys; }

    public AssociationEnd[] associationEnds() { return associationEnds; }

    /** Resolve a property name to its slot index, or {@code -1} when this
     *  class doesn't declare it. Slot indices are global — the same name
     *  gets the same index across every class that has it. */
    @com.oracle.truffle.api.CompilerDirectives.TruffleBoundary
    public int slotIndex(String name)
    {
        Integer i = slotByName.get(name);
        return i == null ? -1 : i;
    }
}
