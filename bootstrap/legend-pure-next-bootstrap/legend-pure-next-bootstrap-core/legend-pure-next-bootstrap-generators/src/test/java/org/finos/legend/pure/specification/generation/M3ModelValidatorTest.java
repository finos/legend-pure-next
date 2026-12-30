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

import org.eclipse.collections.impl.factory.Lists;
import org.finos.legend.pure.specification.generation.model.ClassInfo;
import org.finos.legend.pure.specification.generation.model.M3Model;
import org.finos.legend.pure.specification.generation.model.M3ModelValidator;
import org.finos.legend.pure.specification.generation.model.PropertyInfo;
import org.finos.legend.pure.specification.generation.model.TaggedValueEntry;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/** What a property holds is written to a PDB as its stereotypes say: they have to be right for all that it can hold. */
public class M3ModelValidatorTest
{
    @Test
    public void aPointerToWhatAllHasAPath()
    {
        M3ModelValidator.validate(model("pointer", false));
    }

    @Test
    public void aPointerToWhatMayHaveNoPath()
    {
        M3Model model = model("pointer", true);
        String message = Assertions.assertThrows(IllegalStateException.class, () -> M3ModelValidator.validate(model)).getMessage();
        Assertions.assertTrue(message.contains("Parameter.owner (typed Owner) declares @pointer but can hold a 'Anonymous', which has no path: list it in nonPointerSubtypes of Owner, and declare @maybePointer"), message);
    }

    @Test
    public void whatMayHaveNoPathIsListed()
    {
        M3Model model = model("maybePointer", true);
        model.classInfoMap().get("Owner").taggedValues.add(new TaggedValueEntry("ProtocolInfo.nonPointerSubtypes", "Anonymous"));
        M3ModelValidator.validate(model);
    }

    /** A parameter, owned by a named element or, if there is one, by an anonymous one. */
    private static M3Model model(String stereotype, boolean withAnonymous)
    {
        M3Model model = new M3Model();
        addClass(model, "Element", "ProtocolInfo.pointerSource", "typemodifiers.abstract");
        addClass(model, "Owner", "typemodifiers.abstract");
        addClass(model, "Named").generalizations.withAll(Lists.mutable.with("Element", "Owner"));
        if (withAnonymous)
        {
            addClass(model, "Anonymous").generalizations.add("Owner");
        }
        addClass(model, "Parameter");
        PropertyInfo owner = new PropertyInfo();
        owner.name = "owner";
        owner.ownerName = "Parameter";
        owner.typeName = "Owner";
        owner.stereotypes.add("ProtocolInfo." + stereotype);
        model.propertiesByOwner().put("Parameter", Lists.mutable.with(owner));
        return model;
    }

    private static ClassInfo addClass(M3Model model, String name, String... stereotypes)
    {
        ClassInfo result = new ClassInfo();
        result.name = name;
        result.stereotypes.withAll(Lists.mutable.with(stereotypes));
        model.classInfoMap().put(name, result);
        return result;
    }
}
