#!/usr/bin/env bash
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

# That pure-interpreted compiles with the parser, compiler and PDB writer written in Pure, and never runs the ones
# written in Java: it compiles a small module, and none of their classes is loaded. pure-bootstrap compiles the same
# module and must load every one of them, so a class renamed or removed fails here instead of no longer being checked.
#
#   interpreted-runs-pure-only.sh <pure-interpreted> <pure-bootstrap> <module.json> <core.pdb> <pdb>...

set -euo pipefail

interpreted="$1"
builder="$2"
module="$(dirname "$3")"
core="$4"
shift 4

work="$TEST_TMPDIR/interpreted"
mkdir -p "$work/interpreted" "$work/builder"
cp -RL "$module" "$work/source"

base=(--base-pdb "$core")
for pdb in "$@"; do base+=(--base-pdb "$pdb"); done

"$interpreted" "--jvm_flag=-Xlog:class+load:file=$work/interpreted.log" compile "${base[@]}" --source "$work/source" --output-dir "$work/interpreted" &
running=$!
"$builder" "--jvm_flag=-Xlog:class+load:file=$work/builder.log" compile --base-pdb "$core" --source "$work/source" --output-dir "$work/builder"
wait "$running"

# What each CLI wrote: a compile that did nothing would load nothing.
test -s "$work/interpreted/interpreted-check.pdb"
test -s "$work/builder/interpreted-check.pdb"

failed=0
for class in \
    org.finos.legend.pure.next.parser.topLevel.TopLevelParser \
    org.finos.legend.pure.next.parser.topLevel.TopLevelProtocolBuilder \
    org.finos.legend.pure.next.parser.pureLanguage.PureLanguageProtocolBuilder \
    org.finos.legend.pure.m3.JavaCompiler \
    org.finos.legend.pure.m3.module.sourceModule.topLevel.TopLevelCompiler \
    org.finos.legend.pure.runtime.compilation.JavaCompilation \
    org.finos.legend.pure.m3.pureLanguage.GeneratedFlatBufferWriter \
    org.finos.legend.pure.m3.module.pdbModule.archive.CompressedArchiveWriter
do
    if grep -qF " $class source:" "$work/interpreted.log"; then
        echo "pure-interpreted runs the Java '$class'"
        failed=1
    fi
    if ! grep -qF " $class source:" "$work/builder.log"; then
        echo "pure-bootstrap does not load '$class': update the classes checked here"
        failed=1
    fi
done
exit "$failed"
