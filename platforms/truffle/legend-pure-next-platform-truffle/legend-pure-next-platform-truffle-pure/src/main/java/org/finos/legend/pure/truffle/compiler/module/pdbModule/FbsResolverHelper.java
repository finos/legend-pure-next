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

package org.finos.legend.pure.truffle.compiler.module.pdbModule;

import org.finos.legend.pure.truffle.execution.PureDynamicObject;
import org.finos.legend.pure.truffle.execution.PropertyAccessor;
import org.finos.legend.pure.truffle.compiler.module.MetadataAccess;
import org.finos.legend.pure.truffle.execution.types.PureSequence;

/**
 * Helper for resolving nested PDB elements (Properties, QualifiedProperties)
 * that aren't top-level packageable elements. These are stored in ClassDef
 * and accessed via compound paths like "pkg::ClassName.propertyName".
 */
public final class FbsResolverHelper
{
    private FbsResolverHelper() {}

    /**
     * Resolve a typed PointerRef using its kind discriminator and path segments.
     */
    /**
     * Resolve a pointer read by the TRANSLATED reader, which hands back a
     * {@code ReadPointerRef} ({@code kind} + unsplit {@code segs}) rather than
     * a flatc table. Same switch as above — PointerKind is the m3.fbs enum.
     */
    public static Object resolvePointerRef(long kind, java.util.List<String> segs, MetadataAccess resolver)
    {
        if (segs == null || segs.isEmpty())
        {
            return null;
        }
        return switch ((int) kind)
        {
            case 0 ->
            {
                String p = segs.get(0);
                Object r = resolver.getElement(p);
                if (r == null && p.contains("."))
                {
                    r = resolveNestedElement(p, resolver);
                }
                if (r == null) System.err.println("[PTR-FAIL] Element kind=0 path=" + p);
                yield r;
            }
            case 1 -> segs.size() > 1 ? resolveProperty(segs.get(0), segs.get(1), resolver) : null;
            case 2 -> segs.size() > 1 ? resolveQualifiedProperty(segs.get(0), segs.get(1), resolver) : null;
            case 3 -> segs.size() > 1 ? resolveStereotype(segs.get(0), segs.get(1), resolver) : null;
            case 4 -> segs.size() > 1 ? resolveTag(segs.get(0), segs.get(1), resolver) : null;
            default -> null;
        };
    }

    private static Object resolveProperty(String ownerPath, String propName, MetadataAccess resolver)
    {
        Object owner = resolver.getElement(ownerPath);
        if (owner != null)
        {
            Object result = searchPropertyList(owner, "properties", propName);
            if (result == null)
            {
                result = searchPropertyList(owner, "propertiesFromAssociations", propName);
            }
            return result;
        }
        return null;
    }

    private static Object resolveQualifiedProperty(String ownerPath, String qpName, MetadataAccess resolver)
    {
        Object owner = resolver.getElement(ownerPath);
        if (owner != null)
        {
            // by its id (a class may hold several qualified properties of one name); a reference by name, as
            // an 'Owner.member' path gives, is looked up as before
            Object byId = readProperty(owner, "qualifiedProperties") instanceof PureSequence seq ? firstWithId(seq, qpName) : null;
            return byId != null ? byId : searchPropertyList(owner, "qualifiedProperties", qpName);
        }
        return null;
    }

    private static Object firstWithId(PureSequence seq, String id)
    {
        for (int i = 0; i < seq.size(); i++)
        {
            Object item = seq.getBoxed(i);
            if (id.equals(readProperty(item, "id")))
            {
                return item;
            }
        }
        return null;
    }

    private static Object resolveStereotype(String profilePath, String stereoName, MetadataAccess resolver)
    {
        Object owner = resolver.getElement(profilePath);
        if (owner != null)
        {
            return searchListByValue(owner, "p_stereotypes", stereoName);
        }
        return null;
    }

    private static Object resolveTag(String profilePath, String tagName, MetadataAccess resolver)
    {
        Object owner = resolver.getElement(profilePath);
        if (owner != null)
        {
            return searchListByValue(owner, "p_tags", tagName);
        }
        return null;
    }

    /** Search a list property for an element whose value property matches the target. */
    private static Object searchListByValue(Object owner, String listName, String targetValue)
    {
        // Use PropertyAccessor + PureDynamicObject access so this works for
        // both PureDynamicObject (post-flip) and legacy XPDBHelper (which
        // implements PropertyAccessor). Reflection-on-typed-getter wouldn't
        // find _p_stereotypes / _value on PureDynamicObject because those
        // typed getters only live on the per-class XPDBHelper.
        Object list = readProperty(owner, listName);
        if (list instanceof PureSequence seq)
        {
            for (int i = 0; i < seq.size(); i++)
            {
                Object item = seq.getBoxed(i);
                Object value = readProperty(item, "value");
                if (targetValue.equals(value))
                {
                    return item;
                }
            }
        }
        return null;
    }

    private static Object readProperty(Object obj, String name)
    {
        if (obj instanceof PureDynamicObject pdo)
        {
            Object v = pdo.readProperty(name);
            return v == PropertyAccessor.ABSENT ? null : v;
        }
        if (obj instanceof PropertyAccessor accessor)
        {
            Object v = accessor.readProperty(name);
            return v == PropertyAccessor.ABSENT ? null : v;
        }
        return null;
    }

    /**
     * Resolve a nested element path by navigating to the owning class
     * and searching its properties/qualifiedProperties.
     */
    public static Object resolveNestedElement(String path, MetadataAccess resolver)
    {
        if (path == null || !path.contains("."))
        {
            return null;
        }
        int dotIdx = path.lastIndexOf('.');
        String ownerPath = path.substring(0, dotIdx);
        String memberName = path.substring(dotIdx + 1);

        Object owner = resolver.getElement(ownerPath);
        if (owner == null)
        {
            return null;
        }


        // Search by full mangled signature first (e.g. "res_String_1_"),
        // then fall back to simple name (e.g. "res") for unambiguous matches.
        Object result = searchPropertyList(owner, "qualifiedProperties", memberName);
        if (result != null) return result;
        result = searchPropertyList(owner, "properties", memberName);
        if (result != null) return result;
        result = searchPropertyList(owner, "propertiesFromAssociations", memberName);
        if (result != null) return result;
        // Enumeration values: stored in the `values` list, not `properties`.
        // E.g. `platform::pure::functions::date::DurationUnit.HOURS` resolves to
        // the HOURS enum constant on the DurationUnit Enumeration.
        return searchListByName(owner, "values", memberName);
    }

    /** Search a list property for an element whose `name` matches the target. */
    private static Object searchListByName(Object owner, String listName, String targetName)
    {
        Object list = readProperty(owner, listName);
        if (list instanceof PureSequence seq)
        {
            for (int i = 0; i < seq.size(); i++)
            {
                Object item = seq.getBoxed(i);
                Object name = readProperty(item, "name");
                if (targetName.equals(name))
                {
                    return item;
                }
            }
        }
        return null;
    }

    private static Object searchPropertyList(Object owner, String listName, String memberName)
    {
        // Use readProperty so this works for both PureDynamicObject (post-flip)
        // and legacy XPDBHelper (PropertyAccessor). Reflection-on-typed-getter
        // (`getClass().getMethod("_properties")`) fails on PureDynamicObject
        // because the typed `_X()` getters only live on the per-class XPDBHelper.
        Object list = readProperty(owner, listName);
        if (!(list instanceof PureSequence seq))
        {
            return null;
        }
        // Extract simple name from the mangled memberName
        // e.g. "res_String_1_" → "res", "fullName_Boolean_1_" → "fullName"
        String simpleName = memberName;
        int underIdx = memberName.indexOf('_');
        if (underIdx > 0)
        {
            simpleName = memberName.substring(0, underIdx);
        }

        java.util.List<Object> candidates = new java.util.ArrayList<>();
        for (int i = 0; i < seq.size(); i++)
        {
            Object item = seq.getBoxed(i);
            Object nameObj = readProperty(item, "name");
            if (!(nameObj instanceof String name))
            {
                continue;
            }
            if (memberName.equals(name))
            {
                return item; // exact match on simple name
            }
            if (simpleName.equals(name))
            {
                candidates.add(item);
            }
        }
        if (candidates.size() == 1)
        {
            return candidates.get(0);
        }
        if (candidates.size() > 1)
        {
            // Disambiguate overloaded QPs by matching parameter count
            // from the mangled signature.
            int expectedParamCount = countParamsFromSignature(memberName, simpleName);
            for (Object candidate : candidates)
            {
                Object params = readProperty(candidate, "parameters");
                if (params instanceof PureSequence ps)
                {
                    // QP params include 'this', but the signature doesn't
                    int declaredParams = ps.size() - 1;
                    if (declaredParams == expectedParamCount)
                    {
                        return candidate;
                    }
                }
            }
            // If no param-count match, return first candidate
            return candidates.get(0);
        }
        return null;
    }

    /**
     * Count the number of parameters encoded in a mangled function signature.
     * Format: "name_Type1_mult1__Type2_mult2_..._ReturnType_returnMult_"
     * Double underscore "__" separates params from return type.
     * No-arg function: "name__ReturnType_mult_" → 0 params.
     */
    private static int countParamsFromSignature(String signature, String simpleName)
    {
        // Remove the function name prefix
        String suffix = signature.substring(simpleName.length());
        // Split at "__" (double underscore)
        int dblUnder = suffix.indexOf("__");
        if (dblUnder < 0) return 0;
        String paramPart = suffix.substring(0, dblUnder);
        if (paramPart.isEmpty() || paramPart.equals("_")) return 0;
        // Each param is "_Type_mult" — count pairs separated by "_"
        // Remove leading underscore
        if (paramPart.startsWith("_")) paramPart = paramPart.substring(1);
        if (paramPart.isEmpty()) return 0;
        // Count param groups: each is "Type_mult"
        String[] parts = paramPart.split("_");
        return parts.length / 2; // type + multiplicity = 2 parts per param
    }
}
