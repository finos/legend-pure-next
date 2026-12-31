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

"""The Java of a module, as the jars 'pure-java --generated' is given."""

load("@rules_java//java:defs.bzl", "JavaInfo")

def _module_jars_impl(ctx):
    platform = {jar: True for jar in ctx.attr.platform[JavaInfo].transitive_runtime_jars.to_list()}
    jars = [jar for jar in ctx.attr.module[JavaInfo].transitive_runtime_jars.to_list() if jar not in platform]
    return [DefaultInfo(files = depset(jars))]

module_jars = rule(
    implementation = _module_jars_impl,
    doc = "The jars a library runs with, its own and those of the modules it depends on, but for those of the platform.",
    attrs = {
        "module": attr.label(mandatory = True, providers = [JavaInfo]),
        "platform": attr.label(mandatory = True, providers = [JavaInfo]),
    },
)
