// Copyright 2024 Goldman Sachs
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

package org.finos.legend.pure.truffle.execution.natives.meta;

import com.oracle.truffle.api.frame.VirtualFrame;
import com.oracle.truffle.api.nodes.NodeInfo;
import org.finos.legend.pure.truffle.execution.ast.PureNode;
import org.finos.legend.pure.truffle.compiler.module.MetadataAccess;

/**
 * {@code copy(T[1]) : T[1]}.
 * Shallow copy with no property overrides.
 */
@NodeInfo(shortName = "copySimple")
public final class CopySimpleNode extends PureNode
{

    private static final int SLOT_CLASSIFIER_GENERIC_TYPE = org.finos.legend.pure.truffle.compiler.module.PureClassRegistry.globalSlot("classifierGenericType");
    private static final int SLOT_OWNER = org.finos.legend.pure.truffle.compiler.module.PureClassRegistry.globalSlot("owner");
    private static final int SLOT_TYPE = org.finos.legend.pure.truffle.compiler.module.PureClassRegistry.globalSlot("type");
    private static final int SLOT_TYPE_ARGUMENTS = org.finos.legend.pure.truffle.compiler.module.PureClassRegistry.globalSlot("typeArguments");
    @Child
    private PureNode child;

    public CopySimpleNode(PureNode child)
    {
        this.child = child;
    }

    @Override
    public Object executeGeneric(VirtualFrame frame)
    {
        // Simple copy has no keys, so no immutability check is needed — but
        // it still participates in the fresh-scope stack so its product
        // registers in the enclosing new/copy expression's scope.
        var eval = org.finos.legend.pure.truffle.execution.PureLanguage.get(this);
        eval.pushFreshScope();
        Object copyResult = null;
        try
        {
            Object source = child.executeGeneric(frame);
            Object original = org.finos.legend.pure.truffle.execution.types.RawClosure.copied(source);
            copyResult = doCopy(original, getResolver());
            return source == original ? copyResult : org.finos.legend.pure.truffle.execution.types.RawClosure.capturingAs(source, copyResult,
                    org.finos.legend.pure.truffle.execution.PureContext.openVariableNames(copyResult));
        }
        finally
        {
            eval.popFreshScopeAndRegister(copyResult);
        }
    }

    private static Object doCopy(Object original, MetadataAccess resolver)
    {
        if (original == null)
        {
            throw new RuntimeException("Cannot copy: null");
        }
        // Post-flip: every user-visible Pure value is a PureDynamicObject.
        // The typed `Any._copy()` fast path is dead now that FB-decode no
        // longer hands back typed XImpls — transient XImpls inside decoder
        // lambdas don't escape `readProperty`.
        Object copy = pdoCopy(original);
        // No self-reference rewriting. A shallow copy preserves whatever slot
        // references the original held — including `classifierGenericType`
        // pointing back at the original (e.g. `Class<x>` for a Class instance).
        // If the caller wants the copy to be the referent instead, they must
        // wire it explicitly with `~.~` in their copy expression.
        Object cgt = org.finos.legend.pure.truffle.compiler.helper._Any.readBySlot(original, SLOT_CLASSIFIER_GENERIC_TYPE);
        // Platform-level canonical anchor: preserve canonical GenericType_<TypeName>
        // UDPGT-PE references through copy. Symmetric to new() canonical anchoring.
        if (cgt != null)
        {
            org.finos.legend.pure.truffle.compiler.helper._Any.write(copy, "classifierGenericType",
                    NewWithKeysNode.preferCanonicalAnchor(cgt, resolver));
        }
        return copy;
    }

    /**
     * Package-visible PDO copy used by sibling natives (CopyWithKeysNode's
     * setDeepProperty needs to deep-copy intermediate PDO targets along a
     * dotted path so mutations don't leak into the original).
     */
    @com.oracle.truffle.api.CompilerDirectives.TruffleBoundary
    static Object pdoCopyPublic(Object original) { return pdoCopy(original); }

    @com.oracle.truffle.api.CompilerDirectives.TruffleBoundary
    private static Object pdoCopy(Object original)
    {
        org.finos.legend.pure.truffle.execution.PureDynamicObject src =
                (org.finos.legend.pure.truffle.execution.PureDynamicObject) original;
        // Force-materialize any unread LAZY slots on the source before the
        // arraycopy. Without this, src and the copy both keep LAZY markers
        // pointing at the same FlatBuffer — and each subsequent read on
        // either object triggers an independent decode that yields a fresh
        // PDO. Reference-equality comparisons (used by Pure's `!=` for
        // objects without identity keys) then report the copy's edges as
        // different from the source's, even though they're structurally
        // identical. Materialising once on the source means both src.slots
        // and the copy's slots share the same canonical decoded refs.
        for (int i = 0; i < src.slots.length; i++)
        {
            if (src.slots[i] == org.finos.legend.pure.truffle.execution.PureDynamicObject.LAZY)
            {
                src.readAt(i);
            }
        }
        org.finos.legend.pure.truffle.execution.PureDynamicObject copy =
                new org.finos.legend.pure.truffle.execution.PureDynamicObject(
                        src.classInfo, src.fb, src.resolver, src.parent);
        // Both now hold the source's own collections: read-only from now on (IN_PLACE_UPDATE_ANALYSIS.md, Fields).
        src.freezeSequences();
        System.arraycopy(src.slots, 0, copy.slots, 0, src.slots.length);
        return copy;
    }

    @com.oracle.truffle.api.CompilerDirectives.TruffleBoundary
    private static boolean hasSelfReference(Object gtv, Object original)
    {
        if (org.finos.legend.pure.truffle.compiler.helper._Any.readBySlot(gtv, SLOT_TYPE) == original) return true;
        Object taObj = org.finos.legend.pure.truffle.compiler.helper._Any.readBySlot(gtv, SLOT_TYPE_ARGUMENTS);
        if (taObj instanceof org.finos.legend.pure.truffle.execution.types.PureSequence typeArgs)
        {
            for (int i = 0; i < typeArgs.size(); i++)
            {
                Object ta = typeArgs.getBoxed(i);
                if (ta != null && hasSelfReference(ta, original)) return true;
            }
        }
        return false;
    }

    /**
     * Deep-copy a GenericTypeValue tree, replacing all references to {@code original}
     * with {@code copy}. Handles type pointers and TypeParameter owner pointers.
     */
    @com.oracle.truffle.api.CompilerDirectives.TruffleBoundary
    private static Object deepCopyCgt(Object gtv, Object original, Object copy,
                                                MetadataAccess resolver)
    {
        if (gtv == null) return null;
        var result = org.finos.legend.pure.truffle.compiler.helper._GenericType.buildUserDefinedGenericType(
                null, resolver);
        // Copy type — substitute self-references. The typed `instanceof Type`
        // guard on `copy` was assertion-only (copy == _copy() of original which
        // is a Type), so widening to non-null is safe.
        Object type = org.finos.legend.pure.truffle.compiler.helper._Any.readBySlot(gtv, SLOT_TYPE);
        if (type == original && copy != null)
        {
            org.finos.legend.pure.truffle.compiler.helper._Any.write(result, "type", copy);
        }
        else if (org.finos.legend.pure.truffle.compiler.helper._Any.pureTypeIs(type,
                "platform::pure::metamodel::type::generics::TypeParameter")
                && org.finos.legend.pure.truffle.compiler.helper._Any.readBySlot(type, SLOT_OWNER) == original)
        {
            // Copy the TypeParameter (always PDO post-flip), then override
            // owner to point at the new instance.
            Object tpCopy = pdoCopyPublic(type);
            org.finos.legend.pure.truffle.compiler.helper._Any.write(tpCopy, "owner", copy);
            org.finos.legend.pure.truffle.compiler.helper._Any.write(result, "type", tpCopy);
        }
        else
        {
            org.finos.legend.pure.truffle.compiler.helper._Any.write(result, "type", type);
        }
        // Deep-copy typeArguments recursively
        Object taObj = org.finos.legend.pure.truffle.compiler.helper._Any.readBySlot(gtv, SLOT_TYPE_ARGUMENTS);
        if (taObj instanceof org.finos.legend.pure.truffle.execution.types.PureSequence typeArgs && !typeArgs.isEmpty())
        {
            Object[] copied = new Object[typeArgs.size()];
            for (int i = 0; i < typeArgs.size(); i++)
            {
                Object ta = typeArgs.getBoxed(i);
                // deepCopyCgt now accepts Object — handles PDO and typed
                // GenericTypeValue uniformly via _Any.read.
                if (ta != null && org.finos.legend.pure.truffle.compiler.helper._Any.isType(ta,
                        "platform::pure::metamodel::type::generics::GenericTypeValue",
                        org.finos.legend.pure.truffle.execution.PureLanguage.get(null).resolver()))
                {
                    copied[i] = deepCopyCgt(ta, original, copy, resolver);
                }
                else
                {
                    copied[i] = ta;
                }
            }
            org.finos.legend.pure.truffle.compiler.helper._Any.write(result, "typeArguments",
                    new org.finos.legend.pure.truffle.execution.types.ObjectSequence(copied));
        }
        return result;
    }
}
