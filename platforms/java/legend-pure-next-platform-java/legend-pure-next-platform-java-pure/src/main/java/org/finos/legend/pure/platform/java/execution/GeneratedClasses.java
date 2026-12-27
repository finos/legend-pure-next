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
import org.eclipse.collections.api.list.ListIterable;
import org.eclipse.collections.impl.block.factory.Functions;
import org.finos.legend.pure.platform.java.compiler.module.pdbModule.Metadata;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;

/**
 * Where the Java generated from Pure is found: with the platform, then in the jars added to it (the modules
 * {@link Generation} generated before the program started, or that were generated apart). Every lookup of a
 * generated class or of the tables beside it goes through here.
 */
public final class GeneratedClasses
{
    private static volatile ClassLoader loader = GeneratedClasses.class.getClassLoader();

    private static volatile String classPath = System.getProperty("java.class.path");

    private GeneratedClasses()
    {
    }

    /** Adds jars, looked in after what is there: a class the platform holds stays the platform's. */
    public static synchronized void add(ListIterable<Path> jars)
    {
        loader = new URLClassLoader(
                jars.collect(Functions.throwing(jar -> jar.toUri().toURL())).toArray(new URL[0]),
                loader);
        classPath = Lists.mutable.with(classPath).withAll(jars.collect(Path::toString)).makeString(File.pathSeparator);
        Execute.forgetTargets();
        Metadata.forgetClasses();
    }

    /** What Java is compiled against: the platform and the jars added to it. */
    static String classPath()
    {
        return classPath;
    }

    public static ClassLoader loader()
    {
        return loader;
    }

    public static Class<?> load(String className) throws ClassNotFoundException
    {
        return Class.forName(className, true, loader);
    }

    /** Whether the class is there, without initializing it. */
    public static boolean holdsClass(String className)
    {
        return resourceExists(className.replace('.', '/') + ".class");
    }

    public static boolean resourceExists(String path)
    {
        return loader.getResource(path) != null;
    }

    public static InputStream resource(String path)
    {
        return loader.getResourceAsStream(path);
    }

    /** What the {@code .target} table of a function says ({@code <class>#<method>}), or null when it has none. */
    public static String target(String ownClass)
    {
        try (InputStream in = resource(ownClass.replace('.', '/') + ".target"))
        {
            return in == null ? null : new String(in.readAllBytes(), StandardCharsets.UTF_8).trim();
        }
        catch (IOException e)
        {
            return null;
        }
    }
}
