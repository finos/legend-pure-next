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

# Every test CI runs on a pull request belongs to exactly one job of .github/workflows/build.yml: it carries one
# 'job:<job>' tag (docs/superpowers/specs/2026-11-01-bazel-migration-design.md, Section 4). A manual test carries
# none: the manual jobs select theirs by the 'bootstrap' and 'selfhost' tags.
#
# And the jobs of the workflow are the ones the tests name: a job without a test fails once pushed, and a test of a job
# the workflow has not never runs.
#
#   tools/bazel/check-job-coverage.sh

set -euo pipefail
# A module without the package of a platform (a checked-in one-line BUILD.bazel: hosts.bzl platform_module) would not run there.
bazel query --noshow_progress 'deps(//tools/bazel:module_packages, 1)' >/dev/null 2>&1 || {
    echo "a module has no package on a platform (add a BUILD.bazel calling platform_module()):" >&2
    bazel query --noshow_progress --keep_going 'deps(//tools/bazel:module_packages, 1)' 2>&1 >/dev/null | grep 'no such package' >&2 || true
    exit 1
}
required="tests(//...) except attr(tags, '\bmanual\b', //...)"
untagged=$(bazel query --noshow_progress "$required except attr(tags, 'job:', //...)" 2>/dev/null)
twice=$(bazel query --noshow_progress --output=build "$required" 2>/dev/null | awk '
    /^[a-z_]+\(/ { name = "" }
    /^  name = / { gsub(/[",]/, "", $3); name = $3 }
    /"job:/ { n = gsub(/"job:/, "&"); if (n > 1) print name }')
if [[ -n "$untagged" || -n "$twice" ]]; then
    [[ -n "$untagged" ]] && { echo "tests in no CI job (add a 'job:<job>' tag):"; echo "$untagged"; } >&2
    [[ -n "$twice" ]] && { echo "tests in more than one CI job:"; echo "$twice"; } >&2
    exit 1
fi

# The tags the workflow selects by, its matrices written out: job:specification/java/${{ matrix.part }} for each part.
workflow="$(dirname "$0")/../../.github/workflows/build.yml"
jobs=$(awk '
    /^  [a-z-]+:$/ { n = 0 }
    /^        part: \[/ { gsub(/.*\[|\].*|,/, ""); n = split($0, values, " ") }
    /^          - module: / { values[++n] = $3 }
    /^        run: bazel test .*job:/ {
        match($0, /job:[a-z\/-]+/); tag = substr($0, RSTART, RLENGTH)
        if ($0 !~ /matrix\./) print tag
        else for (i = 1; i <= n; i++) print tag values[i]
    }' "$workflow" | LC_ALL=C sort -u)
tags=$(bazel query --noshow_progress --output=build "attr(tags, 'job:', tests(//...))" 2>/dev/null | grep -oE '"job:[^"]+"' | tr -d '"' | LC_ALL=C sort -u)
without_tests=$(comm -23 <(echo "$jobs") <(echo "$tags"))
without_job=$(comm -13 <(echo "$jobs") <(echo "$tags"))
if [[ -n "$without_tests" || -n "$without_job" ]]; then
    [[ -n "$without_tests" ]] && { echo "CI jobs without a test (remove them from .github/workflows/build.yml):"; echo "$without_tests"; } >&2
    [[ -n "$without_job" ]] && { echo "tests of a CI job that does not exist (add it to .github/workflows/build.yml):"; echo "$without_job"; } >&2
    exit 1
fi
echo "every required test belongs to exactly one CI job ($(bazel query --noshow_progress "$required" 2>/dev/null | wc -l | tr -d ' ') tests)"
