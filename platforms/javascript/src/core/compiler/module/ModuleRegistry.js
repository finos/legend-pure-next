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

// Module architecture for metadata, mirroring the truffle/bootstrap runtimes:
// a MODULE is a named, dependency-aware unit of metadata — one per .pdb
// archive (PdbModule) or an in-memory equivalent (InMemoryModule) — and a
// REGISTRY resolves paths across the registered modules in order, owning the
// cross-module concerns: package-children union (each PDB's Package element
// lists only its own compile's children; the runtime view is their union),
// the generalization/classifier graph queries, function-index union, invoke
// routing, and cache invalidation when modules are registered/unregistered
// (e.g. a freshly written archive layered over the base PDBs for a
// round-trip, then removed).
//
// Decoding is done by the TRANSLATED SELF-HOSTED PURE READER (pdb/reader/reader.pure
// via pure-reader.js) — only touched elements are inflated/decoded; archive
// opening and inflation stay host wiring (zip/zip.js).
//
// Environment-neutral: takes already-opened archives, and the schema of the
// languages in play from `useLanguages` (PureRuntime.build() calls it with
// withLanguages(...)). The schema is parsed on first use — the translated parser lives in generated JS the hosts import AFTER
// building the registry, so nothing here may touch translated code until the
// first real read.

import {
    parseSchema, toPureBytes, elementNode, rootNode, readField,
    isPointerRef, isAncestorRef, isFbsNode,
} from "./pdbModule/pure-reader.js";

import { languageSchema } from "../../runtime/LanguageExtensions.js";

export { PdbModule } from "./pdbModule/PdbModule.js";
export { InMemoryModule } from "./inMemoryModule/InMemoryModule.js";

// ModuleRegistry's state: resolution across an ordered module list (first
// match wins), the caches, and the graph/function-index queries. The schema text
// is the languages' (useSchema), parsed lazily via the translated parser.
function createRegistryState() {
    let sx = null;
    // m3.fbs followed by every named extension's generated schema fragment (useSchema).
    let schemaText = null;
    const schema = () => {
        if (schemaText === null) {
            throw new Error("ModuleRegistry: no languages — build a PureRuntime with withLanguages(...) "
                          + "(or call registry.useLanguages(descriptors)) before reading");
        }
        return sx ?? (sx = parseSchema(schemaText));
    };
    const mods = [];

    // --- caches, all flushed when the module list changes -----------------
    const NODE_CACHE_MAX = 512; // Pure Integer[*] bytes are BigInt lists (~30x raw size)
    const nodeCache = new Map(); // insertion order = LRU order (refreshed on hit)
    const supersMemo = new Map();
    const classifierMemo = new Map();
    const enumerationMemo = new Map(); // `class.property` -> the Enumeration it is of, or null
    const ancestorsMemo = new Map(); // path -> Set of itself and every supertype path
    let typesCache = null;
    let fnEntries = null;
    let fnByName = null; // the same entries by name
    const invalidationListeners = [];
    /**
     * Drop the caches for ONE path. A live module adding or removing a single
     * element (javascript::execute injects a call-scoped graph, so this happens
     * twice per call) must not flush the whole nodeCache: the gallery does ~110
     * adapter calls, and a full flush made every one of them re-inflate and
     * re-convert every element it touched — which profiled as 42% in
     * toPureBytes plus the GC churn behind it.
     */
    function invalidatePath(path) {
        nodeCache.delete(path);
        supersMemo.delete(path); classifierMemo.delete(path);
        // typesCache and fnEntries stay: both are PDB-derived. functionIndexEntries
        // reads only PDB modules' functionIndex, and allTypes admits only elements
        // with a FlatBuffer classifier (classifierPath of a live node is never a
        // Type). Resetting them here made every compile inside an adapter call
        // (the gallery recompiles each captured lambda) re-decode the whole
        // function index — profiled as 45 s of a 189 s gallery render.
        // Ancestor sets depend on this path: its own closure and any closure
        // that reaches it (as a supertype) can have changed.
        ancestorsMemo.delete(path);
        for (const [p, set] of ancestorsMemo) if (set.has(path)) ancestorsMemo.delete(p);
        globalThis.__forgetMetadataReads?.(path);
        for (const l of invalidationListeners) l(path);
    }

    function invalidate() {
        nodeCache.clear(); supersMemo.clear(); classifierMemo.clear(); enumerationMemo.clear(); ancestorsMemo.clear();
        typesCache = null; fnEntries = null; fnByName = null;
        globalThis.__forgetMetadataReads?.();
        for (const l of invalidationListeners) l(undefined);
    }

    function register(module, opts = {}) {
        if (opts.front) mods.unshift(module); else mods.push(module);
        // A module whose contents can change after registration (the in-memory
        // one) needs to flush the registry's caches: `resolve` memoizes misses
        // in nodeCache, so a path probed during compile stays cached as null
        // and a later addElement would be invisible.
        module.onChange = invalidate;
        module.onPathChange = invalidatePath;
        invalidate();
        return module;
    }
    function unregister(module) {
        if (module) { module.onChange = undefined; module.onPathChange = undefined; }
        const i = mods.indexOf(module);
        if (i >= 0) mods.splice(i, 1);
        invalidate();
    }

    const has = (path) => mods.some((m) => m.hasElement(path));

    /** A resolved node only when it is a real FlatBuffer node (not a live PDO). */
    const fbsNodeOrNull = (n) => (n && n.live ? null : n);

    function resolve(path) {
        const hit = nodeCache.get(path);
        if (hit !== undefined) {
            nodeCache.delete(path);
            nodeCache.set(path, hit);
            return hit;
        }
        let node = null;
        for (const m of mods) {
            const n = m.node(path);
            if (n !== undefined) { node = n; break; }
        }
        nodeCache.set(path, node);
        if (nodeCache.size > NODE_CACHE_MAX) nodeCache.delete(nodeCache.keys().next().value);
        return node;
    }

    // Every module's node for `path` — the metadata globals union Package children
    // across these (only Packages legitimately appear in several modules).
    function resolveAll(path) {
        const out = [];
        for (const m of mods) {
            const n = m.node(path);
            if (n !== undefined) out.push(n);
        }
        return out;
    }

    // --- graph queries (over the merged view) ------------------------------
    const refToPath = (v) => (isPointerRef(v) ? [v.segs].flat().join("::") : null);
    const OPT_PREFIX = "platform::pure::metamodel::type::generics::optimization::GenericType_";
    const decodeOpt = (p) => (p && p.startsWith(OPT_PREFIX) ? p.slice(OPT_PREFIX.length).replace(/_/g, "::") : null);

    // The Type path a GenericType denotes. `gt` may be: a PointerRef to a
    // GenericType element (optimization singleton -> decode; otherwise resolve
    // and read its type_), or an inline GenericType def (read type_).
    function genericTypePath(gt) {
        if (!gt) return null;
        if (isPointerRef(gt)) {
            const p = refToPath(gt);
            return decodeOpt(p) ?? genericTypePath(resolve(p));
        }
        if (isAncestorRef(gt) || !isFbsNode(gt)) return null;
        return refToPath(readField(schema(), gt, "type_")[0]);
    }

    function directSupers(path) {
        const memo = supersMemo.get(path);
        if (memo) return memo;
        // LIVE in-memory nodes carry no FlatBuffer, so they cannot feed readField.
        // They are skipped here deliberately: the generalization/classifier graph
        // stays PDB-only, which is exactly the behaviour before in-memory elements
        // became addressable (they simply didn't resolve). Reflection reads work
        // (see marshal.js's `node.live` branch); subtype/classifier queries over
        // just-compiled elements are not supported yet — wiring them needs the
        // live-object walk, not a decode.
        const node = fbsNodeOrNull(resolve(path));
        const out = [];
        if (node) {
            for (const gen of readField(schema(), node, "generalizations")) {
                const p = isFbsNode(gen) ? genericTypePath(readField(schema(), gen, "general")[0]) : null;
                if (p) out.push(p);
            }
        }
        supersMemo.set(path, out);
        return out;
    }

    // The transitive closure of `path` and its supertypes, computed once per
    // path. Type checks are hot, and walking the graph per (sub, sup) pair with
    // a freshly concatenated "sub<:sup" key allocated and hashed a string on
    // every call; a single Set.has over this closure is allocation-free.
    function ancestorsOf(path) {
        let set = ancestorsMemo.get(path);
        if (set !== undefined) return set;
        set = new Set();
        const pending = [path];
        while (pending.length > 0) {
            const p = pending.pop();
            if (set.has(p)) continue;
            set.add(p);
            for (const s of directSupers(p)) pending.push(s);
        }
        ancestorsMemo.set(path, set);
        return set;
    }

    function subtypeOf(sub, sup) {
        if (sub === sup) return true;
        return ancestorsOf(sub).has(sup);
    }

    const UDPGT = "platform::pure::metamodel::type::generics::UserDefinedPackageableGenericType";
    const LAMBDA = "platform::pure::metamodel::function::LambdaFunction";
    function classifierPath(path) {
        if (classifierMemo.has(path)) return classifierMemo.get(path);
        // See directSupers: live nodes are not fbs-readable, so they fall through
        // to the synthesized-address logic below, as before they were addressable.
        const node = fbsNodeOrNull(resolve(path));
        // Synthesized addresses that aren't stored elements: optimization
        // GenericType singletons are UserDefinedPackageableGenericType
        // instances; `<root>$lambda/<idx>` sub-addresses (wrapLambdaWithAst's
        // tags on translated closures) are LambdaFunctions — so
        // instanceOf/match type checks resolve for both.
        const res = node
            ? genericTypePath(readField(schema(), node, "classifier_generic_type")[0])
            : (path.startsWith(OPT_PREFIX) ? UDPGT
                : (path.includes("$lambda/") ? LAMBDA
                    : (path === "::" ? "platform::pure::metamodel::Package" : null)));
        classifierMemo.set(path, res);
        return res;
    }
    function instanceOf(valuePath, typePath) {
        const cp = classifierPath(valuePath);
        return cp ? subtypeOf(cp, typePath) : false;
    }

    // The Enumeration a class declares a property of (itself or a superclass): null for any other type. A PDB holds an
    // enum value as its name, and this says what it is a name of. Read off the tables, as the classifiers are.
    const ENUMERATION = "platform::pure::metamodel::type::Enumeration";
    function propertyEnumeration(classPath, property) {
        const key = classPath + "." + property;
        if (enumerationMemo.has(key)) return enumerationMemo.get(key);
        const type = [...ancestorsOf(classPath)]
            .map((path) => fbsNodeOrNull(resolve(path)))
            .filter((node) => node && node.type === "ClassDef")
            .flatMap((node) => readField(schema(), node, "properties"))
            .filter((p) => readField(schema(), p, "name")[0] === property)
            .map((p) => genericTypePath(readField(schema(), p, "generic_type")[0]))[0];
        const res = type && classifierPath(type) === ENUMERATION ? type : null;
        enumerationMemo.set(key, res);
        return res;
    }

    // findAllTypes(): every element whose classifier is a (subtype of) Type —
    // Class, Enumeration, PrimitiveType, etc. across all registered modules.
    const TYPE = "platform::pure::metamodel::type::Type";
    function allPaths() {
        const seen = new Set();
        for (const m of mods) for (const p of m.elementPaths()) seen.add(p);
        return seen;
    }

    /**
     * `[path, kind, moduleName]` for every element, first registration wins — the same
     * order `getElement` resolves in. A PDB module answers from its archive index, so this
     * never decodes; a module without `elementKinds` (the in-memory one) reports its
     * elements with an empty kind rather than forcing a read.
     *
     * For LISTING the graph only. Anything that needs an element's real classifier should
     * ask for the element.
     */
    function allElementKinds() {
        const seen = new Map();
        for (const m of mods) {
            if (typeof m.elementKinds === "function") {
                for (const [path, kind] of m.elementKinds()) if (!seen.has(path)) seen.set(path, [path, kind, m.name]);
            } else {
                for (const path of m.elementPaths()) if (!seen.has(path)) seen.set(path, [path, "", m.name]);
            }
        }
        return [...seen.values()];
    }
    function allTypes() {
        if (typesCache) return typesCache;
        const isType = (path) => {
            const cp = classifierPath(path);
            return Boolean(cp) && (cp === TYPE || subtypeOf(cp, TYPE));
        };
        // The elements of one kind (the archive's index says it) have the same classifier: one of them is read for all.
        const kinds = new Map();
        const isKindOfType = (kind, path) => {
            if (!kinds.has(kind)) kinds.set(kind, isType(path));
            return kinds.get(kind);
        };
        typesCache = allElementKinds().filter(([path, kind]) => kind === "" ? isType(path) : isKindOfType(kind, path)).map(([path]) => path);
        return typesCache;
    }

    // findFunctionsByNameAndArity(name, arity): union of each PDB module's
    // purpose-built `functionIndex` section. arity = function_type.parameters.
    function functionIndexEntries() {
        if (fnEntries) return fnEntries;
        fnEntries = [];
        for (const m of mods) {
            if (m.kind !== "pdb" || !m.archive.has("functionIndex")) continue;
            const root = rootNode(toPureBytes(m.archive.read("functionIndex")), "FunctionIndex");
            for (const e of readField(schema(), root, "entries")) {
                const ft = readField(schema(), e, "function_type")[0];
                const params = isFbsNode(ft) ? readField(schema(), ft, "parameters") : [];
                fnEntries.push({
                    path: readField(schema(), e, "full_path")[0],
                    name: readField(schema(), e, "function_name")[0],
                    arity: params.length,
                });
            }
        }
        return fnEntries;
    }
    // The entries of the functions named `name`, in the order of the index.
    function functionsNamed(name) {
        fnByName ??= Map.groupBy(functionIndexEntries(), (e) => e.name);
        return fnByName.get(name) ?? [];
    }
    function functionsByNameAndArity(name, arity) {
        const n = Number(arity);
        return functionsNamed(name).filter((e) => e.arity === n).map((e) => e.path);
    }
    function functionsByName(name) {
        return functionsNamed(name).map((e) => e.path);
    }

    // Invoke a metadata-addressed function: first module that can, answers.
    function invoke(path, args) {
        for (const m of mods) {
            if (m.invoke) return m.invoke(path, args);
        }
        throw new Error(`__metadataInvoke not implemented: ${path} (no in-memory module registered)`);
    }

    // The languages' schema: m3.fbs and each named extension's generated fragment (compiler-pure
    // pdb/fbsgen), decoded as ONE text because a fragment refers to m3's tables and unions. The parsed
    // index is rebuilt lazily, and every decode cached against the old one is dropped.
    function useSchema(text) {
        if (text === schemaText) return;
        schemaText = text;
        sx = null;
        invalidate();
    }

    return {
        get schema() { return schema(); },
        useSchema,
        get modules() { return [...mods]; },
        register, unregister,
        /** `l(path)` after one path changed; `l(undefined)` after everything did. */
        addInvalidationListener: (l) => invalidationListeners.push(l),
        has, allPaths, resolve, resolveAll,
        subtypeOf, instanceOf, classifierPath, propertyEnumeration, directSupers,
        allTypes, functionsByNameAndArity, functionsByName, invoke, allElementKinds,
        get elementCount() { return allPaths().size; },
    };
}

/**
 * The canonical module registry: ordered first-match resolution over the
 * registered modules (MetadataAccess), plus the graph and function-index
 * services the metadata globals consume (pdb/marshal.js). It decodes with the schema of the languages
 * named in `useLanguages` — what PureRuntime.build() calls with `withLanguages(...)` — and takes none
 * in its constructor: a registry read before it has languages fails saying so.
 */
export class ModuleRegistry {
    #state;
    /** Language-extension descriptors, paired with their modules by `registerExtension`. */
    #extensions = [];

    constructor(...args) {
        if (args.length) {
            throw new Error("ModuleRegistry() takes no schema: PureRuntime.build() derives it from withLanguages(...)");
        }
        this.#state = createRegistryState();
    }

    /** The languages whose PDB schema this registry decodes with — what PureRuntime.build() calls. Returns this. */
    useLanguages(descriptors) {
        this.#state.useSchema(languageSchema(descriptors));
        return this;
    }

    /** Register `module` after the current ones (`{front: true}`: before them). Returns this registry. */
    register(module, opts = {}) { this.#state.register(module, opts); return this; }

    /** Register each of `modules`, in order. Returns this registry, so a host can build one inline. */
    registerAll(modules) { [...modules].forEach((module) => this.register(module)); return this; }

    /**
     * Register a LANGUAGE EXTENSION: its Pure module, and the fact that the extension is here.
     *
     * One act rather than two, because the two halves fail in opposite, quiet ways when they are
     * separate. Register the module and forget the extension and its section never parses; register
     * the extension and forget the module and both its halves fall through their `hasElement` guards
     * and contribute nothing — no error, just a section that mysteriously compiles to nothing. Pairing
     * them here makes each impossible, and lets `validate()` say which half is missing.
     *
     * `descriptor` is the generated manifest data (generated/extensions/<name>/language_<name>.js), so the
     * module's name is checked against what the extension declares rather than taken on trust.
     *
     * Order is free: an extension may be registered before or after the modules it depends on, and
     * before or after the runtime is built — both halves resolve lazily, at parse and compile time.
     * Call `validate()` once the set is complete; it is cheap and may be called as often as you like.
     */
    registerExtension(descriptor, module) {
        if (!descriptor || !descriptor.name || !descriptor.module) {
            throw new Error("registerExtension: expected an extension descriptor with a name and a module");
        }
        if (!module) {
            throw new Error(`Language extension '${descriptor.name}' needs its module '${descriptor.module}' `
                          + `(build it with \`bazel build //pure/extensions/...\` and load ${(descriptor.pdbs ?? []).join(", ")})`);
        }
        if (module.name !== descriptor.module) {
            throw new Error(`Language extension '${descriptor.name}' declares module '${descriptor.module}' `
                          + `but was given '${module.name}'`);
        }
        // Its elements' PDB form: without the fragment, a PDB holding them cannot be decoded.
        if (descriptor.fbs && !descriptor.fbsText) {
            throw new Error(`Language extension '${descriptor.name}' declares fbs ${descriptor.fbs} but its descriptor `
                          + "has no fragment text: build the extension (`bazel build //pure/extensions/...`), then regenerate "
                          + "the descriptors (`bazel build //platforms/javascript:languages`)");
        }
        this.#extensions.push(descriptor);
        return this.register(module);   // this registry
    }

    /** The extension descriptors registered here. */
    get extensions() { return [...this.#extensions]; }

    /** Remove the module named `name`. Returns it, or null when no such module is registered. */
    unregister(name) {
        const module = this.module(name);
        if (module) this.#state.unregister(module);
        return module;
    }

    /**
     * Every declared dependency must name a registered module, and every registered language
     * extension must have its own module loaded with that module's dependencies available too.
     * Returns this registry.
     *
     * CALL IT AS OFTEN AS YOU LIKE. It is pure — it reads the module list and either throws or
     * returns — and cache coherence is not its job: `register` and `unregister` invalidate on their
     * own. Under registration it is also monotone: adding a module can only satisfy more
     * dependencies, never break one that already held, so re-validating after a late registration is
     * equivalent to checking just the newcomer. Removal is the asymmetric case, which is why this
     * checks the whole graph rather than a delta.
     *
     * It is deliberately NOT called from `register`: registration order has to stay free, so a
     * module may be registered before the dependency it declares.
     */
    validate() {
        const loaded = this.modules.map((m) => m.name);
        for (const m of this.modules) {
            for (const dep of m.dependencies) {
                if (!loaded.includes(dep)) {
                    throw new Error(`Module '${m.name}' declares dependency '${dep}' but it was not loaded (loaded: [${loaded.join(", ")}])`);
                }
            }
        }
        for (const extension of this.#extensions) {
            const module = this.module(extension.module);
            if (!module) {
                throw new Error(`Language extension '${extension.name}' needs module '${extension.module}' `
                              + `but it is not loaded (loaded: [${loaded.join(", ")}])`);
            }
            // Named separately from the loop above so the message blames the extension rather than a
            // module the caller may not know it pulled in.
            for (const dep of module.dependencies) {
                if (!loaded.includes(dep)) {
                    throw new Error(`Language extension '${extension.name}' needs module '${extension.module}', `
                                  + `which declares dependency '${dep}' but it was not loaded `
                                  + `(loaded: [${loaded.join(", ")}])`);
                }
            }
        }
        return this;
    }

    get modules() { return this.#state.modules; }
    module(name) { return this.modules.find((m) => m.name === name) ?? null; }

    // --- MetadataAccess -------------------------------------------------------
    hasElement(path) { return this.#state.has(path); }
    /** The element's proxy (its reads go through the metadata globals), or null when no module stores it. */
    getElement(path) { return this.#state.has(path) ? globalThis.__pureResolve(path) : null; }
    /** The name of the module holding the element, the first of several; null when none does. */
    moduleName(path) { return this.modules.find((m) => m.hasElement(path))?.name ?? null; }
    elementPaths() { return this.#state.allPaths(); }
    /** `[path, kind, moduleName]` for every element, without decoding any (see allElementKinds). */
    elementKinds() { return this.#state.allElementKinds(); }

    // --- services for the metadata globals (pdb/marshal.js) -------------------
    get schema() { return this.#state.schema; }
    get elementCount() { return this.#state.elementCount; }
    addInvalidationListener(listener) { this.#state.addInvalidationListener(listener); }
    resolve(path) { return this.#state.resolve(path); }
    resolveAll(path) { return this.#state.resolveAll(path); }
    subtypeOf(sub, sup) { return this.#state.subtypeOf(sub, sup); }
    instanceOf(valuePath, typePath) { return this.#state.instanceOf(valuePath, typePath); }
    classifierPath(path) { return this.#state.classifierPath(path); }
    propertyEnumeration(classPath, property) { return this.#state.propertyEnumeration(classPath, property); }
    directSupers(path) { return this.#state.directSupers(path); }
    allTypes() { return this.#state.allTypes(); }
    functionsByNameAndArity(name, arity) { return this.#state.functionsByNameAndArity(name, arity); }
    functionsByName(name) { return this.#state.functionsByName(name); }
    invoke(path, args) { return this.#state.invoke(path, args); }
}
