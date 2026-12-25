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

package org.finos.legend.pure.cli;

import org.eclipse.collections.api.factory.Lists;
import org.eclipse.collections.api.list.ListIterable;
import org.eclipse.collections.api.list.MutableList;
import org.finos.legend.pure.execution.InterpretedExecution;
import org.finos.legend.pure.m3.module.ModuleRegistry;
import org.finos.legend.pure.m3.module.TestElementFilter;
import org.finos.legend.pure.m3.module.pdbModule.PdbModule;
import org.finos.legend.pure.runtime.PureRuntime;
import org.finos.legend.pure.runtime.compilation.PureCompilation;
import org.finos.legend.pure.runtime.compilation.PureParserNatives;
import platform.pure.metamodel.function.FunctionWithParameters;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Locale;

/**
 * {@code pure-interpreted}: Pure on the interpreter written in Java. It parses, compiles and writes PDBs with the
 * parser, compiler and writer written in Pure, loaded from the PDBs it is given. The ones written in Java are
 * {@code pure-bootstrap} ({@code PureCLI}), which builds those PDBs; this never runs them
 * ({@code test_interpreted_runs_pure_only} checks it).
 */
public final class PureInterpretedCLI
{
    private static final String COMPILE_MODULE =
            "platform::pure::compiler::archive::compileModule_String_MANY__String_1__String_1__CompilerExtension_MANY__String_MANY_";

    private PureInterpretedCLI()
    {
    }

    public static void main(String[] args) throws Exception
    {
        String command = args.length == 0 ? "" : args[0];
        String[] rest = args.length == 0 ? args : Arrays.copyOfRange(args, 1, args.length);
        switch (command)
        {
            case "compile" -> compile(rest);
            case "execute" -> execute(rest);
            default -> usage(args.length == 0 ? null : "Unknown command: " + command);
        }
    }

    private static void usage(String problem)
    {
        if (problem != null)
        {
            System.err.println(problem);
        }
        System.err.println("Usage: pure-interpreted <command> [options]");
        System.err.println("  compile --base-pdb <file>... --source <dir>... --output-dir <dir> [--tests {none|with|only|split}]   Compile Pure sources with the compiler written in Pure");
        System.err.println("    The base PDBs hold the compiler and the parser: core, parser-mappings, pdb, pdb_writer and compiler, then what the sources need.");
        System.err.println("  execute --pdb <file>... --function <path> [--args <arg>...]   Execute a Pure function");
        System.exit(1);
    }

    private static void compile(String[] args) throws IOException
    {
        MutableList<Path> basePdbs = Lists.mutable.empty();
        MutableList<Path> sources = Lists.mutable.empty();
        Path outputDir = null;
        TestElementFilter.Mode mode = TestElementFilter.Mode.NONE;
        for (int i = 0; i < args.length; i++)
        {
            switch (args[i])
            {
                case "--base-pdb" -> basePdbs.add(Path.of(args[++i]));
                case "--source" -> sources.add(Path.of(args[++i]));   // repeatable: code/ and generated/
                case "--output-dir" -> outputDir = Path.of(args[++i]);
                case "--tests" -> mode = TestElementFilter.Mode.parse(args[++i]);
                default -> throw new IllegalArgumentException("Unknown option: " + args[i]);
            }
        }
        if (basePdbs.isEmpty() || sources.isEmpty() || outputDir == null)
        {
            usage("compile needs --base-pdb, --source and --output-dir");
        }

        ModuleRegistry registry = registry(basePdbs);
        PureRuntime runtime = runtime(registry);
        // What every host's 'compile' runs.
        runtime.execute(function(registry, COMPILE_MODULE),
                sources.collect(dir -> dir.toAbsolutePath().normalize().toString()),
                outputDir.toAbsolutePath().toString(),
                mode.name().toLowerCase(Locale.ROOT),
                runtime.compilerExtensions());
    }

    private static void execute(String[] args) throws IOException
    {
        MutableList<Path> pdbs = Lists.mutable.empty();
        String function = null;
        MutableList<Object> functionArgs = Lists.mutable.empty();
        for (int i = 0; i < args.length; i++)
        {
            switch (args[i])
            {
                case "--pdb" -> pdbs.add(Path.of(args[++i]));
                case "--function" -> function = args[++i];
                case "--args" ->
                {
                    while (i + 1 < args.length && !args[i + 1].startsWith("--"))
                    {
                        functionArgs.add(args[++i]);
                    }
                }
                default -> throw new IllegalArgumentException("Unknown option: " + args[i]);
            }
        }
        if (pdbs.isEmpty() || function == null)
        {
            usage("execute needs --pdb and --function");
        }

        ModuleRegistry registry = registry(pdbs);
        // Every loaded PDB is in scope: test discovery walks Package.children, whose references point into companion
        // PDBs that a lean PDB does not declare as a dependency.
        Object result = runtime(registry).execute(function(registry, function), functionArgs.toArray());
        if (result != null)
        {
            System.out.println(result);
        }
    }

    /** The PDBs, each under the name its manifest gives it, with every dependency they declare among them. */
    private static ModuleRegistry registry(ListIterable<Path> pdbs) throws IOException
    {
        ModuleRegistry registry = new ModuleRegistry();
        for (Path pdb : pdbs)
        {
            registry.register(PdbModule.open(pdb));
        }
        registry.validate();
        return registry;
    }

    private static PureRuntime runtime(ModuleRegistry registry)
    {
        return PureRuntime.builder()
                .withRegistry(registry)
                .withCompilation(PureCompilation.builder())
                .withExecution(InterpretedExecution.builder()
                        .withNativeExtensions(Lists.mutable.with(new CompilerNatives(), new PureParserNatives())))
                .build();
    }

    private static FunctionWithParameters function(ModuleRegistry registry, String path)
    {
        Object function = registry.getElement(path);
        if (function == null)
        {
            System.err.println("Function not found: " + path);
            System.exit(1);
        }
        return (FunctionWithParameters) function;
    }
}
