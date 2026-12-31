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

package org.finos.legend.pure.platform.java.compiler.module.pdbModule;

import org.finos.legend.pure.m3.platform.pure.pdb.reader.FbsNode;
import org.finos.legend.pure.m3.platform.pure.pdb.reader._pdb_reader_reader;
import org.finos.legend.pure.platform.java.compiler.module.pdbModule.archive.Zip;
import org.finos.legend.pure.m3.platform.pure.pdb.reader.ReadAncestorRef;
import org.finos.legend.pure.m3.platform.pure.pdb.reader.ReadPointerRef;
import org.finos.legend.pure.m3.platform.pure.pdb.schema.FbsField;
import org.finos.legend.pure.m3.platform.pure.pdb.schema.FbsSchema;
import org.finos.legend.pure.m3.platform.pure.pdb.schema._pdb_schema_parser;
import org.finos.legend.pure.m3.platform.pure.pdb.schema.FbsTable;
import org.finos.legend.pure.m3.platform.pure.pdb.schema._pdb_schema_model;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.eclipse.collections.api.list.MutableList;
import org.eclipse.collections.impl.factory.Lists;
import org.eclipse.collections.api.factory.Maps;
import org.eclipse.collections.api.factory.Sets;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * Lazy access to the elements of PDB archives, through the self-hosted Pure PDB
 * reader translated to Java. JDK only.
 *
 * <p>Opening an archive only scans its zip directory into a path index; an
 * element is decoded when first requested, and its properties when first read
 * (see {@link LazyObject}). Decoding semantics follow the other platforms:</p>
 * <ul>
 *   <li>a Pure property is stored under its snake_case FlatBuffer field, with
 *   the {@code type_}/{@code namespace_} and {@code p_tags}/{@code p_stereotypes}
 *   exceptions;</li>
 *   <li>an Integer/Float/Boolean/String/Decimal {@code ValueDef} table wraps a scalar;</li>
 *   <li>a PointerRef names another element (kind 0: {@code [path]}, where a path
 *   {@code Owner.member} is a nested element such as an enum value) or a member
 *   of one (kind 1 property, 2 qualified property, 3 stereotype, 4 tag:
 *   {@code [ownerPath, name]});</li>
 *   <li>an AncestorRef of depth n is the object n levels up from the one whose
 *   property is being read.</li>
 * </ul>
 * <p>Archives are searched in the order they were opened. Every node decodes to
 * one Java object, so identity holds across reads.</p>
 */
public final class PdbRuntime
{
    /** Tables wrapping an AtomicValue's scalar payload; other *ValueDef tables (MultiplicityValueDef) are classes. */
    private static final java.util.Set<String> SCALAR_WRAPPERS = java.util.Set.of("IntegerValueDef", "FloatValueDef", "BooleanValueDef", "StringValueDef", "DecimalValueDef");

    private final FbsSchema schema;
    private final Function<String, LazyObject> types;
    private final List<Archive> archives = Lists.mutable.empty();
    private final Map<String, Object> elements = new HashMap<>();
    /** The paths of {@link #defineElement}. */
    private final java.util.Set<String> defined = Sets.mutable.empty();
    private final Map<Object, Map<NodeOf, LazyObject>> nodes = new IdentityHashMap<>();
    /** Extension values by the ExtensionValueDef that holds them: buffer, then position (see extensionValue). */
    private final Map<Object, Map<Long, LazyObject>> extensionValues = new IdentityHashMap<>();
    private final Map<String, Boolean> typeStoredAs = new HashMap<>();
    private java.util.Set<String> moduleNames;
    private List<Object> allTypes;
    private Map<String, Map<Long, List<String>>> functionIndex;

    private PdbRuntime(FbsSchema schema, Function<String, LazyObject> types)
    {
        this.schema = schema;
        this.types = types;
    }

    /**
     * Contribute an element that no archive holds — what an in-memory module compiles.
     * It goes in the decode cache, so {@link #element} finds it before the archives and
     * translated code resolving that path through {@code Metadata.element} sees it too.
     *
     * <p>First match is this element, not an archive's: a module compiled here shadows a
     * PDB of the same path rather than the other way round. That only arises if an
     * in-memory module redeclares a loaded element, which {@code ModuleRegistry.validate}
     * does not forbid.</p>
     */
    public void defineElement(String path, Object element)
    {
        elements.put(path, element);
        defined.add(path);
    }

    /** Whether a program defined the element, and no archive holds it. */
    public boolean isDefined(String path)
    {
        return defined.contains(path);
    }

    /** Forget {@code paths} — recompiling a module drops what its previous compile defined. */
    public void undefineElements(java.util.Collection<String> paths)
    {
        paths.forEach(elements::remove);
        paths.forEach(defined::remove);
    }

    /** A runtime over the given PDBs, decoding with the schema at {@code fbsSchema}. */
    public static PdbRuntime open(Path fbsSchema, Function<String, LazyObject> types, Path... pdbs) throws IOException
    {
        return open(Files.readString(fbsSchema), types, pdbs);
    }

    /**
     * A runtime over the given PDBs, decoding with {@code schemaText} — {@code Language.schemaText} of the
     * languages in play, m3's first. The schema is the languages' rather than the platform's: an archive
     * must be decoded with the schema that describes it, and every language brings its own part.
     */
    public static PdbRuntime open(String schemaText, Function<String, LazyObject> types, Path... pdbs) throws IOException
    {
        PdbRuntime runtime = new PdbRuntime(_pdb_schema_parser.parseFbs(schemaText), types);
        for (Path pdb : pdbs)
        {
            runtime.archives.add(new Archive(new Zip(Files.readAllBytes(pdb))));
        }
        return runtime;
    }

    /**
     * The names of the modules this runtime holds — a PDB's manifest names it,
     * and `compileSource` checks its dependencies against these.
     */
    public java.util.Set<String> moduleNames()
    {
        if (moduleNames == null)
        {
            java.util.Set<String> names = new java.util.LinkedHashSet<>();
            for (Archive archive : archives)
            {
                String name = moduleName(archive);
                if (name != null)
                {
                    names.add(name);
                }
            }
            moduleNames = names;
        }
        return moduleNames;
    }

    /**
     * `findAllTypes()`: every element stored as a type — Class, Enumeration,
     * PrimitiveType and the rest. Read off each archive's index of what it
     * holds, so nothing is decoded but the types themselves.
     */
    public List<Object> allTypes()
    {
        if (allTypes == null)
        {
            MutableList<Object> types1 = Lists.mutable.empty();
            java.util.Set<String> seen = new java.util.HashSet<>();
            for (Archive archive : archives)
            {
                for (Map.Entry<String, String> entry : archive.elementTypes.entrySet())
                {
                    if (isTypeStoredAs(entry.getValue()) && seen.add(entry.getKey()))
                    {
                        Object element = element(entry.getKey());
                        if (element != null)
                        {
                            types1.add(element);
                        }
                    }
                }
            }
            // Cached and handed to every caller: never a list one of them may grow in place.
            allTypes = types1.asUnmodifiable();
        }
        return allTypes;
    }

    /**
     * `findFunctionsByNameAndArity(name, arity)`: from each PDB's functionIndex,
     * the section written for exactly this lookup (the alternative is decoding
     * every function in every archive).
     */
    public List<Object> functionsByNameAndArity(String name, long arity)
    {
        return elements(functionIndex().getOrDefault(name, Maps.fixedSize.empty()).getOrDefault(arity, Lists.fixedSize.empty()));
    }

    /** `findFunctionsByName(name)`: the functions of that name, whatever the number of their parameters. */
    public List<Object> functionsByName(String name)
    {
        return Lists.mutable.withAll(functionIndex().getOrDefault(name, Maps.fixedSize.empty()).values()).flatCollect(this::elements);
    }

    private MutableList<Object> elements(List<String> paths)
    {
        return Lists.mutable.withAll(paths).collect(this::element).select(java.util.Objects::nonNull);
    }

    /** Every indexed function, by name then by number of parameters. */
    private Map<String, Map<Long, List<String>>> functionIndex()
    {
        if (functionIndex == null)
        {
            Map<String, Map<Long, List<String>>> index = new HashMap<>();
            for (Archive archive : archives)
            {
                FbsNode section = sectionNode(archive, "functionIndex", "FunctionIndex");
                for (Object entry : section == null ? Lists.fixedSize.empty() : field(section, "entries"))
                {
                    indexFunction(index, (FbsNode) entry);
                }
            }
            functionIndex = index;
        }
        return functionIndex;
    }

    private void indexFunction(Map<String, Map<Long, List<String>>> index, FbsNode entry)
    {
        List<Object> paths = field(entry, "full_path");
        List<Object> names = field(entry, "function_name");
        List<Object> functionTypes = field(entry, "function_type");
        if (paths.isEmpty() || names.isEmpty())
        {
            return;
        }
        long arity = functionTypes.isEmpty() ? 0 : field((FbsNode) functionTypes.get(0), "parameters").size();
        index.computeIfAbsent((String) names.get(0), k -> new java.util.TreeMap<>()).computeIfAbsent(arity, k -> Lists.mutable.empty()).add((String) paths.get(0));
    }

    /** Is an element stored as `storedAs` a Type? Asked once per stored type name. */
    private boolean isTypeStoredAs(String storedAs)
    {
        return typeStoredAs.computeIfAbsent(storedAs, k ->
        {
            // The factory is keyed by the FlatBuffers table, which is the stored
            // type name plus "Def" (as `elementNode` spells it when decoding).
            LazyObject prototype = types.apply(k + "Def");
            Object type = prototype == null ? null : element(prototype._purePath());
            Object typeClass = element("platform::pure::metamodel::type::Type");
            return type != null && typeClass != null && Metadata.isOrSpecializes(type, typeClass);
        });
    }

    private List<Object> field(FbsNode node, String name)
    {
        return org.finos.legend.pure.platform.java.runtime.PureValues.list(_pdb_reader_reader.readField(schema, node, name));
    }

    /** A section of the archive, read as the FlatBuffers table `table`. */
    private FbsNode sectionNode(Archive archive, String section, String table)
    {
        Zip.Entry entry = archive.sections.get(section);
        return entry == null
                ? null
                : _pdb_reader_reader.rootNode(archive.zip.read(entry), table);
    }

    private String sectionText(Archive archive, String section)
    {
        Zip.Entry entry = archive.sections.get(section);
        return entry == null
                ? null
                : new String(archive.zip.read(entry), java.nio.charset.StandardCharsets.UTF_8);
    }

    /** The string value of `key` in a flat JSON object — the manifest is one. */
    private static String jsonString(String json, String key)
    {
        int at = json.indexOf('"' + key + '"');
        int start = at < 0 ? -1 : json.indexOf('"', json.indexOf(':', at) + 1);
        return start < 0 ? null : json.substring(start + 1, json.indexOf('"', start + 1));
    }


    /** The name of the module holding the element at {@code path}, the first of several; null when none does. */
    public String moduleName(String path)
    {
        Archive holder = Lists.adapt(archives).detect(archive -> archive.entries.containsKey(path));
        return holder == null ? null : moduleName(holder);
    }

    private String moduleName(Archive archive)
    {
        if (archive.moduleName == null)
        {
            String manifest = sectionText(archive, "manifest");
            archive.moduleName = manifest == null ? null : jsonString(manifest, "name");
        }
        return archive.moduleName;
    }

    /** True while an element is being decoded (decoding builds objects itself). */
    static final ThreadLocal<Boolean> DECODING = ThreadLocal.withInitial(() -> Boolean.FALSE);

    private final Map<String, Object> canonicalGenericTypes = new HashMap<>();

    /** The GenericType element of the class at {@code path}, what every instance of it has as its classifier; null when it has none. */
    Object canonicalGenericType(String path)
    {
        Object known = canonicalGenericTypes.get(path);
        if (known == null)
        {
            known = element(Metadata.CANONICAL_GENERIC_TYPES + "GenericType_" + path.replace("::", "_"));
            if (known != null)
            {
                canonicalGenericTypes.put(path, known);
            }
        }
        return known;
    }

    /** The element at {@code path} (or a nested element {@code Owner.member}), or null. */
    public Object element(String path)
    {
        Object read = elements.get(path);
        if (read != null || elements.containsKey(path))
        {
            return read;
        }
        boolean outermost = !DECODING.get();
        DECODING.set(Boolean.TRUE);
        try
        {
            return elementInternal(path);
        }
        finally
        {
            if (outermost)
            {
                DECODING.set(Boolean.FALSE);
            }
        }
    }

    private Object elementInternal(String path)
    {
        if (elements.containsKey(path))
        {
            return elements.get(path);
        }
        Object element = null;
        for (Archive archive : archives)
        {
            element = decode(archive, path);
            if (element != null)
            {
                // Its own path, so a Package can merge its children across archives.
                ((LazyObject) element).elementPath = path;
                break;
            }
        }
        if (element == null && path.lastIndexOf('.') > 0)
        {
            int dot = path.lastIndexOf('.');
            // 'Owner.member': a qualified property by its id, or a member by its name
            Object owner = element(path.substring(0, dot));
            Object byId = member(owner, "id", path.substring(dot + 1), "qualifiedProperties");
            element = byId != null ? byId : member(owner, "name", path.substring(dot + 1), "qualifiedProperties", "properties", "propertiesFromAssociations", "values");
        }
        elements.put(path, element);
        return element;
    }

    /** The element at {@code path} as this archive stores it, or null. */
    private Object decode(Archive archive, String path)
    {
        Zip.Entry entry = archive.entries.get(path);
        if (entry == null)
        {
            return null;
        }
        String typeName = entry.name.substring(entry.name.lastIndexOf('.') + 1);
        // An element's decoded bytes are held for as long as its node is, and a
        // List of boxed Long costs eight times a byte[].
        // The reader takes a Binary — the raw byte[] handle. ByteList existed
        // only to present the buffer as a boxed Integer[*].
        byte[] data = archive.zip.read(entry);
        // A table the schema does not declare is a language extension's element read by a runtime that
        // never registered that language (and so never got its schema fragment): say so, rather than
        // decode an object whose every property is empty.
        if (_pdb_schema_model.table(schema, typeName + "Def").isEmpty())
        {
            throw new IllegalStateException(path + ": no schema for " + typeName + "Def — is the language that defines it registered?");
        }
        return wrap(_pdb_reader_reader.elementNode(data, typeName), null);
    }

    /**
     * A package's children as every archive sees them: each PDB stores its own
     * Package element for a shared path (core.pdb lists the library's children,
     * core-tests.pdb the test packages), so first-archive-wins would hide most
     * of a package.
     */
    private List<Object> mergedChildren(LazyObject owner)
    {
        MutableList<Object> merged = Lists.mutable.empty();
        java.util.Set<String> names = new java.util.HashSet<>();
        for (Archive archive : archives)
        {
            Object element = archive.entries.containsKey(owner.elementPath) ? decode(archive, owner.elementPath) : null;
            LazyObject pkg = element == null ? null : (LazyObject) element;
            for (Object child : pkg == null ? Lists.fixedSize.empty() : read(pkg, "children"))
            {
                List<Object> childNames = ((LazyObject) child).__values("name");
                if (childNames.isEmpty() || names.add((String) childNames.get(0)))
                {
                    merged.add(child);
                }
            }
        }
        if (ROOT.equals(owner.elementPath))
        {
            // Only the archive declaring the root (core) stores one, with its own children: the others store
            // what they have at the top level.
            for (Archive archive : archives)
            {
                for (String path : archive.entries.keySet())
                {
                    if (!path.contains("::") && names.add(path))
                    {
                        merged.add(element(path));
                    }
                }
            }
        }
        return merged.asUnmodifiable();
    }

    /** The path of the root package. */
    private static final String ROOT = "::";

    List<Object> read(LazyObject owner, String property)
    {
        if ("children".equals(property) && owner.elementPath != null)
        {
            return mergedChildren(owner);
        }
        String field = fieldName(owner.node, property);
        if (field == null)
        {
            return Lists.fixedSize.empty();
        }
        MutableList<Object> decoded = Lists.mutable.empty();
        for (Object value : _pdb_reader_reader.readField(schema, owner.node, field))
        {
            Object converted = convert(owner, property, value);
            if (converted != null)
            {
                // a column read's column is written inline: read back as its receiver's own
                decoded.add("func".equals(property) ? receiversColumn(owner, converted) : converted);
            }
        }
        return decoded.asUnmodifiable();
    }

    private static final String COLUMN = "platform::pure::metamodel::relation::Column";

    /**
     * A column read ({@code $row.col}) as a PDB holds it: its column is written inline (a relation type's
     * column has no address), and read back as the column of that name in the receiver's relation type — the
     * object the compiler resolved the read to. Mirrors the other readers' ColumnReads.
     */
    private static Object receiversColumn(LazyObject read, Object func)
    {
        if (!(func instanceof BuiltObject column) || !COLUMN.equals(column._purePath()))
        {
            return func;
        }
        Object name = first(column.__values("name"));
        Object receiver = first(read.__values("parametersValues"));
        Object genericType = receiver instanceof BuiltObject r ? first(r.__values("genericType")) : null;
        Object type = genericType instanceof BuiltObject g ? first(g.__values("type")) : null;
        if (type instanceof BuiltObject t)
        {
            Object found = Lists.adapt(t.__values("columns")).detect(c -> c instanceof BuiltObject lc && name != null && name.equals(first(lc.__values("name"))));
            if (found != null)
            {
                return found;
            }
        }
        throw new IllegalStateException("PDB reader: the column read '" + name + "' has no column of that name in its receiver's relation type");
    }

    private static Object first(List<Object> values)
    {
        return values.isEmpty() ? null : values.get(0);
    }

    /**
     * The enum value an AtomicValue's text names, when the AtomicValue is typed by an enumeration: its
     * generated constant. Null for a String, or for an enumeration without a generated enum.
     */
    private static Object atomicEnumValue(LazyObject atomicValue, String text)
    {
        for (Object genericType : atomicValue.__values("genericType"))
        {
            if (!(genericType instanceof BuiltObject))
            {
                continue;
            }
            for (Object type : ((BuiltObject) genericType).__values("type"))
            {
                if (type instanceof BuiltObject && ((BuiltObject) type)._purePath().equals("platform::pure::metamodel::type::Enumeration"))
                {
                    // No generated enum (an enumeration compiled at run time): the text stays, and
                    // enumValues turns it into the value. Reading the enumeration's values here would
                    // come straight back through this AtomicValue.
                    return Metadata.enumConstant(Metadata.path(type, "::"), text.substring(text.lastIndexOf('.') + 1));
                }
            }
        }
        return null;
    }

    private Object convert(LazyObject owner, String property, Object value)
    {
        if (value instanceof FbsNode node)
        {
            if ("ExtensionValueDef".equals(node.type()))
            {
                return extensionValue(node);
            }
            if (!SCALAR_WRAPPERS.contains((String) node.type()))
            {
                return wrap(node, owner);
            }
            Object unwrapped = _pdb_reader_reader.unwrapValueDef(node);
            // An enum value in an AtomicValue is written as its text, "Enumeration.VALUE": the
            // AtomicValue's type says which it is (testEnumValuePropertyDefaultValueIsTheValue).
            if ("value".equals(property) && "StringValueDef".equals(node.type()) && owner._purePath().endsWith("::AtomicValue"))
            {
                Object enumValue = atomicEnumValue(owner, (String) unwrapped);
                if (enumValue != null)
                {
                    return enumValue;
                }
            }
            // A Decimal is stored as its text; the value is a BigDecimal, as
            // everywhere else on the platform (Pure's Decimal is exact).
            return "DecimalValueDef".equals(node.type()) && unwrapped instanceof String
                    ? new java.math.BigDecimal((String) unwrapped)
                    : unwrapped;
        }
        if (value instanceof ReadPointerRef pointer)
        {
            return resolve(pointer);
        }
        if (value instanceof ReadAncestorRef ancestor)
        {
            LazyObject target = owner;
            for (long i = 0; i < (Long) ancestor.depth() && target != null; i++)
            {
                target = target.parent;
            }
            return target;
        }
        return value instanceof String text ? owner.__enumValue(property, text) : value;
    }

    /**
     * A language extension's value (an expression island compiled to its own class): its blob is a finished
     * FlatBuffer rooted at the extension's table, declared by the fragment its language registered. A blob is
     * re-sliced on every read, so the decoded object is kept by where the ExtensionValueDef sits — one object
     * per value, as for every other node. Written with a fresh stack: nothing in it reaches back out.
     */
    private LazyObject extensionValue(FbsNode node)
    {
        Map<Long, LazyObject> byPosition = extensionValues.computeIfAbsent(node.bytes(), k -> new HashMap<>());
        LazyObject object = byPosition.get((Long) node.pos());
        if (object == null)
        {
            FbsNode root = _pdb_reader_reader.decodeExtensionValue(schema, node);
            // A value of a language this runtime never registered (so its schema fragment is missing): say so,
            // as for an element, rather than decode an object whose every property is empty.
            if (_pdb_schema_model.table(schema, (String) root.type()).isEmpty())
            {
                throw new IllegalStateException("no schema for " + root.type() + " — is the language that defines it registered?");
            }
            object = wrap(root, null);
            byPosition.put((Long) node.pos(), object);
        }
        return object;
    }

    /**
     * The object of a node in the object that holds it. An archive holds identical nodes once, so a node can be in
     * several objects: it is another object in each, since what it refers to around it (an AncestorRef) differs.
     */
    private LazyObject wrap(FbsNode node, LazyObject parent)
    {
        Map<NodeOf, LazyObject> inParent = nodes.computeIfAbsent(node.bytes(), k -> new HashMap<>());
        NodeOf key = new NodeOf(parent == null ? null : parent.original, (Long) node.pos());
        LazyObject object = inParent.get(key);
        if (object == null)
        {
            object = types.apply((String) node.type());
            if (object == null)
            {
                object = new UntypedObject((String) node.type());
            }
            object.runtime = this;
            object.node = node;
            object.parent = parent;
            inParent.put(key, object);
        }
        return object;
    }

    private Object resolve(ReadPointerRef pointer)
    {
        List<?> segs = (List<?>) pointer.segs();
        if (segs.isEmpty())
        {
            return null;
        }
        long kind = (Long) pointer.kind();
        if (kind == 0)
        {
            return element(String.join("::", segs.stream().map(String::valueOf).toList()));
        }
        Object owner = element((String) segs.get(0));
        String name = (String) segs.get(1);
        return switch ((int) kind)
        {
            case 1 -> member(owner, "name", name, "properties", "propertiesFromAssociations", "values");
            // a qualified property by its id: a class may hold several of one name
            case 2 -> member(owner, "id", name, "qualifiedProperties", "qualifiedPropertiesFromAssociations");
            case 3 -> valued(owner, name, "p_stereotypes");
            case 4 -> valued(owner, name, "p_tags");
            default -> null;
        };
    }

    /** The first value of `lists` on `owner` whose `key` property is `name`. */
    private static Object member(Object owner, String key, String name, String... lists)
    {
        if (!(owner instanceof BuiltObject lazy))
        {
            return null;
        }
        for (String list : lists)
        {
            for (Object candidate : lazy.__values(list))
            {
                if (candidate instanceof BuiltObject c && name.equals(c.one(key)))
                {
                    return candidate;
                }
            }
        }
        return null;
    }

    private static Object valued(Object owner, String value, String list)
    {
        if (owner instanceof BuiltObject lazy)
        {
            for (Object candidate : lazy.__values(list))
            {
                if (candidate instanceof BuiltObject c && value.equals(c.one("value")))
                {
                    return candidate;
                }
            }
        }
        return null;
    }

    /** The FlatBuffer field holding `property` on the node's table, or null when the table has none. */
    private String fieldName(FbsNode node, String property)
    {
        FbsTable table = _pdb_schema_model.table(schema, (String) node.type()).getFirst();
        if (table == null)
        {
            return null;
        }
        String snake = property.replaceAll("([A-Z])", "_$1").toLowerCase();
        for (String candidate : List.of(property, snake, snake + "_", property + "_"))
        {
            for (Object field : (List<?>) table.fields())
            {
                if (candidate.equals(((FbsField) field).name()))
                {
                    return candidate;
                }
            }
        }
        return null;
    }

    /** A node, by its position, in the object that holds it: that very object, not one equal to it. */
    private record NodeOf(LazyObject parent, long position)
    {
        @Override
        public boolean equals(Object other)
        {
            return other instanceof NodeOf that && parent == that.parent && position == that.position;
        }

        @Override
        public int hashCode()
        {
            return 31 * System.identityHashCode(parent) + Long.hashCode(position);
        }
    }

    private static final class Archive
    {
        final Zip zip;
        final Map<String, Zip.Entry> entries = new HashMap<>();
        /** The type each element is stored as ('Class', 'NativeFunction', ...). */
        final Map<String, String> elementTypes = new HashMap<>();
        /** The archive's own sections: manifest, functionIndex, elementIndex. */
        final Map<String, Zip.Entry> sections = new HashMap<>();
        /** What the manifest names it, once asked. */
        String moduleName;

        Archive(Zip zip)
        {
            this.zip = zip;
            for (Zip.Entry entry : zip.entries().values())
            {
                String name = entry.name;
                if (!name.startsWith("elements/"))
                {
                    sections.put(name, entry);
                    continue;
                }
                String path = name.substring("elements/".length(), name.lastIndexOf('.')).replace("/", "::");
                entries.put(path.isEmpty() ? "::" : path, entry);
                elementTypes.put(path.isEmpty() ? "::" : path, name.substring(name.lastIndexOf('.') + 1));
            }
        }
    }

    /** A node whose table has no generated implementation. */
    private static final class UntypedObject extends LazyObject
    {
        private final String table;

        UntypedObject(String table)
        {
            this.table = table;
        }

        @Override
        public String _purePath()
        {
            return table.endsWith("Def") ? table.substring(0, table.length() - 3) : table;
        }
    }
}
