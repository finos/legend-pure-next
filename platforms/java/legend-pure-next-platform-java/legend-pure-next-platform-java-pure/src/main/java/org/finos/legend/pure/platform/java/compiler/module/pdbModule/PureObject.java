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

package org.finos.legend.pure.platform.java.compiler.module.pdbModule;

import java.util.List;
import java.util.Set;

/**
 * An instance of a Pure class, whatever holds its values: an object built at run time ({@code ^X(...)}), or one
 * read from a PDB ({@link LazyObject}). It is what the host means by "an object" — an enumeration constant and a
 * lambda value implement the generated interfaces too, and are not one.
 *
 * <p>It declares what works on any object by property NAME (reflection, printing, dynamic construction,
 * association linking) and holds nothing: an object of a generated class pays for its own fields only.</p>
 */
public abstract class PureObject
{
    /** The Pure class path of this object. */
    public abstract String _purePath();

    /** Every value of a property (empty when there is none), the default of an unset one included. */
    public abstract List<Object> __values(String property);

    /** What the object holds for a property, without the default a read computes for an unset one. */
    public abstract List<Object> __storedValues(String property);

    /** The properties this object holds values for. */
    public abstract Set<String> _propertyNames();

    /** Set a property by name: a List is its values, null none, anything else the single value. */
    public abstract void __set(String property, Object value);

    /** The reverse end of an association, linked by the construction that made this object (PureNew.link). */
    public abstract void __link(String property, boolean many, Object other);

    /** Throws unless each association property has as many values as it says: a class that has some checks them (PureNew.made). */
    public void __checkAssociations()
    {
    }
}
