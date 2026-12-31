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

package org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.resolution.valueSpecification.functionExpressionResolver;

import org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.PureLanguageCompilerContext;
import platform.pure.metamodel.function.Function;
import platform.pure.metamodel.function.property.AbstractProperty;
import platform.pure.metamodel.function.property.Property;
import platform.pure.metamodel.function.property.QualifiedProperty;
import platform.pure.metamodel.multiplicity.Multiplicity;
import platform.pure.metamodel.relation.Column;
import platform.pure.metamodel.type.Enumeration;
import platform.pure.metamodel.type.Type;
import platform.pure.metamodel.type.generics.GenericType;
import platform.pure.metamodel.valuespecification.AtomicValue;
import platform.pure.metamodel.valuespecification.DotApplication;
import platform.pure.metamodel.valuespecification.DotApplicationImpl;
import platform.pure.metamodel.valuespecification.FunctionExpression;
import platform.pure.metamodel.valuespecification.ValueSpecification;
import platform.pure.metamodel.valuespecification.VariableExpression;
import org.eclipse.collections.api.list.MutableList;
import org.eclipse.collections.impl.factory.Lists;
import org.finos.legend.pure.m3.module.MetadataAccess;
import org.finos.legend.pure.m3.module.sourceModule.topLevel.CompilationContext;
import platform.pure.metamodel.type.generics.CompilerNotSetGenericType;
import platform.pure.metamodel.multiplicity.CompilerNotSetMultiplicity;
import org.finos.legend.pure.m3.module.sourceModule.topLevel.CompilationError;
import org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.ParametersBinding;
import org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.helper._Class;
import org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.helper._GenericType;
import org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.helper._Multiplicity;
import org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.helper._PackageableElement;
import org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.helper._Property;
import org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.helper._VariableExpression;
import org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.helper._Variance;
import org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.resolution.valueSpecification.ValueSpecificationResolver;

import static org.finos.legend.pure.m3.module.sourceModule.topLevel.CompilationContext.lazy;


/**
 * Resolve DotApplication expressions: property and column access on a receiver type.
 * <p>
 * When the receiver multiplicity is not exactly [1], an <b>automap</b>
 * transformation is applied: the DotApplication is rewritten as
 * {@code map(receiver, {v:T[1] | $v.prop})}.
 */
public final class DotApplicationResolver
{
    private DotApplicationResolver()
    {
    }

    /**
     * The expression with the parameters as far as they are resolved. It is a copy: the expression may be resolved again, for
     * another candidate of the function its lambda is given to, which types the parameters of the lambda another way.
     */
    private static DotApplication withParameters(DotApplication expr, MutableList<ValueSpecification> parameters)
    {
        return ((DotApplicationImpl) expr._copy())._parametersValues(parameters);
    }

    /**
     * Resolve a DotApplication expression by looking up property access
     * on the receiver type (simple properties and association properties).
     * <p>
     * When the receiver multiplicity is not exactly [1], an <b>automap</b>
     * transformation is applied: a new {@code FunctionApplicationImpl} for
     * {@code map(receiver, {v:T[1] | $v.prop})} is created and returned
     * as a replacement node in the expression tree.
     *
     * @return the same {@code expr} for normal [1] access, or a new
     *         {@code FunctionApplicationImpl} for automap
     */
    public static ValueSpecification resolveDotApplication(
            DotApplication expr,
            MetadataAccess model,
            CompilationContext context)
    {
        String functionName = expr._functionName();

        if ("~".equals(functionName) && isOutOfBounds(expr, context))
        {
            return expr;
        }

        int errorCheckpoint = context.currentErrorCount();
        // Resolve the receiver to get its genericType before property lookup
        // An untyped lambda argument is resolved once the function is found: a qualified property types its
        // parameters from its own (as a function application does from its candidate's).
        MutableList<ValueSpecification> processParameters = expr._parametersValues().collect(p -> isUntypedLambda(p) ? p : ValueSpecificationResolver.resolve(p, model, context));
        ValueSpecification receiver = processParameters.getFirst();

        // Parent-reference chain step: `~.~`, `~.~.~`, … parse as
        //   DotApplication(functionName="~", parametersValues=[<receiver chain>])
        // where the chain bottoms out at a VariableExpression(name="~"). "~"
        // isn't a valid identifier for a real property, so functionName="~"
        // is an unambiguous marker. Walk the chain to compute total parent
        // depth, look up the construction stack, stamp the typed copy.
        if ("~".equals(functionName))
        {
            return resolveParentReferenceStep(expr, withLambdaArgumentsResolved(processParameters, null, receiver, model, context), model, context);
        }

        if (receiver._genericType() == null || receiver._genericType() instanceof CompilerNotSetGenericType)
        {
            // Only report when the receiver wasn't already flagged by its own
            // resolution — otherwise we emit a noisy cascade on top of the
            // real cause (e.g. mid-chain `~`, unknown symbol).
            if (context.currentErrorCount() == errorCheckpoint)
            {
                context.addError(new CompilationError(
                        "Can't resolve property '" + functionName + "' on unresolved receiver",
                        expr._sourceInformation()));
            }
            return withParameters(expr, withLambdaArgumentsResolved(processParameters, null, receiver, model, context));
        }

        Type ownerType = _GenericType.type(receiver._genericType());
        context.debug("resolveDotApplication: .%s receiverGT=%s receiverMul=%s additionalParams=%d",
                functionName, lazy(() -> _GenericType.print(receiver._genericType())), lazy(() -> _Multiplicity.print(receiver._multiplicity())), processParameters.size());

        // Type parameter reference (e.g., Z from a PCT function) — can't resolve properties
        if (ownerType == null)
        {
            context.addError(new CompilationError(
                    "Can't resolve property '" + functionName + "' on unresolved type parameter '"
                            + _GenericType.print(receiver._genericType()) + "'",
                    expr._sourceInformation()));
            // Preserve resolved receiver in the returned $expr so downstream
            // passes / validation see the receiver's resolved genericType.
            // Mirrors the corresponding error-path fix in
            // pure/specification/compiler/code/compiler-pure/.../dotApplicationResolver.pure (the Pure
            // compiler), which also writes processParameters into $dot here.
            return withParameters(expr, withLambdaArgumentsResolved(processParameters, null, receiver, model, context));
        }

        Function found = lookupFunction(functionName, processParameters, receiver, ownerType, expr, model, context);
        processParameters = withLambdaArgumentsResolved(processParameters, found, receiver, model, context);
        Function result = found;
        if (result == null)
        {
            // Preserve resolved receiver — see comment above. Without this,
            // the unresolved $expr keeps the parser-default (NotSet)
            // genericType on $v in the AST, and any post-resolution validation
            // (or PDB write) reports "Can't find property X in class 'NotSet'"
            // instead of the real receiver type.
            return withParameters(expr, processParameters);
        }

        // Resolve return type and multiplicity; for qualified properties, apply class type bindings
        GenericType resolvedGT;
        Multiplicity resolvedMul;
        if (result instanceof QualifiedProperty qp)
        {
            resolvedGT = qp._genericType();
            resolvedMul = qp._multiplicity();
            if (_GenericType.type(receiver._genericType()) instanceof platform.pure.metamodel.type.Class ownerClass)
            {
                ParametersBinding bindings = _Class.buildBindingsFromGenericType(ownerClass, receiver._genericType());
                if (!bindings.typeBindings().isEmpty() || !bindings.multiplicityBindings().isEmpty())
                {
                    resolvedGT = _Variance.makeAsConcreteAsPossible(resolvedGT, bindings, _Variance.Position.GIVES, model);
                    resolvedMul = _Variance.makeAsConcreteAsPossible(resolvedMul, bindings, _Variance.Position.GIVES, model);
                }
            }
        }
        else if (result instanceof AbstractProperty ap)
        {
            resolvedGT = ap._genericType();
            resolvedMul = ap._multiplicity();
        }
        else
        {
            resolvedGT = ((Column) result)._genericType();
            resolvedMul = ((Column) result)._multiplicity();
        }

        Multiplicity receiverMul = receiver._multiplicity();
        // A bound is null when there is none: [1..*] has no upper bound, a multiplicity parameter neither.
        if (receiverMul != null && !(receiverMul instanceof CompilerNotSetMultiplicity)
                && Long.valueOf(1).equals(_Multiplicity.lowerBound(receiverMul))
                && Long.valueOf(1).equals(_Multiplicity.upperBound(receiverMul)))
        {
            // Normal case: [1] receiver, direct access.
            // Function-reference recording is deferred to the post-compile AST
            // walk in {@link FunctionRefExtractor}.
            context.debug("  direct access [1]");
            return  ((DotApplicationImpl) expr._copy())
                                        ._parametersValues(processParameters)
                                        ._func(result)
                                        ._genericType(resolvedGT)
                                        ._multiplicity(resolvedMul);
        }
        else
        {
            context.debug("  AUTOMAP: receiverMul=%s", lazy(() -> _Multiplicity.print(receiverMul)));
            return buildAutomap(expr, receiver, functionName, processParameters, model, context);
        }
    }

    /**
     * Resolve a parent-reference step. Counts the total parent depth by
     * walking the {@code DotApplication(functionName="~", ...)} chain down
     * to the base {@code VariableExpression(name="~")}, looks up the
     * enclosing construction's GenericType at that depth on the compiler's
     * construction-type stack, and stamps the typed copy. Multiplicity is
     * always {@code [1]} — a parent reference yields a single value.
     */
    private static ValueSpecification resolveParentReferenceStep(
            DotApplication expr,
            MutableList<ValueSpecification> processParameters,
            MetadataAccess model,
            CompilationContext context)
    {
        int depth = countParentReferenceDepth(expr);
        // Mid-chain `~`: chain doesn't bottom out at VariableExpression(name="~").
        // E.g., `~.foo.~` — the inner `~` has a property receiver. Disallow:
        // `~` can only appear at the START of a chain (followed by more `.~`
        // or property/QP steps), never after a property step.
        if (depth < 0)
        {
            context.addError(new CompilationError(
                    "Parent reference '~' must appear at the start of a chain; "
                            + "mid-chain `~` (e.g. `~.foo.~`) is not supported.",
                    expr._sourceInformation()));
            return withParameters(expr, processParameters);
        }
        GenericType ctorGT = context.compilerContextExtensions(PureLanguageCompilerContext.class).lookupParentReference(depth - 1);
        return ((DotApplicationImpl) expr._copy())
                ._parametersValues(processParameters)
                ._genericType(_GenericType.asInferred(ctorGT, model))
                ._multiplicity((Multiplicity) model.getElement("platform::pure::metamodel::multiplicity::InferredPureOne"));
    }

    /**
     * Total parent depth of a parent-reference {@code DotApplication("~", …)}
     * chain. Walks the chain through every {@code DotApplication("~", …)}
     * level and adds one for the base {@code VariableExpression(name="~")}.
     * Returns {@code -1} when the chain does not bottom out at
     * {@code VariableExpression(name="~")} — i.e. when a `~` step appears
     * mid-chain after a property/QP step (`~.foo.~`).
     */
    private static int countParentReferenceDepth(DotApplication root)
    {
        int depth = 1; // this DotApplication is one parent step
        ValueSpecification next = root._parametersValues().getFirst();
        while (next instanceof DotApplication d && "~".equals(d._functionName()))
        {
            depth++;
            next = d._parametersValues().getFirst();
        }
        if (next instanceof VariableExpression v && "~".equals(v._name()))
        {
            return depth + 1;
        }
        return -1;
    }

    /**
     * Look up the function/property/column for {@code functionName} on
     * the receiver's type. Returns {@code null} and records an error if not found.
     */
    private static Function lookupFunction(
            String functionName,
            MutableList<ValueSpecification> processParameters,
            ValueSpecification receiver,
            Type ownerType,
            FunctionExpression expr,
            MetadataAccess model,
            CompilationContext context)
    {
        int paramCount = processParameters.size();
        // Enum value property on a specific Enumeration instance
        if (receiver instanceof AtomicValue av && av._value() instanceof Enumeration enumeration)
        {
            Property matchedProp = _Class.findProperty(enumeration, functionName, model);
            if (matchedProp != null)
            {
                context.debug("  enum property found: %s", matchedProp._name());
                return matchedProp;
            }
            context.addError(new CompilationError(
                    "Can't find enum value '" + functionName + "' in enumeration '" + _PackageableElement.path(enumeration) + "'",
                    expr._sourceInformation()));
            return null;
        }

        // Property/qualified-property access on a PropertyOwner (Class, Association, etc.)
        if (ownerType instanceof platform.pure.metamodel.SimplePropertyOwner po)
        {
            // Simple property: only match when no additional params (just the receiver)
            if (paramCount == 1)
            {
                // An enum value's properties are Enum's: the enumeration's own are its values (E.v, above)
                Property matchedProp = ownerType instanceof Enumeration enumeration
                        ? _Class.findInheritedProperty(enumeration, functionName, model)
                        : _Class.findProperty(po, functionName, model);
                if (matchedProp != null)
                {
                    Function resolved = _Property.resolveProperty(matchedProp, receiver._genericType(), model);
                    context.debug("  property found: %s -> %s", matchedProp._name(), lazy(() -> CompilationContext.debugFunc(resolved)));
                    return resolved;
                }
            }
            if (po instanceof platform.pure.metamodel.type.Class cls)
            {
                // Find all QPs by name, then filter by arity and argument compatibility
                MutableList<QualifiedProperty> allQPs = _Class.findQualifiedProperties(cls, functionName, model);
                ParametersBinding classBindings = _Class.buildBindingsFromGenericType(cls, receiver._genericType());
                
                MutableList<QualifiedProperty> accepting = allQPs.select(qp -> 
                {
                    if (qp._parameters().size() != paramCount)
                    {
                        return false;
                    }
                    for (int i = 1; i < paramCount; i++)
                    {
                        GenericType argGT = processParameters.get(i)._genericType();
                        Multiplicity argMul = processParameters.get(i)._multiplicity();
                        if (argGT == null || argMul == null)
                        {
                            continue;
                        }
                        GenericType paramGT = _Variance.makeAsConcreteAsPossible(qp._parameters().get(i)._genericType(), classBindings, _Variance.Position.TAKES, model);
                        Multiplicity paramMul = _Variance.makeAsConcreteAsPossible(qp._parameters().get(i)._multiplicity(), classBindings, _Variance.Position.TAKES, model);
                        
                        if (!_GenericType.isCompatible(paramGT, argGT, context.compilerContextExtensions(PureLanguageCompilerContext.class).inScopeParamKeys(), model) || !_Multiplicity.subsumes(paramMul, argMul, context.compilerContextExtensions(PureLanguageCompilerContext.class).inScopeParamKeys()))
                        {
                            return false;
                        }
                    }
                    return true;
                });
                // Of the ones accepting the arguments, the most specific: each of its parameters is one the
                // parameter of every other at that position accepts. None being so, all are kept.
                MutableList<QualifiedProperty> narrowest = accepting.select(qp -> accepting.allSatisfy(other ->
                {
                    for (int i = 1; i < paramCount; i++)
                    {
                        GenericType otherGT = _Variance.makeAsConcreteAsPossible(other._parameters().get(i)._genericType(), classBindings, _Variance.Position.TAKES, model);
                        GenericType qpGT = _Variance.makeAsConcreteAsPossible(qp._parameters().get(i)._genericType(), classBindings, _Variance.Position.TAKES, model);
                        Multiplicity otherMul = _Variance.makeAsConcreteAsPossible(other._parameters().get(i)._multiplicity(), classBindings, _Variance.Position.TAKES, model);
                        Multiplicity qpMul = _Variance.makeAsConcreteAsPossible(qp._parameters().get(i)._multiplicity(), classBindings, _Variance.Position.TAKES, model);
                        if (!_GenericType.isCompatible(otherGT, qpGT, context.compilerContextExtensions(PureLanguageCompilerContext.class).inScopeParamKeys(), model) || !_Multiplicity.subsumes(otherMul, qpMul, context.compilerContextExtensions(PureLanguageCompilerContext.class).inScopeParamKeys()))
                        {
                            return false;
                        }
                    }
                    return true;
                }));
                MutableList<QualifiedProperty> matched = narrowest.isEmpty() ? accepting : narrowest;

                if (matched.size() == 1)
                {
                    context.debug("  qualified property found: %s (arity %d)", matched.getFirst()._name(), paramCount);
                    return matched.getFirst();
                }
                else if (matched.size() > 1)
                {
                    // Check if the first match overrides all other matches.
                    // Because findQualifiedProperties returns bottom-up, if the overriding property 
                    // matches the arguments, it appears first. We verify it truly overrides to avoid masking true ambiguities.
                    QualifiedProperty mostSpecific = matched.getFirst();
                    boolean allOverridden = true;
                    for (int j = 1; j < matched.size(); j++)
                    {
                        QualifiedProperty other = matched.get(j);
                        for (int i = 1; i < paramCount; i++)
                        {
                            GenericType msParamGT = _Variance.makeAsConcreteAsPossible(mostSpecific._parameters().get(i)._genericType(), classBindings, _Variance.Position.TAKES, model);
                            GenericType otherParamGT = _Variance.makeAsConcreteAsPossible(other._parameters().get(i)._genericType(), classBindings, _Variance.Position.TAKES, model);
                            String msPrint = msParamGT != null ? _GenericType.print(msParamGT) : "";
                            String otherPrint = otherParamGT != null ? _GenericType.print(otherParamGT) : "";
                            if (!msPrint.equals(otherPrint))
                            {
                                allOverridden = false;
                                break;
                            }
                        }
                        if (allOverridden)
                        {
                            GenericType msReturnGT = _GenericType.makeAsConcreteAsPossible(mostSpecific._genericType(), classBindings, model);
                            GenericType otherReturnGT = _GenericType.makeAsConcreteAsPossible(other._genericType(), classBindings, model);
                            Multiplicity msReturnMul = _Multiplicity.makeAsConcreteAsPossible(mostSpecific._multiplicity(), classBindings);
                            Multiplicity otherReturnMul = _Multiplicity.makeAsConcreteAsPossible(other._multiplicity(), classBindings);

                            if (msReturnGT != null && otherReturnGT != null && !_GenericType.isCompatible(otherReturnGT, msReturnGT, context.compilerContextExtensions(PureLanguageCompilerContext.class).inScopeParamKeys(), model))
                            {
                                allOverridden = false;
                            }
                            if (msReturnMul != null && otherReturnMul != null && !_Multiplicity.subsumes(otherReturnMul, msReturnMul, context.compilerContextExtensions(PureLanguageCompilerContext.class).inScopeParamKeys()))
                            {
                                allOverridden = false;
                            }
                        }
                        if (!allOverridden)
                        {
                            break;
                        }
                    }
                    
                    if (allOverridden)
                    {
                        return mostSpecific;
                    }
                    
                    // Multiple QPs match and they aren't simple overrides — ambiguous
                    context.addError(new CompilationError(
                            "Ambiguous qualified property '" + functionName + "' with " + (paramCount - 1) + " parameter(s) in class '" + _GenericType.print(receiver._genericType()) + "'",
                            expr._sourceInformation()));
                    return null;
                }
                else if (allQPs.notEmpty())
                {
                    // QPs exist but none match by arity/arguments
                    String available = allQPs.collect(qp -> functionName + "(" + (qp._parameters().size() - 1) + " params)").makeString(", ");
                    context.addError(new CompilationError(
                            "No qualified property '" + functionName + "' with " + (paramCount - 1) + " parameter(s) found matching argument types in class '" + _GenericType.print(receiver._genericType()) + "'. Available: " + available,
                            expr._sourceInformation()));
                    return null;
                }
            }
            context.addError(new CompilationError(
                    "Can't find property '" + functionName + "' " + (ownerType instanceof Enumeration ? "on type" : "in class") + " '" + _GenericType.print(receiver._genericType()) + "'",
                    expr._sourceInformation()));
            return null;
        }

        // Column access on a RelationType
        if (ownerType instanceof platform.pure.metamodel.relation.RelationType relationType)
        {
            Function col = relationType._columns().detect(c -> functionName.equals(c._name()));
            context.debug("  column lookup: %s %s", functionName, col != null ? "found" : "NOT FOUND");
            if (col != null)
            {
                return col;
            }
            context.addError(new CompilationError(
                    "Can't find column '" + functionName + "' in relation type '" + _GenericType.print(receiver._genericType()) + "'",
                    expr._sourceInformation()));
            return null;
        }

        return null;
    }

    /**
     * Build an automap: transform {@code receiver.name} into
     * {@code map(receiver, {v:T[1] | $v.name})} when receiver
     * multiplicity is not [1].
     * <p>
     * Creates a new {@code FunctionApplicationImpl} for the {@code map} call,
     * wrapping the DotApplication inside a lambda body. The new expression
     * replaces the DotApplication in the parent's expression tree.
     *
     * @return a new, fully resolved {@code FunctionApplicationImpl}
     */
    private static FunctionExpression buildAutomap(
            FunctionExpression expr,
            ValueSpecification receiver,
            String accessName,
            MutableList<ValueSpecification> processParameters,
            MetadataAccess model,
            CompilationContext context)
    {
        Multiplicity pureOne = (Multiplicity) model.getElement("platform::pure::metamodel::multiplicity::PureOne");

        // Build lambda param: v_automap:ReceiverElementType[1]
        VariableExpression lambdaParam = _VariableExpression.newVariableExpression(model)
                ._name("v_automap")
                ._genericType(receiver._genericType())
                ._multiplicity(pureOne);

        // Build lambda body: $v_automap.name (an unresolved DotApplication)
        // For qualified properties, includes additional parameters (e.g., $v_automap.name('ok3'))
        VariableExpression varRef = _VariableExpression.newVariableExpression(model)
                ._name("v_automap");

        MutableList<ValueSpecification> dotBodyParams = Lists.mutable.with(varRef);
        dotBodyParams.addAll(processParameters.subList(1, processParameters.size()));

        platform.pure.metamodel.valuespecification.DotApplicationImpl dotBody =
                new platform.pure.metamodel.valuespecification.DotApplicationImpl(model);
        dotBody._functionName(accessName);
        dotBody._parametersValues(dotBodyParams);
        dotBody._sourceInformation(expr._sourceInformation());

        // Build the lambda (no genericType — Phase 2 will resolve it)
        platform.pure.metamodel.function.LambdaFunctionImpl lambda = new platform.pure.metamodel.function.LambdaFunctionImpl();
        lambda._classifierGenericType(_GenericType.buildUserDefinedGenericType((platform.pure.metamodel.type.Type) model.getElement("platform::pure::metamodel::function::LambdaFunction"), model));
        lambda._parameters(Lists.mutable.with(lambdaParam));
        lambda._expressionSequence(Lists.mutable.with(dotBody));

        // Wrap in an AtomicValue (no genericType — treated as unresolved lambda)
        platform.pure.metamodel.valuespecification.AtomicValueImpl lambdaAV =
                new platform.pure.metamodel.valuespecification.AtomicValueImpl(model);
        lambdaAV._value(lambda);
        lambdaAV._multiplicity(pureOne);

        // Create a new FunctionApplication for 'map' wrapping the DotApplication
        platform.pure.metamodel.valuespecification.FunctionInvocationImpl mapExpr =
                new platform.pure.metamodel.valuespecification.FunctionInvocationImpl(model);
        mapExpr._functionName("map");
        mapExpr._parametersValues(Lists.mutable.with(receiver, lambdaAV));
        mapExpr._sourceInformation(expr._sourceInformation());

        // Resolve the map function through the standard path
        context.debug("  automap: resolving map() expression");
        context.debugDepthInc();
        ValueSpecification resolved = ValueSpecificationResolver.resolve(mapExpr, model, context);
        context.debugDepthDec();
        context.debug("  automap: map() resolved gt=%s mul=%s",
                lazy(() -> _GenericType.print(resolved._genericType())), lazy(() -> _Multiplicity.print(resolved._multiplicity())));

        if (!(resolved instanceof FunctionExpression fe) || fe._func() == null)
        {
            context.addError(new CompilationError(
                    "Can't resolve automap for property '" + accessName + "' on '"
                            + _GenericType.print(receiver._genericType()) + _Multiplicity.print(receiver._multiplicity()) + "'",
                    expr._sourceInformation()));
        }

        return (FunctionExpression) resolved;
    }

    /** Whether a chain {@code ~.~} goes further than the constructions around it: reported for the whole chain, not at each step. */
    private static boolean isOutOfBounds(DotApplication expr, CompilationContext context)
    {
        PureLanguageCompilerContext plctx = context.compilerContextExtensions(PureLanguageCompilerContext.class);
        int depth = countParentReferenceDepth(expr);
        if (depth < 0 || plctx.lookupParentReference(depth - 1) != null)
        {
            return false;
        }
        context.addError(new CompilationError(
                "Parent reference '~" + ".~".repeat(depth - 1) + "' is out of bounds: only "
                        + plctx.constructionDepth()
                        + " enclosing `^X(...)` construction(s) are visible here.",
                expr._sourceInformation()));
        return true;
    }

    private static boolean isUntypedLambda(ValueSpecification vs)
    {
        return vs instanceof platform.pure.metamodel.valuespecification.AtomicValue av
                && av._value() instanceof platform.pure.metamodel.function.LambdaFunction lambda
                && lambda._parameters().anySatisfy(p -> p._genericType() == null || !_GenericType.isConcrete(p._genericType()));
    }

    /**
     * The arguments with their untyped lambdas resolved: for a qualified property, each lambda's parameters
     * typed from the property's parameter (the receiver's class bindings applied); otherwise as they are.
     */
    private static MutableList<ValueSpecification> withLambdaArgumentsResolved(
            MutableList<ValueSpecification> parameters,
            Function found,
            ValueSpecification receiver,
            MetadataAccess model,
            CompilationContext context)
    {
        // Nothing was found, which is reported: nothing can give them a type
        if (found == null)
        {
            return parameters;
        }
        ParametersBinding bindings = found instanceof QualifiedProperty && receiver != null && _GenericType.type(receiver._genericType()) instanceof platform.pure.metamodel.type.Class ownerClass
                ? _Class.buildBindingsFromGenericType(ownerClass, receiver._genericType())
                : null;
        return parameters.collectWithIndex((p, i) ->
        {
            if (!isUntypedLambda(p))
            {
                return p;
            }
            if (found instanceof QualifiedProperty qp && i < qp._parameters().size() && bindings != null)
            {
                platform.pure.metamodel.valuespecification.AtomicValue av = (platform.pure.metamodel.valuespecification.AtomicValue) p;
                platform.pure.metamodel.function.LambdaFunction typed = FunctionApplicationResolver.setMissingLambdaParameterInformation(
                        (platform.pure.metamodel.function.LambdaFunction) av._value(), qp._parameters().get(i)._genericType(), bindings, model);
                return ValueSpecificationResolver.resolve(((platform.pure.metamodel.valuespecification.AtomicValue) av._copy())._value(typed), model, context);
            }
            return ValueSpecificationResolver.resolve(p, model, context);
        });
    }
}
