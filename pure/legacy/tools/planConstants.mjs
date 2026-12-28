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

// The lines of the loader's plan that are the same for every module: load.mjs writes them in plan.txt, and generate-m3.mjs in the
// bridge, for the texts it compiles at run time.

import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const here = path.dirname(fileURLToPath(import.meta.url));

// Legacy's default imports: the coreImport group of its m3.pure, the text given.
function legacyImports(m3)
{
   const coreImport = m3.slice(m3.indexOf('children[ImportGroup] coreImport'));
   return [...coreImport.slice(0, coreImport.indexOf('\n}')).matchAll(/properties\[path\]:'([^']+)'/g)].map((m) => `import ${m[1]}`);
}

// The legacy metamodel classes the bridge lays over next's, and the next class each wraps (the first of
// m3-mapping.json's 'wraps', the one it holds).
function wraps()
{
   const mapping = JSON.parse(fs.readFileSync(path.join(here, 'm3-mapping.json'), 'utf8'));
   return Object.entries(mapping.classes).filter(([, m]) => m.wraps)
      .map(([legacy, m]) => `wraps ${m.path ?? legacy} platform::pure::metamodel::${m.wraps[0]}`);
}

export const planConstants = (m3) => [...legacyImports(m3), ...wraps()];
