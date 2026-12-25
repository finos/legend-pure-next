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

package org.finos.legend.pure.runtime.compilation;

import org.eclipse.collections.api.factory.Lists;
import org.eclipse.collections.api.list.MutableList;
import org.finos.legend.pure.execution.ValueSpecificationEvaluator;
import org.finos.legend.pure.execution._E_ValueSpecification;
import org.finos.legend.pure.execution.natives.NativeRegistry;
import org.finos.legend.pure.execution.natives.NativesExtension;
import org.finos.legend.pure.m3.module.MetadataAccess;
import org.finos.legend.pure.next.parser.TopGrammarExtension;
import platform.pure.metamodel.function.FunctionDefinition;
import platform.pure.metamodel.valuespecification.ValueSpecification;
import platform.pure.metamodel.valuespecification.VariableExpression;

import java.util.Objects;

/**
 * {@code parse} through the parser written in Pure ({@code parser-mappings.pdb}), in place of the Java parser: the top
 * grammar splits the source into sections, and {@code parseDocument} hands each to the section parser its language's
 * manifest names. As on every other host.
 */
public final class PureParserNatives implements NativesExtension
{
    private static final String PARSE = "platform::pure::functions::meta::parse_String_1__String_1__PureFile_1_";
    private static final String PARSE_DOCUMENT =
            "platform::pure::parser::mappings::interpreter::parseDocument_AntlrContext_1__String_1__Pair_MANY__PureFile_1_";

    private MutableList<Object> sectionParsers;

    @Override
    public void registerAll(NativeRegistry registry)
    {
        MetadataAccess resolver = registry.resolver();
        TopGrammarExtension top = new TopGrammarExtension();
        registry.register(PARSE, (args, eval, genericType, multiplicity) ->
        {
            String sourceId = (String) _E_ValueSpecification.unwrap(args.get(0));
            String content = (String) _E_ValueSpecification.unwrap(args.get(1));
            // Checked first: without it there is nothing to parse with, whatever the languages.
            FunctionDefinition parseDocument = (FunctionDefinition) resolver.getElement(PARSE_DOCUMENT);
            if (parseDocument == null)
            {
                throw new IllegalStateException("parse: the parser written in Pure is not loaded (parser-mappings.pdb)");
            }
            return call(parseDocument, eval, resolver, top.parse(content, sourceId, 0), sourceId, sectionParsers(eval, resolver));
        });
    }

    /** The section parsers of the languages, each a Pair of a section and its parser. A language that is not loaded has none. */
    private MutableList<Object> sectionParsers(ValueSpecificationEvaluator eval, MetadataAccess resolver)
    {
        if (this.sectionParsers == null)
        {
            this.sectionParsers = LanguageManifests.pureFunctions("sectionParsers")
                    .collect(resolver::getElement)
                    .select(Objects::nonNull)
                    .flatCollect(function -> values(_E_ValueSpecification.unwrap(call((FunctionDefinition) function, eval, resolver))));
        }
        return this.sectionParsers;
    }

    private static ValueSpecification call(FunctionDefinition function, ValueSpecificationEvaluator eval, MetadataAccess resolver, Object... args)
    {
        MutableList<ValueSpecification> wrapped = Lists.mutable.with(args).collectWithIndex((arg, i) ->
        {
            VariableExpression parameter = function._parameters().get(i);
            return _E_ValueSpecification.wrap(arg, parameter._genericType(), parameter._multiplicity(), resolver);
        });
        return eval.evaluateFunctionDefinition(function, wrapped);
    }

    private static MutableList<Object> values(Object value)
    {
        return value instanceof Iterable<?> many ? Lists.mutable.withAll(many) : Lists.mutable.with(value);
    }
}
