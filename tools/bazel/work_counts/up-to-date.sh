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

# up-to-date.sh <expected counts> <counts>: fails when they differ, with the lines that do.

set -euo pipefail
if ! diff -u "$1" "$2"; then
    echo "the sample takes another amount of work than '$1' says (- before, + now)." >&2
    echo "More: find what is done again, or why it is needed. To accept the new counts: bazel run //:update_work_counts" >&2
    exit 1
fi
