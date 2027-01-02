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

package org.finos.legend.pure.execution.natives.meta;

import platform.pure.metamodel.PackageableElement;
import platform.pure.metamodel.type.Any;
import platform.pure.metamodel.type.Type;
import platform.pure.metamodel.type.generics.GenericType;
import platform.pure.metamodel.type.generics.GenericTypeValue;
import platform.pure.metamodel.valuespecification.GenericTypeAndMultiplicityHolder;
import platform.pure.metamodel.valuespecification.ValueSpecification;
import org.finos.legend.pure.execution.DynamicInstance;
import org.finos.legend.pure.execution.natives.NativeRegistry.LazyNativeImpl;
import org.finos.legend.pure.execution.natives.NativeRegistry.NativeImpl;
import org.finos.legend.pure.execution.ValueSpecificationEvaluator;
import org.finos.legend.pure.execution._E_ValueSpecification;
import org.finos.legend.pure.m3.module.MetadataAccess;
import org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.helper._GenericType;
import org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.helper._Type;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class MetaNatives
{
    private static final String RELATION = "platform::pure::metamodel::relation::Relation";
    private static final String COLUMN_CELLS = "platform::pure::functions::relation::value::columnCells_Relation_MANY__String_1__Any_MANY_";

    public static void register(Map<String, NativeImpl> natives,
                                Map<String, LazyNativeImpl> lazyNatives,
                                MetadataAccess resolver)
    {
        // instanceOf(Any[1], Type[1]) : Boolean[1]
        natives.put("platform::pure::functions::meta::instanceOf_Any_1__Type_1__Boolean_1_", (args, eval, genericType, multiplicity) ->
        {
            Object value = _E_ValueSpecification.unwrap(args.get(0));
            if (value == null)
            {
                return _E_ValueSpecification.wrap(false, genericType, multiplicity, resolver);
            }

            // Get the target type from the second arg via its genericType
            ValueSpecification targetVs = args.get(1);
            platform.pure.metamodel.type.Type targetType = null;
            Object targetValue = _E_ValueSpecification.unwrap(targetVs);
            if (targetValue instanceof platform.pure.metamodel.type.Type t)
            {
                targetType = t;
            }
            else if (targetVs._genericType() != null)
            {
                targetType = _GenericType.type(targetVs._genericType());
            }
            if (targetType == null)
            {
                return _E_ValueSpecification.wrap(value != null, genericType, multiplicity, resolver);
            }

            // Get the value's type from VS genericType
            platform.pure.metamodel.type.Type valueType = _E_ValueSpecification.getValueOriginalType(args.get(0), resolver);

            // Check type hierarchy
            if (valueType == null)
            {
                return _E_ValueSpecification.wrap(false, genericType, multiplicity, resolver);
            }
            return _E_ValueSpecification.wrap(_Type.subtypeOf(valueType, targetType, resolver), genericType, multiplicity, resolver);
        });

        // type(Any[*]) : Type[1] — returns the raw type of the value

        // genericType(Any[*]) : GenericTypeValue[1]
        natives.put("platform::pure::functions::meta::genericType_Any_MANY__GenericTypeValue_1_", (args, eval, genericType, multiplicity) ->
        {
            ValueSpecification vs = args.get(0);
            Object val = _E_ValueSpecification.unwrap(vs);
            // DynamicInstance may carry its own classifierGenericType (set by new/copy)
            if (val instanceof DynamicInstance di && di.getClassifierGenericType() != null)
            {
                return _E_ValueSpecification.wrap(di.getClassifierGenericType(), genericType, multiplicity, resolver);
            }
            // Fall back to the ValueSpecification's generic type
            if (val instanceof Any pe)
            {
                return _E_ValueSpecification.wrap(pe._classifierGenericType(), genericType, multiplicity, resolver);
            }
            return _E_ValueSpecification.wrap(vs._genericType(), genericType, multiplicity, resolver);
        });

        // genericTypeHolder(Any[m]) : GenericTypeAndMultiplicityHolder<T|m>[1]
        natives.put("platform::pure::functions::meta::genericTypeHolder_T_m__GenericTypeAndMultiplicityHolder_1_", (args, eval, genericType, multiplicity) ->
        {
            ValueSpecification vs = args.get(0);
            platform.pure.metamodel.type.generics.GenericType heldGT = vs._genericType();
            platform.pure.metamodel.multiplicity.Multiplicity heldMul = vs._multiplicity();
            // Build classifier GT: GenericTypeAndMultiplicityHolder<heldGT|heldMul>
            platform.pure.metamodel.type.Type holderType = (platform.pure.metamodel.type.Type) resolver.getElement("platform::pure::metamodel::valuespecification::GenericTypeAndMultiplicityHolder");
            platform.pure.metamodel.type.generics.UserDefinedGenericTypeImpl classifierGT = _GenericType.buildUserDefinedGenericType(holderType, resolver);
            if (heldGT != null)
            {
                classifierGT._typeArguments(org.eclipse.collections.impl.factory.Lists.mutable.with(heldGT));
            }
            if (heldMul != null)
            {
                classifierGT._multiplicityArguments(org.eclipse.collections.impl.factory.Lists.mutable.with(heldMul));
            }
            platform.pure.metamodel.valuespecification.UserDefinedGenericTypeAndMultiplicityHolderImpl holder =
                    new platform.pure.metamodel.valuespecification.UserDefinedGenericTypeAndMultiplicityHolderImpl()
                            ._classifierGenericType(classifierGT)
                            ._genericType(classifierGT)
                            ._multiplicity((platform.pure.metamodel.multiplicity.Multiplicity) resolver.getElement("platform::pure::metamodel::multiplicity::PureOne"));
            return _E_ValueSpecification.wrap(holder, genericType, multiplicity, resolver);
        });

        // new(GenericTypeAndMultiplicityHolder[1]) : T[1] — construct an object with no property assignments
        natives.put("platform::pure::functions::lang::new_GenericTypeAndMultiplicityHolder_1__T_1_", (args, eval, genericType, multiplicity) ->
        {
            Object unwrapped = _E_ValueSpecification.unwrap(args.get(0));
            if (!(unwrapped instanceof GenericTypeAndMultiplicityHolder gtmh))
            {
                throw new RuntimeException("new(GenericTypeAndMultiplicityHolder[1]) requires a GenericTypeAndMultiplicityHolder argument, got: " + (unwrapped == null ? "null" : unwrapped.getClass().getSimpleName()));
            }

            String classPath = "Unknown";
            if (gtmh._genericType() != null
                    && _GenericType.typeArguments(gtmh._genericType()) != null
                    && _GenericType.typeArguments(gtmh._genericType()).notEmpty())
            {
                platform.pure.metamodel.type.generics.GenericType heldGT = _GenericType.typeArguments(gtmh._genericType()).getFirst();
                if (_GenericType.type(heldGT) instanceof platform.pure.metamodel.PackageableElement pe)
                {
                    classPath = org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.helper._PackageableElement.path(pe);
                    if (classPath.isEmpty())
                    {
                        classPath = pe._name() != null ? pe._name() : "Unknown";
                    }
                }
            }

            requireHeldArguments(gtmh);
            Object instance = createInstance(classPath, gtmh);

            if (gtmh._genericType() != null
                    && _GenericType.typeArguments(gtmh._genericType()) != null
                    && _GenericType.typeArguments(gtmh._genericType()).notEmpty())
            {
                GenericType cgt = _GenericType.typeArguments(gtmh._genericType()).getFirst();
                cgt = preferCanonicalAnchor(cgt, resolver);
                if (instance instanceof Any any)
                {
                    any._classifierGenericType((GenericTypeValue) cgt);
                }
                else if (instance instanceof DynamicInstance di)
                {
                    di.setClassifierGenericType((GenericTypeValue) cgt);
                }

                platform.pure.metamodel.type.Type targetType = _GenericType.type(_GenericType.typeArguments(gtmh._genericType()).getFirst());
                if (targetType instanceof platform.pure.metamodel.extension.ElementWithConstraints)
                {
                    validateConstraints(targetType, _GenericType.typeArguments(gtmh._genericType()).getFirst(), instance, eval, resolver);
                }
            }
            else if (instance instanceof Any any && !"Unknown".equals(classPath))
            {
                // No type arguments — set classifier from resolved class path.
                // Mirror Java direct's `new XxxImpl(model)` ctor pattern: prefer
                // the canonical `GenericType_<fullPath>` UDPGT-PE from core.pdb
                // when one exists (full path encoded with `::` -> `_`, so user
                // modules whose simple names collide with platform types don't
                // pick up the wrong anchor). Falls through to a fresh UDGT
                // wrapping the class when no canonical anchor exists.
                Object typeElement = resolver.getElement(classPath);
                if (typeElement instanceof platform.pure.metamodel.type.Type t && t instanceof platform.pure.metamodel.PackageableElement pe)
                {
                    Object canonical = resolver.getElement("platform::pure::metamodel::type::generics::optimization::GenericType_"
                            + classPath.replace("::", "_"));
                    if (canonical instanceof GenericTypeValue canonicalGT)
                    {
                        any._classifierGenericType(canonicalGT);
                        return _E_ValueSpecification.wrap(instance, genericType, multiplicity, resolver);
                    }
                    any._classifierGenericType(org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.helper._GenericType.buildUserDefinedGenericType(t, resolver));
                }
            }

            // Made within the new/copy expression that holds this one, as an instance with values is.
            eval.pushFreshScope();
            eval.madeInConstruction(instance);
            eval.popFreshScopeAndRegister(instance);
            return _E_ValueSpecification.wrap(instance, genericType, multiplicity, resolver);
        });

        // new(GenericType[1]) : Any[1] — construct an instance with the given GenericType as classifierGenericType
        natives.put("platform::pure::functions::lang::new_GenericType_1__Any_1_", (args, eval, genericType, multiplicity) ->
        {
            Object rawArg = _E_ValueSpecification.unwrap(args.get(0));
            if (!(rawArg instanceof platform.pure.metamodel.type.generics.GenericTypeValue gt))
            {
                throw new RuntimeException("new(GenericType[1]) requires a GenericType argument");
            }

            platform.pure.metamodel.type.Type rawType = _GenericType.type(gt);
            String classPath = "Unknown";
            if (rawType instanceof platform.pure.metamodel.PackageableElement pe)
            {
                classPath = org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.helper._PackageableElement.path(pe);
                if (classPath.isEmpty())
                {
                    classPath = pe._name() != null ? pe._name() : "Unknown";
                }
            }

            requireArguments(gt);

            Object instance = createInstanceByPath(classPath);
            // Platform-level canonical anchor: when the input GT has no type/mult args,
            // prefer the canonical GenericType_<TypeName> UDPGT from core.pdb. Mirrors
            // Truffle's NewGenericTypeNode.doNewGenericType — without this, calls like
            // `new(buildUserDefinedGenericType(FunctionType))->cast(@FunctionType)` from
            // compiler-pure's functionTypeCompiler leave classifier as a fresh inline
            // UDGT, while Java direct's `new FunctionTypeImpl(model)` ctor anchors at
            // the canonical UDPGT. Aligning the platform-level new() native here keeps
            // pure-interpreted compile output byte-equivalent to Java direct + Truffle.
            platform.pure.metamodel.type.generics.GenericType anchoredGt = preferCanonicalAnchor(gt, resolver);
            if (instance instanceof Any any)
            {
                any._classifierGenericType((GenericTypeValue) anchoredGt);
            }
            else if (instance instanceof DynamicInstance di)
            {
                di.setClassifierGenericType((GenericTypeValue) anchoredGt);
            }

            return _E_ValueSpecification.wrap(instance, genericType, multiplicity, resolver);
        });

        // new(GenericTypeAndMultiplicityHolder[1], KeyExpression[*]) : T[1] — construct from key expressions
        // Registered as a LAZY native so we can push the instance onto the construction stack
        // BEFORE evaluating key expressions, enabling parentReference (~) resolution.
        lazyNatives.put("platform::pure::functions::lang::new_GenericTypeAndMultiplicityHolder_1__KeyExpression_MANY__T_1_", (fe, eval) ->
        {
            // Open a fresh-instance scope so this instance — and any inner
            // new/copy created during key evaluation — is tracked as fresh
            // relative to the enclosing expression. The check in copy's
            // verifyAssocPropsAreFresh inspects the top scope; without this
            // push/pop, `^Person(firm = ^Firm())` inside `^$pierre(...)` would
            // not register the inner Firm in the outer copy's scope, and the
            // check would reject it even though it was created inline.
            eval.pushFreshScope();
            Object newResult = null;
            try
            {
            org.eclipse.collections.api.list.MutableList<ValueSpecification> paramSpecs = fe._parametersValues();
            // Step 1: Evaluate ONLY the type holder (first arg)
            Object typeHolder = _E_ValueSpecification.unwrap(eval.evaluate(paramSpecs.get(0)));

            String classPath = "Unknown";
            if (typeHolder instanceof GenericTypeAndMultiplicityHolder gtmh
                    && gtmh._genericType() != null
                    && _GenericType.typeArguments(gtmh._genericType()) != null
                    && _GenericType.typeArguments(gtmh._genericType()).notEmpty())
            {
                platform.pure.metamodel.type.generics.GenericType heldGT = _GenericType.typeArguments(gtmh._genericType()).getFirst();
                if (_GenericType.type(heldGT) instanceof platform.pure.metamodel.PackageableElement pe)
                {
                    classPath = org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.helper._PackageableElement.path(pe);
                    if (classPath.isEmpty())
                    {
                        classPath = pe._name() != null ? pe._name() : "Unknown";
                    }
                }
            }
            if (typeHolder instanceof GenericTypeAndMultiplicityHolder gtmh2)
            {
                // Step 2: Create the instance
                requireHeldArguments(gtmh2);
                Object instance = createInstance(classPath, gtmh2);
                if (gtmh2._genericType() != null
                        && _GenericType.typeArguments(gtmh2._genericType()) != null
                        && _GenericType.typeArguments(gtmh2._genericType()).notEmpty())
                {
                    platform.pure.metamodel.type.generics.GenericType cgt = _GenericType.typeArguments(gtmh2._genericType()).getFirst();
                    // Platform-level canonical anchor: when ^Type(...) has no type/mult args,
                    // prefer the canonical GenericType_<TypeName> UDPGT element from core.pdb
                    // (matches Java's `new XxxImpl(model)` ctor pattern). Falls through to the
                    // parser-built UDGT when no canonical exists or args are present.
                    cgt = preferCanonicalAnchor(cgt, resolver);
                    assertNotSelf(instance, cgt, "new(GenericTypeAndMultiplicityHolder, KeyExpressions) classPath=" + classPath);
                    if (instance instanceof Any any)
                    {
                        any._classifierGenericType((GenericTypeValue) cgt);
                    }
                    else if (instance instanceof DynamicInstance di)
                    {
                        di.setClassifierGenericType((GenericTypeValue) cgt);
                    }
                }
                else if (instance instanceof Any any && !"Unknown".equals(classPath))
                {
                    // Same as the simple-new-helper above: prefer canonical
                    // GenericType_<fullPath> UDPGT-PE when one exists.
                    Object typeElement = resolver.getElement(classPath);
                    if (typeElement instanceof platform.pure.metamodel.type.Type t && t instanceof platform.pure.metamodel.PackageableElement pe)
                    {
                        boolean setClassifier = false;
                        Object canonical = resolver.getElement("platform::pure::metamodel::type::generics::optimization::GenericType_"
                                + classPath.replace("::", "_"));
                        if (canonical instanceof GenericTypeValue canonicalGT)
                        {
                            any._classifierGenericType(canonicalGT);
                            setClassifier = true;
                        }
                        if (!setClassifier)
                        {
                            any._classifierGenericType(org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.helper._GenericType.buildUserDefinedGenericType(t, resolver));
                        }
                    }
                }

                // Step 3: Push onto construction stack, then evaluate and apply key
                // expressions ONE AT A TIME so that each slot value can read
                // already-set slots via `~.<prop>` (parent reference with property
                // path). If we batch-evaluated paramSpecs.get(1) up front,
                // `~.typeParameters` inside a later slot would read the instance
                // BEFORE typeParameters has been written.
                if (paramSpecs.size() > 2)
                {
                    holdOverride(instance, (platform.pure.metamodel.type.ElementOverride) _E_ValueSpecification.unwrap(eval.evaluate(paramSpecs.get(2))));
                }
                eval.pushConstruction(instance);
                try
                {
                    List<Map.Entry<String, Object>> keyValues = new ArrayList<>();
                    ValueSpecification keyExprsParam = paramSpecs.get(1);
                    if (keyExprsParam instanceof platform.pure.metamodel.valuespecification.Collection col)
                    {
                        // Inline `^X(slot=value, slot=value)` form: items are
                        // unevaluated keyExpression FunctionInvocations.
                        // Evaluate + apply each in source order.
                        for (ValueSpecification item : col._values())
                        {
                            Object ke = _E_ValueSpecification.unwrap(eval.evaluate(item));
                            processKeyExpression(ke, instance, keyValues, resolver);
                        }
                    }
                    else
                    {
                        // Non-inline form (e.g. `^X($alreadyBuiltKeys)`): the
                        // KeyExpression list is already constructed, slot values
                        // already resolved — no `~` references possible inside.
                        ValueSpecification keyExprsVS = eval.evaluate(keyExprsParam);
                        Object keyExprsRaw = _E_ValueSpecification.unwrap(keyExprsVS);
                        if (keyExprsRaw instanceof List<?> keyExprs)
                        {
                            for (Object ke : keyExprs)
                            {
                                processKeyExpression(ke, instance, keyValues, resolver);
                            }
                        }
                        else
                        {
                            processKeyExpression(keyExprsRaw, instance, keyValues, resolver);
                        }
                    }

                    // Immutability check: same rule as copy_T_1__KeyExpression_MANY__T_1_.
                    // Every association property's value on this fresh instance
                    // must itself have been instantiated within this new/copy
                    // expression. Catches `^LA_Person(firm=$firmX)` — $firmX
                    // exists outside this expression, and the bidir step below
                    // would add the new person to $firmX.employees, mutating
                    // the original. Use `firm = ^LA_Firm(...)` (inline) or
                    // `firm = ^$x()` (inline copy) instead.
                    verifyAssocPropsAreFresh(classPath, keyValues, eval, resolver);

                    // Set reverse association pointers
                    setReverseAssociationPointers(instance, classPath, keyValues, eval, resolver);
                }
                finally
                {
                    eval.popConstruction();
                }

                // Validate constraints on the class after construction
                if (gtmh2._genericType() != null
                        && _GenericType.typeArguments(gtmh2._genericType()) != null
                        && _GenericType.typeArguments(gtmh2._genericType()).notEmpty())
                {
                    platform.pure.metamodel.type.generics.GenericType heldGT = _GenericType.typeArguments(gtmh2._genericType()).getFirst();
                    platform.pure.metamodel.type.Type targetType = _GenericType.type(heldGT);
                    if (targetType instanceof platform.pure.metamodel.extension.ElementWithConstraints)
                    {
                        validateConstraints(targetType, heldGT, instance, eval, resolver);
                    }
                }

                newResult = instance;
                if (paramSpecs.size() < 3)
                {
                    eval.madeInConstruction(instance);
                }
                return _E_ValueSpecification.wrap(instance, fe._genericType(), fe._multiplicity(), resolver);
            }
            throw new RuntimeException("Not possible");
            }
            finally
            {
                eval.popFreshScopeAndRegister(newResult);
            }
        });

        // The same with a getter override, its third argument, which the instance holds.
        lazyNatives.put("platform::pure::functions::lang::new_GenericTypeAndMultiplicityHolder_1__KeyExpression_MANY__GetterOverride_1__T_1_",
                lazyNatives.get("platform::pure::functions::lang::new_GenericTypeAndMultiplicityHolder_1__KeyExpression_MANY__T_1_"));

        // keyExpression — creates a key-value pair
        NativeImpl keyExprFn = (args, eval, genericType, multiplicity) ->
        {
            // Store the key as an AtomicValue<String>
            ValueSpecification keyVS = args.get(0); // already a VS from evaluateArgs
            // Store the expression value as-is (already a VS)
            ValueSpecification valueVS = args.get(1);
            DynamicInstance keyExpr = new DynamicInstance("platform::pure::functions::lang::KeyExpression");
            keyExpr.put("name", keyVS);
            keyExpr.put("expression", valueVS);
            if (args.size() > 2)
            {
                // 'add' flag — wrap as a Boolean AtomicValue
                keyExpr.put("add", args.get(2));
            }
            return _E_ValueSpecification.wrap(keyExpr, genericType, multiplicity, resolver);
        };
        natives.put("platform::pure::functions::lang::keyExpression_String_1__Any_MANY__KeyExpression_1_", keyExprFn);
        natives.put("platform::pure::functions::lang::keyExpression_String_1__Any_MANY__Boolean_1__KeyExpression_1_", keyExprFn);

        // copy(T[1]) : T[1] — simple copy with no overrides
        natives.put("platform::pure::functions::lang::copy_T_1__T_1_", (args, eval, genericType, multiplicity) ->
        {
            // Open + close a fresh-instance scope so this copy's product
            // registers in the enclosing new/copy expression's scope (see
            // ValueSpecificationEvaluator#freshScopeStack). Simple copy itself
            // has no keys, so there's nothing to verify — just propagate.
            eval.pushFreshScope();
            Object simpleCopyResult = null;
            try
            {
            Object original = _E_ValueSpecification.unwrap(args.get(0));
            String classPath;
            GenericTypeValue cgt;
            if (original instanceof DynamicInstance di)
            {
                classPath = di.getClassPath();
                cgt = di.getClassifierGenericType();
            }
            else if (original instanceof PackageableElement pe)
            {
                cgt = pe._classifierGenericType();
                classPath = pe.getClass().getInterfaces()[0].getName().replace(".", "::");
            }
            else if (original instanceof Any any)
            {
                cgt = any._classifierGenericType();
                classPath = org.finos.legend.pure.execution.Closure.classPath(any);
            }
            else
            {
                throw new RuntimeException("Cannot copy: " + (original == null ? "null" : original.getClass().getSimpleName()));
            }

            // If path is empty (e.g., instance has no name yet), derive from classifierGenericType
            if ((classPath == null || classPath.isEmpty()) && cgt != null)
            {
                classPath = resolveClassPathFromCGT(cgt);
            }

            // When source is a DynamicInstance, build a DI target — even when
            // a typed Impl class is on the classpath. DI sources have DI-valued
            // nested slots (produced uniformly by `parse()`'s
            // ProtocolToDynamicInstance conversion), and the typed Impl's
            // setters reject those. Keeping the target as DI preserves the
            // runtime's "everything-is-DI" invariant for things that started
            // life as DI. Freshly `^Type(...)`-constructed values that hit
            // the typed path naturally stay typed.
            Object copy = newCopyTargetMatchingSource(original, classPath);
            // Shallow copy all properties (including classifierGenericType from original).
            // We do NOT rewrite self-references (classifierGenericType, TypeParameter.owner,
            // Property.owner, etc.) to point to the copy — that would silently mutate
            // graph identity. Users who want the copy to be referenced in such slots
            // must explicitly write `~.~` (parent reference) in their copy expression.
            shallowCopyProperties(original, copy, cgt, resolver);
            // Platform-level canonical anchor: if the copy's classifier could be
            // a canonical GenericType_<TypeName> UDPGT-PE, prefer it. Symmetric
            // to new() — preserves canonical references through copy operations.
            GenericTypeValue copyCgt = cgt;
            if (copyCgt != null)
            {
                copyCgt = (GenericTypeValue) preferCanonicalAnchor(copyCgt, resolver);
            }
            if (copy instanceof Any anyC && copyCgt != null)
            {
                anyC._classifierGenericType(copyCgt);
            }
            else if (copy instanceof DynamicInstance diC && copyCgt != null)
            {
                diC.setClassifierGenericType(copyCgt);
            }
            simpleCopyResult = org.finos.legend.pure.execution.Closure.capturingAs(original, copy);
            return _E_ValueSpecification.wrap(simpleCopyResult, genericType, multiplicity, resolver);
            }
            finally
            {
                eval.popFreshScopeAndRegister(simpleCopyResult);
            }
        });

        // copy(T[1], KeyExpression[*]) : T[1] — shallow copy with property overrides
        // Registered as a LAZY native so we can push the copy onto the construction stack
        // BEFORE evaluating key expressions, enabling parentReference (~) resolution.
        lazyNatives.put("platform::pure::functions::lang::copy_T_1__KeyExpression_MANY__T_1_", (fe, eval) ->
        {
            // Open a fresh-instance scope. Every PDO created by `^Type(...)` or
            // `^$x()` while evaluating the keys (or this very copy itself)
            // registers in this scope; the post-build check uses it to
            // require that any association property's value originated within
            // the copy expression. `popFreshScopeAndRegister(copy)` in the
            // finally below registers this copy's result into any enclosing
            // expression's scope.
            eval.pushFreshScope();
            Object copyResult = null;
            try
            {
            org.eclipse.collections.api.list.MutableList<ValueSpecification> paramSpecs = fe._parametersValues();
            // Step 1: Evaluate the source object (first arg)
            ValueSpecification sourceVS = eval.evaluate(paramSpecs.get(0));
            // [x] is x: a native typed T[m] (sort, reverse) gives a one-value collection when m is [1].
            if (sourceVS instanceof platform.pure.metamodel.valuespecification.Collection one && one._values() != null && one._values().size() == 1)
            {
                sourceVS = one._values().get(0);
            }
            Object original = _E_ValueSpecification.unwrap(sourceVS);
            String classPath;
            GenericTypeValue cgt;
            if (original instanceof DynamicInstance di)
            {
                classPath = di.getClassPath();
                cgt = di.getClassifierGenericType();
            }
            else if (original instanceof PackageableElement pe)
            {
                cgt = pe._classifierGenericType();
                classPath = pe.getClass().getInterfaces()[0].getName().replace(".", "::");
            }
            else if (original instanceof Any any)
            {
                cgt = any._classifierGenericType();
                classPath = org.finos.legend.pure.execution.Closure.classPath(any);
            }
            else
            {
                throw new RuntimeException("Cannot copy: " + (original == null ? "null" : original.getClass().getSimpleName()));
            }

            // If path is empty (e.g., instance has no name yet), derive from classifierGenericType
            if ((classPath == null || classPath.isEmpty()) && cgt != null)
            {
                classPath = resolveClassPathFromCGT(cgt);
            }

            // Holding the only reference to it (pure/specification/IN_PLACE_UPDATE_ANALYSIS.md): the source itself becomes the
            // copy, its keys — every value computed first — set on it, its kept defaults dropped (a copy computes its
            // own). Not when a key reads the object being built (`~`), sets a property of a property, or the class has
            // associations to link: those copy.
            if (original instanceof DynamicInstance source && eval.updatableInPlace(paramSpecs.get(0)) && changesItself(paramSpecs.get(1), classPath, resolver))
            {
                Object keyExprsRaw = _E_ValueSpecification.unwrap(eval.evaluate(paramSpecs.get(1)));
                List<?> keys = keyExprsRaw instanceof List<?> list ? list : keyExprsRaw == null ? List.of() : List.of(keyExprsRaw);
                source.forgetKeptDefaults();
                Map<String, DynamicInstance> none = new HashMap<>();
                for (Object ke : keys)
                {
                    if (ke instanceof DynamicInstance diKe)
                    {
                        applyCopyKeyExpressionWithDotPath(source, diKe, none, resolver);
                    }
                }
                copyResult = source;
                return _E_ValueSpecification.wrap(source, fe._genericType(), fe._multiplicity(), resolver);
            }

            // Step 2: Create the copy. No self-reference rewriting — see the
            // copy(T[1]) variant above for the rationale. Target type tracks
            // source type (DI source → DI target) — see the matching
            // newCopyTargetMatchingSource call in copy_T_1__T_1_.
            Object copy = newCopyTargetMatchingSource(original, classPath);
            shallowCopyProperties(original, copy, cgt, resolver);
            GenericTypeValue copyCgt = cgt;
            if (copyCgt != null)
            {
                copyCgt = (GenericTypeValue) preferCanonicalAnchor(copyCgt, resolver);
            }
            if (copy instanceof Any anyC && copyCgt != null)
            {
                anyC._classifierGenericType(copyCgt);
            }
            else if (copy instanceof DynamicInstance diC && copyCgt != null)
            {
                diC.setClassifierGenericType(copyCgt);
            }

            // Step 3: Push onto construction stack, then evaluate key expressions
            eval.pushConstruction(copy);
            Map<String, DynamicInstance> deepCopied = new HashMap<>();
            try
            {
                ValueSpecification keyExprsVS = eval.evaluate(paramSpecs.get(1));

                Object keyExprsRaw = _E_ValueSpecification.unwrap(keyExprsVS);
                List<Object> keyExprList;
                if (keyExprsRaw instanceof List<?> list)
                {
                    keyExprList = new ArrayList<>(list);
                }
                else
                {
                    keyExprList = new ArrayList<>();
                    if (keyExprsRaw != null)
                    {
                        keyExprList.add(keyExprsRaw);
                    }
                }

                for (Object ke : keyExprList)
                {
                    if (ke instanceof DynamicInstance diKe)
                    {
                        applyCopyKeyExpressionWithDotPath(copy, diKe, deepCopied, resolver);
                    }
                }
            }
            finally
            {
                eval.popConstruction();
            }


            // Register deep-copied intermediates from `prop.X = ...` paths as
            // fresh. They're products of this copy expression (just not
            // produced via the new()/copy() natives), so the immutability
            // check should accept them.
            for (DynamicInstance nested : deepCopied.values())
            {
                eval.registerFreshInCurrentScope(nested);
            }

            // Collect key/value pairs for reverse pointer processing
            List<Map.Entry<String, Object>> allProps = getAllPropertyEntries(copy, cgt, resolver);

            // Immutability check: every association property's value on `copy`
            // must be a PDO created within this copy expression. Catches
            // `^$pierre(firstName='Bob')` — bob.firm is shallow-copied from
            // pierre, points at $firmX which exists outside this expression,
            // and the bidir step below would add bob to $firmX.employees
            // (mutating the original). Throws with guidance to use a fresh
            // value, an empty `[]`, or `^$x()`.
            verifyAssocPropsAreFresh(classPath, allProps, eval, resolver);

            // Set reverse association pointers for ALL properties on the copy
            setReverseAssociationPointers(copy, classPath, allProps, eval, resolver);

            // Set reverse association pointers for deep-copied nested objects
            java.util.Set<Object> copySet = new java.util.HashSet<>();
            copySet.add(copy);
            copySet.addAll(deepCopied.values());

            for (Map.Entry<String, DynamicInstance> dcEntry : deepCopied.entrySet())
            {
                DynamicInstance nestedCopy = dcEntry.getValue();
                String nestedClassPath = nestedCopy.getClassPath();
                List<Map.Entry<String, Object>> nestedProps = new ArrayList<>();
                for (Map.Entry<String, Object> nestedEntry : nestedCopy.getValues().entrySet())
                {
                    Object val = nestedEntry.getValue();
                    if (val == null)
                    {
                        continue;
                    }
                    Object rawVal = _E_ValueSpecification.unwrap(val);
                    if (copySet.contains(rawVal))
                    {
                        continue;
                    }
                    if (rawVal instanceof List<?> listVal && listVal.stream().anyMatch(copySet::contains))
                    {
                        continue;
                    }
                    nestedProps.add(Map.entry(nestedEntry.getKey(), val));
                }
                if (!nestedProps.isEmpty())
                {
                    setReverseAssociationPointers(nestedCopy, nestedClassPath, nestedProps, eval, resolver);
                }
            }

            copyResult = org.finos.legend.pure.execution.Closure.capturingAs(original, copy);
            return _E_ValueSpecification.wrap(copyResult, fe._genericType(), fe._multiplicity(), resolver);
            }
            finally
            {
                eval.popFreshScopeAndRegister(copyResult);
            }
        });

        // cast(Any[m], T[1]) : T[m]
        natives.put("platform::pure::functions::lang::cast_Any_m__GenericTypeAndMultiplicityHolder_1__T_m_", (args, eval, genericType, multiplicity) ->
        {
            ValueSpecification inputVs = args.get(0);
            // A holder read from a property or a list is the value of what is given; one written, it itself.
            ValueSpecification targetVs = _E_ValueSpecification.unwrap(args.get(1)) instanceof GenericTypeAndMultiplicityHolder held ? held : args.get(1);

            // Resolve the target GenericType from the GenericTypeAndMultiplicityHolder
            platform.pure.metamodel.type.generics.GenericType targetGT = null;
            platform.pure.metamodel.type.Type targetType = null;
            platform.pure.metamodel.multiplicity.Multiplicity targetMul = null;
            if (targetVs instanceof GenericTypeAndMultiplicityHolder gtmh
                    && gtmh._genericType() != null
                    && _GenericType.typeArguments(gtmh._genericType()) != null
                    && _GenericType.typeArguments(gtmh._genericType()).notEmpty())
            {
                targetGT = _GenericType.typeArguments(gtmh._genericType()).getFirst();
                targetType = _GenericType.type(targetGT);
                if (gtmh._genericType() instanceof platform.pure.metamodel.type.generics.GenericTypeValue gtv
                        && gtv._multiplicityArguments() != null
                        && gtv._multiplicityArguments().notEmpty())
                {
                    targetMul = gtv._multiplicityArguments().getFirst();
                }
            }
            else if (targetVs._genericType() != null)
            {
                targetGT = targetVs._genericType();
                targetType = _GenericType.type(targetGT);
            }

            // Variant-driven validation, mirroring the three cast<T|m> native
            // signatures:
            //   cast<T|m>(source:Any[m], holder<T|?>):T[m]    — check T,  skip m
            //   cast<T|m>(source:T[*],   holder<?|m>):T[m]    — skip T,   check m
            //   cast<T|m>(source:Any[*], holder<T|m>):T[m]    — check both
            // The `?` markers materialize as UndefinedGenericType (at the GT
            // level) and UndefinedMultiplicity in the metamodel — explicit
            // "this side is unconstrained" signals.
            boolean targetTypeUndefined = targetGT instanceof platform.pure.metamodel.type.generics.UndefinedGenericType;
            boolean targetMulUndefined = targetMul instanceof platform.pure.metamodel.multiplicity.UndefinedMultiplicity;

            // If the target is a TypeParameter (e.g. `cast(@T)` inside `f<T>(...)`),
            // resolve T from the enclosing function's recorded `<T>`-bindings
            // (see ValueSpecificationEvaluator.buildFunctionTypeVarBindings). If we
            // find a binding, replace targetType with the resolved Type so the
            // normal subtype check runs against it. If unbound, throw — a
            // `cast(@T)` whose T can't be resolved at runtime is a real
            // runtime error, not a silent pass-through.
            if (!targetTypeUndefined && targetType instanceof platform.pure.metamodel.type.generics.TypeParameter tp)
            {
                String tvName = tp._name();
                Object bound = tvName != null ? eval.lookupFunctionTypeVarBinding(tvName) : null;
                if (bound == null)
                {
                    throw new RuntimeException("Cast exception: type parameter '" + tvName
                            + "' could not be resolved at runtime. The enclosing generic function did"
                            + " not bind it from any scalar T[1] argument or non-empty T[*] sequence.");
                }
                targetType = (platform.pure.metamodel.type.Type) bound;
            }

            // Symmetric resolution for `<T|m>`: if the target multiplicity is
            // a MultiplicityParameter, resolve m from the recorded `<T|m>`
            // bindings and validate the input value's count against m's
            // bounds. Throw on unresolved m (same rule as T).
            if (!targetMulUndefined && targetMul instanceof platform.pure.metamodel.multiplicity.MultiplicityParameter mp)
            {
                String mvName = mp._name();
                Object boundMul = mvName != null ? eval.lookupFunctionMulVarBinding(mvName) : null;
                if (boundMul == null)
                {
                    throw new RuntimeException("Cast exception: multiplicity parameter '" + mvName
                            + "' could not be resolved at runtime. The enclosing generic function did"
                            + " not bind it from any argument's actual multiplicity.");
                }
                targetMul = (platform.pure.metamodel.multiplicity.Multiplicity) boundMul;
            }
            if (!targetMulUndefined && targetMul instanceof platform.pure.metamodel.multiplicity.ConcreteMultiplicity cm)
            {
                int count = inputCount(inputVs);
                long lower = cm._lowerBound() != null && cm._lowerBound()._value() != null ? cm._lowerBound()._value() : 0;
                long upper = cm._upperBound() != null && cm._upperBound()._value() != null ? cm._upperBound()._value() : -1;
                if (count < lower || (upper != -1 && count > upper))
                {
                    String mulStr = upper == -1 ? "[" + lower + "..*]" : "[" + lower + ".." + upper + "]";
                    throw new RuntimeException("Cast exception: multiplicity violation — value count "
                            + count + " does not fit " + mulStr);
                }
                // One value of a collection cast to [1] is that value: its properties are read.
                if (lower == 1 && upper == 1 && inputVs instanceof platform.pure.metamodel.valuespecification.Collection one)
                {
                    inputVs = one._values().getFirst();
                }
            }

            // Validate type compatibility, of each value of a collection.
            // Skip when targetType is UndefinedType (variant 2: T inferred from source).
            // A value that IS a type symbol used to be exempt from the check
            // here and on Truffle; the compiled hosts (JavaScript, the Java
            // platform) never were, so the same cast threw on some hosts and
            // passed on others. The one place that relied on it — reading a
            // name off a property's type, which can be a TypeParameter — now
            // asks for the name by shape (helper::type::typeName).
            Object value = _E_ValueSpecification.unwrap(inputVs);
            if (!targetTypeUndefined && value != null && targetType instanceof PackageableElement)
            {
                if (inputVs instanceof platform.pure.metamodel.valuespecification.Collection collection)
                {
                    for (ValueSpecification one : collection._values())
                    {
                        checkCast(one, targetType, resolver);
                    }
                }
                else
                {
                    checkCast(inputVs, targetType, resolver);
                }
            }

            // Validate constraints on the target type
            if (value != null && targetType instanceof platform.pure.metamodel.extension.ElementWithConstraints)
            {
                validateConstraints(targetType, targetGT, value, eval, resolver);
                validateColumns(targetType, targetGT, inputVs, eval, resolver);
            }

            // Restamp the wrapper's genericType to the target type
            if (targetGT == null)
            {
                return inputVs;
            }
            if (inputVs instanceof platform.pure.metamodel.valuespecification.CollectionImpl col)
            {
                platform.pure.metamodel.valuespecification.CollectionImpl result = col._copy();
                result._genericType(targetGT);
                // A cast keeps the collection (is.pure): the copy only restamps its type.
                _E_ValueSpecification.recordOrigin(result, col);
                return result;
            }
            return _E_ValueSpecification.wrap(value, targetGT, inputVs._multiplicity(), resolver);
        });

        // Aliases for the other two cast variants — same implementation, the
        // logic is shape-agnostic (reads typeGT / mul from holder, validates
        // against source). Previously only `Any_m__…` was registered because
        // the resolver always dispatched there even for `<T|m>` / `<?|m>`
        // holders; now that subsumes() correctly rejects `?`-vs-real matches,
        // sig 3 / sig 2 dispatches need an implementation too.
        NativeImpl castImpl = natives.get("platform::pure::functions::lang::cast_Any_m__GenericTypeAndMultiplicityHolder_1__T_m_");
        natives.put("platform::pure::functions::lang::cast_Any_MANY__GenericTypeAndMultiplicityHolder_1__T_m_", castImpl);
        natives.put("platform::pure::functions::lang::cast_T_MANY__GenericTypeAndMultiplicityHolder_1__T_m_", castImpl);

        // evaluateAndDeactivate — passthrough
        NativeImpl evalAndDeactivate = (args, eval, genericType, multiplicity) -> args.get(0);

        // newClass(TypeParameter[*], MultiplicityParameter[*]) : Class<Any>[1]

        // newEnumeration is implemented in Pure (see newEnumeration.pure).

        // openVariableValues(LambdaFunction<Any>[1]) : Map<String, List<Any>>[1]
        //
        // Returns the lambda's captured open-variable bindings as a Map keyed by
        // variable name. Lambdas with no captures (no enclosing scope at
        // definition) are not converted to Closure — they return an empty map.
        natives.put("platform::pure::functions::meta::openVariableValues_LambdaFunction_1__Map_1_", (args, eval, genericType, multiplicity) ->
        {
            java.util.LinkedHashMap<ValueSpecification, ValueSpecification> resultMap = new java.util.LinkedHashMap<>();
            Object lambdaObj = _E_ValueSpecification.unwrap(args.get(0));
            if (lambdaObj instanceof org.finos.legend.pure.execution.Closure closure)
            {
                org.finos.legend.pure.execution.Scope scope = closure.capturedScope();
                platform.pure.metamodel.type.generics.GenericType stringGT =
                        (platform.pure.metamodel.type.generics.GenericType) resolver.getElement(
                                "platform::pure::metamodel::type::generics::optimization::GenericType_platform_pure_metamodel_type_primitives_String");
                for (int i = 0; i < scope.localSize(); i++)
                {
                    String name = scope.localNameAt(i);
                    ValueSpecification valueVS = scope.localValueAt(i);
                    ValueSpecification valuesSlot = valueVS instanceof platform.pure.metamodel.valuespecification.Collection
                            ? valueVS
                            : org.finos.legend.pure.execution.natives.collection.CollectionNatives.makeCollection(
                                    java.util.List.of(valueVS), resolver);
                    DynamicInstance listInstance = new DynamicInstance("platform::pure::functions::collection::List");
                    listInstance.put("values", valuesSlot);
                    ValueSpecification keyVS = _E_ValueSpecification.wrap(name, stringGT, null, resolver);
                    ValueSpecification listVS = _E_ValueSpecification.wrap(listInstance, null, null, resolver);
                    resultMap.put(keyVS, listVS);
                }
            }
            return _E_ValueSpecification.wrap(
                    new org.finos.legend.pure.execution.PureMap(resultMap),
                    genericType, multiplicity, resolver);
        });
    }

    // =========================================================================
    // Helper methods
    // =========================================================================

    /**
     * After copying a SimplePropertyOwner, update property owners and nested
     * enum value CGTs to point to the copy instead of the original.
     */
    private static void fixTypeParameterOwners(Object original, Object copy)
    {
        if (copy instanceof platform.pure.metamodel.type.Class cls)
        {
            if (cls._typeParameters() != null)
            {
                for (platform.pure.metamodel.type.generics.TypeParameter tp : cls._typeParameters())
                {
                    if (tp._owner() == original)
                    {
                        tp._owner(cls);
                    }
                }
            }
            if (cls._multiplicityParameters() != null)
            {
                for (platform.pure.metamodel.multiplicity.MultiplicityParameter mp : cls._multiplicityParameters())
                {
                    if (mp._owner() == original)
                    {
                        mp._owner(cls);
                    }
                }
            }
        }
    }

    private static void fixPropertyOwners(Object original, Object copy, MetadataAccess resolver)
    {
        if (!(copy instanceof platform.pure.metamodel.SimplePropertyOwner spo))
        {
            return;
        }
        if (spo._properties() == null)
        {
            return;
        }
        platform.pure.metamodel.type.generics.UserDefinedGenericTypeImpl copyGT = null;
        if (copy instanceof platform.pure.metamodel.type.Type copyType)
        {
            copyGT = _GenericType.buildUserDefinedGenericType(copyType, resolver);
        }
        for (platform.pure.metamodel.function.property.Property prop : spo._properties())
        {
            if (prop._owner() == original)
            {
                prop._owner(spo);
            }
            if (copyGT != null && prop._defaultValue() != null
                    && prop._defaultValue()._expressionSequence() != null
                    && !prop._defaultValue()._expressionSequence().isEmpty())
            {
                Object vs = prop._defaultValue()._expressionSequence().getFirst();
                if (vs instanceof platform.pure.metamodel.valuespecification.AtomicValue av
                        && av._value() instanceof Any enumVal)
                {
                    var enumCgt = enumVal._classifierGenericType();
                    if (enumCgt != null && _GenericType.type(enumCgt) == original)
                    {
                        enumVal._classifierGenericType(copyGT);
                    }
                }
            }
        }
    }

    /**
     * Fix self-referential classifierGenericType during copy.
     * If the original's CGT has a typeArgument whose rawType IS the original instance itself
     * (e.g., Class&lt;self&gt;), create a new CGT with the typeArgument pointing to the copy.
     * Returns the updated CGT, or the original if no self-reference was found.
     */
    public static GenericTypeValue fixSelfReferentialCGT(
            GenericTypeValue cgt,
            Object original, Object copy,
            MetadataAccess resolver)
    {
        if (cgt == null)
        {
            return null;
        }

        org.eclipse.collections.api.list.MutableList<platform.pure.metamodel.type.generics.GenericType> typeArgs = cgt._typeArguments();
        if (typeArgs != null && typeArgs.notEmpty())
        {
            boolean hasSelfRef = false;
            for (platform.pure.metamodel.type.generics.GenericType arg : typeArgs)
            {
                if (arg instanceof platform.pure.metamodel.type.generics.GenericTypeValue argV)
                {
                    var argType = argV._type();
                    if (argType == original || org.finos.legend.pure.execution.natives.NativeRegistry.pureEquals(argType, original, resolver))
                    {
                        hasSelfRef = true;
                        break;
                    }
                }
            }
            if (hasSelfRef && copy instanceof platform.pure.metamodel.type.Type copyType)
            {
                // Build a new CGT with updated self-references
                org.eclipse.collections.api.list.MutableList<platform.pure.metamodel.type.generics.GenericType> newArgs =
                        typeArgs.collect(arg ->
                        {
                            if (arg instanceof platform.pure.metamodel.type.generics.GenericTypeValue argV
                                    && (argV._type() == original || org.finos.legend.pure.execution.natives.NativeRegistry.pureEquals(argV._type(), original, resolver)))
                            {
                                platform.pure.metamodel.type.generics.UserDefinedGenericTypeImpl selfRef =
                                        _GenericType.buildUserDefinedGenericType(copyType, resolver);
                                // Copy inner typeArguments (e.g., TypeParameters like T)
                                // and fix their owners to point to the copy
                                if (argV._typeArguments() != null && argV._typeArguments().notEmpty())
                                {
                                    org.eclipse.collections.api.list.MutableList<platform.pure.metamodel.type.generics.GenericType> innerArgs =
                                            argV._typeArguments().collect(innerArg ->
                                            {
                                                if (innerArg instanceof platform.pure.metamodel.type.generics.GenericTypeValue innerV
                                                        && innerV._type() instanceof platform.pure.metamodel.type.generics.TypeParameter tp
                                                        && copyType instanceof platform.pure.metamodel.type.generics.TypeAndMultiplicityParametersOwner owner)
                                                {
                                                    tp._owner(owner);
                                                }
                                                return innerArg;
                                            });
                                    selfRef._typeArguments(innerArgs);
                                }
                                if (argV._multiplicityArguments() != null && argV._multiplicityArguments().notEmpty())
                                {
                                    // Fix MultiplicityParameter owners too
                                    for (platform.pure.metamodel.multiplicity.Multiplicity mp : argV._multiplicityArguments())
                                    {
                                        if (mp instanceof platform.pure.metamodel.multiplicity.MultiplicityParameter mulParam
                                                && copyType instanceof platform.pure.metamodel.type.generics.TypeAndMultiplicityParametersOwner owner)
                                        {
                                            mulParam._owner(owner);
                                        }
                                    }
                                    selfRef._multiplicityArguments(argV._multiplicityArguments());
                                }
                                return (platform.pure.metamodel.type.generics.GenericType) selfRef;
                            }
                            return arg;
                        });
                platform.pure.metamodel.type.generics.UserDefinedGenericTypeImpl newCgt =
                        _GenericType.buildUserDefinedGenericType(cgt._type(), resolver);
                newCgt._typeArguments(newArgs);
                if (cgt._multiplicityArguments() != null)
                {
                    newCgt._multiplicityArguments(cgt._multiplicityArguments());
                }
                return newCgt;
            }
        }
        return cgt;
    }

    private static void holdOverride(Object instance, platform.pure.metamodel.type.ElementOverride override)
    {
        if (instance instanceof DynamicInstance di)
        {
            di.put("elementOverride", override);
        }
        else
        {
            ((Any) instance)._elementOverride(override);
        }
    }

    /** The constraints manager an object was made with, null for any other: its constraints are the manager's to check. */
    private static Object constraintsManager(Object value)
    {
        Object override = value instanceof DynamicInstance di ? di.get("elementOverride") : value instanceof Any any ? any._elementOverride() : null;
        return override instanceof platform.pure.metamodel.type.ConstraintsOverride constraints ? constraints._constraintsManager() : null;
    }

    /** Throws unless the type of the value, which is not a collection, is related to the type it is cast to. */
    private static void checkCast(ValueSpecification value, platform.pure.metamodel.type.Type targetType, MetadataAccess resolver)
    {
        String targetPath = org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.helper._PackageableElement.path((PackageableElement) targetType);
        if ("platform::pure::metamodel::type::Any".equals(targetPath))
        {
            return;
        }
        platform.pure.metamodel.type.Type sourceType = _E_ValueSpecification.getValueOriginalType(value, resolver);
        if (sourceType instanceof PackageableElement source
                && !"platform::pure::metamodel::type::Nil".equals(org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.helper._PackageableElement.path(source))
                && !_Type.subtypeOf(sourceType, targetType, resolver)
                && !_Type.subtypeOf(targetType, sourceType, resolver))
        {
            throw new RuntimeException("Cast exception: " + source._name() + " cannot be cast to " + ((PackageableElement) targetType)._name());
        }
    }

    /** Checks the cells of a relation cast to columns of a constrained type, as {@code cast} checks a value of that type. */
    private static void validateColumns(platform.pure.metamodel.type.Type targetType, GenericType targetGT, ValueSpecification input,
                                        ValueSpecificationEvaluator eval, MetadataAccess resolver)
    {
        if (!RELATION.equals(org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.helper._PackageableElement.path((PackageableElement) targetType))
                || !(targetGT instanceof GenericTypeValue target) || target._typeArguments() == null || target._typeArguments().isEmpty()
                || !(_GenericType.type(target._typeArguments().getFirst()) instanceof platform.pure.metamodel.relation.RelationType relationType))
        {
            return;
        }
        relationType._columns().forEach(column ->
        {
            platform.pure.metamodel.type.Type columnType = _GenericType.type(column._genericType());
            if (hasConstraints(columnType))
            {
                eval.pushScope();
                try
                {
                    ValueSpecification cells = eval.evaluateFunctionDefinition(
                            (platform.pure.metamodel.function.FunctionDefinition) resolver.getElement(COLUMN_CELLS),
                            List.of(input, _E_ValueSpecification.wrap(column._name(), null, null, resolver)));
                    List<ValueSpecification> values = cells instanceof platform.pure.metamodel.valuespecification.Collection all ? all._values() : List.of(cells);
                    values.forEach(cell -> validateConstraints(columnType, column._genericType(), _E_ValueSpecification.unwrap(cell), eval, resolver));
                }
                finally
                {
                    eval.popScope();
                }
            }
        });
    }

    /** Whether a type, or one it extends, has constraints. */
    private static boolean hasConstraints(platform.pure.metamodel.type.Type type)
    {
        return type != null && !(type instanceof platform.pure.metamodel.pointer.TempCompilerPointer)
                && (type instanceof platform.pure.metamodel.extension.ElementWithConstraints constrained && constrained._constraints() != null && constrained._constraints().notEmpty()
                    || type._generalizations() != null && type._generalizations().anySatisfy(g -> g._general() != null && hasConstraints(_GenericType.type(g._general()))));
    }

    public static void validateConstraints(platform.pure.metamodel.type.Type type,
                                    platform.pure.metamodel.type.generics.GenericType targetGT,
                                    Object value, ValueSpecificationEvaluator eval,
                                    MetadataAccess resolver)
    {
        if (type == null)
        {
            return;
        }
        // Pointer-typed receiver carries no user constraints — `constraints`
        // is declared on {@code ElementWithConstraints}, which only {@code
        // Class<T>} and {@code PrimitiveType} extend. Enum / Enumeration /
        // their pointers can't have constraints by the metamodel. More
        // generally, a pointer is a stand-in: the live target will be
        // validated when something actually casts to it via the canonical
        // element. Skip — the alternative is reading `._generalizations()`
        // on the pointer, which trips {@link PointerAccessGuard}.
        if (type instanceof platform.pure.metamodel.pointer.TempCompilerPointer)
        {
            return;
        }
        validateConstraintsOnType(type, targetGT, value, eval, resolver);
        if (type._generalizations() != null)
        {
            // Each parent as the object's type arguments bind it: a RenamedBox<Integer> (extends Box<U>) checks
            // Box's constraints as Box<Integer> — its parameters made concrete with the ones below, as defaults are.
            org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.PlainParametersBinding typeBindings =
                    org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.PlainParametersBinding.empty();
            if (type instanceof platform.pure.metamodel.type.Class cls && cls._typeParameters() != null
                    && targetGT instanceof platform.pure.metamodel.type.generics.GenericTypeValue v && v._typeArguments() != null)
            {
                cls._typeParameters().zip(v._typeArguments()).forEach(pair -> typeBindings.addTypeBinding(pair.getOne(), pair.getTwo()));
            }
            type._generalizations()
                    .select(gen -> gen._general() != null && _GenericType.type(gen._general()) != null)
                    .forEach(gen -> validateConstraints(_GenericType.type(gen._general()),
                            _GenericType.makeAsConcreteAsPossible(gen._general(), typeBindings, resolver), value, eval, resolver));
        }
    }

    private static void validateConstraintsOnType(platform.pure.metamodel.type.Type type,
                                                  platform.pure.metamodel.type.generics.GenericType targetGT,
                                                  Object value, ValueSpecificationEvaluator eval,
                                                  MetadataAccess resolver)
    {
        if (!(type instanceof platform.pure.metamodel.extension.ElementWithConstraints ewc))
        {
            return;
        }
        org.eclipse.collections.api.list.MutableList<platform.pure.metamodel.constraint.Constraint> constraints = ewc._constraints();
        if (constraints == null || constraints.isEmpty() || constraintsManager(value) != null)
        {
            return;
        }

        String typeName = (type instanceof PackageableElement pe) ? pe._name() : "Unknown";

        Map<String, ValueSpecification> typeVarBindings = new HashMap<>();
        if (targetGT instanceof platform.pure.metamodel.type.generics.GenericTypeValue gtv
                && gtv._typeVariableValues() != null && gtv._typeVariableValues().notEmpty())
        {
            org.eclipse.collections.api.list.MutableList<platform.pure.metamodel.valuespecification.VariableExpression> typeVars = null;
            if (type instanceof platform.pure.metamodel.type.PrimitiveType pt)
            {
                typeVars = pt._typeVariables();
            }
            else if (type instanceof platform.pure.metamodel.type.Class cls)
            {
                typeVars = cls._typeVariables();
            }
            if (typeVars != null)
            {
                org.eclipse.collections.api.list.MutableList<ValueSpecification> typeVarVals = gtv._typeVariableValues();
                int count = Math.min(typeVars.size(), typeVarVals.size());
                for (int i = 0; i < count; i++)
                {
                    typeVarBindings.put(typeVars.get(i)._name(), typeVarVals.get(i));
                }
            }
        }

        ValueSpecification wrappedValue = _E_ValueSpecification.wrap(value, targetGT, null, resolver);

        eval.pushScope();
        eval.currentScope().putAll(typeVarBindings);

        try
        {
            for (int idx = 0; idx < constraints.size(); idx++)
            {
                platform.pure.metamodel.constraint.Constraint c = constraints.get(idx);
                platform.pure.metamodel.function.FunctionDefinition funcDef = c._functionDefinition();
                if (funcDef == null)
                {
                    continue;
                }

                List<ValueSpecification> constraintArgs = new ArrayList<>();
                constraintArgs.add(wrappedValue);
                if (funcDef._parameters() != null && funcDef._parameters().size() > 1)
                {
                    for (int p = 1; p < funcDef._parameters().size(); p++)
                    {
                        String paramName = funcDef._parameters().get(p)._name();
                        ValueSpecification tvVal = typeVarBindings.get(paramName);
                        if (tvVal != null)
                        {
                            constraintArgs.add(tvVal);
                        }
                    }
                }

                ValueSpecification result = eval.evaluateFunctionDefinition(funcDef, constraintArgs);
                Object resultVal = _E_ValueSpecification.unwrap(result);
                if (Boolean.FALSE.equals(resultVal))
                {
                    String constraintName = c._name() != null ? c._name() : String.valueOf(idx);
                    String message = "Constraint :[" + constraintName + "] violated in the Class " + typeName;

                    if (c._messageFunction() != null)
                    {
                        try
                        {
                            List<ValueSpecification> msgArgs = new ArrayList<>();
                            msgArgs.add(wrappedValue);
                            if (c._messageFunction()._parameters() != null && c._messageFunction()._parameters().size() > 1)
                            {
                                for (int p = 1; p < c._messageFunction()._parameters().size(); p++)
                                {
                                    String paramName = c._messageFunction()._parameters().get(p)._name();
                                    ValueSpecification tvVal = typeVarBindings.get(paramName);
                                    if (tvVal != null)
                                    {
                                        msgArgs.add(tvVal);
                                    }
                                }
                            }
                            ValueSpecification msgResult = eval.evaluateFunctionDefinition(c._messageFunction(), msgArgs);
                            Object msgVal = _E_ValueSpecification.unwrap(msgResult);
                            if (msgVal != null)
                            {
                                message += ", Message: " + msgVal;
                            }
                        }
                        catch (Exception ignored)
                        {
                        }
                    }
                    throw new RuntimeException(message);
                }
            }
        }
        finally
        {
            eval.popScope();
        }
    }

    /**
     * Create a new instance of the given class by path, using the same strategy as {@code new}.
     * Tries the direct Impl class, then UserDefined prefix, then falls back to DynamicInstance.
     */
    public static Object createInstanceByPath(String classPath)
    {
        String javaClassName = classPath.replace("::", ".") + "Impl";
        try
        {
            Class<?> implClass = Class.forName(javaClassName);
            return implClass.getDeclaredConstructor().newInstance();
        }
        catch (Exception e)
        {
            return new DynamicInstance(classPath);
        }
    }

    /**
     * Create a copy target whose backing form matches the source. When the
     * source is a {@link DynamicInstance}, the target must also be a DI even
     * if a typed Impl class is on the classpath — DI sources have DI-valued
     * nested slots (the parser converts its typed POJO output uniformly to
     * DI via {@link ProtocolToDynamicInstance}), and the typed Impl's
     * setters reject DI values. Typed sources stay typed.
     */
    public static Object newCopyTargetMatchingSource(Object source, String classPath)
    {
        if (source instanceof DynamicInstance)
        {
            return new DynamicInstance(classPath);
        }
        return createInstanceByPath(classPath);
    }

    /**
     * For a parser-built classifier UDGT (from {@code ^Type(...)} syntax), prefer
     * the pre-built canonical {@code GenericType_<TypeName>} anchor from core.pdb
     * when one exists and the UDGT has no type/multiplicity arguments. Mirrors
     * Java's {@code new XxxImpl(model)} ctor pattern, which sets classifier
     * directly to the canonical UDPGT — keeping classifier chains identical
     * between {@code ^} construction (Pure) and Impl constructors (Java).
     *
     * Falls through to the original {@code cgt} when no canonical exists or args
     * are present (e.g. {@code ^Class<T>(...)}).
     */
    public static platform.pure.metamodel.type.generics.GenericType preferCanonicalAnchorPublic(
            platform.pure.metamodel.type.generics.GenericType cgt,
            MetadataAccess resolver)
    {
        return preferCanonicalAnchor(cgt, resolver);
    }

    /**
     * An instance is made from a type with an argument for each of its class's parameters.
     */
    private static void requireArguments(platform.pure.metamodel.type.generics.GenericType genericType)
    {
        String mismatch = genericType instanceof GenericTypeValue value && value._type() instanceof platform.pure.metamodel.type.Class cls
                ? _GenericType.argumentsMismatch(cls, org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.helper._PackageableElement.path(cls), _GenericType.typeArguments(value).size(), _GenericType.multiplicityArguments(value).size())
                : null;
        if (mismatch != null)
        {
            throw new RuntimeException(mismatch);
        }
    }

    private static void requireHeldArguments(GenericTypeAndMultiplicityHolder holder)
    {
        if (holder._genericType() != null)
        {
            _GenericType.typeArguments(holder._genericType()).take(1).forEach(MetaNatives::requireArguments);
        }
    }

    private static platform.pure.metamodel.type.generics.GenericType preferCanonicalAnchor(
            platform.pure.metamodel.type.generics.GenericType cgt,
            MetadataAccess resolver)
    {
        if (!(cgt instanceof platform.pure.metamodel.type.generics.GenericTypeValue gtv))
        {
            return cgt;
        }
        if (gtv._typeArguments() != null && gtv._typeArguments().notEmpty())
        {
            return cgt;
        }
        if (gtv._multiplicityArguments() != null && gtv._multiplicityArguments().notEmpty())
        {
            return cgt;
        }
        platform.pure.metamodel.type.Type rawType = gtv._type();
        if (!(rawType instanceof platform.pure.metamodel.PackageableElement pe))
        {
            return cgt;
        }
        // Encode the type's full Pure path in the anchor key so user modules
        // whose simple names collide with platform types (e.g. a user
        // `Package` class) don't fall through to the platform anchor and end
        // up classified as the platform type.
        String typePath = org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.helper._PackageableElement.path(pe);
        if (typePath == null || typePath.isEmpty())
        {
            return cgt;
        }
        Object canonical = resolver.getElement("platform::pure::metamodel::type::generics::optimization::GenericType_"
                + typePath.replace("::", "_"));
        if (canonical instanceof platform.pure.metamodel.type.generics.GenericTypeValue canonicalGT)
        {
            return canonicalGT;
        }
        return cgt;
    }


    /**
     * Derive the class path from a classifierGenericType.
     * Used as fallback when the instance has no name/package yet (freshly created via new(GenericType)).
     */
    public static String resolveClassPathFromCGT(platform.pure.metamodel.type.generics.GenericType cgt)
    {
        platform.pure.metamodel.type.Type rawType = _GenericType.type(cgt);
        if (rawType instanceof platform.pure.metamodel.PackageableElement pe)
        {
            String path = org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.helper._PackageableElement.path(pe);
            if (path != null && !path.isEmpty())
            {
                return path;
            }
        }
        return "Unknown";
    }

    /**
     * Shallow-copy all properties from source to target.
     * For DynamicInstance sources, copies from the value map.
     * For Java class sources, uses metamodel-driven reflection.
     */
    public static void shallowCopyProperties(Object source, Object target,
                                      platform.pure.metamodel.type.generics.GenericType cgt,
                                      MetadataAccess resolver)
    {
        if (source instanceof DynamicInstance diSource)
        {
            if (target instanceof DynamicInstance diTarget)
            {
                // Direct raw-value copy: values in the DI map are already unwrapped.
                // Going through setInstanceProperty/put would double-unwrap VS objects
                // (e.g. a CollectionImpl stored as a meta-level value gets flattened to a List).
                for (Map.Entry<String, Object> entry : diSource.getValues().entrySet())
                {
                    if (entry.getValue() != null)
                    {
                        diTarget.getValues().put(entry.getKey(), entry.getValue());
                    }
                }
            }
            else
            {
                for (Map.Entry<String, Object> entry : diSource.getValues().entrySet())
                {
                    if (entry.getValue() != null)
                    {
                        setInstanceProperty(target, entry.getKey(), entry.getValue());
                    }
                }
            }
        }
        else
        {
            platform.pure.metamodel.type.Type sourceType = cgt != null ? _GenericType.type(cgt) : null;
            if (sourceType == null)
            {
                return;
            }
            List<String> propNames = collectAllPropertyNames(sourceType);
            for (String propName : propNames)
            {
                copyPropertyDirect(source, target, propName, resolver);
            }
        }
    }

    /**
     * Copy a single property value from source to target via reflection.
     */
    private static void copyPropertyDirect(Object source, Object target, String propName, MetadataAccess resolver)
    {
        String methodName = "_" + propName;
        java.lang.reflect.Method getter = PropertyAccessorCache.getterFor(source.getClass(), methodName);
        if (getter == null)
        {
            return;
        }
        try
        {
            Object value = getter.invoke(source);
            if (value == null)
            {
                return;
            }
            if (target instanceof DynamicInstance di)
            {
                // put() auto-unwraps, so pass raw value directly
                di.put(propName, value);
            }
            else
            {
                for (java.lang.reflect.Method setter : PropertyAccessorCache.settersFor(target.getClass(), methodName))
                {
                    try
                    {
                        setter.invoke(target, value);
                        break;
                    }
                    catch (IllegalArgumentException ignored)
                    {
                    }
                }
            }
        }
        catch (ReflectiveOperationException ignored)
        {
        }
    }

    /**
     * Collect all property names from a type and its supertypes.
     */
    private static List<String> collectAllPropertyNames(platform.pure.metamodel.type.Type type)
    {
        List<String> names = new ArrayList<>();
        java.util.Set<String> seen = new java.util.LinkedHashSet<>();
        java.util.Set<String> visited = new java.util.HashSet<>();
        collectPropertyNamesRecursive(type, names, seen, visited);
        return names;
    }

    private static void collectPropertyNamesRecursive(platform.pure.metamodel.type.Type type,
                                                      List<String> names,
                                                      java.util.Set<String> seen,
                                                      java.util.Set<String> visited)
    {
        String typeId = (type instanceof PackageableElement pe)
                ? org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.helper._PackageableElement.path(pe)
                : String.valueOf(System.identityHashCode(type));
        if (!visited.add(typeId))
        {
            return;
        }
        if (type instanceof platform.pure.metamodel.type.Class cls)
        {
            if (cls._properties() != null)
            {
                for (var prop : cls._properties())
                {
                    if (prop._name() != null && seen.add(prop._name()))
                    {
                        names.add(prop._name());
                    }
                }
            }
            if (cls._propertiesFromAssociations() != null)
            {
                for (var prop : cls._propertiesFromAssociations())
                {
                    if (prop._name() != null && seen.add(prop._name()))
                    {
                        names.add(prop._name());
                    }
                }
            }
        }
        if (type._generalizations() != null)
        {
            for (var gen : type._generalizations())
            {
                if (gen._general() != null && _GenericType.type(gen._general()) != null)
                {
                    collectPropertyNamesRecursive(_GenericType.type(gen._general()), names, seen, visited);
                }
            }
        }
    }

    /**
     * Get a property value from any instance type (DynamicInstance or Java class).
     */
    static ValueSpecification getInstanceProperty(Object instance, String propName, MetadataAccess resolver)
    {
        Object value;
        if (instance instanceof DynamicInstance di)
        {
            value = di.get(propName);
        }
        else
        {
            java.lang.reflect.Method getter = PropertyAccessorCache.getterFor(instance.getClass(), "_" + propName);
            if (getter == null)
            {
                return null;
            }
            try
            {
                value = getter.invoke(instance);
            }
            catch (ReflectiveOperationException e)
            {
                return null;
            }
        }

        if (value == null)
        {
            return null;
        }
        if (value instanceof java.util.List<?> list)
        {
            java.util.List<ValueSpecification> wrapped = new java.util.ArrayList<>();
            for (Object item : list)
            {
                wrapped.add(_E_ValueSpecification.wrap(item, null, null, resolver));
            }
            return org.finos.legend.pure.execution.natives.collection.CollectionNatives.makeCollection(wrapped, resolver);
        }
        return _E_ValueSpecification.wrap(value, null, null, resolver);
    }

    /**
     * Get all property entries from any instance type.
     */
    private static List<Map.Entry<String, Object>> getAllPropertyEntries(
            Object instance, platform.pure.metamodel.type.generics.GenericType cgt, MetadataAccess resolver)
    {
        List<Map.Entry<String, Object>> entries = new ArrayList<>();
        if (instance instanceof DynamicInstance di)
        {
            for (Map.Entry<String, Object> entry : di.getValues().entrySet())
            {
                if (entry.getValue() != null)
                {
                    entries.add(entry);
                }
            }
        }
        else
        {
            platform.pure.metamodel.type.Type type = cgt != null ? _GenericType.type(cgt) : null;
            if (type != null)
            {
                for (String propName : collectAllPropertyNames(type))
                {
                    ValueSpecification vs = getInstanceProperty(instance, propName, resolver);
                    if (vs != null)
                    {
                        entries.add(Map.entry(propName, vs));
                    }
                }
            }
        }
        return entries;
    }

    /**
     * Reject a user-supplied {@code classifierGenericType=...} key expression
     * whose raw type doesn't match the system-derived classifier. The raw type
     * is the metaclass identity ({@code LA_Person}, {@code RelationType}, ...)
     * and is system-managed — changing it would corrupt type integrity (covered
     * by spec test {@code testCantSetClassifierGenericType}). Type-arguments,
     * multiplicity-arguments and type-variable values can be user-supplied
     * without changing identity, so an override whose raw type matches the
     * system-set one is allowed (this is what the {@code RelationTypeCompiler}
     * self-classifier wiring relies on).
     */
    static void validateClassifierOverride(Object proposed, Object instance)
    {
        platform.pure.metamodel.type.generics.GenericType currentCgt = null;
        if (instance instanceof platform.pure.metamodel.type.Any any)
        {
            currentCgt = any._classifierGenericType();
        }
        else if (instance instanceof DynamicInstance di)
        {
            currentCgt = di.getClassifierGenericType();
        }
        platform.pure.metamodel.type.Type expected = currentCgt != null ? _GenericType.type(currentCgt) : null;
        platform.pure.metamodel.type.Type proposedType = proposed instanceof platform.pure.metamodel.type.generics.GenericTypeValue gtv ? _GenericType.type(gtv) : null;
        if (expected != null && proposedType != null && samePackageableElement(expected, proposedType))
        {
            return;
        }
        // Compile-pure pass-1 pattern: proposedType is a {@link TempCompilerPointer}
        // whose target is being built right now and isn't yet in the elementMap
        // (e.g. {@code buildEnumerationSkeleton} wires an enum value's classifier
        // as a pointer to the enum it's about to register). The pointer carries
        // the path the producer intends; the post-processor canonicalises it at
        // module construction. Accept — a pointer is compile-pure-internal, not
        // a user-supplied raw type swap. Must run before the generalization
        // walk: pointers carry only `path`, so reading `._generalizations()`
        // on one trips {@link PointerAccessGuard}.
        if (proposedType instanceof platform.pure.metamodel.pointer.TempCompilerPointer)
        {
            return;
        }
        // Allow proposed to be a *subtype* of expected — covers the enum-value
        // pattern where {@code ^Enum(...)} is intentionally re-classified as a
        // specific user enumeration. Walks generalizations directly; safer than
        // a {@code TypeCache} lookup since freshly-built types may not be in
        // the cache yet. Mirrors {@code NewWithKeysNode.isSubtypeViaGeneralizations}
        // on the Truffle side.
        if (expected != null && proposedType != null && isSubtypeViaGeneralizations(proposedType, expected))
        {
            return;
        }
        String expectedName = expected instanceof platform.pure.metamodel.PackageableElement peE
                ? org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.helper._PackageableElement.path(peE) : "<unknown>";
        String proposedName = proposedType instanceof platform.pure.metamodel.PackageableElement peP
                ? org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.helper._PackageableElement.path(peP) : "<unknown>";
        throw new RuntimeException("Cannot change classifierGenericType.type from '" + expectedName + "' to '" + proposedName
                + "'. The classifier's raw type is system-managed (derived from the instance's metaclass)"
                + " — only typeArguments, multiplicityArguments and typeVariableValues are user-customizable."
                + " Use platform::pure::functions::lang::new(GenericType[1]) to construct an instance with a different metaclass.");
    }

    private static boolean samePackageableElement(platform.pure.metamodel.type.Type a, platform.pure.metamodel.type.Type b)
    {
        if (a == b)
        {
            return true;
        }
        if (a instanceof platform.pure.metamodel.PackageableElement peA && b instanceof platform.pure.metamodel.PackageableElement peB)
        {
            return org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.helper._PackageableElement.path(peA).equals(
                    org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.helper._PackageableElement.path(peB));
        }
        return false;
    }

    /**
     * Walk {@code sub}'s generalization chain looking for {@code sup} by path.
     * Bounded depth so a pathological cycle terminates. Used by
     * {@link #validateClassifierOverride} to allow {@code ^Enum(...)} to be
     * re-classified as a specific user enumeration (subtype of Enum).
     */
    private static boolean isSubtypeViaGeneralizations(platform.pure.metamodel.type.Type sub, platform.pure.metamodel.type.Type sup)
    {
        if (samePackageableElement(sub, sup)) return true;
        platform.pure.metamodel.type.Type current = sub;
        for (int depth = 0; depth < 32 && current != null; depth++)
        {
            org.eclipse.collections.api.RichIterable<? extends platform.pure.metamodel.relationship.Generalization> gens = current._generalizations();
            if (gens == null || gens.isEmpty()) return false;
            platform.pure.metamodel.type.Type next = null;
            for (platform.pure.metamodel.relationship.Generalization g : gens)
            {
                platform.pure.metamodel.type.generics.GenericType generalGT = g._general();
                platform.pure.metamodel.type.Type parent = generalGT != null ? _GenericType.type(generalGT) : null;
                if (parent == null) continue;
                if (samePackageableElement(parent, sup)) return true;
                if (next == null) next = parent;
            }
            current = next;
        }
        return false;
    }

    static void processKeyExpression(Object ke, Object instance,
                                     List<Map.Entry<String, Object>> keyValues,
                                     MetadataAccess resolver)
    {
        if (ke instanceof DynamicInstance di)
        {
            // name is stored as an Object; unwrap to get the String key
            Object nameVS = di.get("name");
            Object nameObj = _E_ValueSpecification.unwrap(nameVS);
            String key = nameObj != null ? nameObj.toString() : null;
            // A value the instance keeps as its own (IN_PLACE_UPDATE_ANALYSIS.md, Fields).
            ValueSpecification own = di.updatableInPlaceCollection("expression");
            if (key != null && own != null && instance instanceof DynamicInstance target && !"classifierGenericType".equals(key))
            {
                target.putUpdatableInPlace(key, own);
                keyValues.add(Map.entry(key, own));
                return;
            }
            // DI stores raw values; wrap back for the execution stack
            Object rawExpr = di.get("expression");
            Object value = _E_ValueSpecification.wrap(rawExpr, null, null, resolver);

            if (key != null)
            {
                if ("classifierGenericType".equals(key))
                {
                    setClassifierGenericType(instance, rawExpr);
                    return;
                }
                // For DynamicInstance targets with [0..1] properties, pass the raw
                // expression value to avoid the wrap→unwrap cycle that flattens Collections.
                setInstanceProperty(instance, key, value);
                if (value != null)
                {
                    keyValues.add(Map.entry(key, value));
                }
            }
        }
    }

    /**
     * Gives an object being made, by {@code new} or {@code copy}, the generic type it is given. Allowed only when it
     * wraps the same raw type as the system-derived one: this preserves spec test {@code testCantSetClassifierGenericType}
     * while letting legitimate self-classifier wiring through (e.g. setting
     * {@code RelationType.classifierGenericType.typeArguments[0]} to {@code ~} so it points back at the instance).
     */
    private static void setClassifierGenericType(Object instance, Object given)
    {
        validateClassifierOverride(given, instance);
        if (given instanceof GenericTypeValue genericType)
        {
            if (instance instanceof Any any)
            {
                any._classifierGenericType(genericType);
            }
            else if (instance instanceof DynamicInstance dynamicInstance)
            {
                dynamicInstance.setClassifierGenericType(genericType);
            }
        }
    }

    static void applyCopyKeyExpressionWithDotPath(Object copy, DynamicInstance keyExpr,
                                                  Map<String, DynamicInstance> deepCopied,
                                                  MetadataAccess resolver)
    {
        Object nameVS = keyExpr.get("name");
        Object nameObj = _E_ValueSpecification.unwrap(nameVS);
        String fullKey = nameObj != null ? nameObj.toString() : null;
        // A value the instance keeps as its own (IN_PLACE_UPDATE_ANALYSIS.md, Fields): taken before any read materializes it.
        ValueSpecification own = keyExpr.updatableInPlaceCollection("expression");
        // DI stores raw values; wrap back for the execution stack
        Object value = own != null ? own : _E_ValueSpecification.wrap(keyExpr.get("expression"), null, null, resolver);
        if (fullKey == null)
        {
            return;
        }

        if (fullKey.indexOf('.') >= 0)
        {
            // Deep-path copy keys (e.g. `^$pierre(firm.legalName='X')`) are no
            // longer supported. They created an implicit deep-copy of the
            // intermediate, which is confusing and obscures whether `firm` is
            // shared or duplicated. Users must instantiate the nested value
            // inline: `^$pierre(firm = ^LA_Firm(legalName='X', ...))`.
            throw new RuntimeException("Deep-path copy keys (e.g. '" + fullKey
                    + "') are not supported. Instantiate the nested value inline: `"
                    + fullKey.substring(0, fullKey.indexOf('.')) + " = ^Type(...)`.");
        }
        if ("classifierGenericType".equals(fullKey))
        {
            setClassifierGenericType(copy, keyExpr.get("expression"));
            return;
        }
        Object addVS = keyExpr.get("add");
        if (own != null && copy instanceof DynamicInstance target)
        {
            // A value the instance keeps as its own (IN_PLACE_UPDATE_ANALYSIS.md, Fields).
            target.putUpdatableInPlace(fullKey, own);
        }
        else if (Boolean.TRUE.equals(_E_ValueSpecification.unwrap(addVS)))
        {
            appendToProperty(copy, fullKey, value, resolver);
        }
        else
        {
            setInstanceProperty(copy, fullKey, value);
        }
    }

    static void appendToProperty(Object instance, String key, Object value,
                                 MetadataAccess resolver)
    {
        // Read existing raw value
        Object existing;
        if (instance instanceof DynamicInstance di)
        {
            existing = di.get(key);
        }
        else
        {
            java.lang.reflect.Method getter = PropertyAccessorCache.getterFor(instance.getClass(), "_" + key);
            if (getter == null)
            {
                existing = null;
            }
            else
            {
                try
                {
                    existing = getter.invoke(instance);
                }
                catch (ReflectiveOperationException e)
                {
                    existing = null;
                }
            }
        }

        // Existing items are already at the right level from previous appends — don't re-unwrap
        List<Object> list = new ArrayList<>();
        if (existing instanceof java.util.List<?> l)
        {
            list.addAll(l);
        }
        else if (existing != null)
        {
            list.add(existing);
        }

        Object unwrappedValue = _E_ValueSpecification.unwrap(value);
        if (unwrappedValue instanceof java.util.List<?> l)
        {
            list.addAll(l);
        }
        else if (unwrappedValue != null)
        {
            list.add(unwrappedValue);
        }

        // Store back
        if (instance instanceof DynamicInstance di)
        {
            di.put(key, list);
        }
        else
        {
            setPropertyViaReflection(instance, key, org.eclipse.collections.api.factory.Lists.mutable.withAll(list));
        }
    }

    /**
     * Throws if any association property on {@code classPath} carries a value
     * that was NOT created within the current new/copy expression. Called from
     * copy_T_1__KeyExpression_MANY__T_1_ before {@link #setReverseAssociationPointers}.
     *
     * The rule enforces immutability of any pre-existing instance: setting
     * {@code bob.firm = $firmX} (an existing firm) would otherwise mutate
     * {@code $firmX.employees} via the bidirectional binding. The caller must
     * either pass a freshly-created value (`firm = ^Firm(...)`, `firm = ^$x()`,
     * `firm = new(...)`) or set the property to empty (`firm = []`).
     */
    public static void verifyAssocPropsAreFresh(String classPath,
                                                List<Map.Entry<String, Object>> allProps,
                                                ValueSpecificationEvaluator eval,
                                                MetadataAccess resolver)
    {
        if (resolver == null || allProps.isEmpty())
        {
            return;
        }
        PackageableElement classElement = resolver.getElement(classPath);
        if (!(classElement instanceof platform.pure.metamodel.type.Class cls))
        {
            return;
        }
        List<platform.pure.metamodel.function.property.Property> allAssocProps = new ArrayList<>();
        collectAssocPropsFromHierarchy(cls, allAssocProps, new java.util.HashSet<>());
        if (allAssocProps.isEmpty())
        {
            return;
        }
        java.util.Set<String> assocPropNames = new java.util.HashSet<>();
        for (platform.pure.metamodel.function.property.Property p : allAssocProps)
        {
            if (p != null && p._name() != null)
            {
                assocPropNames.add(p._name());
            }
        }
        for (Map.Entry<String, Object> kv : allProps)
        {
            String propName = kv.getKey();
            if (!assocPropNames.contains(propName))
            {
                continue;
            }
            Object value = kv.getValue();
            if (value == null)
            {
                continue;
            }
            Object raw = _E_ValueSpecification.unwrap(value);
            if (raw == null)
            {
                continue;
            }
            if (raw instanceof List<?> listVal)
            {
                for (Object item : listVal)
                {
                    Object itemRaw = item instanceof ValueSpecification vs ? _E_ValueSpecification.unwrap(vs) : item;
                    if (itemRaw != null && !eval.isFreshInCurrentScope(itemRaw))
                    {
                        throw new RuntimeException(immutabilityMessage(classPath, propName));
                    }
                }
            }
            else
            {
                if (!eval.isFreshInCurrentScope(raw))
                {
                    throw new RuntimeException(immutabilityMessage(classPath, propName));
                }
            }
        }
    }

    private static String immutabilityMessage(String classPath, String propName)
    {
        return "Immutability violation: association property '" + propName + "' on '"
                + classPath + "' must be instantiated within the new/copy expression. "
                + "Use `" + propName + " = ^Type(...)`, `" + propName + " = ^$x()`, or `"
                + propName + " = []`.";
    }

    public static void setReverseAssociationPointers(Object instance, String classPath,
                                                     List<Map.Entry<String, Object>> keyValues,
                                                     ValueSpecificationEvaluator eval,
                                                     MetadataAccess resolver)
    {
        if (resolver == null || keyValues.isEmpty())
        {
            return;
        }

        PackageableElement classElement = resolver.getElement(classPath);
        if (!(classElement instanceof platform.pure.metamodel.type.Class cls))
        {
            return;
        }

        List<platform.pure.metamodel.function.property.Property> allAssocProps = new ArrayList<>();
        collectAssocPropsFromHierarchy(cls, allAssocProps, new java.util.HashSet<>());
        if (allAssocProps.isEmpty())
        {
            return;
        }

        for (Map.Entry<String, Object> kv : keyValues)
        {
            String propName = kv.getKey();
            Object propVS = kv.getValue();
            if (propVS == null)
            {
                continue;
            }
            Object propValue = _E_ValueSpecification.unwrap(propVS);
            if (propValue == null)
            {
                continue;
            }

            for (platform.pure.metamodel.function.property.Property assocProp : allAssocProps)
            {
                if (assocProp != null && propName.equals(assocProp._name()))
                {
                    platform.pure.metamodel.SimplePropertyOwner owner = assocProp._owner();
                    if (owner != null && owner._properties() != null)
                    {
                        for (platform.pure.metamodel.function.property.Property otherProp : owner._properties())
                        {
                            if (otherProp != null && !propName.equals(otherProp._name()))
                            {
                                setReversePointerOnTarget(propValue, otherProp,
                                        _E_ValueSpecification.wrap(instance, null, null, resolver),
                                        eval, resolver);
                            }
                        }
                    }
                    break;
                }
            }
        }
    }

    /**
     * Whether a copy with these keys of an instance of this class may change its source itself: no key reads the
     * object being built (`~`) or sets a property of a property, and the class has no association property.
     */
    private static boolean changesItself(ValueSpecification keys, String classPath, MetadataAccess resolver)
    {
        if (refersToTheObjectBuilt(keys) || classPath == null || !(resolver.getElement(classPath) instanceof platform.pure.metamodel.type.Class cls))
        {
            return false;
        }
        if (keys instanceof platform.pure.metamodel.valuespecification.Collection col)
        {
            for (ValueSpecification ke : col._values())
            {
                if (ke instanceof platform.pure.metamodel.valuespecification.FunctionExpression kfe
                        && !kfe._parametersValues().isEmpty()
                        && kfe._parametersValues().get(0) instanceof platform.pure.metamodel.valuespecification.AtomicValue av
                        && av._value() instanceof String name && name.contains("."))
                {
                    return false;
                }
            }
        }
        List<platform.pure.metamodel.function.property.Property> associations = new ArrayList<>();
        collectAssocPropsFromHierarchy(cls, associations, new java.util.HashSet<>());
        return associations.isEmpty();
    }

    /** Whether an expression refers to the object a construction is building (`~`, `~.~`), lambdas included. */
    private static boolean refersToTheObjectBuilt(Object vs)
    {
        if (vs instanceof platform.pure.metamodel.valuespecification.VariableExpression ve)
        {
            return ve._name() != null && ve._name().startsWith("~");
        }
        if (vs instanceof platform.pure.metamodel.valuespecification.FunctionExpression fe)
        {
            return "~".equals(fe._functionName()) || fe._parametersValues().anySatisfy(MetaNatives::refersToTheObjectBuilt);
        }
        if (vs instanceof platform.pure.metamodel.valuespecification.Collection col)
        {
            return col._values().anySatisfy(MetaNatives::refersToTheObjectBuilt);
        }
        if (vs instanceof platform.pure.metamodel.valuespecification.AtomicValue av && av._value() instanceof platform.pure.metamodel.function.LambdaFunction lambda)
        {
            return lambda._expressionSequence().anySatisfy(MetaNatives::refersToTheObjectBuilt);
        }
        return false;
    }

    private static void collectAssocPropsFromHierarchy(platform.pure.metamodel.type.Class cls,
                                                       List<platform.pure.metamodel.function.property.Property> result,
                                                       java.util.Set<String> visited)
    {
        collectAssocPropsFromHierarchyInner(cls, result, visited, new java.util.HashSet<>());
    }

    private static void collectAssocPropsFromHierarchyInner(platform.pure.metamodel.type.Class cls,
                                                            List<platform.pure.metamodel.function.property.Property> result,
                                                            java.util.Set<String> visited,
                                                            java.util.Set<String> seenPropNames)
    {
        String classId;
        if (cls instanceof PackageableElement pe)
        {
            classId = org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.helper._PackageableElement.path(pe);
        }
        else
        {
            classId = cls._name();
        }
        if (classId == null || classId.isEmpty() || !visited.add(classId))
        {
            return;
        }

        org.eclipse.collections.api.list.MutableList<platform.pure.metamodel.function.property.Property> assocProps =
                cls._propertiesFromAssociations();
        if (assocProps != null)
        {
            for (platform.pure.metamodel.function.property.Property p : assocProps)
            {
                if (p != null && p._name() != null && seenPropNames.add(p._name()))
                {
                    result.add(p);
                }
            }
        }

        if (cls._generalizations() != null)
        {
            for (platform.pure.metamodel.relationship.Generalization gen : cls._generalizations())
            {
                if (gen != null && gen._general() != null)
                {
                    platform.pure.metamodel.type.Type superType = _GenericType.type(gen._general());
                    if (superType instanceof platform.pure.metamodel.type.Class superCls)
                    {
                        collectAssocPropsFromHierarchyInner(superCls, result, visited, seenPropNames);
                    }
                }
            }
        }
    }

    private static void setReversePointerOnTarget(Object target, platform.pure.metamodel.function.property.Property reverse,
                                                  ValueSpecification instanceVS,
                                                  ValueSpecificationEvaluator eval,
                                                  MetadataAccess resolver)
    {
        if (target instanceof List<?> targets)
        {
            for (Object t : targets)
            {
                setReversePointerOnTarget(t, reverse, instanceVS, eval, resolver);
            }
        }
        else if (target instanceof DynamicInstance di && upperBound(reverse._multiplicity()) == 1)
        {
            // Of one value: this one. Another made within the same expression is one too many; one a copy comes with is replaced.
            Object self = _E_ValueSpecification.unwrap(instanceVS);
            Object held = di.get(reverse._name());
            Object existing = held instanceof List<?> l ? (l.isEmpty() ? null : l.get(0)) : held;
            if (existing != null && existing != self && eval.isWithinConstruction(existing))
            {
                throw tooManyValues(di, reverse, 2);
            }
            di.put(reverse._name(), self);
        }
        else
        {
            appendToProperty(target, reverse._name(), instanceVS, resolver);
        }
    }

    /** Whether the class of an instance, or one it extends, is an end of an association. */
    public static boolean hasAssociationProperties(DynamicInstance instance, MetadataAccess resolver)
    {
        return resolver != null
                && resolver.getElement(instance.getClassPath()) instanceof platform.pure.metamodel.type.Class cls
                && hasAssociationProperties(cls);
    }

    private static boolean hasAssociationProperties(platform.pure.metamodel.type.Class cls)
    {
        return cls._propertiesFromAssociations() != null && cls._propertiesFromAssociations().notEmpty()
                || cls._generalizations() != null && cls._generalizations().anySatisfy(g -> g != null && g._general() != null
                        && _GenericType.type(g._general()) instanceof platform.pure.metamodel.type.Class general
                        && hasAssociationProperties(general));
    }

    /** Throws unless each association property of what `^X(...)` made has as many values as it says. */
    public static void checkAssociationCounts(DynamicInstance instance, MetadataAccess resolver)
    {
        if (resolver == null || !(resolver.getElement(instance.getClassPath()) instanceof platform.pure.metamodel.type.Class cls))
        {
            return;
        }
        List<platform.pure.metamodel.function.property.Property> associations = new ArrayList<>();
        collectAssocPropsFromHierarchy(cls, associations, new java.util.HashSet<>());
        List<String> missing = new ArrayList<>();
        for (platform.pure.metamodel.function.property.Property p : associations)
        {
            Object held = instance.get(p._name());
            long count = held == null ? 0 : held instanceof List<?> l ? l.size() : 1;
            long lower = lowerBound(p._multiplicity());
            long upper = upperBound(p._multiplicity());
            if (upper != -1 && count > upper)
            {
                throw tooManyValues(instance, p, count);
            }
            if (count < lower && p._defaultValue() == null)
            {
                missing.add("'" + p._name() + "' requires " + bounds(p._multiplicity()) + (lower == 1 && upper == 1 ? " value" : " values") + ", got " + count);
            }
        }
        if (!missing.isEmpty())
        {
            throw new RuntimeException("Error instantiating class '" + simpleName(instance) + "'.  The following properties have multiplicity violations: " + String.join(", ", missing));
        }
    }

    private static RuntimeException tooManyValues(DynamicInstance instance, platform.pure.metamodel.function.property.Property property, long count)
    {
        return new RuntimeException("Error instantiating the type '" + simpleName(instance) + "'. The property '" + property._name()
                + "' has a multiplicity range of [" + bounds(property._multiplicity()) + "] when the given list has a cardinality equal to " + count);
    }

    private static String simpleName(DynamicInstance instance)
    {
        return instance.getClassPath().substring(instance.getClassPath().lastIndexOf(':') + 1);
    }

    private static String bounds(platform.pure.metamodel.multiplicity.Multiplicity m)
    {
        long lower = lowerBound(m);
        long upper = upperBound(m);
        return lower == upper ? String.valueOf(lower) : lower + ".." + (upper == -1 ? "*" : upper);
    }

    private static long lowerBound(platform.pure.metamodel.multiplicity.Multiplicity m)
    {
        return m instanceof platform.pure.metamodel.multiplicity.ConcreteMultiplicity cm && cm._lowerBound() != null && cm._lowerBound()._value() != null ? cm._lowerBound()._value() : 0;
    }

    /** -1 when there is none. */
    private static long upperBound(platform.pure.metamodel.multiplicity.Multiplicity m)
    {
        return m instanceof platform.pure.metamodel.multiplicity.ConcreteMultiplicity cm && cm._upperBound() != null && cm._upperBound()._value() != null ? cm._upperBound()._value() : -1;
    }

    public static Object createInstance(String classPath, GenericTypeAndMultiplicityHolder gtmh2)
    {
        String javaClassName = classPath.replace("::", ".") + "Impl";
        try
        {
            Class<?> implClass = Class.forName(javaClassName);
            Any any = (Any) implClass.getDeclaredConstructor().newInstance();
            GenericTypeValue cgt = (GenericTypeValue) _GenericType.typeArguments(gtmh2._genericType()).getFirst();
            assertNotSelf(any, cgt, "createInstance(" + classPath + ")");
            any._classifierGenericType(cgt);
            return any;
        }
        catch (Exception e)
        {
            return new DynamicInstance(classPath);
        }
    }

    /**
     * Diagnostic: explode (with a stack trace) when a freshly-built instance
     * is about to be classified by its own self. The runtime invariant is
     * that the new instance's classifier must be a *separate* anchor — never
     * itself — except for the canonical UDGT meta-class anchor built via
     * `_GenericType.buildUserDefinedGenericType`.
     */
    private static void assertNotSelf(Object instance, Object cgt, String site)
    {
        if (instance == cgt)
        {
            throw new IllegalStateException("[SELF-CLASSIFIER BUG] " + site
                    + " is about to set _classifierGenericType to the new instance itself ("
                    + instance.getClass().getName() + "). This isn't a canonical anchor; "
                    + "the holder GT's typeArguments[0] should reference a separate UDGT.");
        }
    }

    static void setInstanceProperty(Object instance, String key, Object value)
    {
        // DynamicInstance: put() auto-unwraps ValueSpecification wrappers
        if (instance instanceof DynamicInstance di)
        {
            di.put(key, value);
            return;
        }

        // Compiled Java targets: unwrap and set via reflection
        if (value instanceof platform.pure.metamodel.valuespecification.Collection col)
        {
            if (col._values().isEmpty())
            {
                // Empty collection assignment:
                //   [*]    → clear to empty list
                //   [0..1] → set to null
                //   [1]    → error (cannot clear a required property)
                setEmptyValue(instance, key);
                return;
            }
            org.eclipse.collections.api.list.MutableList<Object> items = col._values().collect(_E_ValueSpecification::unwrap);
            setPropertyViaReflection(instance, key, items);
            return;
        }

        Object rawValue = value != null ? _E_ValueSpecification.unwrap(value) : null;
        setPropertyViaReflection(instance, key, rawValue);
    }

    private static void setPropertyViaReflection(Object instance, String key, Object rawValue)
    {
        for (java.lang.reflect.Method method : PropertyAccessorCache.settersFor(instance.getClass(), "_" + key))
        {
            try
            {
                method.invoke(instance, rawValue);
                return;
            }
            catch (Exception e)
            {
                Class<?> _paramType = method.getParameterTypes()[0];
                if (org.eclipse.collections.api.RichIterable.class.isAssignableFrom(_paramType) || java.util.Collection.class.isAssignableFrom(_paramType))
                {
                    try
                    {
                        if (rawValue instanceof List<?> list)
                        {
                            method.invoke(instance, org.eclipse.collections.api.factory.Lists.mutable.withAll(list));
                        }
                        else if (rawValue != null)
                        {
                            method.invoke(instance, org.eclipse.collections.api.factory.Lists.mutable.with(rawValue));
                        }
                        else
                        {
                            method.invoke(instance, org.eclipse.collections.api.factory.Lists.mutable.empty());
                        }
                        return;
                    }
                    catch (Exception ignored)
                    {
                    }
                }
                throw new RuntimeException("Failed to set property '" + key + "' on " + instance.getClass().getSimpleName() + " value type: " + (rawValue == null ? "null" : rawValue.getClass().getSimpleName()), e);
            }
        }
    }

    /**
     * Handle empty collection assignment on compiled Java targets.
     * <ul>
     *   <li>[*] property (setter takes Collection/RichIterable) → clear to empty list</li>
     *   <li>[0..1] property (setter takes nullable scalar) → set to null</li>
     *   <li>[1] property (setter takes non-nullable scalar) → throw</li>
     * </ul>
     */
    private static void setEmptyValue(Object instance, String key)
    {
        for (java.lang.reflect.Method method : PropertyAccessorCache.settersFor(instance.getClass(), "_" + key))
        {
            Class<?> paramType = method.getParameterTypes()[0];
            if (org.eclipse.collections.api.RichIterable.class.isAssignableFrom(paramType)
                    || java.util.Collection.class.isAssignableFrom(paramType))
            {
                // [*] property → clear to empty list
                setPropertyViaReflection(instance, key, org.eclipse.collections.api.factory.Lists.mutable.empty());
            }
            else if (!paramType.isPrimitive())
            {
                // [0..1] property (nullable reference type) → set to null
                setPropertyViaReflection(instance, key, (Object) null);
            }
            else
            {
                // [1] property (primitive: long, boolean, etc.) → cannot clear
                throw new RuntimeException("Cannot set property '" + key + "' on "
                        + instance.getClass().getSimpleName()
                        + " to an empty collection — the property has multiplicity [1]");
            }
            return;
        }
    }

    /**
     * Count of values in a ValueSpecification — 0 for empty/null,
     * collection size for Collection VSs, 1 for scalar VSs.
     */
    private static int inputCount(ValueSpecification vs)
    {
        if (vs == null) return 0;
        if (vs instanceof platform.pure.metamodel.valuespecification.Collection col)
        {
            return col._values() != null ? col._values().size() : 0;
        }
        Object value = _E_ValueSpecification.unwrap(vs);
        if (value == null) return 0;
        return 1;
    }
}
