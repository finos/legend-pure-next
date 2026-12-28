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

package org.finos.legend.pure.specification.generation;

import org.apache.jena.rdf.model.Model;
import org.apache.jena.rdf.model.ModelFactory;
import org.apache.jena.rdf.model.RDFList;
import org.apache.jena.rdf.model.RDFNode;
import org.apache.jena.rdf.model.Resource;
import org.apache.jena.riot.RDFDataMgr;
import org.apache.jena.vocabulary.RDF;
import org.eclipse.collections.api.list.MutableList;
import org.eclipse.collections.impl.factory.Lists;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.StringReader;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * The compilers refuse a class named without an argument for each of its parameters. They do not compile m3.ttl, which is
 * written by hand: its types are checked here.
 */
public class M3TypeArgumentsTest
{
    private static final String NS = "https://finos.org/legend/pure/m3#";

    @Test
    public void everyTypeOfTheMetamodelHasTheArgumentsOfItsClass()
    {
        Assertions.assertEquals(Lists.mutable.empty(), mismatches(RDFDataMgr.loadModel(specificationAbove(Path.of("").toAbsolutePath()).resolve("m3.ttl").toString())));
    }

    @Test
    public void anArgumentLeftOutIsFound()
    {
        String prefix = "@prefix : <" + NS + "> .\n"
                + ":Pair a :Class ; :TypeAndMultiplicityParametersOwner_typeParameters ( [ a :TypeParameter ] [ a :TypeParameter ] ) ;"
                + " :TypeAndMultiplicityParametersOwner_multiplicityParameters [ a :MultiplicityParameter ] .\n:String a :Class .\n";
        String types = "( [ :type :String ] [ :type :String ] )";
        Assertions.assertEquals(Lists.mutable.empty(), mismatches(model(prefix + ":x :genericType [ :type :Pair ; :typeArguments " + types + " ; :multiplicityArguments :PureOne ] .")));
        Assertions.assertEquals(Lists.mutable.with("Pair: 2 type and 1 multiplicity parameters, 2 and 0 arguments"),
                mismatches(model(prefix + ":x :genericType [ :type :Pair ; :typeArguments " + types + " ] .")));
        Assertions.assertEquals(Lists.mutable.with("Pair: 2 type and 1 multiplicity parameters, 0 and 0 arguments"),
                mismatches(model(prefix + ":x :genericType [ :type :Pair ] .")));
        Assertions.assertEquals(Lists.mutable.with("String: 0 type and 0 multiplicity parameters, 1 and 0 arguments"),
                mismatches(model(prefix + ":x :genericType [ :type :String ; :typeArguments [ :type :String ] ] .")));
    }

    /** A parameter is declared as a MultiplicityParameter, which is abstract: as an argument it is one of the kinds the PDB holds. */
    @Test
    public void aMultiplicityParameterGivenAsAnArgumentIsUserDefined()
    {
        Assertions.assertEquals(Lists.mutable.empty(), abstractMultiplicities(RDFDataMgr.loadModel(specificationAbove(Path.of("").toAbsolutePath()).resolve("m3.ttl").toString())));
        Assertions.assertEquals(1, abstractMultiplicities(model("@prefix : <" + NS + "> .\n:x :multiplicityArguments [ a :MultiplicityParameter ] .")).size());
        Assertions.assertEquals(0, abstractMultiplicities(model("@prefix : <" + NS + "> .\n:x :multiplicityArguments [ a :UserDefinedMultiplicityParameter ] .")).size());
    }

    private static MutableList<Resource> abstractMultiplicities(Model model)
    {
        return Lists.mutable.withAll(model.listStatements(null, model.createProperty(NS, "multiplicityArguments"), (RDFNode) null).toList())
                .flatCollect(s -> s.getObject().canAs(RDFList.class) ? s.getObject().as(RDFList.class).asJavaList() : Lists.mutable.with(s.getObject()))
                .collect(RDFNode::asResource)
                .select(r -> r.hasProperty(RDF.type, model.createResource(NS + "MultiplicityParameter")));
    }

    private static MutableList<String> mismatches(Model model)
    {
        return Lists.mutable.withAll(model.listStatements(null, model.createProperty(NS, "type"), (RDFNode) null).toList())
                .select(s -> s.getObject().isResource() && s.getResource().hasProperty(RDF.type, model.createResource(NS + "Class")))
                .collect(s -> mismatch(model, s.getSubject(), s.getResource()))
                .select(java.util.Objects::nonNull);
    }

    private static String mismatch(Model model, Resource type, Resource cls)
    {
        int types = count(model, cls, "TypeAndMultiplicityParametersOwner_typeParameters");
        int multiplicities = count(model, cls, "TypeAndMultiplicityParametersOwner_multiplicityParameters");
        int typeArguments = count(model, type, "typeArguments");
        int multiplicityArguments = count(model, type, "multiplicityArguments");
        return types == typeArguments && multiplicities == multiplicityArguments ? null
                : cls.getLocalName() + ": " + types + " type and " + multiplicities + " multiplicity parameters, " + typeArguments + " and " + multiplicityArguments + " arguments";
    }

    /** One value is written alone, several as a list. */
    private static int count(Model model, Resource resource, String property)
    {
        return (int) Lists.mutable.withAll(resource.listProperties(model.createProperty(NS, property)).toList())
                .collect(org.apache.jena.rdf.model.Statement::getObject)
                .sumOfInt(o -> o.canAs(RDFList.class) ? o.as(RDFList.class).size() : 1);
    }

    private static Model model(String turtle)
    {
        Model model = ModelFactory.createDefaultModel();
        model.read(new StringReader(turtle), null, "TURTLE");
        return model;
    }

    /** pure/specification, above the working directory. */
    private static Path specificationAbove(Path dir)
    {
        if (dir == null)
        {
            throw new IllegalStateException("no 'pure/specification/m3.ttl' above the working directory");
        }
        Path spec = dir.resolve("pure").resolve("specification");
        return Files.isRegularFile(spec.resolve("m3.ttl")) ? spec : specificationAbove(dir.getParent());
    }
}
