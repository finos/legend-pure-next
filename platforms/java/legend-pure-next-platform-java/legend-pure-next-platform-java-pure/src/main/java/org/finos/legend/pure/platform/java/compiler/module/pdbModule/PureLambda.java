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
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * A Pure lambda on the Java platform: callable like a Java lambda, and its own
 * metadata. Code that translates or reflects on a function value (the PCT
 * adapter, `openVariableValues`, `expressionSequence`) needs the AST, which a
 * bare Java lambda has none of.
 *
 * <p>The lambda is addressed by the function it was translated from and its
 * index in that function's lambdas — the translator and this class read that
 * order from the same Pure walk (`lambdasInFunction`), so they agree.</p>
 */
public final class PureLambda
{
    private static final String LAMBDAS_IN_FUNCTION =
            "platform::extensions::language::java::translation::lambdasInFunction_String_1__LambdaFunction_MANY_";

    /**
     * Resolved once: `of` and `ofElement` run on every Pure lambda VALUE creation,
     * and a `Class.forName` per call dominated the profile (~60% of CPU on the
     * PDB golden corpus). Whether the platform types are on the class path cannot
     * change within a JVM, so the answer — including "absent" — is cached.
     */
    private static final Class<?> LAMBDA_FUNCTION = lambdaFunctionOrNull();

    private static Class<?> lambdaFunctionOrNull()
    {
        try
        {
            return Class.forName("org.finos.legend.pure.m3.platform.pure.metamodel.function.LambdaFunction");
        }
        catch (ClassNotFoundException e)
        {
            // No platform types: a value stays a plain Java lambda.
            return null;
        }
    }

    /** What a function of more than one parameter is called through, one for each arity {@code eval} has. */
    private static final List<Class<?>> BY_ARITY = List.of(BiFunction.class,
            org.finos.legend.pure.platform.java.runtime.PureFunction3.class,
            org.finos.legend.pure.platform.java.runtime.PureFunction4.class,
            org.finos.legend.pure.platform.java.runtime.PureFunction5.class,
            org.finos.legend.pure.platform.java.runtime.PureFunction6.class,
            org.finos.legend.pure.platform.java.runtime.PureFunction7.class);

    private PureLambda()
    {
    }

    private static Class<?> byArity(Object callable)
    {
        for (Class<?> type : BY_ARITY)
        {
            if (type.isInstance(callable))
            {
                return type;
            }
        }
        return Function.class;
    }

    /** `callable` as a value that is also the lambda's metadata. */
    public static Object of(Object callable, String owner, long index)
    {
        return of(callable, owner, index, java.util.Collections.emptyMap());
    }

    /** The same, with the values the lambda captured (see `openVariableValues`). */
    public static Object of(Object callable, String owner, long index, java.util.Map<?, ?> captures)
    {
        Class<?> lambdaFunction = LAMBDA_FUNCTION;
        if (lambdaFunction == null)
        {
            // No platform types: the value stays a plain Java lambda.
            return callable;
        }
        // Supplier as well as the arity's interface, so a value can be called
        // however the caller expects. Function and BiFunction cannot both be
        // implemented (their andThen methods clash), so the arity picks one.
        Class<?> byArity = byArity(callable);
        Class<?>[] interfaces = new Class<?>[]{lambdaFunction, Supplier.class, byArity};
        return Proxy.newProxyInstance(PureLambda.class.getClassLoader(), interfaces, new Handler(callable, owner, index, captures));
    }

    /**
     * A FUNCTION REFERENCE — `someFunction_Integer_1__String_1_` used as a
     * value. It is callable like any lambda, and it IS the element it names:
     * `assertIs(someFunction, pathToElement('...'))` holds because both sides
     * answer with the same metadata element.
     */
    public static Object ofElement(Object callable, String elementPath)
    {
        Class<?> lambdaFunction = LAMBDA_FUNCTION;
        if (lambdaFunction == null)
        {
            return callable;
        }
        Class<?> byArity = byArity(callable);
        Class<?>[] interfaces = elementInterfaces(elementPath, lambdaFunction, byArity);
        return Proxy.newProxyInstance(PureLambda.class.getClassLoader(), interfaces,
                new Handler(callable, elementPath, -1, java.util.Collections.emptyMap()));
    }

    /**
     * {@code function} called another way: what {@code shape} makes of it, a value which is still {@code function}
     * for whoever reads its metadata. The translator passes a function so where the multiplicities of the
     * parameter's type are not those of the function's own.
     */
    public static Object shaped(Function<Object, Object> shape, Object function)
    {
        Object callable = shape.apply(function);
        if (function instanceof PureLambdaValue)
        {
            PureLambdaValue lambda = (PureLambdaValue) function;
            return of(callable, lambda._owner(), lambda._index(), lambda._captures());
        }
        if (function != null && Proxy.isProxyClass(function.getClass()) && Proxy.getInvocationHandler(function) instanceof Handler)
        {
            Handler handler = (Handler) Proxy.getInvocationHandler(function);
            return Proxy.newProxyInstance(PureLambda.class.getClassLoader(), function.getClass().getInterfaces(),
                    new Handler(callable, handler.owner, handler.index, handler.captures, handler.ast));
        }
        if (function instanceof PureObject)
        {
            // A property or a column: its own metadata.
            LinkedHashSet<Class<?>> interfaces = new LinkedHashSet<>();
            for (Class<?> type = function.getClass(); type != null; type = type.getSuperclass())
            {
                interfaces.addAll(java.util.Arrays.asList(type.getInterfaces()));
            }
            interfaces.add(Supplier.class);
            interfaces.add(byArity(callable));
            return Proxy.newProxyInstance(PureLambda.class.getClassLoader(), interfaces.toArray(new Class<?>[0]),
                    new Handler(callable, ((PureObject) function)._purePath(), 0, java.util.Collections.emptyMap(), function));
        }
        return callable;
    }

    private static final java.util.Map<String, Class<?>[]> ELEMENT_INTERFACES =
            new java.util.concurrent.ConcurrentHashMap<>();

    /**
     * The interfaces a function REFERENCE must answer to. `add_Integer_1__...`
     * used as a value IS a UserDefinedFunction, not a lambda, so code taking a
     * `UserDefinedFunction`/`PackageableFunction` casts to it — advertising
     * LambdaFunction made every such cast fail with "$Proxy1 cannot be cast to
     * PackageableFunction".
     *
     * <p>The element's own interfaces REPLACE LambdaFunction rather than joining
     * it: both declare fluent setters such as {@code _sourceInformation_add}
     * returning their own type, and a proxy cannot implement two methods with the
     * same signature and incompatible return types. A lambda inside a function
     * still goes through {@link #of}, which keeps LambdaFunction.</p>
     */
    private static Class<?>[] elementInterfaces(String elementPath, Class<?> lambdaFunction, Class<?> byArity)
    {
        Class<?>[] fallback = new Class<?>[]{lambdaFunction, Supplier.class, byArity};
        if (elementPath == null || elementPath.isEmpty())
        {
            return fallback;
        }
        return ELEMENT_INTERFACES.computeIfAbsent(elementPath + '\u0000' + byArity.getName(), key ->
        {
            try
            {
                Object element = Metadata.lenientElement(elementPath);
                Class<?>[] own = element == null ? new Class<?>[0] : element.getClass().getInterfaces();
                if (own.length == 0)
                {
                    return fallback;
                }
                LinkedHashSet<Class<?>> all = new LinkedHashSet<>(java.util.Arrays.asList(own));
                all.add(Supplier.class);
                all.add(byArity);
                Class<?>[] interfaces = all.toArray(new Class<?>[0]);
                // Reject an impossible combination here rather than at every use.
                Proxy.getProxyClass(PureLambda.class.getClassLoader(), interfaces);
                return interfaces;
            }
            catch (RuntimeException | LinkageError e)
            {
                return fallback;
            }
        });
    }

    /** The element a function reference stands for, or null for anything else. */
    public static Object elementOf(Object value)
    {
        if (value != null && Proxy.isProxyClass(value.getClass()) && Proxy.getInvocationHandler(value) instanceof Handler)
        {
            Handler handler = (Handler) Proxy.getInvocationHandler(value);
            if (handler.isElement())
            {
                return handler.element();
            }
        }
        return null;
    }

    /** True when `value` is a lambda this class wrapped. */
    static boolean isPureLambda(Object value)
    {
        return value instanceof PureLambdaValue || value != null && Proxy.isProxyClass(value.getClass()) && Proxy.getInvocationHandler(value) instanceof Handler;
    }

    /** What `lambda` captured, when it is one of ours; nothing otherwise. */
    static java.util.Map<?, ?> capturesOf(Object lambda)
    {
        if (lambda instanceof PureLambdaValue)
        {
            return ((PureLambdaValue) lambda)._captures();
        }
        if (Proxy.isProxyClass(lambda.getClass()) && Proxy.getInvocationHandler(lambda) instanceof Handler)
        {
            return ((Handler) Proxy.getInvocationHandler(lambda)).captures();
        }
        java.util.Map<?, ?> copied = CAPTURED_BY_COPIES.get(lambda);
        return copied == null ? java.util.Collections.emptyMap() : copied;
    }

    /** What the copies of lambdas captured: a copy is the lambda's definition, whose class has no place for it. */
    private static final java.util.Map<Object, java.util.Map<?, ?>> CAPTURED_BY_COPIES = java.util.Collections.synchronizedMap(new java.util.WeakHashMap<>());

    /** {@code copy}, a copy of a lambda which captured these. */
    static Object capturing(Object copy, java.util.Map<?, ?> captures)
    {
        if (!captures.isEmpty())
        {
            CAPTURED_BY_COPIES.put(copy, captures);
        }
        return copy;
    }

    private static final class Handler implements InvocationHandler
    {
        private final Object callable;
        private final String owner;
        private final long index;
        private final java.util.Map<?, ?> captures;
        private Object ast;

        Handler(Object callable, String owner, long index, java.util.Map<?, ?> captures)
        {
            this(callable, owner, index, captures, null);
        }

        /** {@code ast}: the metadata, when it is known already. */
        Handler(Object callable, String owner, long index, java.util.Map<?, ?> captures, Object ast)
        {
            this.ast = ast;
            this.callable = callable;
            this.owner = owner;
            this.index = index;
            this.captures = captures;
        }

        java.util.Map<?, ?> captures()
        {
            return captures;
        }

        /** A function reference names an element rather than a lambda inside one. */
        boolean isElement()
        {
            return index < 0;
        }

        Object element()
        {
            return Metadata.lenientElement(owner);
        }

        @Override
        public Object invoke(Object proxy, Method method, Object[] args) throws Throwable
        {
            String name = method.getName();
            Object[] arguments = args == null ? new Object[0] : args;
            if (name.equals("get") || name.equals("apply"))
            {
                return Metadata.invoke(callable, Lists.fixedSize.of(arguments));
            }
            if (name.equals("_purePath"))
            {
                return ast instanceof PureObject && !LAMBDA_FUNCTION.isInstance(ast) && !isElement() ? ((PureObject) ast)._purePath() : "platform::pure::metamodel::function::LambdaFunction";
            }
            if (name.equals("equals") && arguments.length == 1)
            {
                return proxy == arguments[0];
            }
            if (name.equals("hashCode"))
            {
                return System.identityHashCode(proxy);
            }
            if (name.equals("toString"))
            {
                return isElement() ? owner : owner + "$lambda/" + index;
            }
            return name.equals("_copy") ? capturing(onAst(method, arguments), captures) : onAst(method, arguments);
        }

        /** Every other call is the lambda's metadata answering for itself. */
        private Object onAst(Method method, Object[] arguments) throws Throwable
        {
            Object lambda = ast();
            try
            {
                return lambda.getClass().getMethod(method.getName(), method.getParameterTypes()).invoke(lambda, arguments);
            }
            catch (NoSuchMethodException e)
            {
                throw new UnsupportedOperationException("A lambda value has no " + method.getName() + "()");
            }
            catch (InvocationTargetException e)
            {
                throw e.getCause() == null ? e : e.getCause();
            }
        }

        private Object ast()
        {
            if (ast == null && isElement())
            {
                ast = Metadata.element(owner);
            }
            if (ast == null)
            {
                ast = astOf(owner, index);
            }
            return ast;
        }
    }

    /** The metadata of the lambda written at {@code index} among the lambdas of the function {@code owner}. */
    static Object astOf(String owner, long index)
    {
        try
        {
            List<?> lambdas = (List<?>) org.finos.legend.pure.platform.java.execution.Execute.invoke(LAMBDAS_IN_FUNCTION, owner);
            if (index >= lambdas.size())
            {
                throw new IllegalStateException("No lambda " + index + " in " + owner + " (it has " + lambdas.size() + ")");
            }
            return lambdas.get((int) index);
        }
        catch (RuntimeException e)
        {
            throw e;
        }
        catch (Exception e)
        {
            throw new RuntimeException("Cannot read the metadata of " + owner + "$lambda/" + index + ": " + e.getMessage(), e);
        }
    }
}
