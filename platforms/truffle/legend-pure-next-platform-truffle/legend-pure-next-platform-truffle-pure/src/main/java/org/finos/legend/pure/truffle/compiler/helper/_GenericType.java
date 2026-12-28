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

package org.finos.legend.pure.truffle.compiler.helper;

import org.finos.legend.pure.truffle.compiler.module.MetadataAccess;
import org.finos.legend.pure.truffle.compiler.module.PureClassRegistry;
import org.finos.legend.pure.truffle.execution.PureDynamicObject;
import org.finos.legend.pure.truffle.compiler.helper._Any;
import org.finos.legend.pure.truffle.execution.natives.collection.CollectionHelper;
import org.finos.legend.pure.truffle.execution.types.PureSequence;

public final class _GenericType
{

    private static final int SLOT_GENERIC_TYPE = org.finos.legend.pure.truffle.compiler.module.PureClassRegistry.globalSlot("genericType");
    private static final int SLOT_NAME = org.finos.legend.pure.truffle.compiler.module.PureClassRegistry.globalSlot("name");
    private static final int SLOT_PARAMETERS = org.finos.legend.pure.truffle.compiler.module.PureClassRegistry.globalSlot("parameters");
    private static final int SLOT_RETURN_TYPE = org.finos.legend.pure.truffle.compiler.module.PureClassRegistry.globalSlot("returnType");
    private _GenericType() {}

    private static final String GENERIC_TYPE_VALUE_PATH = "platform::pure::metamodel::type::generics::GenericTypeValue";
    private static final String FUNCTION_TYPE_PATH = "platform::pure::metamodel::type::FunctionType";
    private static final String VARIABLE_EXPRESSION_PATH =
            "platform::pure::metamodel::valuespecification::VariableExpression";

    // Pre-resolved global slot indices for the properties this helper reads
    // hot on the type-inference path. Lets the PDO fast path bypass the
    // per-class slotByName HashMap.get and read directly via slot index.
    private static final int SLOT_TYPE = PureClassRegistry.globalSlot("type");
    private static final int SLOT_TYPE_ARGUMENTS = PureClassRegistry.globalSlot("typeArguments");
    private static final int SLOT_MULTIPLICITY_ARGUMENTS = PureClassRegistry.globalSlot("multiplicityArguments");
    private static final int SLOT_TYPE_PARAMETERS = PureClassRegistry.globalSlot("typeParameters");
    private static final int SLOT_MULTIPLICITY_PARAMETERS = PureClassRegistry.globalSlot("multiplicityParameters");

    public static Object type(Object gt)
    {
        if (gt instanceof PureDynamicObject pdo)
        {
            return pdo.readSlot(SLOT_TYPE);
        }
        return _Any.readBySlot(gt, SLOT_TYPE);
    }

    public static PureSequence typeArguments(Object gt)
    {
        Object ta = gt instanceof PureDynamicObject pdo
                ? pdo.readSlot(SLOT_TYPE_ARGUMENTS)
                : _Any.readBySlot(gt, SLOT_TYPE_ARGUMENTS);
        return ta instanceof PureSequence seq ? seq : null;
    }

    /**
     * An instance is made from a type with an argument for each of its class's parameters.
     */
    @com.oracle.truffle.api.CompilerDirectives.TruffleBoundary
    public static void requireArguments(Object genericType, MetadataAccess resolver)
    {
        Object type = type(genericType);
        if (type != null && _Any.pureTypeIs(type, "platform::pure::metamodel::type::Class"))
        {
            requireArguments(type, "type", SLOT_TYPE_PARAMETERS, _Any.readBySlot(genericType, SLOT_TYPE_ARGUMENTS), resolver);
            requireArguments(type, "multiplicity", SLOT_MULTIPLICITY_PARAMETERS, _Any.readBySlot(genericType, SLOT_MULTIPLICITY_ARGUMENTS), resolver);
        }
    }

    private static void requireArguments(Object type, String kind, int parametersSlot, Object arguments, MetadataAccess resolver)
    {
        Object parameters = _Any.readBySlot(type, parametersSlot);
        int expected = CollectionHelper.size(parameters);
        int given = CollectionHelper.size(arguments);
        if (expected != given)
        {
            String names = expected == 0 ? "" : org.eclipse.collections.impl.list.primitive.IntInterval.zeroTo(expected - 1).collect(i -> String.valueOf(_Any.readBySlot(CollectionHelper.at(parameters, i), SLOT_NAME))).makeString(", ");
            throw new RuntimeException("The class '" + _PackageableElement.path(type, resolver) + "' expects " + expected + " " + kind + " argument" + (expected == 1 ? "" : "s")
                    + (expected == 0 ? "" : " (" + names + ")") + ", got " + given);
        }
    }

    public static Object buildUserDefinedGenericType(Object type, MetadataAccess resolver)
    {
        Object gt = org.finos.legend.pure.truffle.execution.TruffleInstanceFactory.createInstance(
                "platform::pure::metamodel::type::generics::UserDefinedGenericType", resolver);
        if (type != null)
        {
            _Any.write(gt, "type", type);
        }
        // Anchor at the canonical GenericType_UserDefinedGenericType (UDPGT)
        // element from core.pdb, mirroring bootstrap's _GenericType.buildUserDefinedGenericType.
        // Without canonical anchoring the classifier chain bottoms at a fresh
        // self-loop UDGT instead of the canonical UDPGT anchor — divergent
        // from Java's compiler.pdb encoding.
        if (resolver != null)
        {
            Object canonical = resolver.getElement("platform::pure::metamodel::type::generics::optimization::GenericType_platform_pure_metamodel_type_generics_UserDefinedGenericType");
            if (canonical != null)
            {
                _Any.write(gt, "classifierGenericType", canonical);
            }
        }
        return gt;
    }

    /**
     * Human-readable representation of a GenericType for debugging.
     * E.g. {@code Class<MyClass>}, {@code String}, {@code {String[1]->Boolean[1]}}.
     */
    public static String print(Object gt)
    {
        return print(gt, null);
    }

    @com.oracle.truffle.api.CompilerDirectives.TruffleBoundary
    public static String print(Object gt, MetadataAccess resolver)
    {
        if (gt == null)
        {
            return "null";
        }
        boolean isGtv = _Any.isType(gt, GENERIC_TYPE_VALUE_PATH, resolver);
        if (!isGtv)
        {
            // Bare Pure type rather than a GenericType wrapper — print as
            // [Type:path]. _PackageableElement.path is widened to Object
            // and falls through gracefully if `gt` doesn't carry a name.
            String path = _PackageableElement.path(gt, resolver);
            if (path != null && !path.isEmpty())
            {
                return "[Type:" + path + "]";
            }
            Object n = _Any.readBySlot(gt, SLOT_NAME);
            if (n instanceof String s && !s.isEmpty())
            {
                return "[Type:" + s + "]";
            }
            return gt.getClass().getName();
        }

        StringBuilder sb = new StringBuilder();

        // Raw type name
        Object rawType = type(gt);
        if (rawType != null && _Any.pureTypeIs(rawType, FUNCTION_TYPE_PATH))
        {
            sb.append("{");
            Object paramsObj = _Any.readBySlot(rawType, SLOT_PARAMETERS);
            if (paramsObj instanceof PureSequence params)
            {
                for (int i = 0; i < params.size(); i++)
                {
                    if (i > 0) sb.append(", ");
                    Object p = params.getBoxed(i);
                    if (_Any.pureTypeIs(p, VARIABLE_EXPRESSION_PATH))
                    {
                        sb.append(print(_Any.readBySlot(p, SLOT_GENERIC_TYPE), resolver));
                    }
                    else
                    {
                        sb.append("?");
                    }
                }
            }
            sb.append("->");
            sb.append(print(_Any.readBySlot(rawType, SLOT_RETURN_TYPE), resolver));
            sb.append("}");
        }
        else if (rawType != null)
        {
            // Default: any other Type (Class, Enumeration, PrimitiveType, …)
            // is a PackageableElement at the Pure level — render via path.
            String path = _PackageableElement.path(rawType, resolver);
            if (path != null && !path.isEmpty())
            {
                sb.append(path);
            }
            else
            {
                Object n = _Any.readBySlot(rawType, SLOT_NAME);
                sb.append(n instanceof String s && !s.isEmpty() ? s : "?");
            }
        }
        else
        {
            sb.append("?");
        }

        // Type arguments
        PureSequence args = typeArguments(gt);
        if (args != null && args.size() > 0)
        {
            sb.append("<");
            for (int i = 0; i < args.size(); i++)
            {
                if (i > 0) sb.append(", ");
                sb.append(print(args.getBoxed(i), resolver));
            }
            sb.append(">");
        }

        return sb.toString();
    }
}
