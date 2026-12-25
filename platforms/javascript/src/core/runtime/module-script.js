// ©2026 JP Morgan Chase & Co. All rights reserved.
//
// Licensed under the Apache License, Version 2.0 (the "License");
// you may not use this file except in compliance with the License.
// You may obtain a copy of the License at
//
//      http://www.apache.org/licenses/LICENSE-2.0
//
// Unless required by applicable law or agreed to in writing, software
// distributed under the License is distributed on an "AS IS" BASIS,
// WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
// See the License for the specific language governing permissions and
// limitations under the License.

// A generated file is an ES module: its functions go by short names that are its own, and the list closing
// the file exports each under its global name. A host that cannot import it (one that loads synchronously,
// or that evaluates what was translated a moment ago) runs it as a classic script instead, and this is the
// script: the module in a scope of its own, or its short names would become globals, giving its exports to
// globalThis, which is what a host does with the namespace of a module it imports.
//
// The scope opens on the first line, so that the lines of the file stay where its position markers say they
// are. Only a module without imports can be run this way.

const EXPORTS = "\nexport {\n";

export function asScript(moduleText) {
    const at = moduleText.lastIndexOf(EXPORTS);
    if (at < 0) return "(() => {" + moduleText.replace(/^export /gm, "") + "\n})();";
    const end = moduleText.indexOf("\n};", at);
    const given = moduleText.substring(at + EXPORTS.length, end).split("\n")
        .map((line) => line.replace(/^  (\S+) as (\S+?)(,?)$/, "  $2: $1$3"))
        .join("\n");
    return "(() => {" + moduleText.substring(0, at) + "\nObject.assign(globalThis, {\n" + given + "\n});" + moduleText.substring(end + 3) + "\n})();";
}
