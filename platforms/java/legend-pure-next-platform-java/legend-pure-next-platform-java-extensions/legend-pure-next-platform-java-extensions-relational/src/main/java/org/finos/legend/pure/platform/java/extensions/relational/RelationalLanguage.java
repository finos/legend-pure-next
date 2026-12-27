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

package org.finos.legend.pure.platform.java.extensions.relational;

import org.eclipse.collections.api.factory.Lists;
import org.eclipse.collections.api.list.ImmutableList;
import org.finos.legend.pure.m3.platform.extensions.pure.relational.RelationalPdbTypes;
import org.finos.legend.pure.platform.java.grammar.Language;

/**
 * The {@code ###Relational} language, for a composition root to install.
 *
 * <p>Two facts, and both are this module's rather than the language's: WHERE its manifest was staged,
 * and WHERE its generated parser was put. Everything else — the grammar's name and entry rule, the
 * Pure element that parses a relational section, the one that supplies its compiler passes — is read from
 * {@code language_relational.json}, which belongs to the extension and is shared with every other
 * platform.</p>
 *
 * <p>There is no registration here and no service file. The CLI depends on this module and installs
 * it, so the set of languages is named in exactly one place and in a definite order.</p>
 */
public final class RelationalLanguage
{
    private static final String MANIFEST = "languages/language_relational.json";

    /** The package this module's BUILD.bazel generates {@code RelationalLexer} and {@code RelationalParser} into. */
    private static final String GRAMMAR_PACKAGE = "org.finos.legend.pure.platform.java.extensions.relational";

    private RelationalLanguage()
    {
    }

    /**
     * The language, for {@code Languages.install} — with the PDB table -> implementation factory
     * generated from its metamodel (//platforms/java:relational_generated), so a PDB holding databases
     * decodes to DatabaseImpl &amp; co.
     */
    public static ImmutableList<Language> all()
    {
        return Language.fromResources(Lists.immutable.of(MANIFEST), GRAMMAR_PACKAGE)
                .collect(language -> language.withTypes(RelationalPdbTypes::create));
    }
}
