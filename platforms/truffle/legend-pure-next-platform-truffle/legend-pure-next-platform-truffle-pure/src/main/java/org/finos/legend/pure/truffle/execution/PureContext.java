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

package org.finos.legend.pure.truffle.execution;

import com.oracle.truffle.api.RootCallTarget;
import com.oracle.truffle.api.TruffleLanguage;
import org.finos.legend.pure.truffle.execution.ast.PureNode;
import org.finos.legend.pure.truffle.execution.natives.NativeRegistry;
import org.finos.legend.pure.truffle.execution.PureASTBuilder;
import org.finos.legend.pure.truffle.execution.ast.root.CompiledFunction;
import org.finos.legend.pure.truffle.execution.FrameDescriptorBuilder;
import org.finos.legend.pure.truffle.execution.ast.root.FrameLayout;
import org.finos.legend.pure.truffle.grammar.TrufflePureParser;
import org.finos.legend.pure.truffle.compiler.module.MetadataAccess;
import org.finos.legend.pure.truffle.execution.ast.root.PureFunctionRootNode;
import org.finos.legend.pure.truffle.execution.ast.root.RawLambdaRootNode;
import org.finos.legend.pure.truffle.compiler.module.Module;
import org.finos.legend.pure.truffle.compiler.module.ModuleRegistry;

import org.eclipse.collections.impl.factory.HashingStrategyMaps;
import org.eclipse.collections.api.factory.Lists;
import org.eclipse.collections.api.factory.Maps;
import org.eclipse.collections.api.factory.Sets;
import org.eclipse.collections.api.list.ListIterable;
import org.eclipse.collections.api.map.MutableMap;
import org.eclipse.collections.api.set.MutableSet;
import org.eclipse.collections.impl.block.factory.HashingStrategies;
import org.eclipse.collections.impl.map.mutable.ConcurrentHashMap;

import java.util.ArrayDeque;
import java.util.WeakHashMap;

/**
 * Per-context state for the Pure Truffle language.
 * Holds the resolver, AST builder, compilation caches, and all runtime services.
 */
public final class PureContext
{

    private static final int SLOT_CLASSIFIER_GENERIC_TYPE = org.finos.legend.pure.truffle.compiler.module.PureClassRegistry.globalSlot("classifierGenericType");
    private static final int SLOT_EXPRESSION_SEQUENCE = org.finos.legend.pure.truffle.compiler.module.PureClassRegistry.globalSlot("expressionSequence");
    private static final int SLOT_NAME = org.finos.legend.pure.truffle.compiler.module.PureClassRegistry.globalSlot("name");
    private static final int SLOT_ID = org.finos.legend.pure.truffle.compiler.module.PureClassRegistry.globalSlot("id");
    private static final int SLOT_OPEN_VARIABLES = org.finos.legend.pure.truffle.compiler.module.PureClassRegistry.globalSlot("openVariables");
    private static final int SLOT_PARAMETERS = org.finos.legend.pure.truffle.compiler.module.PureClassRegistry.globalSlot("parameters");
    private static final int SLOT_QUALIFIED_PROPERTIES = org.finos.legend.pure.truffle.compiler.module.PureClassRegistry.globalSlot("qualifiedProperties");
    private static final int SLOT_SOURCE_ID = org.finos.legend.pure.truffle.compiler.module.PureClassRegistry.globalSlot("sourceId");
    private static final int SLOT_SOURCE_INFORMATION = org.finos.legend.pure.truffle.compiler.module.PureClassRegistry.globalSlot("sourceInformation");
    private static final int SLOT_START_COLUMN = org.finos.legend.pure.truffle.compiler.module.PureClassRegistry.globalSlot("startColumn");
    private static final int SLOT_START_LINE = org.finos.legend.pure.truffle.compiler.module.PureClassRegistry.globalSlot("startLine");
    private static final int SLOT_TYPE_VARIABLE_VALUES = org.finos.legend.pure.truffle.compiler.module.PureClassRegistry.globalSlot("typeVariableValues");
    private static final int SLOT_TYPE_VARIABLES = org.finos.legend.pure.truffle.compiler.module.PureClassRegistry.globalSlot("typeVariables");
    private static final int SLOT_TYPE_PARAMETERS = org.finos.legend.pure.truffle.compiler.module.PureClassRegistry.globalSlot("typeParameters");
    private static final int SLOT_GENERALIZATIONS = org.finos.legend.pure.truffle.compiler.module.PureClassRegistry.globalSlot("generalizations");
    private static final int SLOT_GENERAL = org.finos.legend.pure.truffle.compiler.module.PureClassRegistry.globalSlot("general");
    private static final int SLOT_GENERIC_TYPE = org.finos.legend.pure.truffle.compiler.module.PureClassRegistry.globalSlot("genericType");
    private static final int SLOT_VALUE = org.finos.legend.pure.truffle.compiler.module.PureClassRegistry.globalSlot("value");
    private static final int SLOT_MULTIPLICITY = org.finos.legend.pure.truffle.compiler.module.PureClassRegistry.globalSlot("multiplicity");
    private static final int SLOT_LOWER_BOUND = org.finos.legend.pure.truffle.compiler.module.PureClassRegistry.globalSlot("lowerBound");
    private static final int SLOT_UPPER_BOUND = org.finos.legend.pure.truffle.compiler.module.PureClassRegistry.globalSlot("upperBound");
    private final PureLanguage language;
    private final TruffleLanguage.Env env;

    private MetadataAccess resolver;
    private ModuleRegistry modules;
    private PureASTBuilder astBuilder;
    private TrufflePureParser pureParser;

    // memoize (lang/eval/memoize.pure): results per (function address, arguments) for this execution,
    // and the calls being computed, to report a call that needs its own result. Both are cleared when
    // the outermost execution ends (executionDepth back to 0).
    private final java.util.Map<Object, Object> memo = new java.util.HashMap<>();
    private final java.util.Set<Object> memoizing = new java.util.HashSet<>();
    private int executionDepth;

    // Per-FD compilation cache: layout + lowered body
    private final WeakHashMap<Object, CompiledFunction> functionCache = new WeakHashMap<>();
    // Per-lambda caches
    private final WeakHashMap<Object, RootCallTarget> lambdaCache = new WeakHashMap<>();

    /** Per-context CGT cache for enum-value singletons. Enum PDOs are
     *  JVM-static (one instance shared across every PureContext / resolver),
     *  so we cannot stamp the resolver-specific CGT onto their slot table —
     *  a CGT built for resolver A would outlive A's PureContext and leak into
     *  resolver B's matches as a stale wrapper. Identity-keyed; the singleton
     *  identity is stable program-wide. */
    private final java.util.Map<org.finos.legend.pure.truffle.execution.PureDynamicObject, Object> enumCgtCache =
            java.util.Collections.synchronizedMap(new java.util.IdentityHashMap<>());

    // Construction stack for new/copy parent references (~)
    private final ArrayDeque<Object> constructionStack = new ArrayDeque<>();
    // Fresh-instance scope stack: each new/copy expression pushes a scope on
    // entry and registers its product in the parent scope on exit. Used to
    // enforce that association-property values are themselves products of
    // the current expression (immutability rule — see Java's
    // ValueSpecificationEvaluator.freshScopeStack for the mirror).
    private final ArrayDeque<FreshScope> freshScopeStack = new ArrayDeque<>();

    /**
     * One new/copy expression's fresh-instance scope, active while it is on the stack. A
     * {@link PureDynamicObject} registered in it points back here ({@link PureDynamicObject#freshScope}), so
     * registering and asking are O(1): hashing every product of every new/copy into the scope's map was 5% of a
     * module compile, and an outer scope's map held everything built under it alive. Other values (rare) go in
     * {@link #others}.
     */
    public static final class FreshScope
    {
        boolean active = true;
        java.util.IdentityHashMap<Object, Boolean> others;
    }
    // Function-level type-variable bindings stack: one entry per active generic
    // function call, mapping `<T>` parameter names → resolved Type (PDO or
    // typed XHelper). Populated at function entry by walking the function's
    // declared parameter types against the runtime argument CGTs (top-level
    // T-in-parameter only — nested forms like List<T> are a follow-up).
    // Read by CastNode when target is a TypeParameter, so `cast(@T)` resolves
    // to the caller-bound type instead of skipping the subtype check. Mirrors
    // the existing QP class-level type-var binding (typeVariableValues)
    // but at the function level for `<T>`-parameterized FunctionDefinitions.
    private final ArrayDeque<java.util.Map<String, Object>> functionTypeVarStack = new ArrayDeque<>();
    // Parallel stack for `<T|m>` multiplicity-parameter bindings: name → resolved
    // Multiplicity PDO (PureOne, ZeroOne, PureMany, etc.). Built from the
    // argument's runtime count at function entry. Read by CastNode when
    // target multiplicity is a MultiplicityParameter so probe count can be
    // validated against the bound bounds.
    private final ArrayDeque<java.util.Map<String, Object>> functionMulVarStack = new ArrayDeque<>();

    // Per-module state holds caches whose entries reference wrappers from a
    // specific module. typePathCgts is keyed by Pure type path; the cached
    // CGT references a wrapper from the module that owns the path. Keying
    // by owning module means we can wipe just the affected slice on a
    // recompile (via {@link #unregisterModule}) without touching unrelated
    // modules' caches.
    private final java.util.HashMap<String, ModuleState> moduleStates = new java.util.HashMap<>();
    private static final String DEFAULT_MODULE_KEY = "<default>";

    private static final class ModuleState
    {
        final java.util.HashMap<String, Object> typePathCgts = new java.util.HashMap<>();
    }

    private ModuleState moduleStateFor(String moduleKey)
    {
        return moduleStates.computeIfAbsent(moduleKey, k -> new ModuleState());
    }

    /**
     * Drop all per-module state for the named module. Called by {@link
     * #unregisterModule(String)} and on context teardown.
     */
    private void clearModuleState(String moduleKey)
    {
        moduleStates.remove(moduleKey);
    }

    /**
     * Unregister a module from the registry and drop its associated state
     * (CGT caches, future shape registry). Cascades to dependents — anything
     * that depended on the wiped module is also wiped, since its references
     * are now stale.
     *
     * <p>Recompile flow: {@code unregisterModule("foo")} → re-create the
     * loader/module → {@link ModuleRegistry#register register} again.
     * No need to rebuild unrelated modules.</p>
     */
    public void unregisterModule(String name)
    {
        if (modules == null)
        {
            return;
        }
        // Snapshot dependents BEFORE the registry's cascade unregisters them,
        // so we know which states to clear.
        java.util.List<String> toClear = new java.util.ArrayList<>();
        toClear.add(name);
        for (Module m : modules.modules())
        {
            if (m.dependencies().contains(name))
            {
                toClear.add(m.name());
            }
        }
        modules.unregister(name);
        for (String n : toClear)
        {
            clearModuleState(n);
        }
    }

    public PureContext(PureLanguage language, TruffleLanguage.Env env)
    {
        this.language = language;
        this.env = env;
    }

    void initialize(MetadataAccess resolver, NativeRegistry registry,
                    java.util.Map<String, org.finos.legend.pure.truffle.grammar.GrammarExtension> grammars)
    {
        this.resolver = resolver;
        // If the resolver is a ModuleRegistry (the standard case after
        // the module refactor), keep a typed reference so callers can ask
        // about module ownership / lifecycle. Anonymous MetadataAccess
        // implementations (e.g. legacy tests, ad-hoc resolvers) leave this
        // null — module-aware features simply degrade to "single anonymous
        // module" behavior in that case.
        this.modules = (resolver instanceof ModuleRegistry r) ? r : null;
        this.astBuilder = new PureASTBuilder(null, registry);
        this.grammars = grammars == null ? java.util.Map.of() : java.util.Map.copyOf(grammars);
    }

    /**
     * Per-runtime grammar registry consulted by the {@code parseAntlr}
     * native. Frozen at {@link #initialize}; rebuild requires a fresh
     * {@link PureContext}.
     */
    private java.util.Map<String, org.finos.legend.pure.truffle.grammar.GrammarExtension> grammars = java.util.Map.of();

    // ---------------------------------------------------------------
    // Accessors
    // ---------------------------------------------------------------

    public MetadataAccess resolver() { return resolver; }

    public java.util.Map<String, org.finos.legend.pure.truffle.grammar.GrammarExtension> grammars() { return grammars; }

    /**
     * The module registry, if the resolver was a {@link
     * ModuleRegistry}. Returns
     * null for legacy anonymous resolvers — callers that need module info
     * must check.
     */
    public ModuleRegistry modules() { return modules; }

    // The compiler passes of the runtime's languages (PureRuntime sets it): what a compile at run time
    // (compileSource) hands compiler-pure, so it sees the languages a build does. None until a runtime is built.
    private java.util.function.Supplier<Object> compilerExtensions = () -> org.finos.legend.pure.truffle.execution.types.PureSequence.EMPTY;
    public Object compilerExtensions() { return compilerExtensions.get(); }
    public void setCompilerExtensions(java.util.function.Supplier<Object> extensions) { this.compilerExtensions = extensions; }
    public PureASTBuilder astBuilder() { return astBuilder; }
    public TrufflePureParser pureParser() { return pureParser; }
    public void setPureParser(TrufflePureParser parser) { this.pureParser = parser; }

    // ---------------------------------------------------------------
    // Construction stack (for new/copy parent references)
    // ---------------------------------------------------------------

    // Boundaries, here and for the scopes: inlined, these stacks were a fifth of all the code compiled, a copy at every
    // new and copy.
    @com.oracle.truffle.api.CompilerDirectives.TruffleBoundary
    public void pushConstruction(Object instance) { constructionStack.push(instance); }
    @com.oracle.truffle.api.CompilerDirectives.TruffleBoundary
    public void popConstruction() { constructionStack.pop(); }

    /** Push a fresh-instance scope at the start of a new/copy expression. */
    @com.oracle.truffle.api.CompilerDirectives.TruffleBoundary
    public void pushFreshScope() { freshScopeStack.push(new FreshScope()); }

    /** Pop the fresh-scope and register {@code result} in the parent scope (if any). */
    @com.oracle.truffle.api.CompilerDirectives.TruffleBoundary
    public void popFreshScopeAndRegister(Object result)
    {
        freshScopeStack.pop().active = false;
        if (!freshScopeStack.isEmpty())
        {
            if (result != null)
            {
                registerFresh(freshScopeStack.peek(), result);
                if (result instanceof PureDynamicObject pdo && pdo.classInfo.associationEnds().length > 0)
                {
                    addWithinConstruction(pdo);
                }
            }
        }
        else if (!madeInConstruction.isEmpty() || !withinConstruction.isEmpty())
        {
            checkMadeInConstruction(result != null);
        }
    }

    // What `^X(...)` made, of classes with association properties, within the outermost new/copy expression: once
    // that one is complete, both ends of every association are set, and each has as many values as they say.
    private final java.util.ArrayList<PureDynamicObject> madeInConstruction = new java.util.ArrayList<>();

    // Everything of such a class made or copied within the outermost new/copy expression, however deep: a scope
    // forgets what is made within the expressions it holds.
    private java.util.IdentityHashMap<Object, Boolean> withinConstruction = new java.util.IdentityHashMap<>();

    public boolean isWithinConstruction(Object value) { return withinConstruction.containsKey(value); }

    @com.oracle.truffle.api.CompilerDirectives.TruffleBoundary
    private void addWithinConstruction(PureDynamicObject instance)
    {
        withinConstruction.put(instance, Boolean.TRUE);
    }

    public void madeInConstruction(Object instance)
    {
        if (instance instanceof PureDynamicObject pdo && pdo.classInfo.associationEnds().length > 0)
        {
            addMadeInConstruction(pdo);
        }
    }

    @com.oracle.truffle.api.CompilerDirectives.TruffleBoundary
    private void addMadeInConstruction(PureDynamicObject instance)
    {
        madeInConstruction.add(instance);
    }

    @com.oracle.truffle.api.CompilerDirectives.TruffleBoundary
    private void checkMadeInConstruction(boolean complete)
    {
        java.util.List<PureDynamicObject> made = java.util.List.copyOf(madeInConstruction);
        madeInConstruction.clear();
        // A new table, not clear(), which goes through the whole capacity: a large expression leaves it large.
        if (!withinConstruction.isEmpty())
        {
            withinConstruction = new java.util.IdentityHashMap<>();
        }
        if (complete)
        {
            made.forEach(org.finos.legend.pure.truffle.execution.natives.meta.AssociationCounts::check);
        }
    }

    // An object already in a scope still on the stack keeps it: that scope sits below `scope` and outlives it.
    private static void registerFresh(FreshScope scope, Object value)
    {
        if (value instanceof PureDynamicObject pdo)
        {
            if (pdo.freshScope == null || !pdo.freshScope.active)
            {
                pdo.freshScope = scope;
            }
            return;
        }
        if (scope.others == null)
        {
            scope.others = new java.util.IdentityHashMap<>();
        }
        scope.others.put(value, Boolean.TRUE);
    }

    /**
     * True iff {@code value} was created within any new/copy expression still
     * active on the construction stack. Scanning the whole stack (not just the
     * top) lets higher-order operators (fold/map/etc.) compose naturally
     * inside an outer new/copy — each lambda iteration's own scope sits on top,
     * but values constructed in (or registered into) the enclosing scope still
     * count as fresh. The enclosing scope is the one that owns final bidir
     * wiring, so this is the right "ownership" boundary.
     */
    public boolean isFreshInCurrentScope(Object value)
    {
        if (value == null) return false;
        if (value instanceof PureDynamicObject pdo)
        {
            return pdo.freshScope != null && pdo.freshScope.active;
        }
        for (FreshScope scope : freshScopeStack)
        {
            if (scope.others != null && scope.others.containsKey(value)) return true;
        }
        return false;
    }

    /** Register an instance directly into the current fresh scope (for deep-copied intermediates). */
    public void registerFreshInCurrentScope(Object value)
    {
        if (value == null) return;
        FreshScope top = freshScopeStack.peek();
        if (top != null) registerFresh(top, value);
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
     * caller falls back to whatever lax behavior it had before (e.g.
     * CastNode skips subtype validation).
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

    /** Look up m's resolved Multiplicity. Null if unbound — caller throws. */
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
    public Object peekConstruction(int depth)
    {
        int i = 0;
        for (Object obj : constructionStack)
        {
            if (i == depth) return obj;
            i++;
        }
        throw new RuntimeException("Parent reference ~ at depth " + depth
                + " exceeds stack size " + constructionStack.size());
    }

    // ---------------------------------------------------------------
    // Function compilation & execution
    // ---------------------------------------------------------------

    @com.oracle.truffle.api.CompilerDirectives.TruffleBoundary
    public RootCallTarget getCallTarget(Object fn)
    {
        return compile(fn).callTarget();
    }


    @com.oracle.truffle.api.CompilerDirectives.TruffleBoundary
    public Object executeFunction(Object fn, Object[] rawArgs)
    {
        return executeFunction(fn, rawArgs, null);
    }

    /** The same, called from {@code location}: where the caller is in the stack trace. */
    public Object executeFunction(Object fn, Object[] rawArgs, com.oracle.truffle.api.nodes.Node location)
    {
        RootCallTarget ct = compile(fn).callTarget();
        if (ct != null)
        {
            return ct.call(location, rawArgs);
        }
        throw new RuntimeException("No CallTarget for: " + getFunctionName(fn));
    }

    @com.oracle.truffle.api.CompilerDirectives.TruffleBoundary
    public RootCallTarget callTargetForLambda(Object lambda)
    {
        RootCallTarget cached = lambdaCache.get(lambda);
        if (cached != null)
        {
            return cached;
        }
        CompiledFunction cf = compile(lambda);
        try
        {
            FrameLayout prevLayout = astBuilder.pushLayout(cf.layout());
            try
            {
                Object exprSeqObj = org.finos.legend.pure.truffle.compiler.helper._Any.readBySlot(lambda, SLOT_EXPRESSION_SEQUENCE);
                PureNode[] body = astBuilder.lowerBody(exprSeqObj, cf.layout());
                Object openVarsObj = org.finos.legend.pure.truffle.compiler.helper._Any.readBySlot(lambda, SLOT_OPEN_VARIABLES);
                String[] openVarNames;
                if (!(openVarsObj instanceof org.finos.legend.pure.truffle.execution.types.PureSequence openVars) || openVars.isEmpty())
                {
                    openVarNames = new String[0];
                }
                else
                {
                    openVarNames = new String[openVars.size()];
                    for (int i = 0; i < openVars.size(); i++)
                    {
                        Object ov = openVars.getBoxed(i);
                        Object nameObj = org.finos.legend.pure.truffle.compiler.helper._Any.readBySlot(ov, SLOT_NAME);
                        if (nameObj instanceof String s)
                        {
                            openVarNames[i] = s;
                        }
                        else if (ov instanceof String s)
                        {
                            openVarNames[i] = s;
                        }
                        else
                        {
                            openVarNames[i] = String.valueOf(ov);
                        }
                    }
                }
                ParamShapePlan lambdaShape = computeParamShapePlan(lambda);
                RawLambdaRootNode root = new RawLambdaRootNode(
                        language, lambdaProfileName(lambda),
                        cf.layout(), cf.layout().paramSlots(), openVarNames, body,
                        lambdaShape.upperBounds, lambdaShape.lowerBounds);
                RootCallTarget ct = root.getCallTarget();
                lambdaCache.put(lambda, ct);
                return ct;
            }
            finally
            {
                astBuilder.popLayout(prevLayout);
            }
        }
        catch (RuntimeException e)
        {
            throw new RuntimeException("Failed to compile lambda call target", e);
        }
    }

    // ---------------------------------------------------------------
    // Enum coercion
    // ---------------------------------------------------------------

    /**
     * Look up the classifier generic type for any Pure value.
     *
     * <p>For ordinary objects we read {@code _classifierGenericType()} off the
     * value. Java enum constants (e.g. {@code GenericTypeOperationTypeEnum.Union})
     * are JVM singletons, so we cannot stamp the CGT onto them — a CGT built
     * against one PureContext's resolver would outlive that context and feed
     * stale wrappers into a later context's matches (different resolver →
     * different wrapper for the same Pure type → identity check fails). We
     * cache enum CGTs in this context instead, so each context owns its own
     * wrapper that's GC'd when the context dies.</p>
     */
    public Object classifierGenericType(Object value)
    {
        // Post enum-to-PDO migration: every Pure metamodel value (including
        // enum singletons) is a {@link PureDynamicObject} with CGT in its
        // slot table. Enum-value singletons can't have their CGT set at
        // codegen class-load (no resolver yet) — fill lazily on first read
        // gated by classInfo identity so non-enum PDOs skip the registry
        // lookup entirely.
        if (value instanceof org.finos.legend.pure.truffle.execution.PureDynamicObject pdo)
        {
            // Codegen-emitted enum-value singletons (e.g.
            // {@code GenericTypeOperationTypeEnum.Union}) are JVM-static and
            // shared across every PureContext — must NOT read/write SLOT_CGT
            // on them, or resolver A's CGT leaks into resolver B's matches.
            // {@link EnumValueSingletons#enumerationPathOf} returns non-null only
            // for those static singletons; runtime-created enums (e.g. via
            // {@code newEnumeration}) aren't registered there and keep their
            // CGT in the slot table like ordinary PDOs.
            if (pdo.classInfo == ENUM_CLASS_INFO)
            {
                String enumPath = org.finos.legend.pure.truffle.compiler.module.EnumValueSingletons.enumerationPathOf(pdo);
                if (enumPath != null) return resolveStaticEnumCgt(pdo, enumPath);
            }
            Object cgt = pdo.readSlot(SLOT_CGT);
            if (cgt != null) return cgt;
            return null;
        }
        // Primitive Pure values resolve type-cgts by Java class.
        if (value instanceof Long || value instanceof Integer) return cgtForType("Integer");
        if (value instanceof Double || value instanceof Float) return cgtForType("Float");
        if (value instanceof String) return cgtForType("String");
        if (value instanceof Boolean) return cgtForType("Boolean");
        return null;
    }

    private static final org.finos.legend.pure.truffle.compiler.module.PureClassInfo ENUM_CLASS_INFO =
            org.finos.legend.pure.truffle.compiler.module.PureClassRegistry.enumClassInfo();

    @com.oracle.truffle.api.CompilerDirectives.TruffleBoundary
    private Object resolveStaticEnumCgt(org.finos.legend.pure.truffle.execution.PureDynamicObject pdo, String enumPath)
    {
        Object cached = enumCgtCache.get(pdo);
        if (cached != null) return cached;
        Object cgt = cgtForType(enumPath);
        if (cgt != null) enumCgtCache.put(pdo, cgt);
        return cgt;
    }

    private static final int SLOT_CGT =
            org.finos.legend.pure.truffle.compiler.module.PureClassRegistry.globalSlot("classifierGenericType");

    /**
     * Build/cache a CGT for the given Pure type path against this context's
     * resolver. Replaces the {@code private static GenericTypeValue} pattern
     * native nodes used to use, which leaked wrappers across contexts.
     *
     * <p>Cached in the owning module's {@link ModuleState}, so an
     * {@link #unregisterModule(String)} drops just this module's entries.</p>
     */
    @com.oracle.truffle.api.CompilerDirectives.TruffleBoundary
    public Object cgtForType(String typePath)
    {
        if (resolver == null)
        {
            return null;
        }
        String moduleKey = ownerModuleOfPath(typePath);
        ModuleState state = moduleStateFor(moduleKey);
        var cached = state.typePathCgts.get(typePath);
        if (cached != null)
        {
            return cached;
        }
        Object t = resolver.getElement(typePath);
        if (t == null)
        {
            return null;
        }
        var cgt = org.finos.legend.pure.truffle.compiler.helper._GenericType.buildUserDefinedGenericType(t, resolver);
        state.typePathCgts.put(typePath, cgt);
        return cgt;
    }

    /**
     * Find the module that owns a given path. Falls back to
     * {@link #DEFAULT_MODULE_KEY} when the registry isn't available (legacy
     * resolver) or when no module claims the path (path is unknown).
     */
    private String ownerModuleOfPath(String path)
    {
        if (modules == null)
        {
            return DEFAULT_MODULE_KEY;
        }
        var owner = modules.moduleOfPath(path);
        return owner != null ? owner.name() : DEFAULT_MODULE_KEY;
    }

    // ---------------------------------------------------------------
    // QP dispatch
    // ---------------------------------------------------------------

    public Object resolveQpDispatch(Object staticQp, Object[] rawArgs)
    {
        if (rawArgs.length == 0) return staticQp;
        Object target = rawArgs[0];
        Object cgt = getClassifierGenericType(target);
        if (cgt == null) return staticQp;
        Object runtimeType = org.finos.legend.pure.truffle.compiler.helper._GenericType.type(cgt);
        if (runtimeType == null) return staticQp;
        // The one of the receiver's class overriding the static one: the same id (name and parameters), a
        // class holding several qualified properties of one name. One built without an id is matched as it
        // was, by name and number of parameters.
        Object qpId = org.finos.legend.pure.truffle.compiler.helper._Any.readBySlot(staticQp, SLOT_ID);
        String qpName = (String) org.finos.legend.pure.truffle.compiler.helper._Any.readBySlot(staticQp, SLOT_NAME);
        int argCount = rawArgs.length;
        java.util.List<Object> mro =
                org.finos.legend.pure.truffle.compiler.helper._Type.linearize(runtimeType, resolver);
        for (Object type : mro)
        {
            Object qpsObj = org.finos.legend.pure.truffle.compiler.helper._Any.readBySlot(type, SLOT_QUALIFIED_PROPERTIES);
            if (!(qpsObj instanceof org.finos.legend.pure.truffle.execution.types.PureSequence qps))
            {
                continue;
            }
            for (Object candidate : qps.toBoxedArray())
            {
                if (candidate == null) continue;
                if (qpId instanceof String)
                {
                    if (qpId.equals(org.finos.legend.pure.truffle.compiler.helper._Any.readBySlot(candidate, SLOT_ID)))
                    {
                        return candidate;
                    }
                    continue;
                }
                Object cqpName = org.finos.legend.pure.truffle.compiler.helper._Any.readBySlot(candidate, SLOT_NAME);
                if (!qpName.equals(cqpName)) continue;
                Object cqpParamsObj = org.finos.legend.pure.truffle.compiler.helper._Any.readBySlot(candidate, SLOT_PARAMETERS);
                if (cqpParamsObj instanceof org.finos.legend.pure.truffle.execution.types.PureSequence cqpParams
                        && cqpParams.size() == argCount
                        && org.finos.legend.pure.truffle.compiler.helper._Any.isType(candidate,
                                "platform::pure::metamodel::function::property::QualifiedProperty", resolver))
                {
                    return candidate;
                }
            }
        }
        return staticQp;
    }

    /**
     * What the type variables `names` of `declaringClass` are for `target`, as its class gives them: `Grid(3)` for a
     * `^Grid(3)()`, the `Grid(10)` it extends for an instance of a subclass (testNewInheritsTheValuesOfTypeVariables).
     * Null for one which has no value.
     */
    @com.oracle.truffle.api.CompilerDirectives.TruffleBoundary
    public static Object[] typeVariableValues(Object target, Object declaringClass, String[] names)
    {
        Object given = genericTypeAs(getClassifierGenericType(target), declaringClass);
        ListIterable<String> declared = Lists.immutable.with(typeVariableNames(declaringClass));
        ListIterable<Object> values = given == null ? Lists.immutable.empty() : slotValues(org.finos.legend.pure.truffle.compiler.helper._Any.readBySlot(given, SLOT_TYPE_VARIABLE_VALUES));
        return Lists.immutable.with(names).collect(name ->
        {
            int index = declared.indexOf(name);
            Object value = index < 0 || index >= values.size() ? null : values.get(index);
            return org.finos.legend.pure.truffle.compiler.helper._Any.pureTypeIs(value, "platform::pure::metamodel::valuespecification::AtomicValue")
                    ? org.finos.legend.pure.truffle.compiler.helper._Any.readBySlot(value, SLOT_VALUE)
                    : value;
        }).toArray();
    }

    /** The names of the type variables a class or a primitive type declares: `Class Grid(size:Integer[1])`. */
    public static String[] typeVariableNames(Object type)
    {
        return type == null ? new String[0] : slotValues(org.finos.legend.pure.truffle.compiler.helper._Any.readBySlot(type, SLOT_TYPE_VARIABLES))
                .collect(variable -> (String) org.finos.legend.pure.truffle.compiler.helper._Any.readBySlot(variable, SLOT_NAME))
                .toArray(new String[0]);
    }

    // The generic type an instance of `genericType` is a `declaringClass` by: itself, or the one of the class it extends.
    private static Object genericTypeAs(Object genericType, Object declaringClass)
    {
        Object type = genericType == null ? null : org.finos.legend.pure.truffle.compiler.helper._GenericType.type(genericType);
        if (type == null || type == declaringClass)
        {
            return type == null ? null : genericType;
        }
        return slotValues(org.finos.legend.pure.truffle.compiler.helper._Any.readBySlot(type, SLOT_GENERALIZATIONS)).asLazy()
                .collect(generalization -> genericTypeAs(org.finos.legend.pure.truffle.compiler.helper._Any.readBySlot(generalization, SLOT_GENERAL), declaringClass))
                .detect(java.util.Objects::nonNull);
    }

    /**
     * The type parameters of `declaringClass` — where a default, a qualified property or a constraint is
     * defined — bound as `target`'s type arguments bind them: T -> String for a Box<T> built as Box<String>,
     * and through its generalizations for a subclass, T -> String for a StringBox (extends Box<String>). What
     * a cast(@T) in it checks against, as a generic function's body does against its arguments' types
     * (testNewDefaultValueBindsTheClassTypeParameters, testNewInheritedDefaultValueBindsTheParentTypeParameters).
     * Empty when nothing binds them: a raw class, or a primitive value (a constrained primitive's).
     */
    @com.oracle.truffle.api.CompilerDirectives.TruffleBoundary
    public static java.util.Map<String, Object> classTypeParameterBindings(Object target, Object declaringClass)
    {
        Object cgt = target instanceof PureDynamicObject ? getClassifierGenericType(target) : null;
        Object type = cgt == null ? null : org.finos.legend.pure.truffle.compiler.helper._GenericType.type(cgt);
        if (type == null)
        {
            return java.util.Map.of();
        }
        ListIterable<Object> values = slotValues(org.finos.legend.pure.truffle.compiler.helper._GenericType.typeArguments(cgt))
                .collect(org.finos.legend.pure.truffle.compiler.helper._GenericType::type);
        java.util.Map<String, Object> bindings = bindingsAs(type, values, declaringClass == null ? type : declaringClass);
        return bindings == null ? java.util.Map.of() : bindings;
    }

    // `type`'s type parameters bound to `values`, seen as its ancestor `ancestor`: walked up its
    // generalizations, each parent's type arguments read through the bindings below it (Box<U> under a
    // RenamedBox<Integer> is Box<Integer>). Null when `ancestor` is not one of its supertypes.
    private static java.util.Map<String, Object> bindingsAs(Object type, ListIterable<Object> values, Object ancestor)
    {
        MutableMap<String, Object> own = Maps.mutable.empty();
        slotValues(org.finos.legend.pure.truffle.compiler.helper._Any.readBySlot(type, SLOT_TYPE_PARAMETERS)).zip(values).each(pair ->
        {
            Object name = org.finos.legend.pure.truffle.compiler.helper._Any.readBySlot(pair.getOne(), SLOT_NAME);
            if (name instanceof String n && pair.getTwo() != null)
            {
                own.put(n, pair.getTwo());
            }
        });
        if (type == ancestor)
        {
            return own;
        }
        return slotValues(org.finos.legend.pure.truffle.compiler.helper._Any.readBySlot(type, SLOT_GENERALIZATIONS)).asLazy()
                .collect(g ->
                {
                    Object general = org.finos.legend.pure.truffle.compiler.helper._Any.readBySlot(g, SLOT_GENERAL);
                    Object parent = general == null ? null : org.finos.legend.pure.truffle.compiler.helper._GenericType.type(general);
                    if (parent == null)
                    {
                        return null;
                    }
                    ListIterable<Object> parentValues = slotValues(org.finos.legend.pure.truffle.compiler.helper._GenericType.typeArguments(general))
                            .collect(a -> PureContext.throughBindings(org.finos.legend.pure.truffle.compiler.helper._GenericType.type(a), own));
                    return bindingsAs(parent, parentValues, ancestor);
                })
                .detect(java.util.Objects::nonNull);
    }

    // A parent's type argument as the bindings below it read it: one of the subclass's own type parameters
    // is what it is bound to; any other type is itself.
    private static Object throughBindings(Object argumentType, java.util.Map<String, Object> bindings)
    {
        String path = argumentType == null ? null : org.finos.legend.pure.truffle.compiler.helper._Any.pureTypeOf(argumentType);
        if (path != null && path.endsWith("TypeParameter"))
        {
            Object name = org.finos.legend.pure.truffle.compiler.helper._Any.readBySlot(argumentType, SLOT_NAME);
            return name instanceof String n ? bindings.get(n) : null;
        }
        return argumentType;
    }

    // The class a default or a qualified property is defined on: the type of its `this` parameter.
    public static Object thisParameterClass(Object function)
    {
        Object first = slotValues(org.finos.legend.pure.truffle.compiler.helper._Any.readBySlot(function, SLOT_PARAMETERS)).getFirst();
        Object gt = first == null ? null : org.finos.legend.pure.truffle.compiler.helper._Any.readBySlot(first, SLOT_GENERIC_TYPE);
        return gt == null ? null : org.finos.legend.pure.truffle.compiler.helper._GenericType.type(gt);
    }

    private static Object getClassifierGenericType(Object target)
    {
        if (target == null)
        {
            return null;
        }
        // Read the property generically — works for both legacy XPDBHelper
        // (PropertyAccessor) and the post-flip PureDynamicObject.
        return org.finos.legend.pure.truffle.compiler.helper._Any.readBySlot(target, SLOT_CLASSIFIER_GENERIC_TYPE);
    }

    // ---------------------------------------------------------------
    // Compilation (private)
    // ---------------------------------------------------------------

    /** Public accessor for the {@link CompiledFunction} of a lambda
     *  (FrameLayout + body PureNodes), used by inline-fold AST building. */
    public org.finos.legend.pure.truffle.execution.ast.root.CompiledFunction compileLambdaFunction(Object lambda)
    {
        return compile(lambda);
    }

    private CompiledFunction compile(Object fd)
    {
        CompiledFunction cached = functionCache.get(fd);
        if (cached != null) return cached;
        FrameLayout layout = FrameDescriptorBuilder.analyze(fd);
        if (layout == null) layout = FrameDescriptorBuilder.analyzeMinimal(fd);
        CompiledFunction cf = new CompiledFunction(layout);
        functionCache.put(fd, cf);
        try
        {
            Object exprSeqObj = org.finos.legend.pure.truffle.compiler.helper._Any.readBySlot(fd, SLOT_EXPRESSION_SEQUENCE);
            PureNode[] body = astBuilder.lowerBody(exprSeqObj, layout);
            cf.setBody(body);
            // LambdaFunction has its own AST-build via callTargetForLambda;
            // top-level functions get a PureFunctionRootNode here. pureTypeIs
            // is exact-match against the leaf Pure path — class-keyed-cached.
            boolean isLambda = org.finos.legend.pure.truffle.compiler.helper._Any.pureTypeIs(fd,
                    "platform::pure::metamodel::function::LambdaFunction");
            if (!isLambda)
            {
                String name = getFunctionName(fd);
                com.oracle.truffle.api.source.SourceSection rootSource = null;
                try
                {
                    Object si = org.finos.legend.pure.truffle.compiler.helper._Any.readBySlot(fd, SLOT_SOURCE_INFORMATION);
                    if (si == null && exprSeqObj instanceof org.finos.legend.pure.truffle.execution.types.PureSequence exprSeq && !exprSeq.isEmpty())
                    {
                        Object firstExpr = exprSeq.getBoxed(0);
                        si = org.finos.legend.pure.truffle.compiler.helper._Any.readBySlot(firstExpr, SLOT_SOURCE_INFORMATION);
                    }
                    rootSource = org.finos.legend.pure.truffle.execution.PureSourceHelper.createSourceSection(si);
                }
                catch (Exception e) { throw new RuntimeException("Failed to set source information", e); }
                boolean mayBindTypeVars = org.finos.legend.pure.truffle.compiler.helper._Any.pureTypeIs(fd,
                        "platform::pure::metamodel::function::property::QualifiedProperty");
                // Function-level `<T>` binding plan: for each parameter whose
                // declared type is a top-level TypeParameter, record its index
                // and T's name. At call time, the corresponding argument's
                // CGT type is read and bound. Empty arrays = no plan (most
                // functions). Built once at compile time and held final.
                FunctionTypeVarPlan plan = computeFunctionTypeVarPlan(fd);
                // Per-param multiplicity bounds: drives caller-driven shape
                // coercion at frame-binding time (Pure semantics: a 1-element
                // collection equals its single value). When a param declares
                // upperBound=1 but the runtime arg arrives as a sequence-of-1,
                // unwrap to the bare singleton so downstream property reads
                // / function dispatch see a scalar receiver.
                ParamShapePlan shapePlan = computeParamShapePlan(fd);
                PureFunctionRootNode root = new PureFunctionRootNode(language, name, layout, body, rootSource,
                        mayBindTypeVars, plan.paramIndices, plan.tvNames,
                        plan.mulParamIndices, plan.mvNames, plan.resultsOf,
                        shapePlan.upperBounds, shapePlan.lowerBounds);
                if (mayBindTypeVars)
                {
                    root.setDeclaringClass(thisParameterClass(fd));
                }
                cf.setCallTarget(root.getCallTarget());
            }
        }
        catch (RuntimeException e)
        {
            // Evict the half-built entry: it was cached before lowering (so
            // recursive references resolve), and leaving it in would turn
            // every retry into a misleading "No CallTarget" instead of the
            // real failure below.
            functionCache.remove(fd);
            // the cause's message too: a lambda has no name, and runners report only the message
            throw new RuntimeException("Failed to compile: " + getFunctionName(fd) + (e.getMessage() == null ? "" : " (" + e.getMessage() + ")"), e);
        }
        return cf;
    }

    /**
     * Compile-time analysis: for `fd`'s declared parameters, find every one
     * whose declared type is a top-level TypeParameter (e.g. `T`, not
     * `List<T>`), AND every one whose declared multiplicity is a
     * MultiplicityParameter (e.g. `T[m]`). Returns parallel arrays for both
     * — used later at call entry to bind T from the argument's CGT and m
     * from the argument's runtime count.
     */
    private FunctionTypeVarPlan computeFunctionTypeVarPlan(Object fd)
    {
        try
        {
            Object cgt = org.finos.legend.pure.truffle.compiler.helper._Any.readBySlot(fd, SLOT_CLASSIFIER_GENERIC_TYPE);
            if (cgt == null) return FunctionTypeVarPlan.EMPTY;
            org.finos.legend.pure.truffle.execution.types.PureSequence ta = org.finos.legend.pure.truffle.compiler.helper._GenericType.typeArguments(cgt);
            if (ta == null || ta.size() == 0) return FunctionTypeVarPlan.EMPTY;
            Object functionTypeGT = ta.getBoxed(0);
            if (functionTypeGT == null) return FunctionTypeVarPlan.EMPTY;
            Object functionType = org.finos.legend.pure.truffle.compiler.helper._Any.readBySlot(functionTypeGT,
                    org.finos.legend.pure.truffle.compiler.module.PureClassRegistry.globalSlot("type"));
            if (functionType == null) return FunctionTypeVarPlan.EMPTY;
            Object paramsObj = org.finos.legend.pure.truffle.compiler.helper._Any.readBySlot(functionType, SLOT_PARAMETERS);
            if (!(paramsObj instanceof org.finos.legend.pure.truffle.execution.types.PureSequence params) || params.isEmpty())
            {
                return FunctionTypeVarPlan.EMPTY;
            }
            java.util.ArrayList<Integer> tIdx = new java.util.ArrayList<>();
            java.util.ArrayList<String> tNames = new java.util.ArrayList<>();
            java.util.ArrayList<Integer> mIdx = new java.util.ArrayList<>();
            java.util.ArrayList<String> mNames = new java.util.ArrayList<>();
            int multiplicitySlot = org.finos.legend.pure.truffle.compiler.module.PureClassRegistry.globalSlot("multiplicity");
            for (int i = 0; i < params.size(); i++)
            {
                Object param = params.getBoxed(i);
                if (param == null) continue;
                // Type-parameter side. Use isType (subtype-aware) — the
                // runtime class can be UserDefined/Inferred/ResolvedTypeParameter,
                // all subclasses of TypeParameter; pureTypeIs (exact-class)
                // would miss them.
                Object paramGT = org.finos.legend.pure.truffle.compiler.helper._Any.readBySlot(param,
                        org.finos.legend.pure.truffle.compiler.module.PureClassRegistry.globalSlot("genericType"));
                if (paramGT != null)
                {
                    Object paramType = org.finos.legend.pure.truffle.compiler.helper._GenericType.type(paramGT);
                    if (paramType != null
                            && org.finos.legend.pure.truffle.compiler.helper._Any.isType(paramType,
                                    "platform::pure::metamodel::type::generics::TypeParameter", resolver))
                    {
                        Object nameObj = org.finos.legend.pure.truffle.compiler.helper._Any.readBySlot(paramType, SLOT_NAME);
                        if (nameObj instanceof String s)
                        {
                            tIdx.add(i);
                            tNames.add(s);
                        }
                    }
                }
                // Multiplicity-parameter side — same isType (subtype-aware).
                Object paramMul = org.finos.legend.pure.truffle.compiler.helper._Any.readBySlot(param, multiplicitySlot);
                if (paramMul != null
                        && org.finos.legend.pure.truffle.compiler.helper._Any.isType(paramMul,
                                "platform::pure::metamodel::multiplicity::MultiplicityParameter", resolver))
                {
                    Object nameObj = org.finos.legend.pure.truffle.compiler.helper._Any.readBySlot(paramMul, SLOT_NAME);
                    if (nameObj instanceof String s)
                    {
                        mIdx.add(i);
                        mNames.add(s);
                    }
                }
            }
            // The parameters which no argument is a value of are known from what a function given returns: `f:Function<{->X[o]}>[1]`
            java.util.ArrayList<ResultOf> resultsOf = new java.util.ArrayList<>();
            for (int i = 0; i < params.size(); i++)
            {
                Object type = functionTypeOf(params.getBoxed(i));
                if (type != null)
                {
                    String tName = parameterName(org.finos.legend.pure.truffle.compiler.helper._GenericType.type(org.finos.legend.pure.truffle.compiler.helper._Any.read(type, "returnType")),
                            "platform::pure::metamodel::type::generics::TypeParameter");
                    String mName = parameterName(org.finos.legend.pure.truffle.compiler.helper._Any.read(type, "returnMultiplicity"),
                            "platform::pure::metamodel::multiplicity::MultiplicityParameter");
                    tName = tNames.contains(tName) ? null : tName;
                    mName = mNames.contains(mName) ? null : mName;
                    if (tName != null || mName != null)
                    {
                        resultsOf.add(new ResultOf(i, tName, mName));
                    }
                }
            }
            if (tIdx.isEmpty() && mIdx.isEmpty() && resultsOf.isEmpty()) return FunctionTypeVarPlan.EMPTY;
            int[] tArr = new int[tIdx.size()];
            for (int i = 0; i < tArr.length; i++) tArr[i] = tIdx.get(i);
            int[] mArr = new int[mIdx.size()];
            for (int i = 0; i < mArr.length; i++) mArr[i] = mIdx.get(i);
            return new FunctionTypeVarPlan(tArr, tNames.toArray(new String[0]),
                    mArr, mNames.toArray(new String[0]), resultsOf.toArray(new ResultOf[0]));
        }
        catch (RuntimeException e)
        {
            // A malformed FunctionType in compile cache shouldn't crash the
            // compile — degrade to no binding (matches pre-fix behavior).
            return FunctionTypeVarPlan.EMPTY;
        }
    }

    /** The type {@code {A[m]->B[n]}} of a parameter declared as a function of it, or null. */
    private static Object functionTypeOf(Object param)
    {
        Object genericType = param == null ? null : org.finos.legend.pure.truffle.compiler.helper._Any.read(param, "genericType");
        return genericType == null ? null : functionTypeArgument(genericType);
    }

    /** The function type that is the first argument of a type, or null. */
    public static Object functionTypeArgument(Object genericType)
    {
        org.finos.legend.pure.truffle.execution.types.PureSequence arguments = org.finos.legend.pure.truffle.compiler.helper._GenericType.typeArguments(genericType);
        Object type = arguments == null || arguments.isEmpty() ? null : org.finos.legend.pure.truffle.compiler.helper._GenericType.type(arguments.getBoxed(0));
        return type != null && org.finos.legend.pure.truffle.compiler.helper._Any.pureTypeIs(type, "platform::pure::metamodel::type::FunctionType") ? type : null;
    }

    private String parameterName(Object value, String parameterPath)
    {
        return value != null && org.finos.legend.pure.truffle.compiler.helper._Any.isType(value, parameterPath, resolver)
                && org.finos.legend.pure.truffle.compiler.helper._Any.readBySlot(value, SLOT_NAME) instanceof String name ? name : null;
    }

    /** The argument which is a function whose result tells a type parameter, a multiplicity parameter, or both. */
    public record ResultOf(int argument, String typeParameter, String multiplicityParameter)
    {
    }

    /**
     * Compile-time per-param multiplicity bounds, parallel-indexed with paramSlots.
     * {@code upperBounds[i] = Long.MAX_VALUE} means unbounded ({@code *}).
     * {@code upperBounds[i] = -1} means the bound is unknown / parametric
     * (e.g. a MultiplicityParameter {@code m}) — skip the shape coercion.
     */
    public static final class ParamShapePlan
    {
        static final ParamShapePlan EMPTY = new ParamShapePlan(new long[0], new long[0]);
        public final long[] upperBounds;
        public final long[] lowerBounds;
        ParamShapePlan(long[] upperBounds, long[] lowerBounds)
        {
            this.upperBounds = upperBounds;
            this.lowerBounds = lowerBounds;
        }
    }

    /**
     * Read each declared parameter's multiplicity bounds. For a MultiplicityParameter
     * (e.g. {@code [m]}) or any case where the upper/lower bound can't be read,
     * record {@code -1} for that slot so the binding code skips coercion.
     */
    ParamShapePlan computeParamShapePlan(Object fd)
    {
        try
        {
            Object paramsObj = org.finos.legend.pure.truffle.compiler.helper._Any.readBySlot(fd, SLOT_PARAMETERS);
            if (!(paramsObj instanceof org.finos.legend.pure.truffle.execution.types.PureSequence params) || params.isEmpty())
            {
                return ParamShapePlan.EMPTY;
            }
            int n = params.size();
            long[] upper = new long[n];
            long[] lower = new long[n];
            for (int i = 0; i < n; i++)
            {
                upper[i] = -1L;
                lower[i] = -1L;
                Object p = params.getBoxed(i);
                if (p == null) continue;
                Object mul = org.finos.legend.pure.truffle.compiler.helper._Any.readBySlot(p, SLOT_MULTIPLICITY);
                if (mul == null) continue;
                // MultiplicityParameter (e.g. `m`) — bounds are parametric, skip.
                if (org.finos.legend.pure.truffle.compiler.helper._Any.isType(mul,
                        "platform::pure::metamodel::multiplicity::MultiplicityParameter", resolver))
                {
                    continue;
                }
                Object lbObj = org.finos.legend.pure.truffle.compiler.helper._Any.readBySlot(mul, SLOT_LOWER_BOUND);
                Object ubObj = org.finos.legend.pure.truffle.compiler.helper._Any.readBySlot(mul, SLOT_UPPER_BOUND);
                Long lbV = readMultiplicityBoundValue(lbObj);
                Long ubV = readMultiplicityBoundValue(ubObj);
                lower[i] = lbV != null ? lbV : 0L;
                upper[i] = ubV != null ? ubV : Long.MAX_VALUE;
            }
            return new ParamShapePlan(upper, lower);
        }
        catch (RuntimeException e)
        {
            return ParamShapePlan.EMPTY;
        }
    }

    private static Long readMultiplicityBoundValue(Object boundObj)
    {
        if (boundObj == null) return null;
        Object v = org.finos.legend.pure.truffle.compiler.helper._Any.readBySlot(boundObj,
                org.finos.legend.pure.truffle.compiler.module.PureClassRegistry.globalSlot("value"));
        if (v instanceof Long l) return l;
        if (v instanceof Integer i) return i.longValue();
        return null;
    }

    /** Compile-time plan: which arg index supplies which `<T>`/`<T|m>` binding. */
    public static final class FunctionTypeVarPlan
    {
        static final FunctionTypeVarPlan EMPTY = new FunctionTypeVarPlan(new int[0], new String[0], new int[0], new String[0], new ResultOf[0]);
        public final int[] paramIndices;
        public final String[] tvNames;
        public final int[] mulParamIndices;
        public final String[] mvNames;
        public final ResultOf[] resultsOf;
        FunctionTypeVarPlan(int[] paramIndices, String[] tvNames,
                            int[] mulParamIndices, String[] mvNames, ResultOf[] resultsOf)
        {
            this.paramIndices = paramIndices;
            this.tvNames = tvNames;
            this.mulParamIndices = mulParamIndices;
            this.mvNames = mvNames;
            this.resultsOf = resultsOf;
        }
    }

    private String getFunctionName(Object fd)
    {
        // Prefer the unmangled name = package::functionName. fd._name() is
        // the mangled identifier (`assertError_Function_1__String_1__...`);
        // fd._functionName() is the source-level name (`assertError`). The
        // mangled form leaks the type signature into stack traces; bootstrap
        // already renders the unmangled form via _functionName, so emit the
        // same here for byte-identical cross-engine stacks.
        try
        {
            Object fnNameObj = org.finos.legend.pure.truffle.compiler.helper._Any.readBySlot(
                    fd, org.finos.legend.pure.truffle.compiler.module.PureClassRegistry.globalSlot("functionName"));
            if (fnNameObj instanceof String fnName && !fnName.isEmpty())
            {
                Object pkg = org.finos.legend.pure.truffle.compiler.helper._Any.readBySlot(
                        fd, org.finos.legend.pure.truffle.compiler.module.PureClassRegistry.globalSlot("package"));
                if (pkg != null)
                {
                    String pkgPath = org.finos.legend.pure.truffle.compiler.helper._PackageableElement.path(pkg, this.resolver);
                    // Root pkg shows up two ways depending on which module
                    // it came from: live m3.ttl root resolves to "" via the
                    // resolver's pathOf cache; compile-pure's synthetic root
                    // (which now also names itself "::") resolves to "::" via
                    // computePath when the resolver doesn't index it.
                    return (pkgPath == null || pkgPath.isEmpty() || "::".equals(pkgPath))
                            ? fnName
                            : pkgPath + "::" + fnName;
                }
                return fnName;
            }
            // Fallback to mangled path for fd types without `functionName`
            // (lambdas, native function placeholders).
            String path = org.finos.legend.pure.truffle.compiler.helper._PackageableElement.path(fd, this.resolver);
            if (path != null) return path;
        }
        catch (RuntimeException ignored) {}
        return "fn@" + System.identityHashCode(fd);
    }

    /**
     * Profiler-friendly name for a lambda: prefer the source location
     * (file:line:col) so the per-function CPU report points back to the
     * lambda's body in source. Falls back to identity hash when the
     * lambda has no SourceInformation attached.
     */
    private static String lambdaProfileName(Object lambda)
    {
        try
        {
            Object si = org.finos.legend.pure.truffle.compiler.helper._Any.readBySlot(lambda, SLOT_SOURCE_INFORMATION);
            if (si != null)
            {
                Object sourceIdObj = org.finos.legend.pure.truffle.compiler.helper._Any.readBySlot(si, SLOT_SOURCE_ID);
                if (sourceIdObj instanceof String sourceId)
                {
                    return "lambda@" + sourceId
                            + ":" + org.finos.legend.pure.truffle.compiler.helper._Any.readBySlot(si, SLOT_START_LINE)
                            + ":" + org.finos.legend.pure.truffle.compiler.helper._Any.readBySlot(si, SLOT_START_COLUMN);
                }
            }
        }
        catch (RuntimeException ignored) {}
        return "lambda@" + System.identityHashCode(lambda);
    }

    /**
     * Start a top-level execution; nested ones (a native running Pure again) share its memo.
     */
    public void beginExecution()
    {
        executionDepth++;
    }

    /**
     * End an execution: the outermost one forgets everything memoized during it.
     */
    public void endExecution()
    {
        if (--executionDepth == 0)
        {
            memo.clear();
            memoizing.clear();
        }
    }

    /**
     * The memoized result for {@code key}, computing it with {@code compute} the first time. A failing
     * computation caches nothing; one that needs its own result is an error.
     */
    public Object memoized(Object key, String address, java.util.function.Supplier<Object> compute)
    {
        if (memo.containsKey(key))
        {
            return memo.get(key);
        }
        if (!memoizing.add(key))
        {
            throw new RuntimeException("memoize cycle: " + address + " is already being computed for these arguments");
        }
        try
        {
            Object result = compute.get();
            memo.put(key, result);
            return result;
        }
        finally
        {
            memoizing.remove(key);
        }
    }

    // ---------------------------------------------------------------
    // Default values
    // ---------------------------------------------------------------

    // By class then property, its default value (inherited ones included), Optional.empty() for none.
    private final MutableMap<String, MutableMap<String, java.util.Optional<Object>>> defaultValues = ConcurrentHashMap.newMap();
    // The defaults being computed, per object: one met again is a default that needs its own value.
    private final MutableMap<Object, MutableSet<String>> computingDefaults = HashingStrategyMaps.mutable.of(HashingStrategies.identityStrategy());

    /** The default value (a LambdaFunction {Owner[1]->V[1]}) of `classPath`'s property `property`, or null. */
    @com.oracle.truffle.api.CompilerDirectives.TruffleBoundary
    public Object defaultValueOf(String classPath, String property)
    {
        return defaultValues.getIfAbsentPut(classPath, () -> ConcurrentHashMap.newMap()).getIfAbsentPut(property, () ->
                java.util.Optional.ofNullable(findDefaultValue(resolver.getElement(classPath), property))).orElse(null);
    }

    private static ListIterable<Object> slotValues(Object value)
    {
        if (value == null)
        {
            return Lists.immutable.empty();
        }
        return value instanceof org.finos.legend.pure.truffle.execution.types.PureSequence ps
                ? Lists.immutable.with(ps.toBoxedArray())
                : Lists.immutable.with(value);
    }

    /** That of the nearest declaration, none when it has none. */
    private Object findDefaultValue(Object type, String property)
    {
        Object declared = type == null ? null : Lists.immutable.withAll(org.finos.legend.pure.truffle.compiler.helper._Type.linearize(type, resolver))
                .asLazy()
                .flatCollect(t -> slotValues(org.finos.legend.pure.truffle.compiler.helper._Any.read(t, "properties")))
                .detect(p -> property.equals(org.finos.legend.pure.truffle.compiler.helper._Any.read(p, "name")));
        Object value = declared == null ? null : org.finos.legend.pure.truffle.compiler.helper._Any.read(declared, "defaultValue");
        return value instanceof org.finos.legend.pure.truffle.execution.types.PureSequence ps && ps.isEmpty() ? null : value;
    }

    // A class's own and inherited properties by name (not those of Any), Optional.empty() for none.
    private final MutableMap<String, java.util.Optional<Object>> declaredProperties = ConcurrentHashMap.newMap();

    /** What the getter override an object was made with gives for a property it holds nothing for, or EMPTY. */
    private Object overriddenValue(Object object, String classPath, String property)
    {
        Object override = classPath != null && object instanceof org.finos.legend.pure.truffle.execution.PureDynamicObject ? org.finos.legend.pure.truffle.compiler.helper._Any.read(object, "elementOverride") : null;
        if (override == null || !org.finos.legend.pure.truffle.compiler.helper._Any.isType(override, "platform::pure::metamodel::type::GetterOverride", resolver))
        {
            return org.finos.legend.pure.truffle.execution.types.PureSequence.EMPTY;
        }
        Object declared = declaredProperties.getIfAbsentPut(classPath + "." + property, () ->
                java.util.Optional.ofNullable(findDeclaredProperty(resolver.getElement(classPath), property))).orElse(null);
        Object getter = declared == null ? null : org.finos.legend.pure.truffle.compiler.helper._Any.read(override, isToOne(declared) ? "getterOverrideToOne" : "getterOverrideToMany");
        Object value = getter == null ? null : org.finos.legend.pure.truffle.execution.natives.lang.EvalNode.dispatch(this, getter, new Object[]{object, declared}, null);
        return value == null ? org.finos.legend.pure.truffle.execution.types.PureSequence.EMPTY : value;
    }

    private static boolean isToOne(Object property)
    {
        Object upperBound = org.finos.legend.pure.truffle.compiler.helper._Any.read(org.finos.legend.pure.truffle.compiler.helper._Any.read(property, "multiplicity"), "upperBound");
        return upperBound != null && org.finos.legend.pure.truffle.compiler.helper._Any.read(upperBound, "value") instanceof Number bound && bound.longValue() <= 1;
    }

    private Object findDeclaredProperty(Object type, String property)
    {
        Object any = resolver.getElement("platform::pure::metamodel::type::Any");
        return type == null ? null : Lists.immutable.withAll(org.finos.legend.pure.truffle.compiler.helper._Type.linearize(type, resolver))
                .asLazy()
                .reject(t -> t == any)
                .flatCollect(t -> Lists.mutable.withAll(slotValues(org.finos.legend.pure.truffle.compiler.helper._Any.read(t, "properties"))).withAll(slotValues(org.finos.legend.pure.truffle.compiler.helper._Any.read(t, "propertiesFromAssociations"))))
                .detect(p -> property.equals(org.finos.legend.pure.truffle.compiler.helper._Any.read(p, "name")));
    }

    /**
     * The default value of `object`'s unset property `property`: its default called with the object (a default
     * is a function of the object it is read on), else what the object's getter override gives, else EMPTY. Never stored — a copy
     * holds only what was set (testCopyKeepsDefaultValues). A default that needs its own value is an error
     * (testNewDefaultValueCycleIsAnError).
     */
    @com.oracle.truffle.api.CompilerDirectives.TruffleBoundary
    public Object defaultValue(Object object, String property)
    {
        String classPath = org.finos.legend.pure.truffle.compiler.helper._Any.pureTypeOf(object);
        Object lambda = classPath == null ? null : defaultValueOf(classPath, property);
        if (lambda == null)
        {
            return overriddenValue(object, classPath, property);
        }
        // Computed on the first read and kept, so every read is the same collection (is.pure).
        if (object instanceof org.finos.legend.pure.truffle.execution.PureDynamicObject pdo && pdo.keptDefault(property) != null)
        {
            return pdo.keptDefault(property);
        }
        MutableSet<String> computing = computingDefaults.getIfAbsentPut(object, Sets.mutable::empty);
        if (!computing.add(property))
        {
            throw new RuntimeException("default value cycle: " + classPath + "." + property + " is already being computed for this object");
        }
        java.util.Map<String, Object> typeBindings = classTypeParameterBindings(object, thisParameterClass(lambda));
        if (!typeBindings.isEmpty())
        {
            pushFunctionTypeVarBindings(typeBindings);
        }
        try
        {
            // The type variables of the class it reads are its open variables: it is called as a closure over their values
            String[] typeVariables = slotValues(org.finos.legend.pure.truffle.compiler.helper._Any.readBySlot(lambda, SLOT_OPEN_VARIABLES))
                    .collect(variable -> (String) org.finos.legend.pure.truffle.compiler.helper._Any.readBySlot(variable, SLOT_NAME))
                    .toArray(new String[0]);
            Object function = typeVariables.length == 0 ? lambda : new org.finos.legend.pure.truffle.execution.types.RawClosure(
                    lambda, typeVariableValues(object, thisParameterClass(lambda), typeVariables), typeVariables, callTargetForLambda(lambda));
            Object computed = org.finos.legend.pure.truffle.execution.natives.lang.EvalNode.dispatch(this, function, new Object[]{object}, null);
            if (computed != null && object instanceof org.finos.legend.pure.truffle.execution.PureDynamicObject pdo)
            {
                pdo.keepDefault(property, computed);
            }
            return computed;
        }
        finally
        {
            if (!typeBindings.isEmpty())
            {
                popFunctionTypeVarBindings();
            }
            computing.remove(property);
            if (computing.isEmpty())
            {
                computingDefaults.remove(object);
            }
        }
    }
}
