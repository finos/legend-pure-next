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

package org.finos.legend.pure.execution;

import org.finos.legend.pure.execution.natives.NativeRegistry;

import platform.pure.metamodel.SourceInformation;
import platform.pure.metamodel.function.FunctionDefinition;
import platform.pure.metamodel.function.LambdaFunction;
import platform.pure.metamodel.function.NativeFunction;
import platform.pure.metamodel.function.PackageableFunction;
import platform.pure.metamodel.type.generics.GenericType;
import platform.pure.metamodel.valuespecification.AtomicValue;
import platform.pure.metamodel.valuespecification.Collection;
import platform.pure.metamodel.valuespecification.FunctionExpression;
import platform.pure.metamodel.valuespecification.GenericTypeAndMultiplicityHolder;
import platform.pure.metamodel.valuespecification.ValueSpecification;
import platform.pure.metamodel.valuespecification.VariableExpression;
import org.eclipse.collections.api.list.MutableList;
import org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.helper._GenericType;
import org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.helper._Multiplicity;
import org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.helper._Type;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;

/**
 * Recursive tree-walking interpreter for compiled Pure expressions.
 *
 * <p>Evaluates a {@link ValueSpecification} tree by dispatching on
 * the runtime type of each node. All intermediate values remain
 * {@link ValueSpecification} instances (typically {@link AtomicValue})
 * preserving Pure type information throughout evaluation.</p>
 */
public class ValueSpecificationEvaluator
{
    public static final String COLUMN_VALUE = "platform::pure::functions::relation::columnValue_Any_1__String_1__Any_$0_1$_";

    private final NativeRegistry natives;
    private final Deque<FunctionExpression> callStack = new ArrayDeque<>();
    // Function whose body is currently being executed (the "executing function"
    // at each frame). Mirrors callStack: when an FE is pushed onto callStack,
    // the corresponding executingFnStack entry is the function whose body
    // contains that FE. This lets Pure stack traces render the standard
    // `at <executingFn> (<source position within that fn>)` convention used by
    // Java / V8 / Rust / Python / Go — instead of the older "callee + callsite"
    // form. Parallel-pushed/popped with callStack in evaluateFunctionExpression.
    private final Deque<platform.pure.metamodel.function.FunctionDefinition> executingFnStack = new ArrayDeque<>();
    // How many functions were running when each FE was pushed. Neighbours of the same number are calls of one run of a
    // function, one evaluated as an argument of the other: a trace has one frame for them, at the innermost.
    private final Deque<Integer> depthStack = new ArrayDeque<>();
    // Tracks the currently-evaluating FunctionDefinition for any new FE pushes.
    // Pushed when evaluateFunctionDefinition enters fd's body; popped on exit.
    private final Deque<platform.pure.metamodel.function.FunctionDefinition> fnEvalStack = new ArrayDeque<>();
    private final Deque<Scope> varStack = new ArrayDeque<>();
    private final Deque<Object> constructionStack = new ArrayDeque<>();
    // Tracks instances created within the current new()/copy() expression.
    // Used by copy() to enforce that values assigned to association properties
    // were instantiated within the same copy expression — otherwise the copy
    // would mutate the reverse-association property of an existing instance
    // (e.g. `^$pierre(firm=$firmX)` would add bob to `firmX.employees`, breaking
    // immutability of `$firmX`). Each new/copy invocation pushes a fresh scope
    // on entry and registers its result in the parent scope on exit, so nested
    // creations (`^$pierre(firm=^Firm())`) propagate correctly: the inner
    // `^Firm()` registers in the outer copy's scope.
    private final Deque<java.util.IdentityHashMap<Object, Boolean>> freshScopeStack = new ArrayDeque<>();

    // Function-level `<T>` type-variable bindings stack: one entry per active
    // generic function call, mapping `<T>` parameter names → resolved Type
    // PE. Populated at function entry by walking the function's declared
    // parameter types against the runtime argument CGTs. Read by cast()
    // when target is a TypeParameter, so `cast(@T)` resolves to the
    // caller-bound type instead of skipping the subtype check. Mirrors the
    // Truffle PureContext.functionTypeVarStack.
    private final Deque<java.util.Map<String, Object>> functionTypeVarStack = new ArrayDeque<>();

    // Parallel stack for `<T|m>` multiplicity-parameter bindings: name → resolved
    // Multiplicity PE (PureOne, ZeroOne, PureMany, or a freshly-constructed
    // ConcreteMultiplicity from the argument's actual count). Read by cast()
    // when target multiplicity is a MultiplicityParameter so probe count can
    // be validated against the caller-bound bounds.
    private final Deque<java.util.Map<String, Object>> functionMulVarStack = new ArrayDeque<>();

    // Inline cache for variable reads: maps each VariableExpression node to
    // the slot it last resolved to in the *current* frame. JFR found
    // {@code Scope.get} at ~9% of self-compile CPU — most of that was the
    // linear scan over the local-frame names. With this cache, monomorphic
    // call sites (the common case: a function-local variable referenced
    // many times) become a single array index + equality check instead of
    // a full scan.
    //
    // Identity-keyed: the same {@link VariableExpression} node is shared
    // across all calls of its enclosing function, so the cached slot stays
    // valid as long as the frame's layout is stable (same FunctionDefinition
    // body, same set of params/lets evaluated). On a cache miss (different
    // frame shape) we fall through to {@link Scope#get} and update the
    // cache.
    private final java.util.IdentityHashMap<VariableExpression, Integer> localSlotCache =
            new java.util.IdentityHashMap<>();

    // memoize (lang/eval/memoize.pure): results per (function address, arguments) for the current
    // execution, and the calls being computed, to report a call that needs its own result.
    private final Map<MemoKey, ValueSpecification> memo = new java.util.HashMap<>();
    private final java.util.Set<MemoKey> memoizing = new java.util.HashSet<>();
    private int executionDepth = 0;

    public ValueSpecificationEvaluator(NativeRegistry natives)
    {
        this.natives = natives;
        varStack.push(new Scope());
    }

    /**
     * Marks the start of an execution (a top-level evaluation). Executions may nest; memoized
     * results live until the outermost one ends.
     */
    public void beginExecution()
    {
        executionDepth++;
    }

    public void endExecution()
    {
        if (--executionDepth == 0)
        {
            memo.clear();
            memoizing.clear();
        }
    }

    /**
     * memoize(f, args): {@code f->eval(args)}, computed once per execution for a given function
     * (by its address) and arguments (objects by identity, primitives by value, collections
     * element by element). A failing call caches nothing; a call needing its own result is an error.
     */
    public ValueSpecification memoize(ValueSpecification fnVS, List<ValueSpecification> args)
    {
        String address = MemoKey.address(_E_ValueSpecification.unwrap(fnVS));
        MemoKey key = new MemoKey(address, args.stream().map(MemoKey::argument).toList());
        ValueSpecification cached = memo.get(key);
        if (cached != null)
        {
            return cached;
        }
        if (!memoizing.add(key))
        {
            throw new RuntimeException("memoize cycle: " + address + " is already being computed for these arguments");
        }
        try
        {
            ValueSpecification result = executeFunction(fnVS, args);
            memo.put(key, result);
            return result;
        }
        finally
        {
            memoizing.remove(key);
        }
    }

    /**
     * Exposes the native registry for callers that need to dispatch natives
     * (e.g. the Truffle {@code NativeCallNode}).
     */
    public NativeRegistry natives()
    {
        return natives;
    }

    /**
     * Return the current (top-of-stack) variable scope.
     * Used by native functions that need to read or modify variable bindings.
     */
    public Scope currentScope()
    {
        return varStack.peek();
    }

    /**
     * Push a new variable scope onto the stack with the current scope as
     * its parent. New bindings created via the returned scope shadow but
     * do not mutate the parent. Must be paired with {@link #popScope()}.
     */
    public void pushScope()
    {
        varStack.push(new Scope(varStack.peek()));
    }

    /**
     * Pop the top variable scope from the stack, restoring the previous scope.
     */
    public void popScope()
    {
        varStack.pop();
    }

    /**
     * Count the leading tilde sequence of a variable name. Returns N for names
     * matching the pattern `~(.~){N-1}` (so {@code "~"} → 1, {@code "~.~"} → 2,
     * …); returns 0 for any name that isn't a parent reference. Mirrors
     * {@code PureLanguageCompilerContext.parentReferenceTildeCount}.
     */
    public static int parentReferenceTildeCount(String name)
    {
        if (name == null || name.isEmpty() || name.charAt(0) != '~')
        {
            return 0;
        }
        int count = 1;
        int n = name.length();
        for (int i = 1; i + 1 < n; i += 2)
        {
            if (name.charAt(i) != '.' || name.charAt(i + 1) != '~')
            {
                return 0;
            }
            count++;
        }
        return name.charAt(n - 1) == '~' ? count : 0;
    }

    /**
     * Total parent depth of a {@code DotApplication(functionName="~", …)}
     * chain: walks each {@code DotApplication("~", …)} receiver and adds 1,
     * plus 1 for the base {@code VariableExpression(name="~")}. Returns
     * {@code -1} when the chain doesn't bottom out at the base — i.e., a
     * mid-chain `~` after a property step (`~.foo.~`). The compiler rejects
     * such chains, so callers in well-formed programs only see ≥ 1; the
     * defensive check guards against a runtime cycle through unvetted PDBs.
     */
    public static int countParentReferenceDepth(platform.pure.metamodel.valuespecification.DotApplication root)
    {
        int depth = 1;
        platform.pure.metamodel.valuespecification.ValueSpecification next =
                root._parametersValues().get(0);
        while (next instanceof platform.pure.metamodel.valuespecification.DotApplication d
                && "~".equals(d._functionName()))
        {
            depth++;
            next = d._parametersValues().get(0);
        }
        if (next instanceof platform.pure.metamodel.valuespecification.VariableExpression v
                && "~".equals(v._name()))
        {
            return depth + 1;
        }
        return -1;
    }

    /**
     * Push an instance onto the construction stack.
     * Used by {@code new} and {@code copy} natives to track the instance hierarchy
     * during construction, enabling parent-reference ({@code ~}) resolution.
     */
    public void pushConstruction(Object instance)
    {
        constructionStack.push(instance);
    }

    /**
     * Pop the top instance from the construction stack.
     */
    public void popConstruction()
    {
        constructionStack.pop();
    }

    /**
     * Push a fresh-instance scope. Called on entry to new() / copy() so any
     * inner instance created during this expression can be tracked as
     * "freshly created within the current expression".
     */
    public void pushFreshScope()
    {
        freshScopeStack.push(new java.util.IdentityHashMap<>());
    }

    /**
     * Pop the fresh-instance scope and register {@code result} (the new/copy's
     * own product) into the PARENT scope, so an enclosing new/copy sees it as
     * a fresh value too. Top-level expressions register into nothing.
     */
    public void popFreshScopeAndRegister(Object result)
    {
        freshScopeStack.pop();
        if (!freshScopeStack.isEmpty())
        {
            if (result != null)
            {
                freshScopeStack.peek().put(result, Boolean.TRUE);
                if (result instanceof DynamicInstance made && org.finos.legend.pure.execution.natives.meta.MetaNatives.hasAssociationProperties(made, natives.resolver()))
                {
                    withinConstruction.put(result, Boolean.TRUE);
                }
            }
            return;
        }
        List<DynamicInstance> made = List.copyOf(madeInConstruction);
        madeInConstruction.clear();
        // A new table, not clear(), which goes through the whole capacity: a large expression leaves it large.
        if (!withinConstruction.isEmpty())
        {
            withinConstruction = new java.util.IdentityHashMap<>();
        }
        if (result != null)
        {
            made.forEach(instance -> org.finos.legend.pure.execution.natives.meta.MetaNatives.checkAssociationCounts(instance, natives.resolver()));
        }
    }

    // What `^X(...)` made, of classes with association properties, within the outermost new/copy expression: once that one is complete, both ends of every
    // association are set, and each has as many values as its association properties say.
    private final List<DynamicInstance> madeInConstruction = new ArrayList<>();

    // Everything of such a class made or copied within the outermost new/copy expression, however deep: a scope forgets what is made
    // within the expressions it holds.
    private java.util.IdentityHashMap<Object, Boolean> withinConstruction = new java.util.IdentityHashMap<>();

    public boolean isWithinConstruction(Object value)
    {
        return withinConstruction.containsKey(value);
    }

    public void madeInConstruction(Object instance)
    {
        if (instance instanceof DynamicInstance made && org.finos.legend.pure.execution.natives.meta.MetaNatives.hasAssociationProperties(made, natives.resolver()))
        {
            if (freshScopeStack.isEmpty())
            {
                org.finos.legend.pure.execution.natives.meta.MetaNatives.checkAssociationCounts(made, natives.resolver());
            }
            else
            {
                madeInConstruction.add(made);
            }
        }
    }

    /**
     * True iff {@code value} was created within any new/copy expression still
     * active on the construction stack — i.e. it appears in any scope on the
     * stack, or was registered into one by an inner new/copy that already
     * completed. Scanning the whole stack (rather than just the top) lets
     * higher-order operators (fold/map/etc.) compose naturally inside an outer
     * new/copy: each lambda iteration's own scope sits on top, but values
     * constructed in (or registered into) the enclosing scope still count as
     * fresh. The enclosing scope owns final bidir wiring, so this is the
     * right "ownership" boundary.
     */
    public boolean isFreshInCurrentScope(Object value)
    {
        if (value == null)
        {
            return false;
        }
        for (java.util.IdentityHashMap<Object, Boolean> scope : freshScopeStack)
        {
            if (scope.containsKey(value))
            {
                return true;
            }
        }
        return false;
    }

    /** Push a function's `<T>` type-variable bindings (may be empty). */
    public void pushFunctionTypeVarBindings(java.util.Map<String, Object> bindings)
    {
        functionTypeVarStack.push(bindings);
    }

    /** Pop the top function's `<T>` type-variable bindings. */
    public void popFunctionTypeVarBindings()
    {
        functionTypeVarStack.pop();
    }

    /**
     * Look up T's resolved Type from the innermost active function call that
     * bound it. Returns null if the name isn't bound in any active scope —
     * caller throws (cast on an unresolved T is a runtime error).
     */
    public Object lookupFunctionTypeVarBinding(String name)
    {
        if (name == null) return null;
        for (java.util.Map<String, Object> scope : functionTypeVarStack)
        {
            Object v = scope.get(name);
            if (v != null) return v;
        }
        return null;
    }

    /** Push a function's `<T|m>` multiplicity-variable bindings (may be empty). */
    public void pushFunctionMulVarBindings(java.util.Map<String, Object> bindings)
    {
        functionMulVarStack.push(bindings);
    }

    /** Pop the top function's `<T|m>` multiplicity-variable bindings. */
    public void popFunctionMulVarBindings()
    {
        functionMulVarStack.pop();
    }

    /** Look up m's resolved Multiplicity from the innermost active call. Null if unbound. */
    public Object lookupFunctionMulVarBinding(String name)
    {
        if (name == null) return null;
        for (java.util.Map<String, Object> scope : functionMulVarStack)
        {
            Object v = scope.get(name);
            if (v != null) return v;
        }
        return null;
    }

    /**
     * Register an instance directly into the current fresh scope. Used by
     * deep-path copy paths (e.g. `^$pierre(firm.address=...)`) where the
     * intermediate deep-copy of firm isn't created via a new()/copy() native
     * call but is still a fresh product of the surrounding copy expression.
     */
    public void registerFreshInCurrentScope(Object value)
    {
        if (value == null)
        {
            return;
        }
        java.util.IdentityHashMap<Object, Boolean> top = freshScopeStack.peek();
        if (top != null)
        {
            top.put(value, Boolean.TRUE);
        }
    }

    /**
     * Peek at the construction stack at the given depth.
     * Depth 0 = top of stack (self), depth 1 = parent, etc.
     *
     * @return the instance at the given depth, or null if out of bounds
     */
    public Object peekConstruction(int depth)
    {
        int i = 0;
        for (Object obj : constructionStack)
        {
            if (i == depth)
            {
                return obj;
            }
            i++;
        }
        return null;
    }

    /**
     * Evaluate a value specification using the current variable scope.
     *
     * @param vs the value specification to evaluate
     * @return the result as a ValueSpecification
     */
    public ValueSpecification evaluate(ValueSpecification vs)
    {
        return switch (vs)
        {
            case AtomicValue av -> captureLambdaClosureIfNeeded(av);
            case VariableExpression ve ->
            {
                Scope cur = varStack.peek();
                String name = ve._name();
                // Parent-reference variable (`~`, `~.~`, …): not a regular scope
                // variable — its value is the in-progress `^X(...)` construction
                // {@code depth} levels out, sourced from the construction stack
                // maintained by the new()/copy() lazy natives. Same construct
                // the compiler's VariableExpressionResolver types via
                // {@code lookupParentReference} at compile time.
                int tildeDepth = parentReferenceTildeCount(name);
                if (tildeDepth > 0)
                {
                    Object target = peekConstruction(tildeDepth - 1);
                    if (target == null)
                    {
                        throw new RuntimeException("Parent reference '" + name
                                + "' is out of bounds — no enclosing `^X(...)` construction at depth "
                                + (tildeDepth - 1) + ".");
                    }
                    yield _E_ValueSpecification.wrap(target, ve._genericType(), ve._multiplicity(),
                            this.natives.resolver());
                }
                // Inline cache fast path: if the cached slot still holds
                // the same name, return its value directly (one array
                // index + one equality check).
                Integer cachedSlot = localSlotCache.get(ve);
                if (cachedSlot != null)
                {
                    int slot = cachedSlot;
                    if (slot < cur.localSize())
                    {
                        String n = cur.localNameAt(slot);
                        if (n == name || n.equals(name))
                        {
                            yield cur.localValueAt(slot);
                        }
                    }
                }
                // Fall back to a full chain walk
                ValueSpecification rv = cur.get(name);
                if (rv == null)
                {
                    throw new RuntimeException("Unknown variable: " + name);
                }
                // Refresh the inline cache when the value lives in the current
                // frame (the common case). Bindings in parent frames stay
                // unmemoized — they're rarer and would invalidate too easily.
                int idx = cur.localIndexOf(name);
                if (idx >= 0)
                {
                    localSlotCache.put(ve, idx);
                }
                yield rv;
            }
            case Collection col ->
            {
                MutableList<ValueSpecification> evaluatedValues = org.eclipse.collections.api.factory.Lists.mutable.empty();
                // A list holds values, never lists: what each value holds goes in, and [e] is e.
                for (ValueSpecification v : col._values())
                {
                    ValueSpecification value = evaluate(v);
                    if (col._values().size() == 1 && value instanceof Collection)
                    {
                        yield value;
                    }
                    evaluatedValues.addAll(_E_ValueSpecification.toCollection(value, this.natives.resolver())._values());
                }
                yield new platform.pure.metamodel.valuespecification.CollectionImpl()
                        ._values(evaluatedValues)
                        ._genericType(vs._genericType())
                        ._multiplicity(evaluatedValues.size() == col._values().size()
                                ? vs._multiplicity()
                                : org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.helper._Multiplicity.concreteMultiplicity(evaluatedValues.size(), evaluatedValues.size(), this.natives.resolver()));
            }
            // GenericTypeAndMultiplicityHolder (and subtypes) carry type annotations — pass through as-is
            case GenericTypeAndMultiplicityHolder gmh -> (ValueSpecification) gmh;
            case FunctionExpression fe -> evaluateFunctionExpression(fe);
            // A language extension's value (an expression island compiled to its own class) evaluates to the
            // instance itself: it is data, as an atomic value's payload is.
            default -> _E_ValueSpecification.wrap(vs, vs._genericType(), vs._multiplicity(), this.natives.resolver());
        };
    }

    /**
     * If the AtomicValue wraps a {@link LambdaFunction} with open variables,
     * capture the current (definition-site) scope bindings for those variables
     * into a {@link Closure}, and return a new AtomicValue wrapping the Closure.
     *
     * <p>This ensures the lambda carries its own captured bindings and does not
     * accidentally pick up identically-named variables from a later call site.</p>
     *
     * @param av the atomic value to inspect
     * @return the original av (if not a lambda), or a new av wrapping a Closure
     */
    private AtomicValue captureLambdaClosureIfNeeded(AtomicValue av)
    {
        Object value = av._value();
        if (!(value instanceof LambdaFunction lambda))
        {
            return av;
        }

        MutableList<VariableExpression> openVars = lambda._openVariables();
        if (openVars == null || openVars.isEmpty())
        {
            return av;
        }

        // Snapshot only the open-variable bindings from the current (definition-site) scope.
        // Closure stores them in a flat (parent-less) Scope so the closure body
        // doesn't accidentally pick up unrelated frames from the original chain.
        Scope currentScope = varStack.peek();
        Scope captured = new Scope(null, openVars.size());
        for (VariableExpression ov : openVars)
        {
            String name = ov._name();
            ValueSpecification binding = currentScope.get(name);
            if (binding != null)
            {
                captured.put(name, binding);
            }
        }

        Closure closure = new Closure(lambda, captured);
        return (AtomicValue) ((AtomicValue) av._copy())
                ._value(closure)
                ._genericType(av._genericType());
    }

    private ValueSpecification evaluateFunctionExpression(FunctionExpression fe)
    {
        callStack.push(fe);
        // Snapshot the currently-executing function so getCallStackTrace can
        // name this frame after it (Java/V8/Rust/Python/Go convention:
        // `at <executingFn> (<source position within that fn>)`).
        executingFnStack.push(fnEvalStack.peek());
        depthStack.push(fnEvalStack.size());
        try
        {
            // Parent-reference chain step (`~.~`, `~.~.~`, …): parses as
            // DotApplication(functionName="~", parametersValues=[<chain>])
            // with `_func` intentionally null — "~" isn't a real function.
            // Count the chain's total parent depth and peek the construction
            // stack, same way the bare `~` VariableExpression evaluator does.
            if (fe instanceof platform.pure.metamodel.valuespecification.DotApplication da
                    && "~".equals(fe._functionName()))
            {
                int depth = countParentReferenceDepth(da);
                Object target = peekConstruction(depth - 1);
                if (target == null)
                {
                    StringBuilder sb = new StringBuilder("~");
                    for (int i = 1; i < depth; i++) sb.append(".~");
                    throw new RuntimeException("Parent reference '" + sb
                            + "' is out of bounds — no enclosing `^X(...)` construction at depth "
                            + (depth - 1) + ".");
                }
                return _E_ValueSpecification.wrap(target, fe._genericType(), fe._multiplicity(),
                        this.natives.resolver());
            }
            platform.pure.metamodel.function.Function func = fe._func();
            if (func == null)
            {
                platform.pure.metamodel.SourceInformation si = fe._sourceInformation();
                throw new RuntimeException("FunctionExpression._func() returned null at "
                        + (si == null ? "?" : si._sourceId() + ":" + si._startLine() + "c" + si._startColumn())
                        + " (call stack: " + getCallStackTrace() + ")");
            }
            return switch (func)
            {
                case platform.pure.metamodel.function.property.AbstractProperty prop ->
                        evaluatePropertyFunc(fe, prop);

                case NativeFunction nf ->
                {
                    Object resolved = natives.resolve(natives.id(nf));
                    ValueSpecification owning = natives.isLazyResolved(resolved) ? null : inPlaceNative(natives.id(nf), resolved, fe);
                    if (owning != null)
                    {
                        yield owning;
                    }
                    yield natives.isLazyResolved(resolved)
                            ? natives.invokeLazy(resolved, fe, this)
                            : natives.invokeEager(resolved, evaluateArgs(fe), this,
                                    fe._genericType(), fe._multiplicity());
                }

                case FunctionDefinition fd ->
                {
                    pushScope();
                    try
                    {
                        boolean[] updatableInPlace = argumentUpdatability(fe);
                        yield evaluateFunctionDefinition(fd, evaluateArgs(fe), updatableInPlace);
                    }
                    finally
                    {
                        popScope();
                    }
                }

                // $row.name, the read of a relation's column, is a call of the Pure columnValue($row, 'name')
                case platform.pure.metamodel.relation.Column column ->
                {
                    pushScope();
                    try
                    {
                        yield evaluateFunctionDefinition(
                                (FunctionDefinition) this.natives.resolver().getElement(COLUMN_VALUE),
                                List.of(evaluateArgs(fe).get(0), _E_ValueSpecification.wrap(column._name(), null, null, this.natives.resolver())));
                    }
                    finally
                    {
                        popScope();
                    }
                }

                default -> throw new RuntimeException("Unsupported function: "
                        + ((PackageableFunction) func)._name()
                        + " (type: " + func.getClass().getSimpleName() + ")");
            };
        }
        catch (RuntimeException e)
        {
            String msg = e.getMessage();
            if (msg != null && msg.contains("\nPure stack trace:"))
            {
                throw e;
            }
            throw new RuntimeException((msg == null ? "" : msg) + getCallStackTrace(), e);
        }
        finally
        {
            callStack.pop();
            executingFnStack.pop();
            depthStack.pop();
        }
    }

    private List<ValueSpecification> evaluateArgs(FunctionExpression fe)
    {
        // Read as Object: an argument can be an island value (see evaluateNode).
        List<?> paramSpecs = fe._parametersValues();
        List<ValueSpecification> args = new ArrayList<>(paramSpecs.size());
        for (Object param : paramSpecs)
        {
            args.add(evaluateNode(param));
        }
        return args;
    }

    /**
     * An element of an expression list, read as an Object: a value specification, or an instance of a class
     * defined in Pure that extends ValueSpecification (an island value, which a language extension compiles to its
     * own class). Here that is a DynamicInstance, which the generated Java ValueSpecification cannot type, so a
     * typed read of the list would fail on it; it evaluates to the instance itself, as evaluate's default case.
     */
    private ValueSpecification evaluateNode(Object node)
    {
        if (node instanceof DynamicInstance instance)
        {
            return _E_ValueSpecification.wrap(instance,
                    instance.get("genericType") instanceof GenericType genericType ? genericType : null,
                    instance.get("multiplicity") instanceof platform.pure.metamodel.multiplicity.Multiplicity multiplicity ? multiplicity : null,
                    this.natives.resolver());
        }
        return evaluate((ValueSpecification) node);
    }

    /**
     * Evaluate a property access function expression.
     * The first parameter is the target object, the property is accessed by name.
     */
    private ValueSpecification evaluatePropertyFunc(FunctionExpression fe,
                                                     platform.pure.metamodel.function.property.AbstractProperty prop)
    {
        // QualifiedProperty extends both AbstractProperty and FunctionDefinition —
        // evaluate its expression sequence with $this bound to the target, plus extra args
        if (prop instanceof platform.pure.metamodel.function.property.QualifiedProperty qp)
        {
            MutableList<ValueSpecification> paramSpecs = fe._parametersValues();
            List<ValueSpecification> args = new ArrayList<>(paramSpecs.size());
            for (ValueSpecification param : paramSpecs)
            {
                args.add(evaluate(param));
            }

            // Dynamic dispatch: use C3 linearization to find the most-specific
            // qualified property override based on the target's actual runtime type.
            return evaluateFunctionOfAnObject(resolveQualifiedPropertyDispatch(qp, args), args);
        }

        String propertyName = prop._name();
        MutableList<ValueSpecification> paramSpecs = fe._parametersValues();
        if (paramSpecs.isEmpty())
        {
            throw new RuntimeException("Property access '" + propertyName + "' has no target object");
        }

        // Evaluate the target object (first parameter), read as Object: it can be an island value (evaluateNode).
        ValueSpecification targetVs = evaluateNode(((List<?>) paramSpecs).get(0));
        // A read the compiler proved holds the only reference to a field's collection: the instance's own collection,
        // which the reader may change in place (IN_PLACE_UPDATE_ANALYSIS.md, Fields).
        if (updatableInPlace(fe) && _E_ValueSpecification.unwrap(targetVs) instanceof DynamicInstance di && di.updatableInPlaceCollection(propertyName) != null)
        {
            return di.updatableInPlaceCollection(propertyName);
        }

        return accessProperty(targetVs, propertyName, fe._genericType(), fe._multiplicity(), isEnumValueProperty(prop));
    }

    /**
     * Is `prop` one of an enumeration's values (its properties)? Then reading it reads that value, even when
     * the Enumeration metaclass has a property of the same name: `E.name` is E's value `name`, as the
     * compiler resolved it (testEnumValueNamesAreAsDeclared).
     */
    private static boolean isEnumValueProperty(Object prop)
    {
        return prop instanceof platform.pure.metamodel.function.property.Property p
                && p._owner() instanceof platform.pure.metamodel.type.Enumeration;
    }

    /**
     * Resolve which QualifiedProperty to invoke using C3 linearization.
     *
     * <p>Walks the C3 method resolution order (MRO) of the target's actual
     * runtime type from most-specific to least-specific. The first class in
     * the MRO that declares a qualified property with the same name and
     * compatible parameter count is selected. This gives virtual dispatch
     * semantics: subclass overrides of qualified properties are called even
     * when the call site was compiled against a superclass type.</p>
     *
     * @param staticQP the statically-resolved qualified property from the call site
     * @param args     the already-evaluated arguments (first element is the target)
     * @return the most-specific matching QP, or {@code staticQP} if no override is found
     */
    private platform.pure.metamodel.function.property.QualifiedProperty resolveQualifiedPropertyDispatch(
            platform.pure.metamodel.function.property.QualifiedProperty staticQP,
            List<ValueSpecification> args)
    {
        if (args.isEmpty())
        {
            return staticQP;
        }

        Object target = _E_ValueSpecification.unwrap(args.get(0));
        if (!(target instanceof DynamicInstance di) || di.getClassifierGenericType() == null)
        {
            return staticQP;
        }

        platform.pure.metamodel.type.Type runtimeType = _GenericType.type(di.getClassifierGenericType());
        if (runtimeType == null)
        {
            return staticQP;
        }

        String qpName = staticQP._name();
        int argCount = args.size();

        // Walk the C3 linearization from most-specific to least-specific
        MutableList<platform.pure.metamodel.type.Type> mro = _Type.linearize(runtimeType, this.natives.resolver());
        for (platform.pure.metamodel.type.Type type : mro)
        {
            if (type instanceof platform.pure.metamodel.type.Class cls && cls._qualifiedProperties() != null)
            {
                for (var candidateQP : cls._qualifiedProperties())
                {
                    // The one overriding the static one: the same id (name and parameters), a class holding
                    // several qualified properties of one name. One built without an id is matched as it was,
                    // by name and number of parameters.
                    boolean overrides = staticQP._id() != null
                            ? staticQP._id().equals(candidateQP._id())
                            : qpName.equals(candidateQP._name()) && candidateQP._parameters() != null && candidateQP._parameters().size() == argCount;
                    if (overrides)
                    {
                        return candidateQP;
                    }
                }
            }
        }

        return staticQP;
    }

    /**
     * rawEvalProperty(property, object): what the object holds for the property — its stored values, empty
     * when it was not given any — never a computed default.
     */
    public ValueSpecification rawEvalProperty(ValueSpecification propertyVs, ValueSpecification objectVs,
                                              GenericType genericType, platform.pure.metamodel.multiplicity.Multiplicity multiplicity)
    {
        Object property = _E_ValueSpecification.unwrap(propertyVs);
        String name = ((platform.pure.metamodel.function.property.Property) property)._name();
        Object object = _E_ValueSpecification.unwrap(objectVs);
        Object stored;
        if (object instanceof DynamicInstance di)
        {
            stored = di.hasProperty(name) ? di.get(name) : null;
        }
        else
        {
            // A metamodel object: its accessor returns what it holds (they apply no defaults).
            Object read = object == null ? PROPERTY_NOT_FOUND : reflectivePropertyGet(object, name);
            stored = read == PROPERTY_NOT_FOUND ? null : read;
        }
        return _E_ValueSpecification.wrap(stored == null ? org.eclipse.collections.api.factory.Lists.mutable.empty() : stored,
                genericType, multiplicity, this.natives.resolver());
    }

    /** What the getter override an object was made with gives for a property it holds nothing for, or null when it has no say. */
    private ValueSpecification overriddenValue(ValueSpecification object, String className, String propertyName, platform.pure.metamodel.type.GetterOverride override)
    {
        platform.pure.metamodel.function.property.Property property = declaredProperty(className, propertyName);
        if (property == null)
        {
            return null;
        }
        boolean toOne = property._multiplicity() instanceof platform.pure.metamodel.multiplicity.ConcreteMultiplicity concrete
                && concrete._upperBound() != null && concrete._upperBound()._value() != null && concrete._upperBound()._value().longValue() <= 1;
        Object getter = toOne ? override._getterOverrideToOne() : override._getterOverrideToMany();
        return getter == null ? null : executeFunction(classified(getter), List.of(object, classified(property)));
    }

    private ValueSpecification classified(Object value)
    {
        return _E_ValueSpecification.wrap(value, PureTypeResolver.getClassifierGenericType(value, this.natives.resolver()), null, this.natives.resolver());
    }

    /** A class's property by name, its own or inherited, but for those of Any. */
    private platform.pure.metamodel.function.property.Property declaredProperty(String className, String propertyName)
    {
        Object any = this.natives.resolver().getElement("platform::pure::metamodel::type::Any");
        return this.natives.resolver().getElement(className) instanceof platform.pure.metamodel.type.Class cls
                ? _Type.linearize(cls, this.natives.resolver())
                        .asLazy()
                        .selectInstancesOf(platform.pure.metamodel.type.Class.class)
                        .select(c -> c != any)
                        .flatCollect(c -> org.eclipse.collections.api.factory.Lists.mutable.<platform.pure.metamodel.function.property.Property>empty()
                                .withAll(c._properties() == null ? List.of() : c._properties())
                                .withAll(c._propertiesFromAssociations() == null ? List.of() : c._propertiesFromAssociations()))
                        .detect(property -> propertyName.equals(property._name()))
                : null;
    }

    /** The default value of `className`'s property `propertyName`, inherited ones included, or null. */
    private platform.pure.metamodel.function.LambdaFunction defaultValueOf(String className, String propertyName)
    {
        Object element = this.natives.resolver().getElement(className);
        if (!(element instanceof platform.pure.metamodel.type.Class))
        {
            return null;
        }
        return _Type.linearize((platform.pure.metamodel.type.Type) element, this.natives.resolver())
                .asLazy()
                .selectInstancesOf(platform.pure.metamodel.type.Class.class)
                .select(cls -> cls._properties() != null)
                .flatCollect(platform.pure.metamodel.type.Class::_properties)
                .detectOptional(property -> propertyName.equals(property._name()))
                .map(property -> property._defaultValue() instanceof platform.pure.metamodel.function.LambdaFunction lambda ? lambda : null)
                .orElse(null);
    }

    // The defaults being computed, per object: one met again is a default that needs its own value.
    private final org.eclipse.collections.api.map.MutableMap<Object, org.eclipse.collections.api.set.MutableSet<String>> computingDefaults =
            org.eclipse.collections.impl.factory.HashingStrategyMaps.mutable.of(org.eclipse.collections.impl.block.factory.HashingStrategies.identityStrategy());

    /**
     * A qualified property or a default value called with its object, the first of `args`: it reads the type variables of the
     * class it is defined on as the class of the object gives them, in a scope of its own (testNewTypeVariablesAreNotThoseOfTheCaller).
     */
    private ValueSpecification evaluateFunctionOfAnObject(FunctionDefinition function, List<ValueSpecification> args)
    {
        pushScope();
        try
        {
            GenericType thisType = ((VariableExpression) function._parameters().getFirst())._genericType();
            currentScope().putAll(typeVariablesOf(_E_ValueSpecification.unwrap(args.get(0)), thisType == null ? null : _GenericType.type(thisType)));
            return evaluateFunctionDefinition(function, args);
        }
        finally
        {
            popScope();
        }
    }

    /**
     * The type variables of `declaring` for `object`, by name: those of `^Grid(3)()`, or of the `Grid(10)` its class extends
     * (testNewInheritsTheValuesOfTypeVariables).
     */
    private Map<String, ValueSpecification> typeVariablesOf(Object object, platform.pure.metamodel.type.Type declaring)
    {
        MutableList<VariableExpression> variables = declaring instanceof platform.pure.metamodel.type.Class cls ? cls._typeVariables()
                : declaring instanceof platform.pure.metamodel.type.PrimitiveType primitive ? primitive._typeVariables() : null;
        if (variables == null || variables.isEmpty() || !(object instanceof DynamicInstance instance))
        {
            return Map.of();
        }
        GenericType given = instance.getClassifierGenericType() != null
                ? genericTypeAs(instance.getClassifierGenericType(), _GenericType.type(instance.getClassifierGenericType()), declaring)
                : genericTypeAs(null, (platform.pure.metamodel.type.Type) natives.resolver().getElement(instance.getClassPath()), declaring);
        return given instanceof platform.pure.metamodel.type.generics.GenericTypeValue value && value._typeVariableValues() != null
                ? variables.zip(value._typeVariableValues()).toMap(pair -> pair.getOne()._name(), pair -> pair.getTwo())
                : Map.of();
    }

    /** The generic type `type` is `declaring` by: `genericType` when it is that type, else the one of the class it extends. */
    private static GenericType genericTypeAs(GenericType genericType, platform.pure.metamodel.type.Type type, platform.pure.metamodel.type.Type declaring)
    {
        if (type == null || type == declaring)
        {
            return type == null ? null : genericType;
        }
        return type._generalizations() == null ? null : type._generalizations().asLazy()
                .collect(generalization -> genericTypeAs(generalization._general(), _GenericType.type(generalization._general()), declaring))
                .detect(java.util.Objects::nonNull);
    }

    /**
     * A default value, computed for the object `di` (`thisVs`): the default is a function of that object
     * ({Owner[1]->V[1]}), so it is called with it. A default that needs its own value is an error
     * (testNewDefaultValueCycleIsAnError).
     */
    private ValueSpecification evaluateDefaultValue(platform.pure.metamodel.function.LambdaFunction defaultValue, Object object,
                                                    String classPath, String propertyName, ValueSpecification thisVs)
    {
        org.eclipse.collections.api.set.MutableSet<String> computing = computingDefaults.getIfAbsentPut(object, org.eclipse.collections.api.factory.Sets.mutable::empty);
        if (!computing.add(propertyName))
        {
            throw new RuntimeException("default value cycle: " + classPath + "." + propertyName + " is already being computed for this object");
        }
        try
        {
            return evaluateFunctionOfAnObject(defaultValue, org.eclipse.collections.api.factory.Lists.mutable.with(thisVs));
        }
        finally
        {
            computing.remove(propertyName);
            if (computing.isEmpty())
            {
                computingDefaults.remove(object);
            }
        }
    }

    private static final Object PROPERTY_NOT_FOUND = new Object();
    private static final Map<Class<?>, Map<String, Method>> METHOD_CACHE = new java.util.concurrent.ConcurrentHashMap<>();

    /**
     * Access a property on a target object by name.
     * Returns the result as a {@link ValueSpecification}, wrapping raw values as needed.
     */
    private ValueSpecification accessProperty(ValueSpecification targetVs, String propertyName,
                                              GenericType genericType,
                                              platform.pure.metamodel.multiplicity.Multiplicity multiplicity,
                                              boolean enumValue)
    {
        Object target = _E_ValueSpecification.unwrap(targetVs);

        // DynamicInstance (from 'new' function) — property access via map
        if (target instanceof DynamicInstance di)
        {
            // An unset property with a default value: the default, computed against this object on the first read and
            // kept, so every read is the same collection (is.pure). Not stored among its values — a copy holds only
            // what was set, and computes its own (testCopyKeepsDefaultValues).
            if (!di.hasProperty(propertyName) && !"classifierGenericType".equals(propertyName))
            {
                Object kept = di.keptDefault(propertyName);
                if (kept != null)
                {
                    return (ValueSpecification) kept;
                }
                platform.pure.metamodel.function.LambdaFunction defaultValue = defaultValueOf(di.getClassPath(), propertyName);
                if (defaultValue != null)
                {
                    ValueSpecification computed = evaluateDefaultValue(defaultValue, di, di.getClassPath(), propertyName, targetVs);
                    di.keepDefault(propertyName, computed);
                    return computed;
                }
                if (di.hasProperty("elementOverride") && _E_ValueSpecification.unwrap(di.get("elementOverride")) instanceof platform.pure.metamodel.type.GetterOverride override)
                {
                    ValueSpecification overridden = overriddenValue(targetVs, di.getClassPath(), propertyName, override);
                    if (overridden != null)
                    {
                        return overridden;
                    }
                }
            }
            Object propertyValueRaw = "classifierGenericType".equals(propertyName) ? di.getClassifierGenericType() : di.get(propertyName);
            return _E_ValueSpecification.wrap(propertyValueRaw, genericType, multiplicity, this.natives.resolver());
        }

        // For metamodel objects, use reflection to find _<propertyName>() accessor — unless the property is
        // one of the enumeration's values, which the lookup below answers.
        Object effectiveTarget = target != null ? target : targetVs;
        Object result = enumValue && effectiveTarget instanceof platform.pure.metamodel.type.Enumeration
                ? PROPERTY_NOT_FOUND
                : reflectivePropertyGet(effectiveTarget, propertyName);

        // Fallback: try the ValueSpecification wrapper itself (for genericType, multiplicity)
        if (result == PROPERTY_NOT_FOUND && effectiveTarget != targetVs && !enumValue)
        {
            result = reflectivePropertyGet(targetVs, propertyName);
        }

        // Special fallback for Enumeration — look up enum value by property defaultValue
        if (result == PROPERTY_NOT_FOUND && effectiveTarget instanceof platform.pure.metamodel.type.Enumeration en)
        {
            if (en._properties() != null)
            {
                var prop = en._properties().detect(p -> propertyName.equals(p._name()));
                if (prop != null && prop._defaultValue() != null && prop._defaultValue()._expressionSequence() != null)
                {
                    ValueSpecification vs = prop._defaultValue()._expressionSequence().getFirst();
                    if (vs instanceof AtomicValue av)
                    {
                        result = av._value();
                    }
                }
            }
        }

        // A metamodel object that holds nothing for the property: its class's default, if any, computed now —
        // as for any object (testUnsetDefaultedPropertyIsWrittenAbsent reads Property.aggregation).
        if ((result == null || (result instanceof java.util.Collection<?> c && c.isEmpty()))
                && effectiveTarget instanceof platform.pure.metamodel.type.Any metamodelObject
                && metamodelObject._classifierGenericType() != null
                && _GenericType.type(metamodelObject._classifierGenericType()) instanceof platform.pure.metamodel.PackageableElement ownerType)
        {
            String classPath = org.finos.legend.pure.execution.natives.meta.ElementPathNatives.elementToPathString(ownerType, "::");
            platform.pure.metamodel.function.LambdaFunction defaultValue = defaultValueOf(classPath, propertyName);
            if (defaultValue != null)
            {
                return evaluateDefaultValue(defaultValue, metamodelObject, classPath, propertyName, targetVs);
            }
        }

        if (result == PROPERTY_NOT_FOUND)
        {
            throw new RuntimeException("Unknown property '" + propertyName + "' on "
                    + (effectiveTarget == null ? "null" : effectiveTarget.getClass().getSimpleName()));
        }

        return _E_ValueSpecification.wrap(result, genericType, multiplicity, this.natives.resolver());
    }

    /**
     * Use reflection to invoke {@code _<propertyName>()} on the target.
     * Returns {@link #PROPERTY_NOT_FOUND} if no such method exists.
     */
    private static Object reflectivePropertyGet(Object target, String propertyName)
    {
        if (target == null)
        {
            throw new RuntimeException("Cannot access property '" + propertyName + "' because target is null");
        }
        Method method = lookupMethod(target.getClass(), propertyName);
        if (method == null)
        {
            return PROPERTY_NOT_FOUND;
        }
        try
        {
            return method.invoke(target);
        }
        catch (InvocationTargetException e)
        {
            Throwable cause = e.getCause();
            if (cause instanceof RuntimeException re)
            {
                throw re;
            }
            throw new RuntimeException("Error accessing property '" + propertyName + "'", cause);
        }
        catch (IllegalAccessException e)
        {
            throw new RuntimeException("Cannot access property '" + propertyName + "'", e);
        }
    }

    private static Method lookupMethod(Class<?> cls, String propertyName)
    {
        Map<String, Method> classCache = METHOD_CACHE.computeIfAbsent(cls, c -> new java.util.concurrent.ConcurrentHashMap<>());
        return classCache.computeIfAbsent(propertyName, name ->
        {
            try
            {
                return cls.getMethod("_" + name);
            }
            catch (NoSuchMethodException e)
            {
                return null;
            }
        });
    }

    /**
     * Evaluate a FunctionDefinition (user-defined or lambda) by binding
     * its parameters to the provided arguments and evaluating its
     * expression sequence.
     *
     * <p>If the {@code fd} is a {@link Closure}, its captured definition-site
     * scope is used as the base scope instead of the current call-site scope.
     * This ensures proper lexical scoping for lambdas with open variables.</p>
     */
    public ValueSpecification evaluateFunctionDefinition(FunctionDefinition fd, List<ValueSpecification> args)
    {
        return evaluateFunctionDefinition(fd, args, null);
    }

    // -- updatability (pure/specification/IN_PLACE_UPDATE_ANALYSIS.md) ---------------------------------------------------------
    // A collection the compiler proved updatable in place may be changed in place instead of copied, when this interpreter built
    // it (its values are GrowableValues). A parameter passed updatable in place is marked in the callee's scope by a hidden
    // binding next to it; a use updatable in place if that parameter was passed updatable in place reads it.

    private static final String UPDATABLE_IN_PLACE_MARK = "\u0001updatableInPlace ";
    private static final String ADD = "platform::pure::functions::collection::add_T_MANY__T_1__T_$1_MANY$_";
    private static final String ADD_AT = "platform::pure::functions::collection::add_T_MANY__Integer_1__T_1__T_$1_MANY$_";
    private static final String CONCATENATE = "platform::pure::functions::collection::concatenate_T_MANY__T_MANY__T_MANY_";
    private static final String REVERSE = "platform::pure::functions::collection::reverse_T_m__T_m_";
    private static final String FOLD_MANY = "platform::pure::functions::collection::fold_T_MANY__Function_1__V_MANY__V_MANY_";
    private static final String FOLD_ONE = "platform::pure::functions::collection::fold_T_MANY__Function_1__V_1__V_1_";
    private static final String MAP_MANY = "platform::pure::functions::collection::map_T_MANY__Function_1__V_MANY_";
    private static final String MAP_M = "platform::pure::functions::collection::map_T_m__Function_1__V_m_";
    private static final String KEY = "platform::pure::functions::lang::keyExpression_String_1__Any_MANY__KeyExpression_1_";

    /**
     * Whether a call argument holds the only reference to its value: a use the compiler marked updatable in place; one updatable in place if
     * a parameter was passed updatable in place, when that parameter's mark is bound beside it (an inner lambda's parameter of the
     * same name hides it); a literal of no value or several (a new collection at each evaluation).
     */
    public boolean updatableInPlace(Object arg)
    {
        if (arg instanceof VariableExpression ve)
        {
            if (Boolean.TRUE.equals(ve._updatableInPlace()))
            {
                return true;
            }
            String parameter = ve._updatableInPlaceIfParameter();
            if (parameter != null)
            {
                Scope scope = varStack.peek();
                Scope mark = scope.definingScope(UPDATABLE_IN_PLACE_MARK + parameter);
                return mark != null && mark == scope.definingScope(parameter);
            }
            return false;
        }
        if (arg instanceof FunctionExpression fe)
        {
            // A key value, or a read of a field's own collection, the compiler marked (IN_PLACE_UPDATE_ANALYSIS.md, Fields).
            if (Boolean.TRUE.equals(fe._updatableInPlace()))
            {
                return true;
            }
            String parameter = fe._updatableInPlaceIfParameter();
            if (parameter != null)
            {
                Scope scope = varStack.peek();
                Scope mark = scope.definingScope(UPDATABLE_IN_PLACE_MARK + parameter);
                return mark != null && mark == scope.definingScope(parameter);
            }
            return false;
        }
        return arg instanceof Collection literal && literal._values() != null && literal._values().size() != 1;
    }

    /** Which arguments of a call to a user function are updatable in place, or null when none is. */
    private boolean[] argumentUpdatability(FunctionExpression fe)
    {
        List<?> params = fe._parametersValues();
        boolean[] updatableInPlace = null;
        for (int i = 0; i < params.size(); i++)
        {
            if (updatableInPlace(params.get(i)))
            {
                if (updatableInPlace == null)
                {
                    updatableInPlace = new boolean[params.size()];
                }
                updatableInPlace[i] = true;
            }
        }
        return updatableInPlace;
    }

    /**
     * add, concatenate and reverse on a receiver that holds the only reference to its collection change it in place;
     * fold with a literal step tells the step whether it holds the only reference to its accumulator. Null for any
     * other call: the native runs as usual.
     */
    private ValueSpecification inPlaceNative(String id, Object resolved, FunctionExpression fe)
    {
        boolean fold = FOLD_MANY.equals(id) || FOLD_ONE.equals(id);
        if ((MAP_MANY.equals(id) || MAP_M.equals(id)) && fe._parametersValues().size() == 2 && elementsMarked(fe._parametersValues().get(0))
                && fe._parametersValues().get(1) instanceof AtomicValue av && av._value() instanceof platform.pure.metamodel.function.LambdaFunction)
        {
            return mapUpdatingInPlace(fe, MAP_M.equals(id));
        }
        if (!(fold || ADD.equals(id) || ADD_AT.equals(id) || CONCATENATE.equals(id) || REVERSE.equals(id) || KEY.equals(id)))
        {
            return null;
        }
        List<?> params = fe._parametersValues();
        if (KEY.equals(id))
        {
            // A key setting a property to a collection the compiler proved updatable in place, one this interpreter built: the
            // instance keeps it as its own (DynamicInstance.putUpdatableInPlace, when the key is applied).
            if (params.size() != 2 || !updatableInPlace(params.get(1)))
            {
                return null;
            }
            List<ValueSpecification> args = evaluateArgs(fe);
            if (!(args.get(1) instanceof platform.pure.metamodel.valuespecification.CollectionImpl col && col._values() instanceof GrowableValues<?>))
            {
                return natives.invokeEager(resolved, args, this, fe._genericType(), fe._multiplicity());
            }
            // As the native builds it, without making the value a raw list first (a copy of it).
            DynamicInstance keyExpression = new DynamicInstance("platform::pure::functions::lang::KeyExpression");
            keyExpression.put("name", args.get(0));
            keyExpression.putUpdatableInPlace("expression", col);
            return _E_ValueSpecification.wrap(keyExpression, fe._genericType(), fe._multiplicity(), this.natives.resolver());
        }
        if (fold)
        {
            return params.size() == 3 && params.get(1) instanceof AtomicValue av && av._value() instanceof platform.pure.metamodel.function.LambdaFunction lambda
                    && lambda._parameters().size() == 2
                    ? foldUpdatingInPlace(fe, lambda) : null;
        }
        if (params.isEmpty() || !updatableInPlace(params.get(0)))
        {
            return null;
        }
        List<ValueSpecification> args = evaluateArgs(fe);
        if (!(args.get(0) instanceof platform.pure.metamodel.valuespecification.CollectionImpl col && col._values() instanceof GrowableValues<?>))
        {
            // Not one this interpreter built: copied by the native (into one it built).
            return natives.invokeEager(resolved, args, this, fe._genericType(), fe._multiplicity());
        }
        @SuppressWarnings("unchecked")
        java.util.List<ValueSpecification> values = (java.util.List<ValueSpecification>) (java.util.List<?>) col._values();
        platform.pure.metamodel.type.generics.GenericType added = null;
        if (ADD.equals(id))
        {
            values.add(args.get(1));
            added = args.get(1)._genericType();
        }
        else if (ADD_AT.equals(id))
        {
            values.add(((Long) _E_ValueSpecification.unwrap(args.get(1))).intValue(), args.get(2));
            added = args.get(2)._genericType();
        }
        else if (CONCATENATE.equals(id))
        {
            Collection other = _E_ValueSpecification.toCollection(args.get(1), this.natives.resolver());
            values.addAll(other._values());
            added = other._values().isEmpty() ? null : other._genericType();
        }
        else
        {
            java.util.Collections.reverse(values);
        }
        if (added != null && col._genericType() != null)
        {
            col._genericType(org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.helper._GenericType.findCommonGenericType(
                    org.eclipse.collections.api.factory.Lists.mutable.with(col._genericType(), added), this.natives.resolver()));
        }
        else if (added != null)
        {
            col._genericType(added);
        }
        col._multiplicity(org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.helper._Multiplicity.concreteMultiplicity(values.size(), values.size(), this.natives.resolver()));
        return col;
    }

    /**
     * fold(values, step, start), telling each step whether it holds the only reference to its accumulator: the first
     * when the start value is updatable in place, each next one when the previous step's result is (resultUpdatableInPlace), or is whenever
     * its accumulator was (resultUpdatableInPlaceIfParameter naming it).
     */
    /** The compiler proved each element of this list referenced only by it (IN_PLACE_UPDATE_ANALYSIS.md, Elements). */
    private static boolean elementsMarked(Object list)
    {
        return list instanceof VariableExpression ve ? Boolean.TRUE.equals(ve._elementsUpdatableInPlace())
                : list instanceof FunctionExpression fe && Boolean.TRUE.equals(fe._elementsUpdatableInPlace());
    }

    /** {@code map} over a list alone holding its elements, with its lambda written inline: each element is handed over. */
    private ValueSpecification mapUpdatingInPlace(FunctionExpression fe, boolean keepsMultiplicity)
    {
        List<ValueSpecification> args = evaluateArgs(fe);
        Collection items = _E_ValueSpecification.toCollection(args.get(0), this.natives.resolver());
        FunctionDefinition step = (FunctionDefinition) _E_ValueSpecification.unwrap(args.get(1));
        if (keepsMultiplicity && items._values().size() == 1 && org.finos.legend.pure.execution.natives.collection.CollectionNatives.isOneValue(args.get(0), fe._multiplicity()))
        {
            return evaluateFunctionDefinition(step, List.of(items._values().getFirst()), new boolean[]{true});
        }
        List<ValueSpecification> results = new java.util.ArrayList<>();
        for (ValueSpecification item : items._values())
        {
            ValueSpecification result = evaluateFunctionDefinition(step, List.of(item), new boolean[]{true});
            if (result instanceof Collection resultCol)
            {
                results.addAll(resultCol._values());
            }
            else if (!_E_ValueSpecification.toCollection(result, this.natives.resolver())._values().isEmpty())
            {
                results.add(result);
            }
        }
        return org.finos.legend.pure.execution.natives.collection.CollectionNatives.makeCollection(results, this.natives.resolver());
    }

    private ValueSpecification foldUpdatingInPlace(FunctionExpression fe, platform.pure.metamodel.function.LambdaFunction lambda)
    {
        List<?> params = fe._parametersValues();
        boolean updatableInPlaceAccumulator = updatableInPlace(params.get(2));
        boolean elementUpdatableInPlace = elementsMarked(params.get(0));
        List<ValueSpecification> args = evaluateArgs(fe);
        String accumulatorName = lambda._parameters().get(1)._name();
        boolean stepResultUpdatableInPlace = Boolean.TRUE.equals(lambda._resultUpdatableInPlace());
        boolean stepResultUpdatableInPlaceIfAccumulator = accumulatorName.equals(lambda._resultUpdatableInPlaceIfParameter());
        ValueSpecification accumulator = args.get(2);
        Collection items = _E_ValueSpecification.toCollection(args.get(0), this.natives.resolver());
        Object step = _E_ValueSpecification.unwrap(args.get(1));
        for (ValueSpecification item : items._values())
        {
            List<ValueSpecification> stepArgs = List.of(item, accumulator);
            accumulator = step instanceof FunctionDefinition fd
                    ? evaluateFunctionDefinition(fd, stepArgs, new boolean[]{elementUpdatableInPlace, updatableInPlaceAccumulator})
                    : executeFunction(args.get(1), stepArgs);
            updatableInPlaceAccumulator = stepResultUpdatableInPlace || stepResultUpdatableInPlaceIfAccumulator && updatableInPlaceAccumulator;
        }
        return accumulator;
    }

    public ValueSpecification evaluateFunctionDefinition(FunctionDefinition fd, List<ValueSpecification> args, boolean[] updatableInPlace)
    {
        if (fd == null)
        {
            throw new RuntimeException("Cannot evaluate null FunctionDefinition");
        }

        // Use the closure's captured scope if available; otherwise inherit the call-site scope.
        Scope baseScope = (fd instanceof Closure closure)
                ? closure.capturedScope()
                : varStack.peek();
        Scope childVars = new Scope(baseScope);
        MutableList<VariableExpression> params = fd._parameters();
        if (params != null)
        {
            for (int i = 0; i < Math.min(params.size(), args.size()); i++)
            {
                VariableExpression param = params.get(i);
                ValueSpecification arg = args.get(i);
                String paramName = param._name();
                // Preserve the argument's specific genericType (e.g., Integer for literal 1)
                // instead of widening to the parameter's declared type (e.g., Any)
                platform.pure.metamodel.type.generics.GenericType gt =
                        (arg._genericType() != null) ? arg._genericType() : param._genericType();
                platform.pure.metamodel.multiplicity.Multiplicity mul =
                        (arg._multiplicity() != null) ? arg._multiplicity() : param._multiplicity();
                // Bind the parameter: preserve the arg's own type info where available.
                // Caller-driven shape coercion (Pure semantics: a 1-element collection
                // equals its single value). If the declared param multiplicity has
                // upperBound=1 but the arg arrived as a Collection-of-1, unwrap it to
                // an AtomicValue so downstream property access / function dispatch see
                // the scalar. Throw if the arg's actual size doesn't fit the param's
                // declared bounds — the type checker normally catches this, but the
                // runtime path through match's [1] arm (which passes the raw input
                // collection straight to the arm lambda) can leak size mismatches.
                ValueSpecification boundArg;
                if (arg instanceof Collection col)
                {
                    int actualSize = col._values() == null ? 0 : col._values().size();
                    Long paramUpper = _Multiplicity.upperBound(param._multiplicity());
                    long paramLower = _Multiplicity.lowerBound(param._multiplicity());
                    if (paramUpper != null && actualSize > paramUpper)
                    {
                        throw new RuntimeException("Argument multiplicity [" + actualSize
                                + "] exceeds parameter '" + paramName + "' declared upper bound " + paramUpper);
                    }
                    if (actualSize < paramLower)
                    {
                        throw new RuntimeException("Argument multiplicity [" + actualSize
                                + "] below parameter '" + paramName + "' declared lower bound " + paramLower);
                    }
                    if (paramUpper != null && paramUpper == 1 && actualSize == 1)
                    {
                        ValueSpecification inner = col._values().getFirst();
                        boundArg = inner instanceof AtomicValue
                                ? inner
                                : _E_ValueSpecification.wrap(_E_ValueSpecification.unwrap(inner), gt, mul, this.natives.resolver());
                    }
                    else
                    {
                        boundArg = arg;
                    }
                }
                else if (arg._genericType() == gt && arg._multiplicity() == mul)
                {
                    boundArg = arg;
                }
                else
                {
                    boundArg = _E_ValueSpecification.wrap(_E_ValueSpecification.unwrap(arg), gt, mul, this.natives.resolver());
                }
                childVars.put(paramName, boundArg);
                // Passed updatableInPlace: marked beside the parameter (see updatable in place).
                if (updatableInPlace != null && i < updatableInPlace.length && updatableInPlace[i])
                {
                    childVars.put(UPDATABLE_IN_PLACE_MARK + paramName, boundArg);
                }
            }
        }

        // Function-level `<T>` and `<T|m>` bindings: for each parameter whose
        // declared type is a top-level TypeParameter, bind T → the argument's
        // resolved type (arg._genericType().type). For each parameter whose
        // declared multiplicity is a MultiplicityParameter, bind m → the
        // argument's resolved multiplicity. Read by cast() when target type
        // or multiplicity is parametric.
        java.util.Map<String, Object> tvBindings = buildFunctionTypeVarBindings(params, args);
        java.util.Map<String, Object> mvBindings = buildFunctionMulVarBindings(params, args);
        boolean pushedTvBindings = false;
        boolean pushedMvBindings = false;
        if (tvBindings != null && !tvBindings.isEmpty())
        {
            pushFunctionTypeVarBindings(tvBindings);
            pushedTvBindings = true;
        }
        if (mvBindings != null && !mvBindings.isEmpty())
        {
            pushFunctionMulVarBindings(mvBindings);
            pushedMvBindings = true;
        }

        // Push child scope and evaluate expression sequence
        varStack.push(childVars);
        // Mark `fd` as the currently-executing function for any FE pushed
        // while evaluating its body — drives the executing-function naming in
        // getCallStackTrace (Java/V8/Rust/Python/Go convention).
        fnEvalStack.push(fd);
        ValueSpecification result = null;
        try
        {
            // Read as Object: an expression of the body can be an island value (evaluateNode).
            for (Object expr : (List<?>) fd._expressionSequence())
            {
                result = evaluateNode(expr);
            }
        }
        finally
        {
            varStack.pop();
            fnEvalStack.pop();
            if (pushedTvBindings)
            {
                popFunctionTypeVarBindings();
            }
            if (pushedMvBindings)
            {
                popFunctionMulVarBindings();
            }
        }
        return result;
    }

    /**
     * Build T → resolved-Type bindings by walking declared parameter types
     * for top-level TypeParameter occurrences. Bootstrap has it easier than
     * Truffle: each ValueSpecification arg already carries its inferred
     * genericType (collections too), so we just read it.
     */
    private java.util.Map<String, Object> buildFunctionTypeVarBindings(
            MutableList<VariableExpression> params, List<ValueSpecification> args)
    {
        if (params == null || params.isEmpty()) return null;
        java.util.Map<String, Object> bindings = null;
        int n = Math.min(params.size(), args.size());
        for (int i = 0; i < n; i++)
        {
            VariableExpression p = params.get(i);
            ValueSpecification a = args.get(i);
            if (p == null || p._genericType() == null || a == null || a._genericType() == null) continue;
            if (bindings == null) bindings = new java.util.HashMap<>(n);
            bindTypeVariables(p._genericType(), a._genericType(), bindings);
        }
        return bindings;
    }

    /**
     * Binds the type parameters in a declared type to what stands in their place in the actual type: T in
     * `x: T[1]` to the argument's type, and T in `b: Box<T>[1]` — a default's or a qualified property's
     * `this` — to the argument's type argument, seen as that raw type when it is a subtype: a StringBox
     * (extends Box<String>) binds T to String (testNewDefaultValueBindsTheClassTypeParameters,
     * testNewInheritedDefaultValueBindsTheParentTypeParameters).
     */
    private void bindTypeVariables(platform.pure.metamodel.type.generics.GenericType declared,
                                   platform.pure.metamodel.type.generics.GenericType actual,
                                   java.util.Map<String, Object> bindings)
    {
        if (declared == null || actual == null)
        {
            return;
        }
        platform.pure.metamodel.type.Type declaredType = _GenericType.type(declared);
        platform.pure.metamodel.type.Type actualType = _GenericType.type(actual);
        if (declaredType == null || actualType == null)
        {
            return;
        }
        if (declaredType instanceof platform.pure.metamodel.type.generics.TypeParameter tp)
        {
            if (tp._name() != null && !tp._name().isEmpty())
            {
                bindings.put(tp._name(), actualType);
            }
            return;
        }
        // A function tells what it returns, where no value does: X of `f: Function<{->X[o]}>[1]`
        if (declaredType instanceof platform.pure.metamodel.type.FunctionType declaredFunction && actualType instanceof platform.pure.metamodel.type.FunctionType actualFunction)
        {
            if (_GenericType.type(declaredFunction._returnType()) instanceof platform.pure.metamodel.type.generics.TypeParameter result
                    && _GenericType.type(actualFunction._returnType()) != null
                    && !(_GenericType.type(actualFunction._returnType()) instanceof platform.pure.metamodel.type.generics.TypeParameter))
            {
                bindings.putIfAbsent(result._name(), _GenericType.type(actualFunction._returnType()));
            }
            return;
        }
        platform.pure.metamodel.type.generics.GenericType seen = declaredType == actualType ? actual : asAncestor(actual, declaredType);
        if (!(declared instanceof platform.pure.metamodel.type.generics.GenericTypeValue d)
                || !(seen instanceof platform.pure.metamodel.type.generics.GenericTypeValue av)
                || d._typeArguments() == null || av._typeArguments() == null)
        {
            return;
        }
        d._typeArguments().zip(av._typeArguments()).forEach(pair -> bindTypeVariables(pair.getOne(), pair.getTwo(), bindings));
    }

    /** The function type that is the first argument of a type, or null. */
    private static platform.pure.metamodel.type.Type functionTypeOf(platform.pure.metamodel.type.generics.GenericType type)
    {
        return type instanceof platform.pure.metamodel.type.generics.GenericTypeValue value && value._typeArguments() != null && value._typeArguments().notEmpty()
                ? _GenericType.type(value._typeArguments().getFirst())
                : null;
    }

    /**
     * `actual` seen as its ancestor `ancestor`: a StringBox as Box<String>, a RenamedBox<Integer> (extends
     * Box<U>) as Box<Integer> — its generalizations walked up, each parent's type arguments made concrete with
     * the ones below. Null when `ancestor` is not one of its supertypes.
     */
    private platform.pure.metamodel.type.generics.GenericType asAncestor(platform.pure.metamodel.type.generics.GenericType actual,
                                                                       platform.pure.metamodel.type.Type ancestor)
    {
        platform.pure.metamodel.type.Type type = actual == null ? null : _GenericType.type(actual);
        if (type == ancestor)
        {
            return actual;
        }
        if (!(type instanceof platform.pure.metamodel.type.Class cls) || cls._generalizations() == null)
        {
            return null;
        }
        org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.PlainParametersBinding typeBindings =
                org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.PlainParametersBinding.empty();
        if (cls._typeParameters() != null && actual instanceof platform.pure.metamodel.type.generics.GenericTypeValue v && v._typeArguments() != null)
        {
            cls._typeParameters().zip(v._typeArguments()).forEach(pair -> typeBindings.addTypeBinding(pair.getOne(), pair.getTwo()));
        }
        return cls._generalizations().asLazy()
                .collect(g -> asAncestor(_GenericType.makeAsConcreteAsPossible(g._general(), typeBindings, this.natives.resolver()), ancestor))
                .detect(java.util.Objects::nonNull);
    }

    /**
     * Build m → resolved-Multiplicity bindings by walking declared parameter
     * multiplicities for MultiplicityParameter occurrences. Source of m's
     * binding: the argument's actual multiplicity. For literal sequences,
     * the arg's _multiplicity reflects the inferred multiplicity at the
     * call site (PureOne for scalars, ZeroMany / ZeroOne / specific bounds
     * for sequences as the type-checker assigned).
     */
    private java.util.Map<String, Object> buildFunctionMulVarBindings(
            MutableList<VariableExpression> params, List<ValueSpecification> args)
    {
        if (params == null || params.isEmpty()) return null;
        java.util.Map<String, Object> bindings = null;
        int n = Math.min(params.size(), args.size());
        for (int i = 0; i < n; i++)
        {
            VariableExpression p = params.get(i);
            if (p == null || p._multiplicity() == null) continue;
            // A function tells how many values it returns, where no value does
            if (args.get(i) != null && functionTypeOf(p._genericType()) instanceof platform.pure.metamodel.type.FunctionType declaredFunction
                    && functionTypeOf(args.get(i)._genericType()) instanceof platform.pure.metamodel.type.FunctionType actualFunction
                    && declaredFunction._returnMultiplicity() instanceof platform.pure.metamodel.multiplicity.MultiplicityParameter result
                    && actualFunction._returnMultiplicity() != null
                    && !(actualFunction._returnMultiplicity() instanceof platform.pure.metamodel.multiplicity.MultiplicityParameter))
            {
                if (bindings == null) bindings = new java.util.HashMap<>(n);
                bindings.putIfAbsent(result._name(), actualFunction._returnMultiplicity());
            }
            platform.pure.metamodel.multiplicity.Multiplicity pMul = p._multiplicity();
            if (!(pMul instanceof platform.pure.metamodel.multiplicity.MultiplicityParameter mp)) continue;
            String mvName = mp._name();
            if (mvName == null || mvName.isEmpty()) continue;
            ValueSpecification a = args.get(i);
            if (a == null || a._multiplicity() == null) continue;
            if (bindings == null) bindings = new java.util.HashMap<>(n);
            bindings.put(mvName, a._multiplicity());
        }
        return bindings;
    }

    /**
     * Execute a function value passed as a {@link ValueSpecification} with the given arguments.
     * The function VS is unwrapped once, here, and dispatched on its concrete type.
     * Callers never need to unwrap the function themselves.
     * <ul>
     *   <li>{@link FunctionDefinition} — evaluates expression sequence with bound parameters</li>
     *   <li>{@link NativeFunction} — delegates to the native registry</li>
     *   <li>{@link platform.pure.metamodel.function.property.AbstractProperty} — accesses property on first arg</li>
     *   <li>{@link platform.pure.metamodel.relation.Column} — reads its cell in the row given</li>
     * </ul>
     */
    public ValueSpecification executeFunction(ValueSpecification fnVS, List<ValueSpecification> args)
    {
        return switch (_E_ValueSpecification.unwrap(fnVS))
        {
            case FunctionDefinition fd -> evaluateFunctionDefinition(fd, args);
            case NativeFunction nf ->
            {
                yield natives.execute(natives.id(nf), args, this, nf._returnGenericType(), nf._returnMultiplicity());
            }
            case platform.pure.metamodel.function.property.AbstractProperty prop ->
            {
                if (args.isEmpty())
                {
                    throw new RuntimeException("Property '" + prop._name() + "' requires a target object");
                }
                yield accessProperty(args.get(0), prop._name(), prop._genericType(), prop._multiplicity(), isEnumValueProperty(prop));
            }
            // A column is a function from a row to its cell, read as $row.name reads it.
            case platform.pure.metamodel.relation.Column column -> evaluateFunctionDefinition(
                    (FunctionDefinition) this.natives.resolver().getElement(COLUMN_VALUE),
                    List.of(args.get(0), _E_ValueSpecification.wrap(column._name(), null, null, this.natives.resolver())));
            case null -> throw new RuntimeException("Cannot execute null function");
            default -> throw new RuntimeException(
                    "Cannot execute function of type: " + _E_ValueSpecification.unwrap(fnVS).getClass().getSimpleName());
        };
    }

    /**
     * Format one frame in the standard `at <executingFn> (<source>)` form
     * used by Java / V8 / Rust / Python / Go stack traces.
     *
     * <p>{@code fe} is the FunctionExpression about to be invoked at this
     * frame; its source location is the line/col within {@code executingFn}'s
     * body where that call sits. {@code executingFn} is the function whose
     * body contains this FE — captured at FE-push time via {@link #fnEvalStack}.</p>
     *
     * <p>When {@code executingFn} is null (frames pushed before any user
     * function entered its body, e.g. the top-level go() call), fall back to
     * the FE's `_functionName` so the frame still names something useful.</p>
     */
    private static String formatSourceFrame(FunctionExpression fe,
            platform.pure.metamodel.function.FunctionDefinition executingFn)
    {
        String name = executingFn != null
                ? functionDefinitionName(executingFn)
                : (fe._functionName() != null ? fe._functionName() : "?");
        SourceInformation si = fe._sourceInformation();
        if (si != null)
        {
            String sourceId = si._sourceId() != null ? si._sourceId() : "";
            return name + " (" + sourceId + ":" + si._startLine() + "c" + si._startColumn() + ")";
        }
        return name;
    }

    /**
     * Resolve a FunctionDefinition's display name. PackageableFunctions use
     * their `_functionName` (the unmangled, signature-free name) joined with
     * their package path, matching Truffle's PureStackFormatter (which strips
     * the type-signature suffix from the RootNode name). Qualified properties
     * render as their name, lambdas as `lambda`. Underscores inside the function name itself (e.g.
     * `_length` natives) are preserved.
     */
    private static String functionDefinitionName(platform.pure.metamodel.function.FunctionDefinition fd)
    {
        if (fd instanceof platform.pure.metamodel.function.PackageableFunction pf
                && pf._functionName() != null
                && !pf._functionName().isEmpty()
                && fd instanceof platform.pure.metamodel.PackageableElement pe
                && pe._package() != null)
        {
            String pkgPath = org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.helper
                    ._PackageableElement.path(pe._package());
            return pkgPath.isEmpty() ? pf._functionName() : pkgPath + "::" + pf._functionName();
        }
        if (fd instanceof platform.pure.metamodel.function.property.QualifiedProperty property && property._name() != null)
        {
            return property._name();
        }
        return "lambda";
    }

    /**
     * Return the current Pure call stack as a formatted string in the
     * standard `at <executingFn> (<sourceId>:<line>c<col>)` form.
     *
     * <p>callStack and executingFnStack are pushed/popped in lockstep in
     * {@link #evaluateFunctionExpression}, so they always have the same depth
     * and corresponding entries.</p>
     */
    public String getCallStackTrace()
    {
        if (callStack.isEmpty())
        {
            return "";
        }
        StringBuilder sb = new StringBuilder("\nPure stack trace:");
        for (String frame : getCallStackFrames())
        {
            sb.append("\n    at ").append(frame);
        }
        return sb.toString();
    }

    /**
     * Same as {@link #getCallStackTrace()} but returns the frames as a list —
     * one entry per function running, at the call it is making, formatted as
     * {@code "<fnName> (<sourceId>:<line>c<col>)"}. Innermost-first.
     *
     * <p>Used by {@code tryEval} to populate {@code Error.stack} as
     * {@code String[*]} so callers can iterate frames without re-parsing.</p>
     */
    public java.util.List<String> getCallStackFrames()
    {
        if (callStack.isEmpty())
        {
            return java.util.List.of();
        }
        java.util.List<String> frames = new java.util.ArrayList<>(callStack.size());
        java.util.Iterator<FunctionExpression> feIt = callStack.iterator();
        java.util.Iterator<platform.pure.metamodel.function.FunctionDefinition> fnIt = executingFnStack.iterator();
        java.util.Iterator<Integer> depthIt = depthStack.iterator();
        int inner = -1;
        while (feIt.hasNext() && fnIt.hasNext())
        {
            FunctionExpression fe = feIt.next();
            platform.pure.metamodel.function.FunctionDefinition fn = fnIt.next();
            int depth = depthIt.next();
            if (depth != inner)
            {
                frames.add(formatSourceFrame(fe, fn));
            }
            inner = depth;
        }
        return frames;
    }
}
