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

# The reports of suites with no case, so the dashboard shows why rather than a report missing (tools/bazel/hosts.bzl
# _suite_tests): 0/0 for a module that declares no suite; not applicable for one this platform cannot run, the reason
# in NOT_APPLICABLE (plain text: no quotes).
#
#   empty-report.sh <report path, relative to the test outputs>...

set -euo pipefail
for path in "$@"; do
    report="${TEST_UNDECLARED_OUTPUTS_DIR:?run it with bazel test}/$path"
    mkdir -p "$(dirname "$report")"
    printf '{"schema":1,"producer":"bazel","suite":"%s","durationMs":0,"recordedAt":"%s","source":"%s",%s"cases":[]}\n' \
        "$(basename "$(dirname "$path")")" "$(date -u +%Y-%m-%dT%H:%M:%SZ)" "${TEST_TARGET:-}" \
        "${NOT_APPLICABLE:+\"notApplicable\":\"$NOT_APPLICABLE\",}" > "$report"
done
