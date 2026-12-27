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

// pct-page.js — every <<PCT.test>> of platform::pure::functions, run in the page as the IDE runs Pure. The outcome is left
// on globalThis.pctOutcome, for pct-browser-tests.js to read: { cases: [{ id, durationMs, error? }] }, or { error }.

import { runtimeModule, startRuntime } from "../start-runtime.js";

const ROOT_PACKAGE = "platform::pure::functions";

const resolveFn = (path, arity) => {
    const fn = runtimeModule.resolveFn(path, arity);
    if (!fn) throw new Error(`no translated function for ${path}`);
    return fn;
};

const failureOf = (e) => ({ message: String(e?.message ?? e), stack: String(e?.stack ?? "") });

function run(test, adapter) {
    const started = performance.now();
    const outcome = (error) => ({ id: test.__purePath, durationMs: Math.round(performance.now() - started), error });
    try {
        resolveFn(test.__purePath, 1)(adapter);
        return outcome();
    } catch (e) {
        return outcome(failureOf(e));
    }
}

async function main() {
    await startRuntime({
        extraPdbs: ["shared/core-tests.pdb"],
        extraModules: ["pure/compiler/metamodel-tests.js", "pure/runtime/functions-tests.js"],
    });
    runtimeModule.invalidate();
    const adapter = resolveFn("platform::pure::test::pct::testAdapterForInMemoryExecution", 1);
    const tests = [resolveFn("platform::pure::test::collectPCTTests", 1)(globalThis.__pureResolve(ROOT_PACKAGE))].flat();
    return { cases: tests.map((test) => run(test, adapter)) };
}

main().catch((e) => ({ error: failureOf(e) })).then((outcome) => { globalThis.pctOutcome = outcome; });
