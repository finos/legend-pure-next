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
import org.eclipse.collections.api.list.ImmutableList;
import org.eclipse.collections.api.list.MutableList;
import org.finos.legend.pure.execution.JsonValue;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Objects;

/**
 * The languages of the runtime, as Truffle stages them (its language_resources): their manifests, on the class path.
 * A manifest names, under {@code pure}, the functions written in Pure that parse and compile the language.
 */
final class LanguageManifests
{
    private static final ImmutableList<String> RESOURCES = Lists.immutable.of(
            "languages/language_pure.json", "languages/language_test.json", "languages/language_diagram.json", "languages/language_tds.json");

    private LanguageManifests()
    {
    }

    /** The element path each manifest gives under {@code pure.<key>}, in the order of the languages; those without one skipped. */
    static MutableList<String> pureFunctions(String key)
    {
        return RESOURCES.toList().collect(resource -> pureFunction(resource, key)).select(Objects::nonNull);
    }

    private static String pureFunction(String resource, String key)
    {
        try (InputStream in = LanguageManifests.class.getClassLoader().getResourceAsStream(resource))
        {
            if (in == null)
            {
                throw new IllegalStateException("no language manifest on the class path at '" + resource + "'");
            }
            JsonValue manifest = JsonValue.parse(new String(in.readAllBytes(), StandardCharsets.UTF_8));
            JsonValue pure = manifest instanceof JsonValue.JsonObject object ? object.fields().get("pure") : null;
            JsonValue function = pure instanceof JsonValue.JsonObject object ? object.fields().get(key) : null;
            return function instanceof JsonValue.JsonString string ? string.value() : null;
        }
        catch (IOException e)
        {
            throw new IllegalStateException("cannot read the language manifest '" + resource + "'", e);
        }
    }
}
