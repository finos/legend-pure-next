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

# count.sh <pure-truffle> [--count <label>=<Pure function>]... -- <command and options>...: runs the command and prints how
# often it called each function. Counts, not times: they are the same on every machine and in every run, so one that
# grows is work added. '{out}' in the options is a directory to write to.

set -euo pipefail
cli="$1"
shift
T=$(mktemp -d)
mkdir "$T/out"
counts=()
while [[ "$1" != "--" ]]; do counts+=("$2"); shift 2; done
shift
command="$1"
shift
"$cli" "$command" --pure-profiler-output-file "$T/calls" --pure-profiler-top 1000000 "${@//\{out\}/$T/out}" > "$T/log" 2>&1 ||
    { cat "$T/log" >&2; exit 1; }

# A function the command never calls was renamed or is no longer used: an error, since its count would stay 0 whatever
# the work.
for count in "${counts[@]}"; do
    label="${count%%=*}"; function="${count#*=}"
    calls=$(awk -v name="$function" '{ calls = $4; sub(/^([^ ]+ +){4}/, "") } $0 == name { print calls }' "$T/calls")
    [[ -n "$calls" ]] || { echo "'$function' is never called: name what does '$label' now" >&2; exit 1; }
    printf '%-24s %8d\n' "$label" "$calls"
done
