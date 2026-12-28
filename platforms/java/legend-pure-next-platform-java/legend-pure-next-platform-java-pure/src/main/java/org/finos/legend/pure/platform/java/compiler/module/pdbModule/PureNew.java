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
import java.util.ArrayDeque;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.function.Supplier;

/**
 * Construction semantics of {@code ^X(...)} / {@code ^$x(...)}, ported from the
 * Truffle runtime (PureContext's fresh-scope and construction stacks,
 * NewWithKeysNode's verifyAssocPropsAreFresh and setReverseAssociationPointers).
 *
 * <p>{@link #run} keeps a construction frame — what {@code ~}, {@code ~.~} read
 * through {@link #self} — and a fresh scope: the result registers into the
 * enclosing scope, so a value built anywhere inside an outer construction (a
 * fold or map lambda included) may be assigned to one of its association
 * properties. A class's generated {@code _pureFinish()} checks that with
 * {@link #checkFresh} and links the reverse ends with {@link #link}.</p>
 */
public final class PureNew
{
    private static final ArrayDeque<IdentityHashMap<Object, Boolean>> SCOPES = new ArrayDeque<>();
    private static final ArrayDeque<Object> CONSTRUCTION = new ArrayDeque<>();
    private static final List<PureObject> MADE = Lists.mutable.empty();
    // Everything made or copied within the outermost construction, however deep: a scope forgets what is made within
    // the constructions it holds.
    private static IdentityHashMap<Object, Boolean> WITHIN = new IdentityHashMap<>();

    private PureNew()
    {
    }

    public static Object run(Object instance, Supplier<?> body)
    {
        SCOPES.push(new IdentityHashMap<>());
        CONSTRUCTION.push(instance);
        Object result = null;
        try
        {
            result = body.get();
            return result;
        }
        finally
        {
            CONSTRUCTION.pop();
            SCOPES.pop();
            if (!SCOPES.isEmpty())
            {
                if (result != null)
                {
                    SCOPES.peek().put(result, Boolean.TRUE);
                    WITHIN.put(result, Boolean.TRUE);
                }
            }
            else
            {
                List<PureObject> made = List.copyOf(MADE);
                MADE.clear();
                // A new table, not clear(), which goes through the whole capacity: a large expression leaves it large.
                if (!WITHIN.isEmpty())
                {
                    WITHIN = new IdentityHashMap<>();
                }
                if (result != null)
                {
                    made.forEach(PureObject::__checkAssociations);
                }
            }
        }
    }

    /**
     * What {@code ^X(...)} made, of a class with association properties: both ends of every association are set once
     * the outermost construction is complete, and each then has as many values as it says.
     */
    public static Object made(Object instance)
    {
        if (instance instanceof PureObject object)
        {
            if (SCOPES.isEmpty())
            {
                object.__checkAssociations();
            }
            else
            {
                MADE.add(object);
            }
        }
        return instance;
    }

    /** An association property that has not as many values as it says; null when it has. No upper bound is -1. */
    public static String violation(Object values, String type, String property, long lower, long upper)
    {
        int count = items(values).size();
        if (upper != -1 && count > upper)
        {
            throw tooMany(type, property, bounds(lower, upper), count);
        }
        return count >= lower ? null : "'" + property + "' requires " + bounds(lower, upper) + (lower == 1 && upper == 1 ? " value" : " values") + ", got " + count;
    }

    public static void checkViolations(String type, String... violations)
    {
        String found = org.eclipse.collections.api.factory.Lists.fixedSize.of(violations).select(java.util.Objects::nonNull).makeString(", ");
        if (!found.isEmpty())
        {
            throw new RuntimeException("Error instantiating class '" + type + "'.  The following properties have multiplicity violations: " + found);
        }
    }

    private static RuntimeException tooMany(String type, String property, String bounds, int count)
    {
        return new RuntimeException("Error instantiating the type '" + type + "'. The property '" + property
                + "' has a multiplicity range of [" + bounds + "] when the given list has a cardinality equal to " + count);
    }

    private static String bounds(long lower, long upper)
    {
        return lower == upper ? String.valueOf(lower) : lower + ".." + (upper == -1 ? "*" : upper);
    }

    private static boolean isFresh(Object value)
    {
        return Lists.mutable.withAll(SCOPES).anySatisfy(scope -> scope.containsKey(value));
    }

    /**
     * Notes an object as built here, for a construction that needs no scope of its own (none of its keys sets an
     * association property or reads {@code ~}): an enclosing construction may give it to one of its association
     * properties. Nothing to note when no construction encloses it.
     */
    public static Object fresh(Object instance)
    {
        if (!SCOPES.isEmpty())
        {
            SCOPES.peek().put(instance, Boolean.TRUE);
            WITHIN.put(instance, Boolean.TRUE);
        }
        return instance;
    }

    /** The object under construction {@code up} levels out: 0 for {@code ~}, 1 for {@code ~.~}. */
    public static Object self(int up)
    {
        Iterator<Object> frames = CONSTRUCTION.iterator();
        for (int i = 0; i < up; i++)
        {
            frames.next();
        }
        return frames.next();
    }

    public static void checkFresh(Object value, String property, String classPath)
    {
        for (Object item : items(value))
        {
            if (item != null && !isFresh(item))
            {
                throw new RuntimeException("Immutability violation: association property '" + property + "' on '" + classPath
                        + "' must be instantiated within the new/copy expression. Use `" + property + " = ^Type(...)`, `"
                        + property + " = ^$x()`, or `" + property + " = []`.");
            }
        }
    }

    /** {@code required}: whether the other end is [1], not [0..1], when it is not of many. */
    public static void link(Object targets, String reverseProperty, boolean many, boolean required, Object self)
    {
        for (Object target : items(targets))
        {
            if (target == null)
            {
                continue;
            }
            // The other end of the association, on an object this construction made: set (or appended to) by name.
            if (!(target instanceof PureObject object))
            {
                throw new RuntimeException("Cannot set association property '" + reverseProperty + "' on " + target.getClass().getSimpleName());
            }
            // An end of one value is given this one: another made within the same expression is one too many; one a copy
            // comes with is replaced.
            List<Object> held = many ? List.of() : object.__storedValues(reverseProperty);
            if (!held.isEmpty() && held.get(0) != self && WITHIN.containsKey(held.get(0)))
            {
                String path = object._purePath();
                throw tooMany(path.substring(path.lastIndexOf(':') + 1), reverseProperty, required ? "1" : "0..1", 2);
            }
            object.__link(reverseProperty, many, self);
        }
    }

    private static List<?> items(Object value)
    {
        return value instanceof List<?> list ? list : value == null ? Lists.fixedSize.empty() : Lists.fixedSize.of(value);
    }
}
