[![FINOS - Incubating](https://cdn.jsdelivr.net/gh/finos/contrib-toolbox@master/images/badge-incubating.svg)](https://community.finos.org/docs/governance/Software-Projects/stages/incubating)

```
   __                       __  ___                  __ __         __
  / /  ___ ___ ____ ___  __/ / / _ \__ _________    / |/ /__ _  __/ /_
 / /__/ -_) _ `/ -_) _ \/_  / / ___/ // / __/ -_)  /    / -_) |/_/ __/
/____/\__/\_, /\__/_//_/\__/ /_/   \_,_/_/  \___/ /_/|_/\___/____/\__/
         /___/        :: the next-generation Pure platform ::
```


A fresh implementation of **Pure** — the data modeling and query language behind the FINOS [Legend](https://legend.finos.org/) platform — rebuilt around three ideas: **simplicity**, **nimbleness**, and **self-description**.

> [!TIP]
> **New to Pure?** Pure lets you write your organization's data model **once** — a clear, shared dictionary of every concept, attribute, and relationship, mapped to the systems that actually hold the data. A flexible type system and class-level constraints describe each concept *precisely*; modeling and meta-modeling live on the same platform, since Pure itself is described in Pure.
>
> The dictionary then compiles and runs against real backends (SQL, services, in-memory), so it never drifts from reality — it *is* the code that queries it.

```scala
Class my::events::Person
{
  name: String[1];
}

Class my::events::Event
[
  reasonableCapacity: $this.venueCapacity > 0 && $this.venueCapacity <= 100000,
  nameNotBlank:       $this.name->length() > 0
]
{
  name:          String[1];
  venueCapacity: Integer[1];
}

Class my::events::Concert extends Event
[
  sensibleDuration: $this.durationMinutes >= 30 && $this.durationMinutes <= 360,
  knownArtist:      $this.artist.name->length() > 0
]
{
  artist:          Person[1];
  durationMinutes: Integer[1];
}

// All concerts whose artist's name starts with the given prefix
// and whose venue holds at least minCapacity people.
function my::events::concertsByArtistPrefix(prefix: String[1], minCapacity: Integer[1]): Concert[*]
{
  Concert.all()->filter(c | $c.artist.name->startsWith($prefix) && $c.venueCapacity >= $minCapacity)
}
```

## Why Legend Pure Next?

- **Simpler.** A focused codebase — parser, compiler, runtime — without years of accumulated layers.
- **Nimbler.** One specification, multiple backends (java-direct, Truffle/GraalVM, JavaScript). A model written once runs on the JVM or in the browser.
- **Self-describing.** The metamodel is RDF, the compiler's helper layer is written in Pure itself, and the same description drives code generation for every backend.

## Architecture at a glance

The project is organized around a single **specification** (the m3 metamodel + grammar) and several **platforms** that build on top of it:

```
pure/specification        →  m3.ttl metamodel + ANTLR grammar (the source of truth)
pure/modules              →  Pure language stdlib + translation modules (Pure → target lang)
bootstrap/                →  Java-direct backend (parser, compiler, runtime, Web IDE)
platforms/truffle/        →  GraalVM Truffle backend for optimized execution
platforms/javascript/     →  JavaScript backend (run Pure in browsers / Node)
platforms/java/           →  Generated-Java backend (to come)
```

---

### Specification — [`pure/specification/`](pure/specification/)

The single normative description of Pure. Every backend reads from this tree; only the executable bits (native bodies, codegen targets) vary per platform. It splits into four layers, each a sibling directory:

```
pure/specification/
├── m3.ttl + m3_*.ttl/.fbs         →  Metamodel  (what Pure is)
├── grammar/                       →  Syntax     (how Pure is written)
├── compiler/                      →  Lowering   (how source becomes metamodel)
└── runtime/                       →  Semantics  (how compiled code behaves)
```

**Metamodel** — RDF/TTL files at the root of the spec define every Pure concept:
- [`m3.ttl`](pure/specification/m3.ttl) — the core M3 metamodel (`Class`, `Property`, `Function`, `GenericType`, `Multiplicity`, …).
- [`m3_protocol_addition.ttl`](pure/specification/m3_protocol_addition.ttl) — protocol-level extensions (`Section`, imports, …).
- [`m3_fbs_addition.fbs`](pure/specification/m3_fbs_addition.fbs) + [`m3-fbs-field-ids.txt`](pure/specification/m3-fbs-field-ids.txt) — supplemental FlatBuffer tables and stable field-ID pinning for the on-disk `.pdb` format.
- [`PROTOCOL_INFO_ANNOTATIONS.md`](pure/specification/PROTOCOL_INFO_ANNOTATIONS.md) — authoritative reference for the `ProtocolInfo` annotations that drive every code generator.

**Grammar** ([`grammar/`](pure/specification/grammar/)) — surface syntax:
- [`antlr/`](pure/specification/grammar/antlr/) — top-level `.g4` files (`TopLexer.g4`, `TopParser.g4`) and the M3 grammar (`m3/M3Lexer.g4`, `m3/M3Parser.g4`).
- [`mapping/`](pure/specification/grammar/mapping/) — DSL rules that map grammar productions back to metamodel classes.
- [`textMate/syntaxes/`](pure/specification/grammar/textMate/syntaxes/) — editor highlighting grammar.
- [`tests/`](pure/specification/grammar/tests/) — parser fixtures organized per construct (`class/`, `function/`, `association/`, `enumeration/`, `relation/`, `valueSpecification/`, …).

**Compiler** ([`compiler/`](pure/specification/compiler/)) — lowering from AST to resolved metamodel:
- [`compiler.md`](pure/specification/compiler/compiler.md) — the normative three-pass model (skeleton → structural resolution → expression resolution + validation) and reverse-reference-index semantics.
- [`type-and-multiplicity-parameters.md`](pure/specification/compiler/type-and-multiplicity-parameters.md) — who chooses a type or multiplicity parameter, what fits it, and the marks of class parameters, with examples.
- [`tests/`](pure/specification/compiler/tests/definition/) — parameterized `###CompiledGraph` and `###Error` fixtures, mirrored per construct.
- [`compiler-pure/`](pure/specification/compiler/code/compiler-pure/) — **the slice of the compiler written in Pure itself**. Its own `compiler/`, `printer/`, `test/` trees; this is what makes Legend Pure Next self-describing.

**Runtime** ([`runtime/`](pure/specification/runtime/)) — the executable surface area:
- [`functions/`](pure/specification/runtime/functions/) — the `platform::pure::functions::*` standard library, grouped by domain: [`collection/`](pure/specification/runtime/functions/collection/), [`string/`](pure/specification/runtime/functions/string/), [`relation/`](pure/specification/runtime/functions/relation/), [`date/`](pure/specification/runtime/functions/date/), [`math/`](pure/specification/runtime/functions/math/), [`boolean/`](pure/specification/runtime/functions/boolean/), [`lang/`](pure/specification/runtime/functions/lang/), [`meta/`](pure/specification/runtime/functions/meta/), [`io/`](pure/specification/runtime/functions/io/), [`asserts/`](pure/specification/runtime/functions/asserts/).
- [`featureTests/`](pure/specification/runtime/featureTests/) — backend-agnostic tests for cross-cutting features (dispatch, open variables, pointer access, …).
- [`test/`](pure/specification/runtime/test/) — the PCT (Pure Compatibility Test) harness shared across backends.
- [`printer/`](pure/specification/runtime/printer/) — compiled-form and protocol-form printers.

---

### Modules — [`pure/modules/`](pure/modules/)

Pure code that ships with the platform. Two siblings, each fanning out per backend:

```
pure/modules/
├── language/      →  Native function bodies for the stdlib, per backend
│   ├── java/
│   └── javascript/
└── translation/   →  Pure-source → target-language translators
    ├── shared/      backend-agnostic helpers
    ├── java/
    └── javascript/
```

**Language** ([`language/`](pure/modules/language/)) — backs the stdlib declared under `pure/specification/runtime/functions/` with executable implementations. Each backend directory has the same shape:
- [`language/java/code/`](pure/modules/language/java/code/) and [`language/javascript/code/`](pure/modules/language/javascript/code/) — `native.pure` (maps each Pure native to its target-language implementation), plus `factories/`, `metamodel/`, `serialization/` for backend-specific scaffolding. JavaScript also ships a small smoke `demo.pure`.

**Translation** ([`translation/`](pure/modules/translation/)) — translators that lower a Pure program into idiomatic target-language source. Each translator has the same skeleton (`translation.pure` entry point, `runtime.pure` helpers, `gallery.pure` driver, `tests/`):
- [`translation/shared/code/`](pure/modules/translation/shared/code/) — backend-agnostic infrastructure: `canonical.pure`, `decompile.pure`, `dependencies.pure`, `gallery_shell.pure` (the HTML harness both galleries instantiate).
- [`translation/javascript/code/`](pure/modules/translation/javascript/code/) — Pure → JavaScript, paired with `platforms/javascript/`. Adds `translatePackageToJs.pure` (PDB-to-TS bulk translation) and ships a `runtime-lib.js` to consumers.
- [`translation/java/code/`](pure/modules/translation/java/code/) — Pure → Java. The translator exists today and powers the Java gallery; **the matching platform is in flight** (see [Platforms](#platforms--platforms) below).

---

### Bootstrap — [`bootstrap/`](bootstrap/)

The Java-direct backend. This is where new language features land first; the Truffle and (soon) Java-generated platforms are built on top.

```
bootstrap/
└── legend-pure-next-bootstrap/     →  Java modules, each a Bazel package
    ├── …-bootstrap-core/             Library core, four siblings:
    │   ├── …-parser/                   ANTLR4 → AST
    │   ├── …-compiler/                 .pure → .pdb (the 3-pass model)
    │   ├── …-execution/                Tree-walking interpreter
    │   └── …-generators/               Codegen: RDF → Java + FlatBuffers
    ├── …-bootstrap-cli/              Command-line driver
    └── …-bootstrap-ide/              Web IDE: Monaco editor + LSP
                                      (ports 9090/9091)
```

---

### Platforms — [`platforms/`](platforms/)

Execution targets that reuse the bootstrap front-end. Each ships a **gallery** rendering every PCT test in `platform::pure::functions` side-by-side as Pure source vs. the translated target — a live coverage snapshot per backend. [Browse all galleries →](https://finos.github.io/legend-pure-next/)

<pre>
platforms/
├── truffle/      →  GraalVM Truffle backend (optimized execution)
│   └─ Gallery: <a href="https://finos.github.io/legend-pure-next/truffle.html">Live ↗</a>
├── javascript/   →  JavaScript runtime (browser / Node)
│   └─ Gallery: <a href="https://finos.github.io/legend-pure-next/javascript.html">Live ↗</a>
└── java/         →  Generated-Java backend (to come)
    └─ Gallery: <a href="https://finos.github.io/legend-pure-next/java.html">Live ↗</a>
</pre>

**Truffle** ([`truffle/`](platforms/truffle/)) — partial-evaluating execution + native-image build for fast one-shot runs. Internally: `legend-pure-next-platform-truffle-pure/` (interpreter, PDB loading, natives) and `legend-pure-next-platform-truffle-interfaces/` (`-cli`: the `pure-truffle` fat jar and native image; `-ide`).

**JavaScript** ([`javascript/`](platforms/javascript/)) — Pure models + queries run in the browser or Node. Paired with [`pure/modules/translation/javascript/`](pure/modules/translation/javascript/).

**Java** ([`java/`](platforms/java/)) _(to come)_ — AOT translation from Pure to idiomatic Java source. The translator already lives at [`pure/modules/translation/java/`](pure/modules/translation/java/); the platform will wrap it into a first-class build/run target.

## Getting started

### Prerequisites

- [Bazelisk](https://github.com/bazelbuild/bazelisk), installed as `bazel` (`brew install bazelisk`): it runs the
  Bazel version `.bazelversion` pins. Bazel downloads everything else, pinned: GraalVM 25 (the JDK and
  `native-image`), Node and the npm packages, flatc, and the Maven artefacts.
- For the native image, a C toolchain (the Xcode Command Line Tools on macOS).

### Build & test

```sh
bazel build //...          # build everything
bazel test //...           # the required tier: every test a pull request runs
bazel test $(bazel query 'attr(tags, "[\[ ]bootstrap[,\]]", //...)')   # the bootstrap tier (interpreted, slow)
bazel test $(bazel query 'attr(tags, "[\[ ]selfhost[,\]]", //...)')    # the self-host checks
bazel run //platforms/javascript:serve       # the browser IDE, on http://localhost:8000
bazel run //:update_fbs_ids__m3              # write back a field-ID registry (also __island, __diagram, __relational, __tds)
bazel run //:update_pdb_goldens__compiler    # write back PDB goldens (also __island, __diagram, __relational, __tds)
```

The two manual tiers are left out of `//...`; CI runs all three on every run. Each suite writes a JSON report
among its test outputs; `bazel run //:dashboard` gathers the last run's under `test-results/` and renders them into
one self-contained page you can open from disk, `test-results/dashboard.html` (a test with no case of its own, such
as a PDB comparison, is a check of one case; a module with no suite is 0/0). CI publishes the same page for `main`: [Test dashboard ↗](https://finos.github.io/legend-pure-next/dashboard.html), alongside the [translation galleries](https://finos.github.io/legend-pure-next/).

What the legacy layer needs the upstream legend-pure and legend-engine sources for is not part of `//...`: run
`bazel run //pure/legacy:<command>`, the commands being `legend_sources_fetch`, `bridge_generate`, `legend_modules_load`,
`test_legend_modules` and `test_legacy_pure_on_legend_pure`
([tools/legacy.sh](pure/legacy/tools/legacy.sh)). The loader has `bazel run //pure/legacy/loader:rewrite_generate`.

## Usage example

Every platform carries the same embedding example. Each is a program rather than a test — it is read as
often as it is run — and `bazel test //...` runs it, so an example that stops working cannot go unnoticed.

| Platform | Example | Run it |
| --- | --- | --- |
| JavaScript | [`usage-example.js`](platforms/javascript/src/interfaces/usage-example/usage-example.js) | `bazel run //platforms/javascript:usage-example_script` |
| Java | [`UsageExample.java`](platforms/java/legend-pure-next-platform-java/legend-pure-next-platform-java-interfaces/legend-pure-next-platform-java-usage-example/src/main/java/org/finos/legend/pure/platform/java/example/UsageExample.java) | `bazel run //platforms/java/legend-pure-next-platform-java/legend-pure-next-platform-java-interfaces/legend-pure-next-platform-java-usage-example:usage-example` |
| Truffle | [`UsageExample.java`](platforms/truffle/legend-pure-next-platform-truffle/legend-pure-next-platform-truffle-interfaces/legend-pure-next-platform-truffle-usage-example/src/main/java/org/finos/legend/pure/truffle/example/UsageExample.java) | `bazel run //platforms/truffle/legend-pure-next-platform-truffle/legend-pure-next-platform-truffle-interfaces/legend-pure-next-platform-truffle-usage-example:usage-example` |

All three do the same four things: name the languages the host wants, put Pure source held in a string
into a module of their own, compile it, and call a function it defines. The source is one file in two
languages — a `###Pure` section defining a class and a function, and a `###Diagram` section from the
[diagram extension](pure/extensions/diagram/) — so each example also reads the compiled diagram back out
of the graph, where it sits as an element beside the class its view points at.

What the examples deliberately do **not** contain is a list of modules. Every language declares what it
needs in its own manifest — [`language_pure.json`](pure/specification/language_pure.json),
[`language_diagram.json`](pure/extensions/diagram/language_diagram.json) — and the runtime registers those
along with whatever the platform itself brings to make Pure executable. An embedder names languages, not
modules.

## Roadmap

> TODO: link to the public roadmap / milestones once published.

## Contributing

For questions, bugs, or feature requests please open an [issue](https://github.com/finos/legend-pure-next/issues).
For anything else please send an email to {project mailing list}. <!-- TODO: replace with the actual address -->

To submit a contribution:
1. Fork it (<https://github.com/finos/legend-pure-next/fork>)
2. Create your feature branch (`git checkout -b feature/fooBar`)
3. Read our [contribution guidelines](.github/CONTRIBUTING.md) and [Community Code of Conduct](https://www.finos.org/code-of-conduct)
4. Commit your changes (`git commit -am 'Add some fooBar'`)
5. Push to the branch (`git push origin feature/fooBar`)
6. Open a pull request

_NOTE:_ Commits and pull requests to FINOS repositories will only be accepted from those contributors with an active, executed Individual Contributor License Agreement (ICLA) with FINOS OR who are covered under an existing and active Corporate Contribution License Agreement (CCLA) executed with FINOS. Commits from individuals not covered under an ICLA or CCLA will be flagged and blocked by the FINOS Clabot tool (or [EasyCLA](https://community.finos.org/docs/governance/Software-Projects/easycla)). Please note that some CCLAs require individuals/employees to be explicitly named on the CCLA.

*Need an ICLA? Unsure if you are covered under an existing CCLA? Email [help@finos.org](mailto:help@finos.org).*

## License

Copyright 2026 FINOS

Distributed under the [Apache License, Version 2.0](http://www.apache.org/licenses/LICENSE-2.0).

SPDX-License-Identifier: [Apache-2.0](https://spdx.org/licenses/Apache-2.0)
