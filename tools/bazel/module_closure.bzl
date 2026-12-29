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

"""What modules need, from their manifests (@pure_suites)."""

load("@pure_suites//:suites.bzl", "MODULES")

def closure(names):
    """The modules 'names' need, dependencies first, each once (Starlark has no recursion: a fixed point)."""
    order = []
    pending = list(names)
    for _ in range(100):
        if not pending:
            return order
        name = pending[0]
        deps = [d for d in (MODULES[name]["dependencies"] if name in MODULES else []) if d not in order]
        if deps:
            pending = deps + [p for p in pending if p not in deps]
        else:
            pending = pending[1:]
            if name not in order:
                order.append(name)
    fail("module dependencies too deep (a cycle?): %s" % names)
