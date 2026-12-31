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

"""The Java platform runtime: Pure translated to Java by the Java translator, run on the Truffle CLI."""

load("//tools/bazel:target_genrule.bzl", "target_genrule")

_TRUFFLE_CLI = "//platforms/truffle/legend-pure-next-platform-truffle/legend-pure-next-platform-truffle-interfaces/legend-pure-next-platform-truffle-cli:pure-truffle"

# Every '//// FILE <path>' line starts a file below $$OUT_DIR, which the following lines fill; a file named twice in one
# run is appended to. With KEEP set, only the files below that prefix are written.
_SPLIT = """awk -v root="$$OUT_DIR" -v keep="$$KEEP" '/^\\/\\/\\/\\/ FILE /{ if (file != "") close(file); if (keep == "" || index($$3, keep) == 1) { file = root "/" $$3; dir = file; sub(/\\/[^\\/]*$$/, "", dir); if (!(dir in made)) { system("mkdir -p \\"" dir "\\""); made[dir] = 1 } } else { file = "" } next } file != "" { if (file in seen) print >> file; else { print > file; seen[file] = 1 } }'"""

def java_translation_srcjar(name, steps, without = []):
    """'<name>.srcjar', the Java the steps print, and '<name>-positions.jar', the source position tables (.pos) the
    translator writes beside it, which the runtime reads from the class path.

    The steps run in order into one directory: a later step may write a file an
    earlier one wrote.

    Args:
      name: the rule.
      steps: [(pdbs, function, args, keep)], or with the labels of the files 'args' names as '$(execpath …)' after: the PDBs loaded, in order; the translator function, by full id; its
        arguments; and only the files below the 'keep' path prefix ('' for every file).
      without: the rules of this kind whose files are left out of this one: what a step prints that another
        library holds already. The translator writes whole classes, the same in every step reaching them.
    """
    held = [rule + suffix for rule in without for suffix in [".srcjar", "-positions.jar"]]

    # What each step prints is an output of its own: a step runs again only when one of the PDBs it loads changes, and the
    # steps run at the same time. The files are written from them after, in order.
    printed = []
    for index, parts in enumerate(steps):
        step_pdbs, function, args = parts[:3]
        files = parts[4] if len(parts) > 4 else []
        step = "%s_%d_%s" % (name, index, "elements" if files else args[0].split(",")[0].replace("::", "_"))
        printed.append(step + ".txt")
        target_genrule(
            name = step,
            srcs = step_pdbs + files,
            outs = [step + ".txt"],
            cmd = """
                set -eo pipefail
                T=$$(mktemp -d)
                $(execpath %s) execute %s --function "%s" --args %s > $$T/stdout 2> $$T/stderr || { cat $$T/stdout $$T/stderr >&2; exit 1; }
                # From the first file on: the progress bar comes before.
                awk '/^\\/\\/\\/\\/ FILE /{f=1} f && !/^\\[graal-tripwire\\]/' $$T/stdout > $@
            """ % (
                _TRUFFLE_CLI,
                " ".join(["--pdb $(execpath %s)" % pdb for pdb in step_pdbs]),
                function,
                " ".join(['"%s"' % arg for arg in args]),
            ),
            # As fast on 2 CPUs as on 4: on a machine of 4, two steps run at the same time.
            cpus = 2,
            tools = [_TRUFFLE_CLI],
        )
    writes = "\n".join([
        "KEEP=\"%s\"; %s $(execpath %s)" % (steps[index][3], _SPLIT, printed[index])
        for index in range(len(steps))
    ])
    target_genrule(
        name = name,
        srcs = printed + held,
        outs = [name + ".srcjar", name + "-positions.jar"],
        cmd = """
            set -eo pipefail
            T=$$(mktemp -d)
            OUT_DIR=$$T/out
            mkdir -p $$OUT_DIR
            ZIPPER=$$PWD/$(execpath @bazel_tools//tools/zip:zipper)
            SRCJAR=$$PWD/$(execpath %s.srcjar)
            POSITIONS=$$PWD/$(execpath %s-positions.jar)
            %s
            for jar in %s; do unzip -Z1 $$jar | grep -v '/$$' | (cd $$OUT_DIR && xargs rm -f); done
            cd $$OUT_DIR
            $$ZIPPER c $$SRCJAR $$(find . -name '*.java' | sed 's|^\\./||' | sort)
            # by an argument file: one small file for each function is more than a command line holds
            find . -name '*.pos' -o -name '*.target' | sed 's|^\\./||' | sort > $$T/positions.txt
            if [ ! -s $$T/positions.txt ]; then mkdir -p META-INF; echo "Manifest-Version: 1.0" > META-INF/MANIFEST.MF; echo META-INF/MANIFEST.MF > $$T/positions.txt; fi
            $$ZIPPER c $$POSITIONS @$$T/positions.txt
        """ % (name, name, writes, " ".join(["$(execpath %s)" % jar for jar in held])),
        cpus = 1,
        exec_tools = ["@bazel_tools//tools/zip:zipper"],
        visibility = ["//platforms/java:__subpackages__"],
    )
