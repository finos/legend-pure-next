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

"""The modules a platform translates ahead, from their manifests (@pure_suites): every module of pure/modules and the
legacy layer, so that none is found untranslated when its PDB is loaded, and a new one is translated by being there."""

load("@pure_suites//:suites.bzl", "MODULES")

_ROOTS = ["pure/modules/", "pure/legacy"]

# The legacy modules built on the legacy platform (//pure/legacy/modules) that Java and JavaScript translate and run too. The
# others run on Truffle only for now, which translates nothing ahead.
_ON_EVERY_HOST = [
    "core_functions_json",
    "core_functions_relation",
    "core_functions_standard",
    "core_functions_unclassified",
    "core_functions_variant",
    "platform_dsl_diagram",
    "platform_dsl_graph",
    "platform_dsl_mapping",
    "platform_dsl_path",
    "platform_dsl_store",
    "platform_dsl_tds",
    "platform_precise_primitives",
    "platform_store_relational",
]

def on_truffle_only(module):
    """Whether only Truffle runs a module: a legacy one built on the legacy platform, not in _ON_EVERY_HOST."""
    return "legacy_platform" in MODULES[module]["dependencies"] and module not in _ON_EVERY_HOST

def on_the_legacy_layer(module):
    """Whether a module is translated on top of the legacy platform and its bridge, apart from them."""
    return "legacy_platform" in MODULES[module]["dependencies"]

def _built(module):
    """Whether its PDBs are 'build/<name>.pdb' below its directory (tools/bazel/pure.bzl: pure_module)."""
    directory = MODULES[module]["dir"]
    return directory.startswith("pure/extensions/") or len([root for root in _ROOTS if directory.startswith(root)]) > 0

def _closure(module):
    seen = [module]
    for _ in range(8):
        seen = seen + [d for m in seen for d in MODULES[m]["dependencies"] if d not in seen]
    return seen

def _pdb(name):
    module = name.removesuffix("-tests")
    return "//%s:build/%s.pdb" % (MODULES[module]["dir"], name)

def _pdbs(module):
    """What it is translated against, as it is compiled against (hosts.bzl: _dependency_pdbs): its dependencies and
    those of its tests, then its own two PDBs."""
    manifest = MODULES[module]
    tests = manifest["testDependencies"]
    needed = [d for root in manifest["dependencies"] + [t for t in tests if not t.endswith("-tests")] for d in reversed(_closure(root))]
    ordered = []
    for name in needed + [t for t in tests if t.endswith("-tests")]:
        if name not in ordered and _built(name.removesuffix("-tests")):
            ordered.append(name)
    return [_pdb(name) for name in ordered] + [_pdb(module), _pdb(module + "-tests")]

def _package_of(module):
    pattern = MODULES[module]["packagePattern"]
    # '<package>(::.*)?' or '(<package>)(::.*)?': the package and all below it.
    root = pattern.removesuffix("(::.*)?")
    root = root[1:-1] if root.startswith("(") and root.endswith(")") else root
    if root == pattern or len([c for c in ["|", "(", ")", "*", "?", "["] if c in root]) > 0:
        fail("%s: the packagePattern '%s' of its module.json names no one package tree to translate" % (module, pattern))
    return root

def _translatable(module, own, without):
    manifest = MODULES[module]

    if on_truffle_only(module):
        return False
    return len([root for root in _ROOTS if manifest["dir"].startswith(root)]) > 0 and manifest["testsMode"] == "split" and \
           module not in own and len([m for m in _closure(module) if m in without]) == 0

def _held_by(module, candidates):
    """The module it is translated with: one it depends on that holds the same package tree. A translation is of
    a package tree, whatever the modules defining it."""
    if on_the_legacy_layer(module):
        return []
    return [m for m in _closure(module) if m != module and m in candidates and not on_the_legacy_layer(m) and _package_of(m) == _package_of(module)]

def modules_ahead(own = [], without = [], only = None):
    """{module: {"package": the root of its package tree, "elements": the files listing what it holds, "pdbs": its PDBs after
    those of its dependencies, "tests": the language's own tests PDBs its tests need ('core-tests', 'compiler-tests')}}.

    A legacy module built on the legacy platform shares its packages with others: its "package" is None, and it is
    translated from "elements" instead, {'': what its PDB holds, '-tests': what the PDB of its tests holds}. The others have
    no "elements".

    A module defining the package tree of one it depends on (the legacy platform, on the bridge) is translated
    with it: its PDBs are among those of that one, and it has no entry (modules_held says which).

    Args:
      own: the modules the platform translates itself, by name: left out.
      without: a module with one of these in its dependencies is one the platform cannot run: left out.
      only: these modules and no other, when given.
    """
    candidates = [module for module in sorted(MODULES.keys()) if _translatable(module, own, without) and (only == None or module in only)]
    holders = [module for module in candidates if not _held_by(module, candidates)]
    return {
        module: {
            "package": None if on_the_legacy_layer(module) else _package_of(module),
            "elements": {
                suffix: "//%s:build/%s%s.elements" % (MODULES[module]["dir"], module, suffix)
                for suffix in ["", "-tests"]
            } if on_the_legacy_layer(module) else {},
            "pdbs": _unique([pdb for m in [module] + [c for c in candidates if module in _held_by(c, candidates)] for pdb in _pdbs(m)]),
            "tests": _unique([
                name
                for m in [module] + [c for c in candidates if module in _held_by(c, candidates)]
                for name in ["core-tests"] + MODULES[m]["testDependencies"]
                if name.endswith("-tests") and not _built(name.removesuffix("-tests"))
            ]),
        }
        for module in holders
    }

def modules_held(own = [], without = [], only = None):
    """{module: the module it is translated with}: those modules_ahead, given the same, has no entry for."""
    candidates = [module for module in sorted(MODULES.keys()) if _translatable(module, own, without) and (only == None or module in only)]
    holders = [module for module in candidates if not _held_by(module, candidates)]
    return {
        module: [holder for holder in _held_by(module, candidates) if holder in holders][0]
        for module in candidates
        if module not in holders
    }

def modules_in(module, ahead, held = {}):
    """The entries of 'ahead' (modules_ahead) and 'held' (modules_held) a suite of 'module' runs: its own and those of the
    modules it depends on, each with the one it is translated with."""
    needed = [m for m in _closure(module) if m in ahead or m in held]
    return sorted(_unique(needed + [held[m] for m in needed if m in held]))

def _unique(values):
    return {value: True for value in values}.keys()
