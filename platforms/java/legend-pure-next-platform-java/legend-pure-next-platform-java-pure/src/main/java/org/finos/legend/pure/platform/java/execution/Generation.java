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
import org.eclipse.collections.api.factory.Maps;
import org.eclipse.collections.api.list.ListIterable;
import org.eclipse.collections.api.map.MutableMap;
import org.eclipse.collections.impl.block.factory.Procedures;
import org.eclipse.collections.impl.list.fixed.ArrayAdapter;
import org.finos.legend.pure.platform.java.compiler.module.ModuleRegistry;
import org.finos.legend.pure.platform.java.compiler.module.pdbModule.PdbModule;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;

/**
 * The generation phase of a module the platform was not built with: its Java, translated and compiled as a whole
 * before the program starts, into one jar. Nothing is translated as the program runs.
 *
 * <p>A jar in the cache is named after all it is made from (the module, the modules it depends on, the platform):
 * change one of them and another jar is generated.</p>
 */
public final class Generation
{
    private static final String TRANSLATE =
            "platform::extensions::language::java::translation::translateElementsToJava_String_MANY__String_1_";

    private static final String ELEMENTS = "elements/";

    private static final String JAVA = ".java";

    private static final ListIterable<String> KINDS = Lists.immutable.with(".UserDefinedFunction", ".Class", ".Enumeration");

    private Generation()
    {
    }

    /** Of these modules, those with a function, a class or an enumeration no Java was generated for. */
    public static ListIterable<PdbModule> missing(ListIterable<PdbModule> modules)
    {
        return modules.select(module -> translatable(module).anySatisfy(entry -> !isGenerated(entry)));
    }

    /**
     * Generates the Java of each module into the cache, unless it is there, and adds it to {@link GeneratedClasses}. The
     * modules come after those they depend on, as they are registered. A runtime over them has to be installed: the
     * translator runs on it.
     */
    public static void load(ListIterable<PdbModule> modules, ModuleRegistry registry, Path cache)
    {
        modules.forEach(Procedures.throwing(module ->
        {
            Path jar = cache.resolve(module.name() + "-" + key(module, registry) + ".jar");
            if (!Files.exists(jar))
            {
                System.err.println("Generating the Java of '" + module.name() + "' into '" + jar + "'");
                generate(Lists.immutable.with(module), jar);
            }
            GeneratedClasses.add(Lists.immutable.with(jar));
        }));
    }

    /** Generates the Java of modules into one jar: what they hold and what they call, but for what is generated already. */
    public static void generate(ListIterable<PdbModule> modules, Path jar) throws IOException
    {
        String source;
        try
        {
            source = (String) Execute.call(TRANSLATE, modules.flatCollect(Generation::translatable).collect(Generation::elementPath).toList());
        }
        catch (Exception e)
        {
            throw new RuntimeException("Cannot generate the Java of " + modules.collect(PdbModule::name) + ": " + e.getMessage(), e);
        }
        MutableMap<String, String> files = files(source)
                .reject((path, content) -> GeneratedClasses.resourceExists(path.endsWith(JAVA) ? withoutSuffix(path, JAVA) + ".class" : path));
        MutableMap<String, byte[]> entries = Maps.mutable.empty();
        entries.putAll(JavaSource.compileAll(files.select((path, content) -> path.endsWith(JAVA))));
        files.reject((path, content) -> path.endsWith(JAVA))
                .forEachKeyValue((path, content) -> entries.put(path, content.getBytes(StandardCharsets.UTF_8)));
        write(entries, jar);
    }

    /** The entries of what has Java of its own: functions, classes and enumerations. */
    private static ListIterable<String> translatable(PdbModule module)
    {
        return module.entries().select(entry -> entry.startsWith(ELEMENTS) && KINDS.anySatisfy(entry::endsWith));
    }

    private static boolean isGenerated(String entry)
    {
        String own = Execute.className(elementPath(entry));
        return GeneratedClasses.holdsClass(own) || GeneratedClasses.resourceExists(own.replace('.', '/') + ".target");
    }

    private static String elementPath(String entry)
    {
        return entry.substring(ELEMENTS.length(), entry.lastIndexOf('.')).replace("/", "::");
    }

    private static String withoutSuffix(String path, String suffix)
    {
        return path.substring(0, path.length() - suffix.length());
    }

    /** The files the translator prints, by path: a file named twice goes on where it stopped. */
    private static MutableMap<String, String> files(String source)
    {
        MutableMap<String, String> files = Maps.mutable.empty();
        ArrayAdapter.adapt(source.split("(?m)^//// FILE ")).reject(String::isBlank).forEach(block ->
        {
            int newline = block.indexOf('\n');
            files.merge(block.substring(0, newline).trim(), block.substring(newline + 1), String::concat);
        });
        return files;
    }

    /** In one move: a run that stops half way, or another one at the same time, leaves no partial jar behind. */
    private static void write(MutableMap<String, byte[]> entries, Path jar) throws IOException
    {
        Path directory = jar.toAbsolutePath().getParent();
        Files.createDirectories(directory);
        Path partial = Files.createTempFile(directory, "generating", ".jar");
        try
        {
            try (JarOutputStream out = new JarOutputStream(Files.newOutputStream(partial)))
            {
                entries.keysView().toSortedList().forEach(Procedures.throwing(path ->
                {
                    JarEntry entry = new JarEntry(path);
                    entry.setTime(0L);
                    out.putNextEntry(entry);
                    out.write(entries.get(path));
                    out.closeEntry();
                }));
            }
            Files.move(partial, jar, StandardCopyOption.REPLACE_EXISTING);
        }
        finally
        {
            Files.deleteIfExists(partial);
        }
    }

    /**
     * What the Java of a module is made from: its content and that of every registered PDB (the translator is among them),
     * and the platform it is compiled against (the class path, by name, size and date).
     */
    private static String key(PdbModule module, ModuleRegistry registry)
    {
        MessageDigest digest = sha256();
        digest.update(module.name().getBytes(StandardCharsets.UTF_8));
        Lists.mutable.withAll(registry.modules()).selectInstancesOf(PdbModule.class)
                .forEach(Procedures.throwing(pdb -> digest.update(Files.readAllBytes(pdb.path()))));
        ArrayAdapter.adapt(GeneratedClasses.classPath().split(File.pathSeparator))
                .collect(File::new)
                .forEach(file -> digest.update((file.getName() + ":" + file.length() + ":" + file.lastModified()).getBytes(StandardCharsets.UTF_8)));
        return HexFormat.of().formatHex(digest.digest()).substring(0, 16);
    }

    private static MessageDigest sha256()
    {
        try
        {
            return MessageDigest.getInstance("SHA-256");
        }
        catch (NoSuchAlgorithmException e)
        {
            throw new IllegalStateException(e);
        }
    }
}
