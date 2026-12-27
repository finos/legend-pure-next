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

// pct-browser-tests.js — the PCT in a real browser (pct.html), its outcome reported as the PCT of the other hosts.
//
// Node and Chrome share an engine, so what this adds is what surrounds it: the paths runtime-lib takes when Node is not
// there, code loaded as a page loads it, and the stack a page has, which no option enlarges.

import { TestReport } from "../../../core/tests/test-report.js";
import { LOAD_MS, attach, launchChrome, serveRepo, until } from "./browser.js";

const PAGE = "/platforms/javascript/src/interfaces/web/tests/pct.html";

const server = await serveRepo();
const chrome = await launchChrome(`http://127.0.0.1:${server.address().port}${PAGE}`);
const page = await attach(chrome.port, PAGE);
const report = new TestReport("pct");
const outcome = await until(async () => (await page.evaluate("globalThis.pctOutcome")) ?? undefined, "the page to run the PCT", LOAD_MS)
    .catch((error) => ({ error }));
page.close();
chrome.close();
server.close();

const cases = outcome.cases ?? [];
const failed = cases.filter((c) => c.error);
cases.forEach((c) => (c.error ? report.fail(c.id, c.durationMs, c.error) : report.pass(c.id, c.durationMs)));
failed.forEach((c) => console.log(`  FAIL ${c.id}\n    ${c.error.message.split("\n")[0].slice(0, 300)}`));
if (cases.length === 0) {
    console.log(`the page ran no test: ${outcome.error?.message ?? "none found"}\n${outcome.error?.stack ?? ""}`);
    page.pageErrors.forEach((e) => console.log(`  the page logged: ${e}`));
    server.misses.forEach((path) => console.log(`  not served: ${path}`));
}
console.log(`pct in the browser: ${cases.length - failed.length}/${cases.length} passed`);
if (cases.length > 0) report.write();
process.exit(failed.length > 0 || cases.length === 0 ? 1 : 0);
