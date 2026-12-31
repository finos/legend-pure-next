# ©2026 JP Morgan Chase & Co. All rights reserved.
#
# Licensed under the Apache License, Version 2.0 (the "License");
# you may not use this file except in compliance with the License.
# You may obtain a copy of the License at
#
#      http://www.apache.org/licenses/LICENSE-2.0
#
# Unless required by applicable law or agreed to in writing, software
# distributed under the License is distributed on an "AS IS" BASIS,
# WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
# See the License for the specific language governing permissions and
# limitations under the License.

"""The test hosts, and the one test per (owner suite × host variant) they generate (docs/superpowers/specs/
2026-11-01-bazel-migration-design.md, Section 2).

A suite is declared once, by its owner, in its module.json (@pure_suites); what it loads is derived from the
dependencies and testDependencies of the manifests; what runs it is the host description here.
"""

load("@pure_suites//:suites.bzl", "MODULES")
load("//tools/bazel:modules_ahead.bzl", "on_the_legacy_layer", "on_truffle_only")
load("@rules_shell//shell:sh_test.bzl", "sh_test")
load(":module_closure.bzl", "closure")
load(":pure.bzl", "pure_compile")

_CORE = "//pure/specification"

_PARSER_MAPPINGS = "//pure/specification:parser-mappings.pdb"

# The M3 schema beside the fragments of the test island values, as a reader of the schema expects (//:shared).
_M3_FBS = "//:shared/specification/m3.fbs"

# The PDBs of the modules the bootstrap builds where the others do not: {module: label}. Every other module 'm' is
# '<its directory>:build/m.pdb', and its tests '<its directory>:build/m-tests.pdb'.
_PDBS = {
    "core": _CORE + ":core.pdb",
    "core-tests": _CORE + ":core-tests.pdb",
    "pdb": "//pure/specification:pdb.pdb",
    "pdb-tests": "//pure/specification:pdb-tests.pdb",
    "pdb_writer": "//pure/specification:pdb_writer.pdb",
    "pdb_writer-tests": "//pure/specification:pdb_writer-tests.pdb",
    "compiler": "//pure/specification:compiler.pdb",
    "compiler-tests": "//pure/specification:compiler-tests.pdb",
    "island_pdb_writer": "//pure/specification:island_pdb_writer-with-tests.pdb",
    "parser-mappings": _PARSER_MAPPINGS,
}

# Modules with nothing of their own to report: the writers are generated, the parser mappings tested through the grammar.
_GENERATED_MODULES = ["island_pdb_writer", "parser-mappings"]

# What is generated from a PDB, compiled after it, so no manifest of the compiler can name it: what loads the first
# loads the second right after. {module: what is generated from it}.
_GENERATED_FROM = {
    "compiler-tests": "island_pdb_writer",
}

def _pdb(module, overrides = {}):
    if module in overrides:
        return overrides[module]
    if module in _PDBS:
        return _PDBS[module]
    base = module.removesuffix("-tests")
    return "//%s:build/%s.pdb" % (MODULES[base]["dir"], module)

def _tool_of(host, variant, owner):
    """The CLI that runs the suites of 'owner': its host's for it, when it has several ("tool_of"), its variant's or its
    host's."""
    return host["tool_of"](owner) if "tool_of" in host else variant.get("tool", host["tool"])

def _generated_of(host, owner):
    """The options giving a host what is generated ahead for the suites of 'owner', and the files they name."""
    jars = host["generated_of"](owner) if "generated_of" in host else None
    return (["--generated", "$(rootpaths %s)" % jars], [jars]) if jars else ([], [])

def _java_jars_of(owner):
    """The Java of what the suites of 'owner' run, generated ahead, and little else: a suite does not wait for the
    generation of modules it does not run."""
    directory = MODULES[owner]["dir"]
    if directory.startswith("pure/specification") or directory.startswith("pure/extensions"):
        return "//platforms/java:jars_language"
    if owner in ["legacy", "legacy_platform"]:
        return "//platforms/java:jars_legacy"

    # The tests of the Java language model and of its translator are one package tree, translated together.
    return "//platforms/java:jars_" + ("java" if owner == "java-translation" else owner)

def _javascript_cli_of(owner):
    """The JavaScript CLI holding what the suites of 'owner' run: 'pure-js', with the module when it is not one of the
    platform's own."""
    directory = MODULES[owner]["dir"]
    if directory.startswith("pure/specification") or directory.startswith("pure/extensions") or owner in ["javascript", "translation-shared", "javascript-translation"]:
        return "//platforms/javascript:pure-js"
    return "//platforms/javascript:pure-js-" + owner

def _loads(owner, prelude, overrides = {}):
    """What a suite of 'owner' loads: the host prelude and the closure of the owner and its test dependencies, then
    the test PDBs (the owner and its '-tests' test dependencies), each after what it depends on."""
    manifest = MODULES[owner]
    test_deps = manifest["testDependencies"]
    mains = closure(prelude + [owner] + [d for d in test_deps if not d.endswith("-tests")])
    wanted = [owner + "-tests"] + [d for d in test_deps if d.endswith("-tests")]
    tests = [m + "-tests" for m in mains if m + "-tests" in wanted and m + "-tests" not in mains]
    loaded = []
    for module in mains + tests:
        for m in [module, _GENERATED_FROM.get(module)]:
            if m and m not in loaded:
                loaded.append(m)
    return [_pdb(m, overrides) for m in loaded]

def _variant_loads(owner, variant):
    """The PDBs a variant gives a suite of 'owner': all it loads, but those the host loads itself; then what the
    variant always adds."""
    supplied = [_pdb(m) for m in variant.get("supplies", [])]
    pdbs = [pdb for pdb in _loads(owner, variant["prelude"], variant.get("pdbs", {})) if pdb not in supplied]
    return pdbs + [pdb for pdb in variant.get("extra_pdbs", []) if pdb not in pdbs]

def _goldens(fixture_dir):
    """The directory of the PDB goldens of a fixture directory: '<x>/definition' to '<x>/pdb'."""
    return fixture_dir.removesuffix("definition") + "pdb"

def _package(chain, module):
    """The package of a module on a chain: its directory below 'pure/', below the chain."""
    return "//%s/%s" % (chain, MODULES[module]["dir"].removeprefix("pure/"))

def _normalize(path):
    """A path with its '.' and '..' segments resolved."""
    parts = []
    for part in path.split("/"):
        if part == "..":
            parts = parts[:-1]
        elif part not in ["", "."]:
            parts.append(part)
    return "/".join(parts)

# The runners every host runs (Section 2.2): {runner: (function, arguments)}; in the arguments '{target}' is the
# suite target (a package, or a directory relative to the owner), '{report}' its report, '{m3_fbs}' the M3 schema.
RUNNERS = {
    "tests": ("platform::pure::test::runTests_String_1__String_1__String_1_", ["{target}", "{report}"]),
    "pct": ("platform::pure::test::runPCTTests_String_1__String_1__String_1_", ["{target}", "{report}"]),
    "compiler": ("platform::pure::compiler::test::runCompiledGraphTests_String_1__String_1__String_1_", ["{target}", "{report}"]),
    "grammar": ("platform::pure::test::grammar::runGrammarCorpus_String_1__String_1__String_1_", ["{target}", "{report}"]),
    "printerCompiled": ("platform::pure::compiler::test::printer::runCompiledPrinterCorpus_String_1__String_1__String_1_", ["{target}", "{report}"]),
    "printerProtocol": ("platform::pure::functions::printer::protocol::tests::runProtocolPrinterCorpus_String_1__String_1__String_1_", ["{target}", "{report}"]),
    # The goldens of a fixture directory '<x>/definition' are in '<x>/pdb' ('{goldens}').
    "pdbGolden": ("platform::pure::compiler::test::pdb::runPdbGoldenTests_String_1__String_1__String_1__String_1__String_1_", ["{target}", "{goldens}", "{m3_fbs}", "{report}"]),
}

_PACKAGE_RUNNERS = ["tests", "pct"]

# TRANSITIONAL (Section 2.2): the owners whose suites still run a runner of their own, until it becomes the shared
# one: {(owner, runner): (function, arguments)}. '{owner_fbs}' is the schema fragment of the owner,
# '{mapping_fbs}' that of mappings.
_OWNER_RUNNERS = {
    ("diagram", "grammar"): ("platform::extensions::pure::diagram::tests::runGrammarTests_String_1__String_1__String_1_", ["{target}", "{report}"]),
    ("diagram", "compiler"): ("platform::extensions::pure::diagram::tests::runCompilerTests_String_1__String_1__String_1_", ["{target}", "{report}"]),
    ("diagram", "pdbGolden"): ("platform::extensions::pure::diagram::tests::runPdbGoldenTests_String_1__String_1__String_1__String_1__String_1__String_1_", ["{target}", "{goldens}", "{m3_fbs}", "{owner_fbs}", "{report}"]),
    ("mapping", "grammar"): ("platform::extensions::pure::mapping::tests::runGrammarTests_String_1__String_1__String_1_", ["{target}", "{report}"]),
    ("mapping", "compiler"): ("platform::extensions::pure::mapping::tests::runCompilerTests_String_1__String_1__String_1_", ["{target}", "{report}"]),
    ("mapping", "pdbGolden"): ("platform::extensions::pure::mapping::tests::runPdbGoldenTests_String_1__String_1__String_1__String_1__String_1__String_1_", ["{target}", "{goldens}", "{m3_fbs}", "{owner_fbs}", "{report}"]),
    ("relational", "grammar"): ("platform::extensions::pure::relational::tests::runGrammarTests_String_1__String_1__String_1_", ["{target}", "{report}"]),
    ("relational", "compiler"): ("platform::extensions::pure::relational::tests::runCompilerTests_String_1__String_1__String_1_", ["{target}", "{report}"]),
    ("relational", "pdbGolden"): ("platform::extensions::pure::relational::tests::runPdbGoldenTests_String_1__String_1__String_1__String_1__String_1__String_1__String_1_", ["{target}", "{goldens}", "{m3_fbs}", "{owner_fbs}", "{mapping_fbs}", "{report}"]),
    ("graph", "compiler"): ("platform::extensions::pure::graph::tests::runCompilerTests_String_1__String_1__String_1_", ["{target}", "{report}"]),
    ("tds", "compiler"): ("platform::extensions::pure::tds::tests::runCompilerTests_String_1__String_1__String_1_", ["{target}", "{report}"]),
    ("mapping", "printerCompiled"): ("platform::extensions::pure::mapping::tests::runPrinterCorpus_String_1__String_1__String_1_", ["{target}", "{report}"]),
    ("relational", "printerCompiled"): ("platform::extensions::pure::relational::tests::runPrinterCorpus_String_1__String_1__String_1_", ["{target}", "{report}"]),
    ("graph", "printerCompiled"): ("platform::extensions::pure::graph::tests::runPrinterCorpus_String_1__String_1__String_1_", ["{target}", "{report}"]),
    ("tds", "printerCompiled"): ("platform::extensions::pure::tds::tests::runPrinterCorpus_String_1__String_1__String_1_", ["{target}", "{report}"]),
    ("graph", "pdbGolden"): ("platform::extensions::pure::graph::tests::runPdbGoldenTests_String_1__String_1__String_1__String_1__String_1__String_1_", ["{target}", "{goldens}", "{m3_fbs}", "{owner_fbs}", "{report}"]),
    ("tds", "pdbGolden"): ("platform::extensions::pure::tds::tests::runPdbGoldenTests_String_1__String_1__String_1__String_1__String_1__String_1_", ["{target}", "{goldens}", "{m3_fbs}", "{owner_fbs}", "{report}"]),
}

def _runner(owner, runner):
    """The function and arguments a suite of 'owner' runs 'runner' with."""
    if (owner, runner) in _OWNER_RUNNERS:
        return _OWNER_RUNNERS[(owner, runner)]
    if runner in RUNNERS:
        return RUNNERS[runner]
    fail("unknown runner '%s' of '%s': one of %s" % (runner, owner, sorted(RUNNERS.keys())))

def _owner_fbs(owner):
    return "//%s:generated/%s.fbs" % (MODULES[owner]["dir"], owner)

_JAVA_CLI = "//platforms/java/legend-pure-next-platform-java/legend-pure-next-platform-java-interfaces/legend-pure-next-platform-java-cli:pure-java"

_HOST_CLI = "//bootstrap/legend-pure-next-bootstrap/legend-pure-next-bootstrap-interfaces/legend-pure-next-bootstrap-cli:pure-bootstrap"

_TRUFFLE_CLI = "//platforms/truffle/legend-pure-next-platform-truffle/legend-pure-next-platform-truffle-interfaces/legend-pure-next-platform-truffle-cli:pure-truffle"

# The hosts (Section 2.3). Each variant: its report name, the command, the PDBs it always loads, the suites it runs (a
# capability: what it cannot run is derived here, never listed per test), the reason it cannot run those of an owner
# ('cannot': None when it can; the dashboard shows it), and what its test names add ('suffix'), beside the others of its
# chain.
def _truffle_first(owner):
    """Why a host other than Truffle does not run a legacy module built on the legacy platform."""
    return "the legacy modules built on the legacy platform run on Truffle only for now" if on_truffle_only(owner) else None

def _needs_javascript(owner):
    """Why a host that does not run JavaScript (its javascript::execute native is NOT_ON_THIS_PLATFORM) cannot run the
    suites of 'owner': those of the JavaScript translator run the JavaScript they translate."""
    return "these tests run the JavaScript they translate, which only the JavaScript platform does" if "javascript-translation" in closure([owner]) else None

def _needs_java(owner):
    """Why a host with no Java compiler at run time (compileAndExecute) cannot run the suites of 'owner': those of the
    Java language model and of its translator compile and run Java."""
    return "these tests compile and run Java, and this platform has no Java compiler" if "java" in closure([owner]) else None

HOSTS = {
    "truffle": {
        "tool": _TRUFFLE_CLI,
        # Every suite loads core-tests: the runners are its <<test.TestDependency>> functions.
        "variants": {
            "jit": {
                "report": "pure@cli-truffle",
                "command": ["execute", "--strict-jit"],
                # Truffle parses with the compiler written in Pure.
                "prelude": ["core", "parser-mappings", "core-tests", "compiler"],
                "cannot": _needs_javascript,
            },
            # The native image: no JIT, so no strict JIT check.
            "native": {
                "tool": "//platforms/truffle/legend-pure-next-platform-truffle/legend-pure-next-platform-truffle-interfaces/legend-pure-next-platform-truffle-cli:pure-truffle-native",
                "report": "pure@cli-truffle-native",
                "command": ["execute"],
                "prelude": ["core", "parser-mappings", "core-tests", "compiler"],
                "cannot": lambda owner: _needs_java(owner) or _needs_javascript(owner),
            },
            # No host runs the compiler corpus on compiler-pure as it compiles it itself: that PDB is compared with the
            # reference, element for element (test_pdb_check), and the corpus runs on the reference.
            # The owner compiled from its sources in memory, on top of core.pdb, in place of its PDBs.
            "in_memory": {
                "report": "pure@cli-truffle+inMemory",
                "suffix": "_in_memory",
                "command": ["execute-from-memory"],
                # The owner tests come from its sources, runners included: no test PDB.
                "prelude": ["core", "parser-mappings", "pdb", "pdb_writer", "compiler"],
                "runs": lambda owner, test: bool(MODULES[owner]["sources"]) and test["runner"] in _PACKAGE_RUNNERS,
            },
        },
        "default": "jit",
        # Suites whose Graal compilations may bail out on a graph just over the size limit (the strict JIT check
        # fails on them): the compiler corpus and its unit tests.
        "lenient_jit": ["compiler/compiler", "compiler/compiler-unit"],
    },
    # The bootstrap: a host for the specification only (Section 1), and on demand (Section 3). What it tests is written
    # in Pure (parser, compiler, PDB reader and writer), on the interpreter; the ones written in Java have JUnit tests.
    "bootstrap": {
        "tool": "//bootstrap/legend-pure-next-bootstrap/legend-pure-next-bootstrap-interfaces/legend-pure-next-bootstrap-cli:pure-interpreted",
        "default": "cli",
        "variants": {
            "cli": {
                "report": "pure@cli-bootstrap",
                "command": ["execute"],
                "prelude": ["core", "parser-mappings", "core-tests", "compiler"],
                # Interpreted: its PDB goldens take over 15 minutes (Bazel's large timeout) on a CI runner.
                "timeout": "eternal",
                # So they run in parts, at the same time (run-suite.sh, PURE_SHARDED).
                "shards": {"compiler/pdb": 6},
                "tags": ["manual", "bootstrap"],
                # And the legacy layer, which passes only on the bootstrap.
                # The PCT too, with the parser written in Pure: TestPCT runs it from JUnit with the Java parser.
                "runs": lambda owner, test: owner in ["core", "pdb", "pdb_writer", "compiler", "legacy", "legacy_loader"],
            },
        },
    },
    # The JavaScript platform: Pure translated to JavaScript, run by Node.
    "javascript": {
        "tool": "//platforms/javascript:pure-js",
        "tool_of": _javascript_cli_of,
        "default": "cli",
        "variants": {
            "cli": {
                "report": "pure@cli-javascript",
                "command": ["execute"],
                "prelude": ["core", "core-tests", "compiler"],
                # Its own modules: the JavaScript metamodel and the Pure -> JavaScript translator. Not the tests of the
                # translator: their package is below the metamodel's, whose suite would run them too.
                "extra_pdbs": [
                    "//pure/modules/language/javascript:build/javascript.pdb",
                    "//pure/modules/translation/shared:build/translation-shared.pdb",
                    "//pure/modules/translation/javascript:build/javascript-translation.pdb",
                ],
                "cannot": lambda owner: _truffle_first(owner) or _needs_java(owner),
            },
            # The PCT through the JavaScript translator: each test translated and run as JavaScript.
            "translated": {
                "report": "javascript-translation@cli-javascript",
                "suffix": "_translated",
                "command": ["execute"],
                "prelude": ["core", "core-tests", "compiler"],
                "extra_pdbs": [
                    "//pure/modules/language/javascript:build/javascript.pdb",
                    "//pure/modules/translation/shared:build/translation-shared.pdb",
                    "//pure/modules/translation/javascript:build/javascript-translation.pdb",
                    "//pure/modules/translation/javascript:build/javascript-translation-tests.pdb",
                ],
                "runners": {
                    "pct": ("platform::extensions::language::javascript::translation::runPCTTestsViaTranslator_String_1__String_1__String_1_", ["{target}", "{report}"]),
                },
                "runs": lambda owner, test: test["runner"] == "pct" and not on_the_legacy_layer(owner),
            },
        },
    },
    # The Java platform: Pure translated to Java. It loads the language PDBs from their manifests, and its own
    # modules (PlatformModules), below --root: it is given the others.
    "java": {
        "tool": _JAVA_CLI,
        "generated_of": _java_jars_of,
        "default": "platform",
        "variants": {
            "platform": {
                "report": "java@platform",
                # The build generates the Java of its modules: one it has none for has to fail.
                "command": ["execute", "--no-generate", "--root", "."],
                "prelude": ["core-tests"],
                # The PDBs it loads itself: the languages (language_*.json) and its own modules.
                "supplies": ["core", "parser-mappings", "pdb", "pdb_writer", "compiler", "diagram", "graph", "tds", "mapping-interface", "mapping", "relational", "java", "translation-shared", "java-translation"],
                "data": ["//platforms/java:runtime_data"],
                "cannot": lambda owner: _truffle_first(owner) or _needs_javascript(owner),
            },
        },
    },
}

# Known gaps (Section 2.5): {(host, variant, owner, suite): reason}. Each runs, and its test passes while the suite
# fails; it fails once the suite passes, asking for its entry to be removed, so the list only shrinks.
PENDING = {
}

# The modules some of whose tests are expected to fail, listed by name in the file (expected-failures.mjs): their suites fail
# on any other failure, and on a listed test that passes.
EXPECTED_FAILURES = {
    "legacy": "//pure/legacy:expected-failures.json",
    "legacy_loader": "//pure/legacy/loader:expected-failures.json",
    "legacy_platform": "//pure/legacy/platform:expected-failures.json",
    "core_functions_relation": "//pure/legacy/modules/core_functions_relation:expected-failures.json",
    "core_functions_standard": "//pure/legacy/modules/core_functions_standard:expected-failures.json",
    "core_functions_unclassified": "//pure/legacy/modules/core_functions_unclassified:expected-failures.json",
    "core_functions_variant": "//pure/legacy/modules/core_functions_variant:expected-failures.json",
    "legacy_pure": "//pure/legacy/loader/test:expected-failures.json",
    "platform_dsl_tds": "//pure/legacy/modules/platform_dsl_tds:expected-failures.json",
    "platform_store_relational": "//pure/legacy/modules/platform_store_relational:expected-failures.json",
}

_EXPECTED_FAILURES_CHECKER = "//tools/bazel:expected_failures"

def _expected_failures(host_name, variant_name, owner, suite):
    """The environment run-suite.sh checks the expected failures of a suite with, and the files it reads."""
    known = EXPECTED_FAILURES.get(owner)
    if not known:
        return {}, []
    return {
        "PURE_EXPECTED_FAILURES": "$(rootpath %s) $(rootpath %s) %s %s/%s" % (_EXPECTED_FAILURES_CHECKER, known, suite, host_name, variant_name),
    }, [_EXPECTED_FAILURES_CHECKER, known]

# The CI job of a suite (.github/workflows/build.yml: 'job:<job>' or 'job:<job>/<matrix entry>'). A manual suite has
# none: tools/bazel/check-job-coverage.sh checks every other test has one.
_MODULES_DIR = "pure/modules/"
_LEGACY_DIR = "pure/legacy"

def job_of(host, variant, owner, suite):
    """The CI job that runs a suite of 'owner' on a variant of 'host': 'modules-<platform>/<module>' for a module under
    pure/modules, a part of the matrix 'specification-<platform>' for every other. The native image is a platform."""
    platform = "truffle-native" if host == "truffle" and variant.startswith("native") else host
    if platform != "bootstrap" and MODULES[owner]["dir"].startswith(_MODULES_DIR):
        return "modules-%s/%s" % (platform, MODULES[owner]["dir"][len(_MODULES_DIR):].strip("/").replace("/", "-"))
    # What the platform compiles again, against the reference.
    if variant in ["self_host", "native_self_host"]:
        return "specification/%s/%s" % (platform, SELF_HOST_PART)
    return "specification/%s/%s" % (platform, _part(owner, suite))

SELF_HOST_PART = "self-host"

# The parts of the specification, the same on every platform (the matrix of each specification-<platform> job, and
# the rows of the dashboard): {suite: part}. What is built on the specification is a part of its own: the extensions
# one, the legacy layer (pure/legacy: the bridge, its loader, the legacy platform) another.
_PARTS = {
    "grammar": "grammar",
    "compiler": "compiler",
    "compiler-unit": "compiler",
    "functions": "functions",
    "pct": "functions",
    "pdb": "pdb",
    "pdb-format": "pdb",
    "pdb-writer": "pdb",
    "printer-protocol": "printers",
    "printer-compiled": "printers",
}

def _part(owner, suite):
    if MODULES[owner]["dir"].startswith(_LEGACY_DIR):
        return "legacy"
    if not MODULES[owner]["dir"].startswith("pure/specification"):
        return "extensions"
    if suite not in _PARTS:
        fail("the suite '%s' of '%s' is in no part of the specification: add it to _PARTS" % (suite, owner))
    return _PARTS[suite]

def _job_tags(host, variant_name, variant, owner, suite):
    """The 'job:' tag of a suite. A manual suite has one on the bootstrap only, whose job selects its tests by a query."""
    if "manual" in variant.get("tags", []) and host != "bootstrap":
        return []
    return ["job:" + job_of(host, variant_name, owner, suite)]

# What a runner tests, which names its test ('test_<kind>') and tags it ('kind:<kind>'), so that a kind runs on every host:
# bazel test --test_tag_filters=kind:pct //...
_KINDS = {
    "tests": "pure",
    "pct": "pct",
    "grammar": "grammar",
    "compiler": "compiler",
    "pdbGolden": "pdb_golden",
    "printerCompiled": "printer_compiled",
    "printerProtocol": "printer_protocol",
}

# The suites of a kind a module has more than one of: what tells them apart.
_QUALIFIERS = {"compiler-unit": "_compiler", "pdb-format": "_pdb_format", "pdb-writer": "_pdb_writer"}

def _test_name(test, variant):
    """A test of a suite: its kind, what tells it from the others of that kind in its module, the suffix of the variant."""
    return "test_%s%s%s" % (_KINDS[test["runner"]], _QUALIFIERS.get(test["suite"], ""), variant.get("suffix", ""))

def _suite_test(host_name, host, variant_name, variant, owner, test):
    manifest = MODULES[owner]
    tool = _tool_of(host, variant, owner)
    target = test["target"] if test["runner"] in _PACKAGE_RUNNERS else _normalize(manifest["dir"] + "/" + test["target"])
    function, template = variant.get("runners", {}).get(test["runner"]) or _runner(owner, test["runner"])
    schemas = {
        placeholder: _owner_fbs(of)
        for placeholder, of in {"{owner_fbs}": owner, "{mapping_fbs}": "mapping"}.items()
        if placeholder in template
    }
    args = [
        "$(rootpath %s)" % schemas[arg] if arg in schemas else arg.replace("{target}", target).replace("{goldens}", _goldens(target)).replace("{m3_fbs}", "$(rootpath %s)" % _M3_FBS)
        for arg in template
    ]
    command = variant["command"]
    if "--strict-jit" in command and ("%s/%s" % (owner, test["suite"])) in host.get("lenient_jit", []):
        command = [c for c in command if c != "--strict-jit"]
    if variant_name == "in_memory":
        pdbs = [_pdb(m) for m in variant["prelude"]]
        loads = [a for pdb in pdbs for a in ["--pdb", "$(rootpath %s)" % pdb]] + \
                [a for source in manifest["sources"] for a in ["--source-dir", manifest["dir"] + "/" + source]]
    else:
        pdbs = _variant_loads(owner, variant)
        loads = [a for pdb in pdbs for a in ["--pdb", "$(rootpath %s)" % pdb]]
    generated, generated_files = _generated_of(host, owner)
    report = "%s/%s/%s.json" % (manifest["reportDir"], test["suite"], variant["report"])
    reason = PENDING.get((host_name, variant_name, owner, test["suite"]))
    # In the environment: Bazel splits args as a shell would, and a reason has spaces and quotes.
    known_env, known_data = _expected_failures(host_name, variant_name, owner, test["suite"])
    env = {"PURE_PENDING": reason} if reason else known_env
    shards = variant.get("shards", {}).get("%s/%s" % (owner, test["suite"]))
    if shards:
        env = env | {"PURE_SHARDED": _goldens(target)}
    sh_test(
        name = _test_name(test, variant),
        srcs = ["//tools/bazel:run-suite.sh"],
        args = [report, "$(rootpath %s)" % tool] + command + generated + loads +
               ["--function", function, "--args"] + args,
        # //:shared: the schemas, read as a directory.
        data = [tool, "//:shared", _M3_FBS] + generated_files + pdbs + schemas.values() + known_data + manifest["data"] + variant.get("data", []),
        env = env,
        size = "large",
        shard_count = shards,
        timeout = variant.get("timeout"),
        tags = ["host:" + host_name, "kind:" + _KINDS[test["runner"]]] + variant.get("tags", []) + (["pending"] if reason else []) +
               _job_tags(host_name, variant_name, variant, owner, test["suite"]),
        visibility = ["//visibility:public"],
    )

def _cannot(variant, owner):
    """Why a variant cannot run the suites of 'owner'; None when it can."""
    return variant["cannot"](owner) if "cannot" in variant else None

def _runs(variant, owner, test):
    return variant["runs"](owner, test) if "runs" in variant else True

def _suites(chain, owner):
    """The suites of 'owner' a chain runs: [(variant name, suite)]."""
    variants = HOSTS[chain["host"]]["variants"]
    return [(variant_name, test)
            for variant_name in chain["variants"]
            for test in MODULES[owner]["tests"]
            if not _cannot(variants[variant_name], owner) and _runs(variants[variant_name], owner, test)]

def _empty_reports(chain, owner):
    """The suites of 'owner' the platform of a chain (its first variant) reports with no case, so that the dashboard
    shows why there is none rather than a report missing: every one when it cannot run them; the unit suite, 0/0, of
    an owner that declares none."""
    variant = HOSTS[chain["host"]]["variants"][chain["variants"][0]]
    tests = MODULES[owner]["tests"]
    if owner in _GENERATED_MODULES or (tests and not _cannot(variant, owner)):
        return []
    return [test["suite"] for test in tests or [{"suite": "unit", "runner": "tests", "target": ""}] if _runs(variant, owner, test)]

def _suite_tests(chain, owner):
    """One test per suite of 'owner' the chain runs: 'test_<kind><suffix>'; or 'test_none', with reports of no case."""
    host = chain["host"]
    description = HOSTS[host]
    for variant_name, test in _suites(chain, owner):
        _suite_test(host, description, variant_name, description["variants"][variant_name], owner, test)
    empty = _empty_reports(chain, owner)
    if empty:
        variant_name = chain["variants"][0]
        variant = description["variants"][variant_name]
        reason = _cannot(variant, owner) if MODULES[owner]["tests"] else None
        sh_test(
            name = "test_none",
            srcs = ["//tools/bazel:empty-report.sh"],
            # Where the suites would report.
            args = ["%s/%s/%s.json" % (MODULES[owner]["reportDir"], suite, variant["report"]) for suite in empty],
            env = {"NOT_APPLICABLE": reason} if reason else {},
            tags = ["host:" + host, "kind:none"] + variant.get("tags", []) +
                   _job_tags(host, variant_name, variant, owner, empty[0]),
            visibility = ["//visibility:public"],
        )

# What the decoder of a host reads back of the goldens of an owner, which must hold the element its fixture defines:
# {owner: (the read-back function, of a fixture source and an element path, {fixture, below 'tests/compiler/definition':
# the element path})}.
_READ_BACKS = {
    "diagram": (
        "platform::extensions::pure::diagram::tests::readBack_String_1__String_1__String_1_",
        {
            "diagram/" + name: "m::D"
            for name in [
                "propertyAndAssociation",
                "complexGeometry",
                "complexTypeProperties",
            ]
        },
    ),
    "mapping": (
        "platform::extensions::pure::mapping::tests::readBack_String_1__String_1__String_1_",
        {
            name: "my::map"
            for name in [
                "enumeration/enumerationMappings",
                "include/includes",
                "include/mutualIncludes",
                "mapping/extends",
                "mapping/ids",
                "mapping/smallest",
                "operation/inheritance",
                "operation/merge",
                "operation/unionOfAnInclude",
                "pure/enumerationMapping",
                "pure/filter",
                "pure/functionReferences",
                "pure/localProperty",
                "xstore/association",
                "xstore/localProperty",
                "xstore/localPropertyInALambda",
                "xstore/localPropertyOfAnInclude",
            ]
        },
    ),
    "relational": (
        "platform::extensions::pure::relational::tests::readBack_String_1__String_1__String_1_",
        {
            name: "my::db"
            for name in [
                "table/columnTypes",
                "schema/schemas",
                "milestoning/forms",
                "operation/operations",
                "database/annotations",
                "database/mutualIncludes",
                "view/views",
                "join/joins",
                "operation/numbers",
                "schema/viewOfASchema",
                "table/quotedNames",
                "view/onTabularFunction",
            ]
        } | {
            "mapping/" + name: "my::map"
            for name in [
                "association",
                "bothKinds",
                "crossStore",
                "distinctFilteredByMainTable",
                "embedded",
                "inline",
                "joins",
                "localProperty",
                "otherwise",
            ]
        },
    ),
    "graph": (
        "platform::extensions::pure::graph::tests::readBack_String_1__String_1__String_1_",
        {
            "graph/" + name: "my::tree%s__Any_MANY_" % ("_String_1" if name == "variable" else "")
            for name in [
                "alias",
                "associationProperty",
                "enumAndListParameters",
                "inheritedProperty",
                "nested",
                "parameters",
                "subType",
                "variable",
            ]
        },
    ),
    "tds": (
        "platform::extensions::pure::tds::tests::readBack_String_1__String_1__String_1_",
        {
            "tds/" + name: "test::tds::%s__Any_MANY_" % name
            for name in [
                "typedHeader",
                "inferredColumns",
                "mixedInference",
                "quotedNamesAndCells",
                "enumeration",
                "quotedValues",
                "manyMultiplicity",
                "primitiveExtension",
            ]
        },
    ),
}

_READ_BACK_HOSTS = ["truffle", "java", "javascript"]

_FIXTURE_DIR = "tests/compiler/definition"

def _read_backs(chain, owner):
    """The goldens of 'owner' read back by the decoder of the host: 'test_read_back_from_pdb', on the first variant of
    the chain, in a process per fixture (read-back-from-pdb.sh)."""
    host = chain["host"]
    if owner not in _READ_BACKS or host not in _READ_BACK_HOSTS:
        return
    description = HOSTS[host]
    function, fixtures = _READ_BACKS[owner]
    variant_name = chain["variants"][0]
    variant = description["variants"][variant_name]
    tool = _tool_of(description, variant, owner)
    manifest = MODULES[owner]
    pdbs = _variant_loads(owner, variant)
    generated, generated_files = _generated_of(description, owner)
    reason = PENDING.get((host, variant_name, owner, "read-back"))
    sh_test(
        name = "test_read_back_from_pdb",
        srcs = ["//tools/bazel:run-suite.sh"],
        args = ["%s/read-back/%s.json" % (manifest["reportDir"], variant["report"]),
                "$(rootpath //tools/bazel:read-back-from-pdb.sh)", "{report}", function,
                "%s/%s" % (manifest["dir"], _goldens(_FIXTURE_DIR)), "%s/%s" % (manifest["dir"], _FIXTURE_DIR)] +
               ["%s=%s" % (fixture, element) for fixture, element in sorted(fixtures.items())] +
               ["--", "$(rootpath %s)" % tool] + [c for c in variant["command"] if c != "--strict-jit"] + generated +
               [a for pdb in pdbs for a in ["--pdb", "$(rootpath %s)" % pdb]],
        data = ["//tools/bazel:read-back-from-pdb.sh", tool, "//:shared"] + generated_files + pdbs + manifest["data"] + variant.get("data", []),
        env = {"PURE_PENDING": reason} if reason else {},
        size = "large",
        tags = ["host:" + host, "kind:read_back_from_pdb"] + (["pending"] if reason else []) +
               ["job:" + job_of(host, variant_name, owner, "read-back")],
    )

# The modules the bootstrap builds, as Truffle is generated from them; every other is built by the Truffle CLI. 'core' has
# no PDB to be compiled against, so it is not compiled by a host.
_BOOTSTRAP_BUILT = [
    "pdb",
    "pdb_writer",
    "compiler",
    "island_pdb_writer",
    "parser-mappings",
    "java",
    "translation-shared",
    "java-translation",
]

# Not the legacy modules built on the legacy platform: Truffle compiles them, and no other host does for now.
_CHECKED = [module for module in sorted(MODULES.keys()) if module != "core" and not on_the_legacy_layer(module)]

_TRUFFLE_BUILT = [module for module in _CHECKED if module not in _BOOTSTRAP_BUILT]

def _pdb_files(module):
    """The PDBs a module compiles to: {file: the label of the one built by the build}."""
    mode = MODULES[module]["testsMode"]
    if mode == "with":
        return {module + "-with-tests.pdb": _pdb(module)}
    if mode == "none":
        return {module + ".pdb": _pdb(module)}
    return {module + ".pdb": _pdb(module), module + "-tests.pdb": _pdb(module + "-tests")}

def _dependency_pdbs(module):
    """What a module is compiled against, from its manifest: its dependencies, then its test dependencies."""
    manifest = MODULES[module]
    tests = manifest["testDependencies"]
    return [_pdb(m) for m in closure(manifest["dependencies"] + [d for d in tests if not d.endswith("-tests")])] + \
           [_pdb(d) for d in tests if d.endswith("-tests")]

def dependency_pdbs(module):
    """What pure_module (pure.bzl) is given to compile a module against: its dependencies but those it always adds."""
    return [pdb for pdb in _dependency_pdbs(module) if pdb not in [_pdb(m) for m in ["core", "parser-mappings", "pdb", "pdb_writer", "compiler"]]]

def _module_compile(chain, module):
    """Step 1: the module compiled again with the compiler of a chain, to compare with: 'recompile', and its PDBs. What
    builds a module is the 'compile' below pure/, once."""
    manifest = MODULES[module]
    mode = manifest["testsMode"]
    compiler = chain["compiler"]
    if compiler.get("prelude", True):
        prelude = [_pdb("core")] + ([_pdb("parser-mappings")] if compiler.get("parser_mappings", True) else []) + \
                  [_pdb("core-tests"), _pdb("pdb"), _pdb("pdb_writer"), _pdb("compiler")]
    else:
        prelude = []
    # What the CLI loads itself is not given to it, and what it always needs is.
    variant = HOSTS[chain["host"]]["variants"][chain["variants"][0]]
    supplied = [_pdb(m) for m in variant.get("supplies", [])]
    bases = prelude + [pdb for pdb in _dependency_pdbs(module) if pdb not in prelude]
    pure_compile(
        name = "recompile",
        srcs = manifest["compileSrcs"] or ["//%s:compile_sources" % manifest["dir"]],
        base_pdbs = [pdb for pdb in bases if pdb not in supplied] + [pdb for pdb in variant.get("extra_pdbs", []) if pdb not in bases],
        outs = _pdb_files(module).keys(),
        source_dir = manifest["dir"],
        sources = manifest["sourceDirs"] or ["."],
        generated = manifest["generated"],
        split_tests = mode == "split",
        with_tests = mode == "with",
        tool = compiler["tool"],
        command = compiler.get("command", "compile"),
        root_data = compiler.get("root_data", []),
        tags = ["manual"] + compiler.get("tags", []),
        visibility = ["//visibility:public"],
    )

def _pdb_checks(prefix, chain, module):
    """Step 2: every PDB of the module against its reference, element for element: 'test_pdb_check'."""
    pairs = []
    for pdb, built in _pdb_files(module).items():
        reference = built if module in _BOOTSTRAP_BUILT else "%s:%s" % (_package(_REFERENCE, module), pdb)
        # What this compiler made: its own recompile, or the build's PDB where the build used this compiler.
        platform = "%s:%s" % (_package(prefix, module), pdb) if module in chain.get("compiles", []) else built
        pairs += [reference, platform]
    sh_test(
        name = "test_pdb_check",
        srcs = ["//tools/bazel:pdb-diff.sh"],
        args = ["$(rootpath %s)" % _HOST_CLI, "$(rootpath %s)" % _pdb("core")] + ["$(rootpath %s)" % pdb for pdb in pairs],
        data = [_HOST_CLI, _pdb("core")] + pairs,
        # The self-host of its platform: the part of its specification matrix (of its own matrix, for the native image).
        tags = ["manual", "selfhost", "kind:pdb_check"] + chain["compiler"].get("tags", []) +
               ["job:" + job_of(chain["host"], "native_self_host" if "native" in chain["variants"] else "self_host", module, "pdb-check")],
        visibility = ["//visibility:public"],
    )

_SELF_HOSTED = ["pdb", "pdb_writer", "compiler", "island_pdb_writer"]

# The Java compiler of the bootstrap: what every other compiler is compared with, where it can compile the module.
_REFERENCE = "bootstrap/test/java"

# What runs the modules: {the directory of its packages: its host, the variants of the host it runs, and its compiler:
# the CLI, what that compiles again ('compiles'); what it checks ('checks')}.
_CHAINS = {
    _REFERENCE: {
        "host": "bootstrap",
        "variants": ["cli"],
        "compiler": {"tool": "bootstrap", "prelude": False},
        "compiles": _TRUFFLE_BUILT,
    },
    # The bootstrap does not compile a module again with the compiler written in Pure ('pure-interpreted compile'): every
    # platform does, by the same compiler, and the interpreter takes half an hour over the compiler alone.
    "platforms/truffle/test/jit": {
        "host": "truffle",
        "variants": ["jit", "in_memory"],
        "compiler": {"tool": "truffle"},
        # The build compiles every other with the JIT. What is compared with that build is compiled again: the JIT against itself.
        "compiles": _BOOTSTRAP_BUILT,
        "checks": _CHECKED,
    },
    "platforms/truffle/test/native": {
        "host": "truffle",
        "variants": ["native"],
        "compiler": {"tool": "truffle-native"},
        "compiles": _CHECKED,
        "checks": _CHECKED,
    },
    "platforms/java/test": {
        "host": "java",
        "variants": ["platform"],
        "compiler": {"tool": "java", "root_data": ["//platforms/java:runtime_data"]},
        "compiles": _CHECKED,
        "checks": _CHECKED,
    },
    "platforms/javascript/test": {
        "host": "javascript",
        "variants": ["cli", "translated"],
        "compiler": {"tool": "javascript"},
        "compiles": _CHECKED,
        "checks": _CHECKED,
    },
}

_MODULE_OF_DIR = {manifest["dir"]: module for module, manifest in MODULES.items()}

def platform_module():
    """All that a chain does with a module, from the package it is called in: '<chain>/<the module directory below
    pure/>': 'recompile', 'test_pdb_check', 'test_<kind>' and 'test_read_back_from_pdb'."""
    package = native.package_name()
    prefixes = [prefix for prefix in _CHAINS.keys() if package.startswith(prefix + "/")]
    if not prefixes:
        fail("%s: not below a chain: one of %s" % (package, sorted(_CHAINS.keys())))
    prefix = prefixes[0]
    chain = _CHAINS[prefix]
    module = _MODULE_OF_DIR.get("pure/" + package.removeprefix(prefix + "/"))
    if not module:
        fail("%s: no module in the directory it names" % package)
    if module in chain.get("compiles", []):
        _module_compile(chain, module)
    if module in chain.get("checks", []):
        _pdb_checks(prefix, chain, module)
    _suite_tests(chain, module)
    _read_backs(chain, module)

def _package_target(chain, module):
    """A target of the package of a module on a chain; None when the chain does nothing with the module."""
    if module in chain.get("compiles", []):
        return "recompile"
    if module in chain.get("checks", []):
        return "test_pdb_check"
    suites = _suites(chain, module)
    if suites:
        variant_name, test = suites[0]
        return _test_name(test, HOSTS[chain["host"]]["variants"][variant_name])
    return "test_none" if _empty_reports(chain, module) else None

def module_packages(name):
    """A target of every package platform_module should be called in: a package is a checked-in file, which no macro
    can write, so tools/bazel/check-job-coverage.sh loads these, and a missing one fails it. Never built."""
    native.filegroup(
        name = name,
        srcs = [
            "%s:%s" % (_package(prefix, module), _package_target(chain, module))
            for prefix, chain in _CHAINS.items()
            for module in sorted(MODULES.keys())
            if _package_target(chain, module)
        ],
        tags = ["manual"],
        testonly = True,
    )
