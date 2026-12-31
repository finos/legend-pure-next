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

"""How the JVM of the Java platform is started."""

# A run is short: on a GraalVM, the standard JIT compiler of the JDK warms up sooner than the one of Graal (which only
# Truffle needs). A JDK without the switch ignores it.
JVM_FLAGS = [
    # The PDB golden corpus passes in 512m.
    "-Xmx2g",
    "-Xss64m",
    "-XX:+IgnoreUnrecognizedVMOptions",
    "-XX:+UnlockExperimentalVMOptions",
    "-XX:-EnableJVMCI",
]
