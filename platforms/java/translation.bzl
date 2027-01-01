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

# Writes the files the steps print to the jars.
_PRINTED_FILES = "//tools/bazel/printed:printed_files"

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
    target_genrule(
        name = name,
        srcs = printed + held,
        outs = [name + ".srcjar", name + "-positions.jar"],
        cmd = "$(execpath %s) $(execpath %s.srcjar) $(execpath %s-positions.jar) %s %s" % (
            _PRINTED_FILES,
            name,
            name,
            " ".join(["--held $(execpath %s)" % jar for jar in held]),
            " ".join(["--printed '%s' $(execpath %s)" % (steps[index][3], printed[index]) for index in range(len(steps))]),
        ),
        cpus = 1,
        tools = [_PRINTED_FILES],
        visibility = ["//platforms/java:__subpackages__"],
    )
