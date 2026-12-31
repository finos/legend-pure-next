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

package org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler;

import org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.helper._GenericType;
import org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.helper._Multiplicity;
import platform.pure.metamodel.multiplicity.MultiplicityParameter;
import platform.pure.metamodel.type.generics.GenericType;
import platform.pure.metamodel.function.LambdaFunction;
import platform.pure.metamodel.type.generics.TypeAndMultiplicityParametersOwner;
import platform.pure.metamodel.type.generics.TypeParameter;
import platform.pure.metamodel.valuespecification.AtomicValue;
import platform.pure.metamodel.valuespecification.FunctionApplication;
import platform.pure.metamodel.valuespecification.FunctionExpression;
import platform.pure.metamodel.valuespecification.VariableExpression;
import org.eclipse.collections.api.factory.Lists;
import org.eclipse.collections.api.factory.Maps;
import org.eclipse.collections.api.factory.Sets;
import org.eclipse.collections.api.list.ImmutableList;
import org.eclipse.collections.api.list.MutableList;
import org.eclipse.collections.api.map.MutableMap;
import org.eclipse.collections.api.set.MutableSet;
import org.eclipse.collections.api.stack.MutableStack;
import org.eclipse.collections.impl.factory.Stacks;
import org.finos.legend.pure.m3.module.sourceModule.topLevel.CompilationError;
import org.finos.legend.pure.m3.module.sourceModule.topLevel.CompilerContextExtension;
import org.finos.legend.pure.m3.pureLanguage.metadata.lazyFunctions.FunctionIndexEntry;
import org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.helper._FunctionExpression;

/**
 * Pure-language-specific compilation context that manages variable scopes, the parameters of the function or class being
 * compiled, and the bindings of the calls during the third compilation pass: one {@link FunctionCallParametersBinding} per
 * function call being resolved, pushed/popped by {@link #pushBindingNode}/{@link #popBindingNode}.
 */
public class PureLanguageCompilerContext implements CompilerContextExtension
{
    private final MutableStack<MutableList<VariableExpression>> variableScopes = Stacks.mutable.empty();
    private final MutableList<org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.structural.TypeVariableValuesValidator.Use> typeVariableUses = Lists.mutable.empty();

    /** The types written with values for their type variables, and those extended. */
    public MutableList<org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.structural.TypeVariableValuesValidator.Use> typeVariableUses()
    {
        return this.typeVariableUses;
    }

    /** The function types with parameters of their own being compiled, innermost last. */
    private final MutableList<TypeAndMultiplicityParametersOwner> functionTypeOwners = Lists.mutable.empty();

    /** The function or class being compiled: null outside of one. */
    private TypeAndMultiplicityParametersOwner enclosingOwner;
    // The lambdas being compiled, from the outermost
    private final MutableList<LambdaFunction> lambdas = Lists.mutable.empty();

    /** The current function call node, null when not inside a function call. */
    private FunctionCallParametersBinding currentFunctionCallNode;

    /**
     * Memoizes lambda body resolution outcomes by (sourceInfo, paramShape, openVar-types).
     * Cached value is a {@link CachedLambdaOutcome} — the resolved AtomicValue plus the
     * errors fired during body resolution. On hit we return the AV and replay the errors
     * so callers' error-count delta matches a fresh walk. Symmetric to the Pure compiler's
     * lambdaResolutionCache.
     */
    public static final class CachedLambdaOutcome
    {
        public final AtomicValue av;
        public final ImmutableList<CompilationError> errorsFired;
        public CachedLambdaOutcome(AtomicValue av, ImmutableList<CompilationError> errorsFired)
        {
            this.av = av;
            this.errorsFired = errorsFired;
        }
    }

    private final MutableMap<String, CachedLambdaOutcome> lambdaResolutionCache = Maps.mutable.empty();

    public MutableMap<String, CachedLambdaOutcome> lambdaResolutionCache()
    {
        return lambdaResolutionCache;
    }

    /**
     * Memoizes the early-exit gate of {@code processLambda} (lambda params not concrete).
     * Distinct from {@link #lambdaResolutionCache} because the gate doesn't run body
     * resolution — it just adds a fixed error and returns AV unchanged. Free-shape keys
     * (paramShape includes a free TypeParameter name) live here; concrete-shape keys live
     * in lambdaResolutionCache. They don't collide.
     */
    private final MutableSet<String> lambdaFailureCache = Sets.mutable.empty();

    public MutableSet<String> lambdaFailureCache()
    {
        return lambdaFailureCache;
    }

    /**
     * What trying to resolve a call led to when it could not be: what was known of it, what it was left as, and the
     * errors.
     */
    public record UnresolvedCall(String state, FunctionApplication value, ImmutableList<CompilationError> errorsFired)
    {
    }

    /**
     * The calls which could not be resolved, by their position: a call given again with nothing more known of its
     * arguments has the same outcome, and is not tried again (each of the calls around it would, for each of its
     * candidates). Symmetric to the Pure compiler's unresolvedCalls.
     */
    private final MutableMap<String, MutableList<UnresolvedCall>> unresolvedCalls = Maps.mutable.empty();

    public MutableMap<String, MutableList<UnresolvedCall>> unresolvedCalls()
    {
        return unresolvedCalls;
    }

    // ========================================================================
    // Binding tree management
    // ========================================================================

    /**
     * Push a new {@link FunctionCallParametersBinding} when starting to resolve a function call.
     * Seeds it with any pre-resolved type/multiplicity parameter bindings.
     */
    public FunctionCallParametersBinding pushBindingNode(FunctionExpression expr, FunctionIndexEntry entry)
    {
        FunctionCallParametersBinding node = new FunctionCallParametersBinding(
                                                    expr, entry,
                                                    _FunctionExpression.extractResolvedParametersBinding(expr),
                                                    enclosingOwner,
                                                    inScopeParamKeys()
                                             );
        currentFunctionCallNode = node;
        return node;
    }

    /**
     * Pop the current {@link FunctionCallParametersBinding} after function resolution completes.
     */
    public void popBindingNode()
    {
        currentFunctionCallNode = null;
    }

    /**
     * Return the current function call node, or null between function calls.
     */
    public FunctionCallParametersBinding currentFunctionCallNode()
    {
        return currentFunctionCallNode;
    }

    // ========================================================================
    // Variable scope management
    // ========================================================================

    /** Push a new variable scope (e.g. function parameters, lambda parameters). */
    public void pushScope(MutableList<VariableExpression> variables)
    {
        this.variableScopes.push(Lists.mutable.withAll(variables));
    }

    /** Pop the most recent variable scope. */
    public void popScope()
    {
        this.variableScopes.pop();
    }

    /** Add a variable to the current (topmost) scope (used for {@code letFunction}). */
    public void addToCurrentScope(VariableExpression variable)
    {
        // One of the same name is reported (LetResolver): from there on, the last is meant
        this.variableScopes.peek().removeIf(v -> v._name().equals(variable._name()));
        this.variableScopes.peek().add(variable);
    }

    // ========================================================================
    // Parent-reference (`~`) scope management
    // ========================================================================
    //
    // The construction-type stack carries the GenericType of every enclosing
    // `^X(...)` being resolved. Inside the slot value of `^X(...)`, the
    // VariableExpression `~` resolves to X (depth 0), `~.~` to the next
    // enclosing X' (depth 1), etc. The resolver pushes before walking the
    // key-expression collection and pops after.
    private final MutableStack<GenericType> constructionTypeStack = Stacks.mutable.empty();

    /** Push the GenericType of an `^X(...)` whose slot values we are about to resolve. */
    public void pushConstructionType(GenericType gt)
    {
        this.constructionTypeStack.push(gt);
    }

    /** Pop the construction type after finishing slot-value resolution. */
    public void popConstructionType()
    {
        this.constructionTypeStack.pop();
    }

    /** Return the construction GenericType {@code depth} levels out (0 = innermost), or null if depth is out of bounds. */
    public GenericType lookupParentReference(int depth)
    {
        if (depth < 0 || depth >= this.constructionTypeStack.size())
        {
            return null;
        }
        return this.constructionTypeStack.peekAt(depth);
    }

    /** Number of `^X(...)` constructions currently open on the stack. */
    public int constructionDepth()
    {
        return this.constructionTypeStack.size();
    }

    /** Depth count of `~`-style variable names ({@code "~"} → 1, {@code "~.~"} → 2, …); 0 if the name isn't a parent reference. */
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
        // Must be exactly the tilde pattern (last char is '~').
        return name.charAt(n - 1) == '~' ? count : 0;
    }

    // ========================================================================
    // Enclosing owner (the function or class being compiled)
    // ========================================================================

    /**
     * Set the enclosing owner.
     */
    public void setEnclosingOwner(TypeAndMultiplicityParametersOwner owner)
    {
        this.enclosingOwner = owner;
    }

    public void pushFunctionTypeOwner(TypeAndMultiplicityParametersOwner functionType)
    {
        this.functionTypeOwners.add(functionType);
    }

    public void popFunctionTypeOwner()
    {
        this.functionTypeOwners.remove(this.functionTypeOwners.size() - 1);
    }

    /** Compile the body of a lambda: its parameters are given there, as those of the function or class around it. */
    public void pushLambda(LambdaFunction lambda)
    {
        this.lambdas.add(lambda);
    }

    public void popLambda()
    {
        this.lambdas.remove(this.lambdas.size() - 1);
    }

    /** Clear the enclosing owner (called after compilation of function/class finishes). */
    public void clearEnclosingOwner()
    {
        this.enclosingOwner = null;
        this.currentFunctionCallNode = null;
    }

    // ========================================================================
    // Helpers to extract params from the enclosing owner
    // ========================================================================

    private MutableList<TypeParameter> enclosingTypeParams()
    {
        return enclosingOwner != null ? enclosingOwner._typeParameters() : null;
    }

    private MutableList<MultiplicityParameter> enclosingMultiplicityParams()
    {
        return enclosingOwner != null ? enclosingOwner._multiplicityParameters() : null;
    }

    // ========================================================================
    // Unified lookup — checks enclosing scope, then current binding node
    // ========================================================================

    /**
     * Look up a TypeParameter by name. Checks the enclosing owner's params first,
     * then the current binding node's own type params.
     */
    public TypeParameter lookupTypeParameter(String name)
    {
        for (TypeAndMultiplicityParametersOwner functionType : this.functionTypeOwners.asReversed())
        {
            TypeParameter own = functionType._typeParameters().detect(p -> p._name().equals(name));
            if (own != null)
            {
                return own;
            }
        }
        MutableList<TypeParameter> params = enclosingTypeParams();
        if (params != null)
        {
            TypeParameter tp = params.detect(p -> p._name().equals(name));
            if (tp != null)
            {
                return tp;
            }
        }
        if (currentFunctionCallNode != null)
        {
            return currentFunctionCallNode.ownTypeParams().get(name);
        }
        return null;
    }

    /**
     * Look up a MultiplicityParameter by name. Checks the enclosing owner's params first,
     * then the current binding node's own multiplicity params.
     */
    public MultiplicityParameter lookupMultiplicityParameter(String name)
    {
        for (TypeAndMultiplicityParametersOwner functionType : this.functionTypeOwners.asReversed())
        {
            MultiplicityParameter own = functionType._multiplicityParameters().detect(p -> p._name().equals(name));
            if (own != null)
            {
                return own;
            }
        }
        MutableList<MultiplicityParameter> params = enclosingMultiplicityParams();
        if (params != null)
        {
            MultiplicityParameter mp = params.detect(p -> p._name().equals(name));
            if (mp != null)
            {
                return mp;
            }
        }
        if (currentFunctionCallNode != null)
        {
            return currentFunctionCallNode.ownMulParams().get(name);
        }
        return null;
    }

    /**
     * Return the scope keys of the enclosing type and multiplicity parameters (from the function or class being compiled,
     * and its lambdas): see {@link _GenericType#scopeKey} and {@link _Multiplicity#scopeKey}.
     */
    public MutableSet<String> inScopeParamKeys()
    {
        return _GenericType.typeParamKeysOf(enclosingOwner)
                .withAll(lambdas.flatCollect(LambdaFunction::_typeParameters).collect(tp -> _GenericType.scopeKey(tp._owner(), tp._name())))
                .withAll(inScopeMultiplicityParamKeys());
    }

    /**
     * Return the scope keys of the enclosing multiplicity parameters (from the function or class being
     * compiled): see {@link _Multiplicity#scopeKey}.
     */
    public MutableSet<String> inScopeMultiplicityParamKeys()
    {
        MutableList<MultiplicityParameter> params = enclosingMultiplicityParams();
        MutableSet<String> keys = params != null ? _Multiplicity.scopeKeysOf(params) : Sets.mutable.empty();
        return keys.withAll(lambdas.flatCollect(LambdaFunction::_multiplicityParameters).collect(_Multiplicity::scopeKey));
    }

    /**
     * Resolve a variable name to its declaration by searching scopes
     * from innermost to outermost.
     */
    public VariableExpression resolveVariable(String name)
    {
        for (int i = this.variableScopes.size() - 1; i >= 0; i--)
        {
            MutableList<VariableExpression> scope = this.variableScopes.peekAt(i);
            VariableExpression match = scope.detect(v -> v._name().equals(name));
            if (match != null)
            {
                return match;
            }
        }
        return null;
    }
}
