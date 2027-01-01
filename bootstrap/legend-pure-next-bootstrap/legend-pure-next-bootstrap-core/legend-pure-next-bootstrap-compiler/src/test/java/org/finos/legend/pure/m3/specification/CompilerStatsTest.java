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

package org.finos.legend.pure.m3.specification;

import org.eclipse.collections.api.list.MutableList;
import org.eclipse.collections.api.map.MutableMap;
import org.eclipse.collections.api.tuple.Pair;
import org.eclipse.collections.impl.factory.Lists;
import org.eclipse.collections.impl.tuple.Tuples;
import org.finos.legend.pure.m3.extensions.compilerstats.CompilerStats;
import org.finos.legend.pure.m3.module.CompilationStatistics;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Stream;

/**
 * What compiling each fixture of {@code pure/specification/compiler/tests/definition} takes: how many candidates are
 * tried for its calls, how many are ranked to try the best first, and how many attempts are dropped. The Pure compiler checks the same numbers on every host (see
 * {@code assertCompilerStatsOnResult} in {@code compilerTest.pure}), so that both compilers do the same work.
 *
 * <p>They are in the {@code ###CompilerStats} section of a fixture, or for one which compiles in the line of its name in
 * {@code compilerStats.txt}.</p>
 */
public class CompilerStatsTest
{
    private static final Path ROOT = locateRoot();
    private static final MutableMap<String, String> LISTED = readListed();
    private static final SpecTestRuntime RUNTIME = new SpecTestRuntime();

    private static Path locateRoot()
    {
        Path current = Path.of("").toAbsolutePath();
        while (current != null)
        {
            Path candidate = current.resolve("pure/specification/compiler/tests/definition");
            if (Files.isDirectory(candidate))
            {
                return candidate;
            }
            current = current.getParent();
        }
        throw new RuntimeException("pure/specification/compiler/tests/definition is not above " + Path.of("").toAbsolutePath());
    }

    private static MutableMap<String, String> readListed()
    {
        try
        {
            Path file = ROOT.resolve("compilerStats.txt");
            return Lists.mutable.withAll(Files.readAllLines(file))
                    .select(l -> !l.isBlank() && !l.startsWith("//"))
                    .collect(l -> (Pair<String, String>) Tuples.pair(l.substring(0, l.indexOf(' ')), l.substring(l.indexOf(' ')).trim()))
                    .toMap(Pair::getOne, Pair::getTwo);
        }
        catch (IOException e)
        {
            throw new RuntimeException(e);
        }
    }

    public static MutableList<String> fixtures() throws IOException
    {
        try (Stream<Path> files = Files.walk(ROOT))
        {
            return Lists.mutable.withAll(files.map(p -> ROOT.relativize(p).toString().replace('\\', '/')).toList())
                    .select(n -> n.endsWith(".pure"))
                    .collect(n -> n.substring(0, n.length() - ".pure".length()))
                    // this compiler cannot make the values of islands (see CompilerCompiledGraphTest)
                    .reject(n -> n.startsWith(CompilerCompiledGraphTest.ISLAND_VALUE_FIXTURES) && !n.contains("_E_"))
                    .sortThis();
        }
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("fixtures")
    public void testCompilerStats(String name) throws IOException
    {
        CompiledSpec spec = RUNTIME.compileSpec(Files.readString(ROOT.resolve(name + ".pure")), name);
        CompilerStats section = spec.primary()._sections().flatCollect(s -> s._elements()).selectInstancesOf(CompilerStats.class).getFirst();
        String actual = print(spec.result().statistics());
        String expected = section == null
                ? LISTED.get(name)
                : Lists.mutable.with(section._value().split("\n")).collect(String::trim).select(l -> !l.isEmpty() && !l.equals("rollbackSites:")).makeString(", ");
        Assertions.assertEquals(expected, actual, "CompilerStats of " + name);
    }

    @Test
    public void everyListedFixtureExists() throws IOException
    {
        Assertions.assertEquals(Lists.mutable.empty(), LISTED.keysView().reject(fixtures()::contains).reject(n -> n.startsWith(CompilerCompiledGraphTest.ISLAND_VALUE_FIXTURES)).toSortedList());
    }

    private static String print(CompilationStatistics statistics)
    {
        MutableList<String> sites = Lists.mutable.withAll(statistics.rollbackSites().entrySet())
                .sortThis((a, b) -> a.getValue().equals(b.getValue()) ? a.getKey().compareTo(b.getKey()) : b.getValue() - a.getValue())
                .collect(e -> e.getKey() + " = " + e.getValue());
        return Lists.mutable.with("inferenceRollbacks: " + statistics.inferenceRollbackCount(), "candidateEvaluations: " + statistics.candidateEvaluationCount(), "candidatesRanked: " + statistics.candidatesRankedCount())
                .withAll(sites).makeString(", ");
    }
}
