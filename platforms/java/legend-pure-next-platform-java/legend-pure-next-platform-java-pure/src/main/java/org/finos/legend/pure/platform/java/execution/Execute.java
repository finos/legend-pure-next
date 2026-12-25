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

package org.finos.legend.pure.platform.java.execution;

import org.eclipse.collections.api.factory.Lists;
import org.finos.legend.pure.platform.java.compiler.module.pdbModule.Metadata;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.Set;

/**
 * Calls a translated Pure function: the function's own class when the platform has one, else
 * translating and compiling it first.
 *
 * <p>Everything that runs Pure here goes through {@link #call} — parsing, compiling, and an
 * extension's compiled passes alike — which is why it belongs to the engine.</p>
 *
 * <p>The COMMAND LINE is not here: {@code main} lives in the CLI module
 * ({@code org.finos.legend.pure.platform.java.cli.PureJava}), because it installs the languages and
 * the engine must not name one. Dependencies run from an extension to the engine, never back.</p>
 */
public final class Execute
{
    /** The translator's Java reserved words (safeJavaName): package segments among them end with `_`. */
    private static final Set<String> RESERVED = Set.of(
            "abstract", "assert", "boolean", "break", "byte", "case", "catch", "char", "class", "const",
            "continue", "default", "do", "double", "else", "enum", "extends", "final", "finally", "float",
            "for", "goto", "if", "implements", "import", "instanceof", "int", "interface", "long", "native",
            "new", "package", "private", "protected", "public", "return", "short", "static", "strictfp",
            "super", "switch", "synchronized", "this", "throw", "throws", "transient", "try", "void",
            "volatile", "while");

    private Execute()
    {
    }


    /**
     * Calls the function at `path`: its class when the platform has one, else
     * the platform translates and compiles it first (a test, say).
     */
    public static Object call(String path, Object... args) throws Exception
    {
        // One execution: what `memoize` remembers lasts until the outermost call ends.
        org.finos.legend.pure.platform.java.runtime.PureMemo.beginExecution();
        try
        {
            return invoke(path, args);
        }
        catch (ClassNotFoundException e)
        {
            return Metadata.translateAndInvoke(path, Lists.fixedSize.of(args));
        }
        finally
        {
            org.finos.legend.pure.platform.java.runtime.PureMemo.endExecution();
        }
    }

    /** Calls the translated function at `path` (element path with signature) with `args`. */
    public static Object invoke(String path, Object... args) throws Exception
    {
        String[] target = target(path, null);
        Method execute = generated(Class.forName(target[0]), target[1], args.length);
        // What the host passes in as a collection becomes the collection translated code expects.
        args = org.finos.legend.pure.platform.java.runtime.PureValues.entering(args);
        try
        {
            return execute.invoke(null, execute.isVarArgs() ? new Object[]{args} : args);
        }
        catch (IllegalArgumentException e)
        {
            throw new RuntimeException("Cannot call " + JavaSource.describe(execute, Lists.fixedSize.of(args)), e);
        }
        catch (InvocationTargetException e)
        {
            Throwable cause = e.getCause();
            if (cause instanceof Exception)
            {
                throw (Exception) cause;
            }
            // An Error travels too. Every assert coder throws AssertionError, and
            // flattening one into the InvocationTargetException — whose own message
            // is null — made Metadata.invoke report `Cannot call <path>: null` in
            // place of the assertion's diff, hiding the real failure of every
            // assertError-based test on this platform.
            if (cause instanceof Error)
            {
                throw (Error) cause;
            }
            throw e;
        }
    }

    /** The Java class of a function: its signature name in the platform package mirroring its Pure package. */
    public static String className(String path)
    {
        String[] segments = path.split("::");
        StringBuilder name = new StringBuilder("org.finos.legend.pure.m3");
        for (int i = 0; i < segments.length - 1; i++)
        {
            name.append('.').append(RESERVED.contains(segments[i]) ? segments[i] + "_" : segments[i]);
        }
        return name.append('.').append(segments[segments.length - 1].replace('~', '_')).toString();
    }

    /** The class and the method of each function already asked for, by path. */
    private static final java.util.concurrent.ConcurrentHashMap<String, String[]> TARGETS = new java.util.concurrent.ConcurrentHashMap<>();

    /** Where the translator says a function is (`translation::javaTargetOf`, `javaTarget`): found by name, once. */
    private static final String TARGETS_CLASS = "org.finos.legend.pure.m3.platform.extensions.language.java.translation._translatePackageToJava";

    /**
     * The class and the method a function is generated as. A function written in a file is a method of the class
     * of that file, and which is the translator's business: for a function generated ahead it left a
     * {@code <signature>.target} resource saying so, read without any metadata (a program need not have loaded
     * the module the function is from). A function with no file (a native) is a class of its own, named after its
     * signature, with {@code execute}. One translated at run time is asked of the translator ({@code function} is
     * the function itself when the metadata does not hold it, else null).
     */
    public static String[] target(String path, Object function)
    {
        String[] known = TARGETS.get(path);
        if (known != null)
        {
            return known;
        }
        String ownClass = className(path);
        String said = generatedTarget(ownClass);
        if (said == null && !exists(ownClass))
        {
            said = askTranslator(path, function);
        }
        int at = said == null ? -1 : said.indexOf('#');
        String[] target = at < 0 ? new String[]{ownClass, "execute"} : new String[]{said.substring(0, at), said.substring(at + 1)};
        TARGETS.put(path, target);
        return target;
    }

    /** What the `.target` resource of a function generated ahead says, or null when it has none. */
    private static String generatedTarget(String ownClass)
    {
        try (java.io.InputStream in = Execute.class.getResourceAsStream('/' + ownClass.replace('.', '/') + ".target"))
        {
            return in == null ? null : new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8).trim();
        }
        catch (java.io.IOException e)
        {
            return null;
        }
    }

    private static boolean exists(String className)
    {
        try
        {
            Class.forName(className, false, Execute.class.getClassLoader());
            return true;
        }
        catch (ClassNotFoundException | LinkageError e)
        {
            return false;
        }
    }

    /** Null when the translator is not there to ask, or does not know the function. */
    private static String askTranslator(String path, Object function)
    {
        try
        {
            Class<?> targets = Class.forName(TARGETS_CLASS);
            for (Method m : targets.getMethods())
            {
                if (m.getName().equals(function == null ? "javaTargetOf" : "javaTarget") && m.getParameterCount() == 1)
                {
                    return (String) m.invoke(null, function == null ? path : function);
                }
            }
            return null;
        }
        catch (ReflectiveOperationException | RuntimeException | LinkageError e)
        {
            if (System.getenv("PURE_DIAG_TRANSLATE") != null)
            {
                System.err.println("[DIAG] no generated target for '" + path + "'");
                e.printStackTrace();
            }
            return null;
        }
    }

    /**
     * The static method `name` of `cls` taking `arity` arguments. A class of a file holds the functions that were
     * there when it was generated: one a later module adds to the same file and package (its tests, compiled
     * apart) is not in it, and is then as any function not generated ahead, which callers translate when told
     * its class is not found.
     */
    private static Method generated(Class<?> cls, String name, int arity) throws ClassNotFoundException
    {
        for (Method m : cls.getMethods())
        {
            if (m.getName().equals(name) && (m.getParameterCount() == arity || m.isVarArgs()))
            {
                return m;
            }
        }
        throw new ClassNotFoundException("No " + name + "/" + arity + " in " + cls.getName() + ": not generated ahead");
    }
}
