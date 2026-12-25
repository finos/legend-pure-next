# Parser-mappings module

Source of truth for the M3 parser visitor mappings, expressed as Pure data.
Replaced the bespoke `pure-language-mappings.dsl` text DSL; the .dsl source
and its Java codegen have been retired.

Two consumers today:
- **Bootstrap (`PureLanguageProtocolBuilder.java`)** — a hand-maintained
  reference parser, written in Java, kept in lockstep with `mappings.pure`:
  it parses these mappings themselves. Will become a generated artifact once
  the Java platform's Pure→Java codegen lands.
- **Truffle (`TrufflePureParser`)** — interprets `mappings.pure` directly at
  runtime via `parser-mappings.pdb`. Graal JITs the hot paths.

## Layout

```
mappings-pure/
├── module.json                          ─ packagePattern + deps (core)
├── mappings_ir.pure                     ─ Rule + Alt (only IR; bodies are Pure lambdas)
├── mappings.pure                        ─ allRules() aggregator
├── interpreter/
│   ├── antlr.pure                       ─ AntlrContext + 13 native bridges (declarations)
│   └── dispatch.pure                    ─ parseElements + dispatchRule (~10 lines)
├── mapping_shared.pure                  ─ buildSourceInfo, simpleNameOf, packagePtrOf, stripQuotes,
│                                          stereotype + taggedValue application helpers
├── mapping_type.pure                    ─ buildGenericType (qualifiedName + RelationType + FunctionType
│                                          forms), buildMultiplicity, parseMultiplicityArgument,
│                                          buildClassGeneralization, buildTypeParameter[WithVariance],
│                                          buildMultParamDef, buildColumnType, buildFunctionTypePureType
├── mapping_property.pure                ─ buildProperty (+ defaultValue lambda), buildQualifiedProperty
│                                          (+ body parsing), collect[Qualified]Properties
├── mapping_constraint.pure              ─ buildConstraint (simple + complex)
├── mapping_value_spec.pure              ─ value-spec corpus: precedence ladder, literals,
│                                          variable + property/arrow chain, signed/not,
│                                          lambda, instanceReference (all variants),
│                                          expressionInstance (new + copy + copy_expr),
│                                          AT typeref, DSL, slice, parentReference step-chain,
│                                          codeBlock + let, expressionsArray, operator dispatch
│                                          (+/-/*///<<==/!= with binary-op source spans)
├── mapping_enumeration.pure             ─ enumDefinition + buildEnumValue
├── mapping_profile.pure                 ─ profile + buildProfile{Stereotype,Tag}
├── mapping_class.pure                   ─ classDefinition (+ typeParameters, multParams, constraints)
├── mapping_association.pure             ─ association
├── mapping_primitive.pure               ─ primitiveDefinition (+ typeVariableParameters, constraints)
└── mapping_function.pure                ─ functionDefinition + nativeFunction (+ functionId mangling,
                                           pre/post constraints split by $return)
```

## Build

```
bazel build //pure/specification:parser_mappings_compile
```

Compiles to `parser-mappings.pdb` (~120 elements, ~400 KB), which `//:shared` publishes as
`shared/parser-mappings.pdb`.

## Validation

Every fixture of `pure/specification/grammar/tests` has the `protocol.json` it
parses to, or the `error.txt` it fails with. The Java reference parser is
checked against them from JUnit (`PureToJsonRoundtripTest`, `GrammarErrorTest`),
and the Pure parser on every host by the grammar suite, on the bootstrap with
`pure-interpreted`:

```
bazel test //bootstrap/test/java/specification:test_grammar
```

## Editing workflow

1. Edit any `mapping_*.pure` file.
2. Run the validator (above): Bazel recompiles `parser-mappings.pdb` first.
3. If a fixture diverges, compare the JSON it parses to with its `protocol.json`
   — usually a missing dispatch, a slot name typo, or a
   source-info offset.
4. Commit the `mappings-pure/**.pure` sources: the PDB is a build output.

## Native bridge

The ANTLR-side natives live in
`bootstrap/.../legend-pure-next-bootstrap-execution/src/main/java/.../natives/meta/antlr/AntlrNatives.java`.
It implements `NativesExtension` and registers ~13 natives (`getText`,
`grammarRuleName`, `getTopLevelChildren`, `getChild[ren]`, `getTokenText[s]`,
`hasChild`, `hasToken`, `getStart/StopLine/Column`, `getChildTextAt`) that
reflectively invoke ANTLR context accessors. Passed explicitly to
`PureRuntime.builder().withNativeExtensions(...)` — no SPI/META-INF.
