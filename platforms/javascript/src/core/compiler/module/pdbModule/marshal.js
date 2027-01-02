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

// MARSHALLING: turn values decoded by the TRANSLATED SELF-HOSTED PURE READER
// (pdb/reader/reader.pure via pure-reader.js) into the shapes the translated
// runtime expects, and build the metadata services it calls (`metadataHost`).
//
// This is the wiring half reader.pure deliberately leaves to the host: element
// identity (the __pureResolve proxies), per-(address,prop) caching, PointerRef
// resolution, AncestorRef cycle closure, *ValueDef unboxing and enum
// rehydration. Every one of those exists because the value came out of
// FlatBuffer BYTES — which is why it lives under pdb/ and why an in-memory
// element needs none of it (readProp returns `node.obj[prop]` and stops).
//
// The graph queries it installs (subtypeOf / instanceOf / pathToElement) are
// thin delegates to the registry; only `__metadataRead` does real work here.

import {
    readField, readFieldOf, hasField, unwrapValueDef, rootNode,
    isFbsNode, isPointerRef, isAncestorRef, asList, POINTER_KINDS,
} from "./pure-reader.js";

const camelToSnake = (s) => s.replace(/([A-Z])/g, "_$1").toLowerCase();

// Pure property name -> the table's fbs field def (readField wants fbs names).
function fieldDef(sx, type, prop) {
    const t = sx.tables.get(type);
    if (!t) return null;
    for (const c of [prop, camelToSnake(prop), camelToSnake(prop) + "_", prop + "_"]) {
        const f = t.byName.get(c);
        if (f) return f;
    }
    return null;
}

// Scalar `*ValueDef` wrappers -> the bare primitive (mirrors the write-side that
// packs a raw AtomicValue payload into the matching def). The translated
// unwrapValueDef handles elision defaults; Decimals are stored as a string and
// rehydrated through the runtime's Big constructor.
const VALUE_DEFS = new Set(["IntegerValueDef", "FloatValueDef", "BooleanValueDef", "StringValueDef", "DecimalValueDef"]);

// Enum-typed properties are stored as bare name strings (the writer emits
// value._name()); rehydrate them to the runtime's enum-value singletons so
// `.name` access and `==` against the constants work. These are the fields of
// the metamodel typed by an enumeration. The singletons are
// the generated core-metamodel exports, merged onto globalThis by loadCompiler.
const ENUM_STRING_FIELDS = {
    operation_type: "platform$pure$metamodel$relation$GenericTypeOperationType",
    aggregation: "platform$pure$metamodel$function$property$AggregationKind",
    variance: "platform$pure$metamodel$type$generics$Variance",
};
function rehydrateEnum(fieldName, v) {
    const enumType = ENUM_STRING_FIELDS[fieldName];
    return enumType && typeof v === "string" ? enumValue(enumType, v) : v;
}

// The value of a class of a language extension: its class says which properties are of an enumeration. (The metamodel's own
// two are named above: reading its classes to find them would need them.)
const isExtensionClass = (classPath) => typeof classPath === "string" && !classPath.startsWith("platform::pure::");
function rehydrateExtensionEnum(classPath, property, v) {
    if (typeof v !== "string" || !isExtensionClass(classPath)) return v;
    const enumeration = globalThis.__pureHost?.metadataPropertyEnumeration?.(classPath, property);
    return enumeration ? enumValue(enumeration.split("::").join("$"), v) : v;
}

function enumValue(enumType, v) {
    const values = globalThis[enumType];
    // An Enum instance, not a bare `{name}`: a pdb-decoded enum value is read like any other graph
    // value, so it has to answer `_name()` the way the generated enum consts do. No classifier is
    // synthesised here — an enum value's classifier is its ENUMERATION, and this path knows only
    // the enum type's generated const.
    return (values && values[v]) || globalThis.__newOf("platform$pure$metamodel$type$Enum", { name: v });
}

// Enum-value LITERALS are stored as an AtomicValue whose string payload is
// `Owner.ValueName` (no dedicated union member exists — enum PDOs are too
// small to pay the table overhead). Mirror the reference reconstructor
// (truffle AtomicValueEnumReconstructor): when the AtomicValue's genericType
// points at an Enumeration, swap the string for the runtime's enum-value
// singleton (the generated `const <Enum> = {VALUE: {name}}` exports, merged
// onto globalThis). Non-enum-typed strings pass through — they're real
// String literals.
function rehydrateAtomicEnum(raw, genericType) {
    const t = genericType && genericType.type;
    const typePath = t && (t.__purePath ?? t.path);
    if (typeof typePath !== "string"
            || !globalThis.__pureHost?.metadataInstanceOf
            || !globalThis.__pureHost.metadataInstanceOf(typePath, "platform::pure::metamodel::type::Enumeration")) {
        return raw;
    }
    const name = raw.slice(raw.lastIndexOf(".") + 1);
    const values = globalThis[typePath.split("::").join("$")];
    if (values && values[name]) return values[name];
    // The generated const for this enumeration is not loaded in this host (a test-model enumeration
    // under the in-process translator, say), so synthesise the value. An Enum INSTANCE with a real
    // classifier, not a bare `{name}`: `$v->type()` and `$v->genericType()` read it, and so does
    // every accessor — an enum value is read like any other graph value.
    return globalThis.__newOf("platform$pure$metamodel$type$Enum", {
        name,
        classifierGenericType: globalThis.__newCgt({ type: globalThis.__pureResolve(typePath) }),
    });
}

// Marshal a decoded value into the shape the translated runtime expects:
//   scalar         -> as-is
//   ReadPointerRef -> element proxy (separate element)
//   ReadAncestorRef-> the ancestor's output object
//   inline node    -> self-describing object (proxies for type refs within), its properties read on demand
//
// `holder` is what holds the value (an Unread): each knows the one that holds it, up to the element's own proxy
// (rootHolder), which mirrors the writer's per-element write stack. An AncestorRef(depth) is a back-reference depth
// levels up that chain — depth 0 is the containing table itself — so resolving it returns the same object, closing
// the cycle exactly as the JVM wrapper's _fbParent() walk does. This is the wiring half of AncestorRef; the format
// half (decoding depth) lives in reader.pure.
// Give a decoded value the prototype of its Pure class, so a pdb-backed object answers the
// generated `_<property>()` accessors exactly as a compiler-built instance does. The class path
// comes from the value's own `classifierGenericType`, which is the only thing that identifies it:
// an FBS table is named `<SimpleName>Def` with no package, and the same simple name exists in more
// than one package (`GenericType` is both a metamodel and a protocol class), so the table name
// cannot be mapped back to a Pure path.
//
// setPrototypeOf, NOT a copy: this exact object is what holds its values (Unread), for AncestorRef back-references
// to point at, and the graph is genuinely cyclic, so swapping in a new object here would leave those cycles pointing
// at the abandoned one.
function classify(out, tableType) {
    const base = prototypeOf(out, tableType);
    return base === undefined ? out : Object.setPrototypeOf(out, base);
}
function prototypeOf(out, tableType) {
    // An ENUM VALUE cannot be typed from its classifier, because an enum value's classifier names
    // its ENUMERATION (whose global is the generated const — an object, not a class), not the class
    // it is an instance of. The writer's table name says it exactly: every enum value is an
    // instance of platform::pure::metamodel::type::Enum.
    if (tableType === "EnumDef") {
        const E = globalThis["platform$pure$metamodel$type$Enum"];
        return typeof E === "function" ? E.prototype : undefined;
    }
    const t = out.classifierGenericType && out.classifierGenericType.type;
    const path = t && (typeof t.__purePath === "string" ? t.__purePath
                     : typeof t.path === "string" ? t.path : undefined);
    if (typeof path !== "string") return undefined;
    const Cls = globalThis[path.split("::").join("$")];
    if (typeof Cls === "function") return Cls.prototype;
    // The classifier names an ENUMERATION rather than a class — a generated enumeration's global is
    // a const object of its values, not a constructor — so what we are classifying is an ENUM
    // VALUE, and every enum value is an instance of platform::pure::metamodel::type::Enum.
    //
    // The table name cannot tell us this: an Enumeration stores its values in
    // `properties: [PropertyDef]` (see EnumerationDef in m3.fbs), so an enum value arrives here
    // looking exactly like a real property.
    if (Cls && typeof Cls === "object") {
        const E = globalThis["platform$pure$metamodel$type$Enum"];
        return typeof E === "function" ? E.prototype : undefined;
    }
    // A class this host has not loaded (the in-process PCT translates platform::pure::functions only): the generic
    // accessor prototype runtime-lib provides, so `_type()` on a decoded generic type answers as on a loaded one.
    return globalThis.__accessorPrototype;
}

// --- values read on demand ----------------------------------------------------
// A table inside an element is an object of its class that holds its type and its place in the element's block of bytes
// (its Unread); any other property is read from there the first time it is asked for, and is the object's own from then
// on. Most are never asked for: 85 in 100 when the translator reads functions, more for a program that only runs. What
// needs the whole of an object (a copy, a comparison, a print) asks runtime-lib's __whole for it first.
// The JVM's LazyObject is the same thing.
const UNREAD = Symbol.for("pure.unread");
const CLASSIFIER = "classifierGenericType";
const define = (object, property, value) => Object.defineProperty(object, property, { value, writable: true, enumerable: true, configurable: true });

class Unread {
    constructor(sx, node, tdef, object, up) {
        this.sx = sx;
        this.node = node;
        this.tdef = tdef;
        this.object = object;
        this.up = up;
        this.some = false; // whether a property was read already, one at a time
    }

    read(f) {
        const v = marshalField(this.sx, this.node, f, this);
        if (v === undefined) return undefined;
        const value = rehydrateEnum(f.name, v);
        if (f.property === "value" && this.node.type === "AtomicValueDef" && typeof value === "string") return rehydrateAtomicEnum(value, this.object.genericType);
        if (f.property === "func") return receiversColumn(value, () => this.object.parametersValues);
        return typeof value === "string" ? rehydrateExtensionEnum(classifierPath(this.object), f.property, value) : value;
    }

    // Everything not read yet, leaving the object as if it had been read at once: its properties in the order of its
    // table, whatever was asked for before.
    all() {
        const object = this.object;
        this.tdef.fields.forEach((f) => {
            const own = Object.hasOwn(object, f.property);
            const v = own ? object[f.property] : this.read(f);
            if (own && this.some) delete object[f.property];
            if (v !== undefined && (!own || this.some)) define(object, f.property, v);
        });
        object[UNREAD] = undefined;
    }
}

// The prototype of the tables of one type whose class has the prototype `base`: a getter for each property, which gives
// what the class says (a default) for one the table does not hold. Made once for each.
function readingPrototype(tdef, base) {
    tdef.prototypes ??= new Map();
    const made = tdef.prototypes.get(base);
    if (made !== undefined) return made;
    const prototype = tdef.fields.filter((f) => f.property !== CLASSIFIER).reduce((proto, f) => Object.defineProperty(proto, f.property, {
        enumerable: false, configurable: true,
        get() {
            const unread = this[UNREAD];
            const v = unread === undefined ? undefined : unread.read(f);
            if (v === undefined) return Reflect.get(base, f.property, this);
            unread.some = true;
            define(this, f.property, v);
            return v;
        },
        set(v) { define(this, f.property, v); },
    }), Object.create(base));
    tdef.prototypes.set(base, prototype);
    return prototype;
}

// What holds the properties of the element at `address`: its proxy, the runtime's identity for it.
const rootHolder = (address) => ({ object: globalThis.__pureResolve(address), up: undefined });

// The classifier of a value the reader synthesises (a pointer, an annotation): a GenericTypeValue built by the
// runtime (__newCgt), which answers the generated accessors (`_type()`) as a decoded one does.
function typeRef(cls) {
    const slots = { type: globalThis.__pureResolve(cls) };
    return typeof globalThis.__newCgt === "function" ? globalThis.__newCgt(slots) : slots;
}

export function marshal(sx, v, holder = undefined) {
    if (v === undefined || v === null) return undefined;
    if (Array.isArray(v)) return v.map((x) => marshal(sx, x, holder));
    if (isPointerRef(v)) {
        const arr = asList(v.segs);
        const kind = POINTER_KINDS[Number(v.kind)] ?? "Element";
        // Stereotype/Tag pointers aren't elements: the path is [..profile, name].
        // It is the one its profile declares; the annotation is synthesized (profile + name) only for a profile
        // that is not there to read.
        if (kind === "Stereotype" || kind === "Tag") {
            const cls = kind === "Stereotype" ? "platform::pure::metamodel::extension::Stereotype" : "platform::pure::metamodel::extension::Tag";
            const profile = arr.slice(0, -1).join("::");
            const declared = asList(globalThis.__pureHost.metadataRead(profile, kind === "Stereotype" ? "p_stereotypes" : "p_tags"))
                .find((annotation) => annotation.value === arr[arr.length - 1]);
            return declared ?? classify({
                profile: globalThis.__pureResolve(profile),
                value: arr[arr.length - 1],
                classifierGenericType: typeRef(cls),
            });
        }
        // (Qualified)Property pointers are TempCompilerPointers, not elements: the
        // path is [..owner segments, member]. Rebuild the pointer object so the
        // graph printer's PropertyPointer/QualifiedPropertyPointer arms match.
        if (kind === "Property" || kind === "QualifiedProperty") {
            const cls = "platform::pure::metamodel::pointer::" + kind + "Pointer";
            const ownerPath = arr.slice(0, -1).join("::");
            const member = arr[arr.length - 1];
            const ptr = classify({
                path: ownerPath,
                element: member,
                classifierGenericType: typeRef(cls),
            });
            // Property-shaped reads resolve lazily through the owner element
            // (e.g. the translator's findAssociationPartner walks
            // `cls.propertiesFromAssociations` reading `.name`/`.owner`/
            // `.multiplicity`). Non-enumerable so the pointer's printed/
            // compared shape stays exactly the printer-matched trio above.
            // A property is found by its name; a qualified property by its id (a class may hold several of
            // one name), its name being the one it is declared with.
            const qualified = kind === "QualifiedProperty";
            const resolved = () => {
                const props = globalThis.__pureHost.metadataRead(ownerPath, qualified ? "qualifiedProperties" : "properties");
                return (Array.isArray(props) ? props : [props]).find((p) => p && (qualified ? p.id : p.name) === member);
            };
            Object.defineProperty(ptr, "name", { get: () => (qualified ? resolved()?.name ?? member : member) });
            if (qualified) Object.defineProperty(ptr, "id", { get: () => member });
            Object.defineProperty(ptr, "owner", { get: () => globalThis.__pureResolve(ownerPath) });
            // What a class holds of an association is such a pointer: a call to a qualified property needs its
            // parameters, and running or translating it its body.
            ["multiplicity", "genericType", ...(qualified ? ["parameters", "expressionSequence"] : [])]
                .forEach((slot) => Object.defineProperty(ptr, slot, { get: () => resolved()?.[slot] }));
            return ptr;
        }
        const p = arr.join("::");
        // Mirror the JVM's PointerRefResolver: getElement() on a path that
        // isn't stored yields null (e.g. the reference writer's toString
        // fallback for relation columns — a bare column name). A synthetic
        // proxy here would flow a phantom element into match dispatch.
        // Optimization GenericTypes are the exception: not stored, but the
        // resolver synthesizes them (readProp's synthOptGenericType).
        if (globalThis.__pureHost?.metadataPathToElement
                && globalThis.__pureHost.metadataPathToElement(p, "::") === null
                && !p.startsWith(OPT_PREFIX)) {
            return undefined;
        }
        return globalThis.__pureResolve(p);
    }
    if (isAncestorRef(v)) {
        const ancestor = Array.from({ length: Number(v.depth) }).reduce((h) => h?.up, holder);
        if (ancestor === undefined) throw new Error(`AncestorRef depth ${v.depth} exceeds what holds it`);
        return ancestor.object;
    }
    if (isFbsNode(v)) {
        // A language extension's value (an expression island compiled to its own class): its blob is a finished
        // FlatBuffer rooted at the extension's table, declared by the fragment its language registered. Written
        // on its own, so nothing in it reaches back up to what holds it.
        if (v.type === "ExtensionValueDef") {
            const root = rootNode(readField(sx, v, "blob")[0], readField(sx, v, "kind")[0]);
            if (!sx.tables.has(root.type)) throw new Error(`no schema for ${root.type} — is the language that defines it registered?`);
            return marshal(sx, root);
        }
        // A scalar `*ValueDef` wraps a single primitive in `val` (the FlatBuffer
        // encoding of an AtomicValue's raw payload). Unwrap it back to the bare
        // scalar the runtime holds in memory. (ValueDefs are not write-stack
        // levels — the writer emits them via encode helpers, not writeX — so they hold nothing.)
        if (VALUE_DEFS.has(v.type)) {
            const raw = unwrapValueDef(v);
            return v.type === "DecimalValueDef" ? globalThis.__dec(raw) : raw;
        }
        const tdef = sx.tables.get(v.type);
        const out = {};
        if (!tdef) return classify(out, v.type);
        const unread = new Unread(sx, v, tdef, out, holder);
        out[UNREAD] = unread;
        // its type first: what its class is, and all that is known of it until it is asked
        const classifier = tdef.classifier ??= tdef.fields.find((f) => f.property === CLASSIFIER) ?? null;
        const cgt = classifier === null ? undefined : marshalField(sx, v, classifier, unread);
        if (cgt !== undefined) out[CLASSIFIER] = cgt;
        return Object.setPrototypeOf(out, readingPrototype(tdef, prototypeOf(out, v.type) ?? Object.prototype));
    }
    return v;
}

// A column read ($row.col) as a PDB holds it: its column is written inline (a relation type's column has
// no address), and read back as the column of that name in the receiver's relation type — the object the
// compiler resolved the read to. Mirrors the JVM readers' ColumnReads.
const COLUMN = "platform::pure::metamodel::relation::Column";
function classifierPath(value) {
    const t = value && value.classifierGenericType && value.classifierGenericType.type;
    return t && (typeof t.__purePath === "string" ? t.__purePath : typeof t.path === "string" ? t.path : undefined);
}
function receiversColumn(func, parametersValues) {
    if (classifierPath(func) !== COLUMN) return func;
    const receiver = asList(parametersValues())[0];
    const type = receiver && receiver.genericType && receiver.genericType.type;
    const column = (type ? [].concat(type.columns ?? []) : []).find((c) => c && c.name === func.name);
    if (!column) throw new Error(`PDB reader: the column read '${func.name}' has no column of that name in its receiver's relation type`);
    return column;
}

// One field of an inline node, mirroring the writer's elision rules: elided
// strings/tables/unions/vectors stay absent (undefined); elided scalars surface
// their FlatBuffer default (so e.g. a 0-valued multiplicity bound isn't dropped
// from the self-describing object) — readField's present-or-default does that.
function marshalField(sx, node, f, holder) {
    if (f.vector) {
        // most lists of a table are not there: asked first, and only that
        return hasField(node, f) ? marshal(sx, readFieldOf(sx, node, f), holder) : undefined;
    }
    if (f.cat === "table" || f.cat === "union" || f.type === "string") {
        const raw = readFieldOf(sx, node, f);
        return raw.length ? marshal(sx, raw[0], holder) : undefined;
    }
    if (f.cat === "enum") return hasField(node, f) ? readFieldOf(sx, node, f)[0] : undefined;
    return readFieldOf(sx, node, f)[0]; // scalar: present-or-default
}

// __metadataRead(address, prop): read one property off the element at `address`.
// Throws "unknown element" when the address isn't stored, which lets the
// runtime's __pureResolve synthesise optimization GenericTypes.
// Optimization GenericType singletons (…optimization::GenericType_<type>) are
// UserDefinedPackageableGenericType instances synthesised from the address —
// most aren't stored. Mirror what the JVM resolver returns for their slots.
const OPT_PREFIX = "platform::pure::metamodel::type::generics::optimization::GenericType_";
const UDPGT = "platform::pure::metamodel::type::generics::UserDefinedPackageableGenericType";
function synthOptGenericType(address, prop) {
    if (prop === "type") return globalThis.__pureResolve(address.slice(OPT_PREFIX.length).replace(/_/g, "::"));
    if (prop === "classifierGenericType") return globalThis.__newCgt({ type: globalThis.__pureResolve(UDPGT) });
    if (prop === "typeArguments" || prop === "multiplicityArguments" || prop === "typeVariableValues") return [];
    return undefined;
}

// Lambda AST sub-addresses: the translator wraps every translated lambda with
// `__lambda(arrow, '<rootPath>$lambda/<idx>')` (wrapLambdaWithAst), and
// reflective reads on the wrapped closure (`.expressionSequence`,
// `.classifierGenericType`, …) come here with that synthetic address. The
// lambda's AST is stored INSIDE its containing element's blob, and `<idx>`
// was assigned by the translator's collectLambdasInOrder over the root's
// expressionSequence — so resolve by reading the base element's marshaled
// body and walking it with the SAME translated function (available when the
// translator stack is loaded; without it, fall through to unknown-element,
// as before). On Truffle the equivalent addresses resolve against the
// injected graph; this is the PDB-backed analog.
const LAMBDA_SEP = "$lambda/";
const COLLECT_LAMBDAS =
    "platform$extensions$language$javascript$translation$collectLambdasInOrder_ValueSpecification_MANY__LambdaFunction_MANY_";
// `lambdasOf` keeps the lambdas of each element already walked (metadataHost, which evicts them with its reads): five
// properties are read of a lambda, and an element holds several.
function resolveLambdaAst(store, address, lambdasOf) {
    const at = address.indexOf(LAMBDA_SEP);
    const basePath = address.slice(0, at);
    const idx = Number(address.slice(at + LAMBDA_SEP.length));
    const collect = globalThis[COLLECT_LAMBDAS];
    if (typeof collect !== "function" || !Number.isInteger(idx) || !store.hasElement(basePath)) return undefined;
    if (!lambdasOf.has(basePath)) {
        lambdasOf.set(basePath, asList(collect(globalThis.__pureHost.metadataRead(basePath, "expressionSequence") ?? [])));
    }
    return lambdasOf.get(basePath)[idx];
}

// The ROOT package ('::') isn't a stored element — synthesize it: its
// children are the top-level entries across all modules (each PDB's Package
// elements are path-addressed, so top level = paths with no '::').
function synthRoot(store, prop) {
    // '::' matches how the in-memory compiler root prints (the graph printer
    // renders a package value by name; the golden shows `AtomicValue  ::`).
    if (prop === "name") return "::";
    // The optimization-GenericType singleton proxy (same convention as
    // synthOptGenericType): a bare `{type: …}` object has no classifier, and
    // permissive __matchType would let it match ANY class arm (e.g. the
    // printer's GenericTypeOperation arm).
    if (prop === "classifierGenericType") return globalThis.__pureResolve(OPT_PREFIX + "platform_pure_metamodel_Package");
    if (prop === "children") {
        const seen = new Set();
        for (const m of store.modules ?? []) {
            for (const p of m.elementPaths()) if (!p.includes("::")) seen.add(p);
        }
        return [...seen].map((p) => globalThis.__pureResolve(p));
    }
    return undefined;
}

function readProp(store, address, prop, lambdasOf) {
    if (address === "::") return synthRoot(store, prop);
    const node = store.resolve(address);
    if (!node) {
        if (address.startsWith(OPT_PREFIX)) return synthOptGenericType(address, prop);
        if (address.includes(LAMBDA_SEP)) {
            const lam = resolveLambdaAst(store, address, lambdasOf);
            if (lam !== undefined && lam !== null) {
                // A captured lambda VALUE is a translated closure: its AST lives
                // at its own address, not on the function object.
                if (typeof lam === "function" && typeof lam.__purePath === "string" && lam.__purePath !== address) {
                    return globalThis.__pureHost.metadataRead(lam.__purePath, prop);
                }
                return lam[prop];
            }
        }
        throw new Error("unknown element: " + address);
    }
    // LIVE element (in-memory module): the PDO already IS Pure values, so read
    // the property straight off it. None of what follows applies — there is no
    // FlatBuffer to decode, no schema field to look up, and no pointer/ancestor
    // ref to marshal. Marshalling's job is lazy PDB decoding; this isn't that.
    // A translated closure indexed as a live element (e.g. the adapter's
    // canonical lambda injected as `__local::root`) is a JS function tagged with
    // its address; its AST lives at that address, not on the function object.
    if (node.live) {
        const obj = node.obj;
        if (typeof obj === "function" && typeof obj.__purePath === "string" && obj.__purePath !== address) {
            return globalThis.__pureHost.metadataRead(obj.__purePath, prop);
        }
        return obj[prop];
    }
    const sx = store.schema;
    // A table the schema does not declare is a language extension's element read by a registry that
    // never registered that language (and so never got its schema fragment): say so, rather than
    // answer every property with nothing.
    if (!sx.tables.has(node.type)) {
        throw new Error(`${address}: no schema for ${node.type} — is the language that defines it registered?`);
    }
    const f = fieldDef(sx, node.type, prop);
    if (!f) return undefined;
    // What holds its values is the element itself: an AncestorRef reaching all the way up resolves to the element's
    // proxy (the runtime's identity for it), as the JVM wrapper walk terminates at the element wrapper.
    const holder = rootHolder(address);
    // Package children are the UNION over every archive that stores this
    // package (each PDB's Package element lists only its own compile's
    // children), deduped by pointer path — the same merged-package view the
    // JVM/Truffle hosts present.
    if (node.type === "PackageDef" && f.name === "children" && store.resolveAll) {
        const seen = new Set();
        const merged = [];
        for (const n of store.resolveAll(address)) {
            for (const c of readField(sx, n, "children")) {
                const key = isPointerRef(c) ? asList(c.segs).join("::") : c;
                if (seen.has(key)) continue;
                seen.add(key);
                merged.push(marshal(sx, c, holder));
            }
        }
        return merged;
    }
    const raw = readField(sx, node, f.name);
    // An absent vector ([*]) field is [], not undefined ([*]=array convention);
    // absent strings/tables/unions are undefined; elided scalars are their default.
    if (f.vector) return marshal(sx, raw, holder);
    if (!raw.length) return undefined;
    return rehydrateExtensionEnum(store.classifierPath(address), prop, rehydrateEnum(f.name, marshal(sx, raw[0], holder)));
}

// The metadata services the PureRuntime puts on its host object (runtime-lib's `__metadataRead`,
// `__metadataSubtypeOf`, … forward to them).
export function metadataHost(store, opts = {}) {
    const log = opts.log ?? [];
    const cap = opts.cap ?? 5000;
    const rec = (entry) => { if (log.length < cap) log.push(entry); };

    // The full generalization graph from the PDB — covers the metamodel AND the
    // platform::pure::protocol::grammar::* nodes (they're stored elements too), so a
    // separate protocol-grammar oracle isn't needed here (unlike the parser host,
    // which has no PDB).
    const metadataSubtypeOf = (sub, sup) => store.subtypeOf(sub, sup);

    const metadataInstanceOf = (valuePath, typePath) => store.instanceOf(valuePath, typePath);

    // pathToElement accepts a custom separator (e.g. '.'); normalize to '::'
    // before the lookup, and return the canonical '::' address (it becomes
    // the proxy's identity downstream).
    const metadataPathToElement = (path, sep) => {
        const p = sep && sep !== "::" ? path.split(sep).join("::") : path;
        if (p === "" || p === "::") return "::"; // the Root package (synthesized)
        return store.hasElement(p) ? p : null;
    };

    // The Enumeration a class declares a property of, or null.
    const metadataPropertyEnumeration = (classPath, property) => store.propertyEnumeration(classPath, property);

    const metadataModuleName = (path) => store.moduleName(path);

    // Read a property off a stored element; throws "unknown element" for
    // non-stored addresses (drives the optimization-GenericType synthesis).
    // Metadata is immutable while the module list is stable, so cache
    // address -> (prop -> marshalled value) — the same read recurs heavily
    // (e.g. Any.generalizations). Registering/unregistering a module (e.g.
    // layering a freshly written archive for a round-trip) flushes it all; one
    // live element coming or going (javascript::execute's call-scoped graph)
    // evicts only the reads that depend on it: its own address and its
    // `<path>$lambda/<n>` sub-addresses, which resolve through that element.
    const readCache = new Map();
    const lambdaAddresses = new Map(); // element path -> its cached `$lambda/` addresses
    const lambdasOf = new Map(); // element path -> the lambdas of its body, in order (resolveLambdaAst)
    const elementOf = (address) => {
        const i = address.indexOf(LAMBDA_SEP);
        return i < 0 ? address : address.slice(0, i);
    };
    const evictReads = (path) => {
        if (path === undefined) { readCache.clear(); lambdaAddresses.clear(); lambdasOf.clear(); return; }
        readCache.delete(path);
        for (const a of lambdaAddresses.get(path) ?? []) readCache.delete(a);
        lambdaAddresses.delete(path);
        lambdasOf.delete(path);
    };
    if (store.addInvalidationListener) store.addInvalidationListener(evictReads);
    const metadataRead = (address, prop) => {
        let props = readCache.get(address);
        if (props !== undefined) {
            const hit = props.get(prop);
            if (hit !== undefined || props.has(prop)) return hit;
        }
        rec({ fn: "read", address, prop });
        const v = readProp(store, address, prop, lambdasOf);
        if (props === undefined) {
            readCache.set(address, props = new Map());
            const element = elementOf(address);
            if (element !== address) {
                let set = lambdaAddresses.get(element);
                if (set === undefined) lambdaAddresses.set(element, set = new Set());
                set.add(address);
            }
        }
        props.set(prop, v);
        return v;
    };

    // Invoking a metadata function proxy routes to the registry, which asks
    // its modules in order — the in-memory module (when registered) resolves
    // the path's translated global; without one this throws, as before.
    const metadataInvoke = (path, args) => { rec({ fn: "invoke", path }); return store.invoke(path, args); };

    // Metadata-enumeration natives, answered by reading the PDB. Results are
    // element proxies (lazy property access routes back through __metadataRead).
    // The same list, frozen, as long as the store's is the same.
    let listed = { paths: undefined, types: undefined };
    const findAllTypes = () => {
        const paths = store.allTypes();
        if (listed.paths !== paths) listed = { paths, types: Object.freeze(paths.map((p) => globalThis.__pureResolve(p))) };
        return listed.types;
    };
    const findFunctionsByNameAndArity = (name, arity) =>
        store.functionsByNameAndArity(name, arity).map((p) => globalThis.__pureResolve(p));
    const findFunctionsByName = (name) => store.functionsByName(name).map((p) => globalThis.__pureResolve(p));

    return { metadataSubtypeOf, metadataInstanceOf, metadataPathToElement, metadataPropertyEnumeration, metadataModuleName, metadataRead, metadataInvoke, findAllTypes, findFunctionsByNameAndArity, findFunctionsByName };
}
