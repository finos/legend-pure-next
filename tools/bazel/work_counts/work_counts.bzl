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

"""How much work one of our tools does on a fixed sample (sample/), counted on Truffle and held to a checked-in file."""

load("@rules_shell//shell:sh_test.bzl", "sh_test")
load("//tools/bazel:target_genrule.bzl", "target_genrule")

_TRUFFLE_CLI = "//platforms/truffle/legend-pure-next-platform-truffle/legend-pure-next-platform-truffle-interfaces/legend-pure-next-platform-truffle-cli:pure-truffle"
_SAMPLE = "//tools/bazel/work_counts:sample"
_SAMPLE_PDB = "//tools/bazel/work_counts:sample.pdb"

# What the compiler needs to compile, and a translator to run.
BASE_PDBS = ["//pure/specification:%s.pdb" % name for name in ["core", "parser-mappings", "pdb", "pdb_writer", "compiler"]]

# The functions every tool is counted by: what is slow about elements.
_ELEMENTS = {
    "paths computed": "platform::pure::functions::meta::elementToPath",
    "elements read from PDBs": "element read from a PDB",
}

def _work_counts(counts, srcs, command, job):
    counts = counts | _ELEMENTS
    target_genrule(
        name = "count_work",
        srcs = srcs,
        outs = ["work_counts_now.txt"],
        cmd = " ".join(
            ["$(execpath //tools/bazel/work_counts:count.sh)", "$(execpath %s)" % _TRUFFLE_CLI] +
            ["--count '%s=%s'" % count for count in counts.items()] +
            ["--"] + command + ["> $@"],
        ),
        tools = ["//tools/bazel/work_counts:count.sh", _TRUFFLE_CLI],
        visibility = ["//:__pkg__"],
    )
    sh_test(
        name = "test_work_counts",
        size = "small",
        srcs = ["//tools/bazel/work_counts:up-to-date.sh"],
        args = ["$(rootpath work_counts.txt)", "$(rootpath :work_counts_now.txt)"],
        data = ["work_counts.txt", ":work_counts_now.txt"],
        tags = ["host:truffle", "job:" + job],
    )

def compile_work_counts(counts, job):
    """'test_work_counts': the calls compiling the sample takes, held to work_counts.txt.

    Args:
      counts: {what is counted: the Pure function whose calls are}, besides paths and elements
      job: the CI job the test belongs to
    """
    _work_counts(
        counts,
        [_SAMPLE] + BASE_PDBS,
        ["compile"] + ["--base-pdb $(execpath %s)" % pdb for pdb in BASE_PDBS] +
        ["--source tools/bazel/work_counts/sample", "--output-dir {out}"],
        job,
    )

def translation_work_counts(function, pdbs, counts, job):
    """'test_work_counts': the calls translating the sample takes, held to work_counts.txt.

    Args:
      function: the id of the translator's function that takes the package to translate
      pdbs: the PDBs of the translator
      counts: {what is counted: the Pure function whose calls are}, besides paths and elements
      job: the CI job the test belongs to
    """
    loaded = BASE_PDBS + [_SAMPLE_PDB] + pdbs
    _work_counts(
        counts,
        loaded,
        ["execute"] + ["--pdb $(execpath %s)" % pdb for pdb in loaded] + ["--args sample::work", "--function " + function],
        job,
    )
