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

"""A legacy module: its sources are what the loader makes of those of its jar (//pure/legacy/modules:<name>.zip)."""

load("//tools/bazel:hosts.bzl", "dependency_pdbs")
load("//tools/bazel:pure.bzl", "pure_module")

def legacy_module(name, bridge = []):
    """'build/<name>.pdb' and 'build/<name>-tests.pdb', on the PDBs its module.json says: not the tests of its dependencies,
    so that a suite of the module, which runs every test it finds, runs its own alone. 'bridge': sources of its own, written for
    next below bridge/, giving legacy's objects for next's."""
    pure_module(
        name = name,
        srcs = ["module.json"] + bridge,
        base_pdbs = dependency_pdbs(name),
        generated = {"//pure/legacy/modules:%s.zip" % name: "code/"},
        sources = ["code"] + (["bridge"] if bridge else []),
    )

    # What each PDB holds, a path a line, as its entries name it ('elements/a/b/f_String_1_.UserDefinedFunction' is
    # 'a::b::f_String_1_'): what Java and JavaScript translate of the module, which shares its packages with others.
    [native.genrule(
        name = pdb + "_elements",
        srcs = ["build/%s.pdb" % pdb],
        outs = ["build/%s.elements" % pdb],
        cmd = "unzip -Z1 $< | sed -n -e '/\\.Package$$/d' -e 's|^elements/\\(.*\\)\\.[A-Za-z]*$$|\\1|p' | sed 's|/|::|g' > $@",
        visibility = ["//visibility:public"],
    ) for pdb in [name, name + "-tests"]]
