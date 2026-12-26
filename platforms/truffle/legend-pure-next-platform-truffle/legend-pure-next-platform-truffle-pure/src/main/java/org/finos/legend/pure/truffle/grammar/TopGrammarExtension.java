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

package org.finos.legend.pure.truffle.grammar;

import org.antlr.v4.runtime.BaseErrorListener;
import org.antlr.v4.runtime.CharStreams;
import org.antlr.v4.runtime.CommonTokenStream;
import org.antlr.v4.runtime.ParserRuleContext;
import org.antlr.v4.runtime.RecognitionException;
import org.antlr.v4.runtime.Recognizer;


/**
 * TRUFFLE'S OWN COPY — platforms do not depend on one another. The GRAMMAR is
 * shared (pure/specification/grammar/antlr); the generated parser and this
 * wiring are Truffle's, as the JavaScript platform generates its own.
 *
 * {@link GrammarExtension} for the top-level (sections + imports + content-tokens)
 * grammar. Registered name {@code "TopParser"}; parses a full Pure source and
 * returns the {@code DocumentContext} root.
 */
public final class TopGrammarExtension implements GrammarExtension
{
    @Override
    public String grammarName() { return "TopParser"; }

    @Override
    public ParserRuleContext parse(String source, String sourceId, int lineOffset)
    {
        TopLexer lexer = new TopLexer(CharStreams.fromString(source, sourceId));
        TopParser parser = new TopParser(new CommonTokenStream(lexer));
        // On the lexer too: by default it logs the characters it cannot read, drops them and goes on.
        BaseErrorListener errors = new BaseErrorListener()
        {
            @Override
            public void syntaxError(Recognizer<?, ?> r, Object offending,
                                    int line, int charPositionInLine,
                                    String msg, RecognitionException e)
            {
                throw new RuntimeException("Top-level parse error in " + sourceId
                        + " at line " + (line + lineOffset) + ":" + charPositionInLine + " - " + msg.replaceAll("(?s) expecting .*", ""));
            }
        };
        lexer.removeErrorListeners();
        lexer.addErrorListener(errors);
        parser.removeErrorListeners();
        parser.addErrorListener(errors);
        return parser.document();
    }
}
