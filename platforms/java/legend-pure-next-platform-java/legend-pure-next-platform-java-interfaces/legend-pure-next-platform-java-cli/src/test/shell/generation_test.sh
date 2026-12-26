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

# A module the platform was built without: its Java is generated before the program starts, once, or given as a jar.
#
#   generation_test.sh <pure-java> <sample.pdb>

set -euo pipefail
cli="$1"
home="$TEST_TMPDIR/home"
said="$TEST_TMPDIR/said"
of_sample=(--root . --pdb "$2")
call=("${of_sample[@]}" --function "sample::describe_String_1__String_1_" --args 3)

run() { "$cli" "--jvm_flag=-Duser.home=$home" "$@" > "$said" 2>&1; }
fail() { echo "$1" >&2; cat "$said" >&2; exit 1; }
says() { grep -qF -- "$1" "$said" || fail "expected '$1'"; }
silent_on() { ! grep -qF -- "$1" "$said" || fail "did not expect '$1'"; }

if run execute --no-generate "${call[@]}"; then fail "ran with no Java generated"; fi
says "No Java was generated for 'sample::describe_String_1__String_1_'"

run execute "${call[@]}" || fail "the first run failed"
says "Generating the Java of 'sample'"
says "square 12 FLAT"

run execute "${call[@]}" || fail "the second run failed"
silent_on "Generating"
says "square 12 FLAT"

run generate "${of_sample[@]}" --output "$TEST_TMPDIR/sample.jar" || fail "generate failed"
run execute --no-generate --generated "$TEST_TMPDIR/sample.jar" "${call[@]}" || fail "the generated jar did not run"
says "square 12 FLAT"
