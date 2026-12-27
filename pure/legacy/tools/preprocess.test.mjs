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

// The legacy grammar preprocessor: legacy-only syntax rewritten into next's.

import test from 'node:test';
import assert from 'node:assert/strict';
import { preprocess } from './preprocess.mjs';

const DOC = 'meta::pure::profiles::doc.doc';

test('a documentation literal before a function is its doc tag', () =>
{
   assert.equal(
      preprocess("'''\nHashes text.\n'''\nfunction a::hash(t: String[1]): String[1]\n{\n  $t\n}\n"),
      `\n\n\nfunction {${DOC} = 'Hashes text.'} a::hash(t: String[1]): String[1]\n{\n  $t\n}\n`);
});

test('it joins the tagged values an element already has, after its stereotypes', () =>
{
   assert.equal(
      preprocess("'''Doc.'''\nClass <<a::p.s>> {a::p.t = 'x'} a::C\n{\n}\n"),
      `\nClass <<a::p.s>> {a::p.t = 'x', ${DOC} = 'Doc.'} a::C\n{\n}\n`);
   assert.equal(
      preprocess("'''Doc.'''\nnative function <<a::p.s>> a::f(): String[1];\n"),
      `\nnative function <<a::p.s>> {${DOC} = 'Doc.'} a::f(): String[1];\n`);
});

test('it documents every kind of element', () =>
{
   for (const kind of ['Class', 'Enum', 'Profile', 'Association', 'Measure', 'Primitive'])
   {
      assert.equal(preprocess(`'''D'''\n${kind} a::X\n{\n}\n`), `\n${kind} {${DOC} = 'D'} a::X\n{\n}\n`);
   }
});

test('its text is dedented, and escaped as a string', () =>
{
   assert.equal(
      preprocess("'''\n    First line.\n\n      Indented, it's \\\\ kept.\n'''\nfunction a::f(): String[1]\n{\n  'x'\n}\n"),
      `\n\n\n\n\nfunction {${DOC} = 'First line.\\n\\n  Indented, it\\'s \\\\\\\\ kept.'} a::f(): String[1]\n{\n  'x'\n}\n`);
});

test('a triple-quoted string in code is a string, left as it is', () =>
{
   const source = "function a::f(): String[1]\n{\n  '''\n  text\n  '''\n}\n";
   assert.equal(preprocess(source), source);
});

test("''' inside a string or a comment is left as it is", () =>
{
   const source = "// '''not a doc'''\n/* '''nor this''' */\nfunction a::f(): String[1]\n{\n  'a \\' ''' b'\n}\n";
   assert.equal(preprocess(source), source);
});

test('only ###Pure sections are rewritten', () =>
{
   const other = "###Diagram\nDiagram a::D\n(\n  '''not a doc'''\n)\n";
   assert.equal(preprocess("'''D'''\nfunction a::f(): String[1]\n{\n  'x'\n}\n" + other),
      `\nfunction {${DOC} = 'D'} a::f(): String[1]\n{\n  'x'\n}\n` + other);
});

test('a documentation literal in a file with CRLF line endings reads as with LF', () =>
{
   assert.equal(
      preprocess("'''\r\nFirst.\r\n\r\nSecond.\r\n'''\r\nfunction a::f(): String[1]\r\n{\r\n  'x'\r\n}\r\n"),
      `\n\n\n\n\nfunction {${DOC} = 'First.\\n\\nSecond.'} a::f(): String[1]\r\n{\r\n  'x'\r\n}\r\n`);
});

test('a ###Mapping section, which next has no language for, is set aside with a note, the ###Pure ones around it kept', () =>
{
   const pure = "function a::f(): String[1]\n{\n  'x'\n}\n";
   assert.equal(preprocess(pure + "###Mapping\nMapping a::M\n(\n  a::C: Pure { name: 'x' }\n)\n###Pure\n" + pure),
      pure + '###Pure\n// legacy ###Mapping section set aside: next has no mapping language\n\n\n\n###Pure\n' + pure);
});

test('a negated comparison is given the parentheses legacy means', () =>
{
   const f = (body) => `function a::f(p: a::P[1]): Boolean[1]\n{\n  ${body}\n}\n`;
   assert.equal(preprocess(f("!$p.package.name == 'Root' && $p.ok")), f("!($p.package.name == 'Root') && $p.ok"));
   assert.equal(preprocess(f('! $p.rawType->toOne() != a::T')), f('!( $p.rawType->toOne() != a::T)'));
   assert.equal(preprocess(f('if(!$p.size == $p.other + 1, |true, |false)')), f('if(!($p.size == $p.other + 1), |true, |false)'));
});

test('a negation that is not of a comparison, and !=, are left as they are', () =>
{
   const source = "function a::f(p: a::P[1]): Boolean[1]\n{\n  !$p.name->isEmpty() && !($p.a == $p.b) && $p.a != $p.b && !$p.ok\n}\n";
   assert.equal(preprocess(source), source);
});

test('a measure, which next has no units for, is set aside with a note', () =>
{
   assert.equal(preprocess("Class a::C\n{\n}\n\nMeasure a::RomanLength\n{\n   *Pes: x -> $x;\n   Cubitum: x -> $x * 1.5;\n}\n\nfunction a::f(): String[1]\n{\n  '}'\n}\n"),
      "Class a::C\n{\n}\n\n// legacy Measure a::RomanLength set aside: next has no units\n\n\n\n\n\nfunction a::f(): String[1]\n{\n  '}'\n}\n");
});

test("a TDS literal's quoted cells are next's: '…' (\\ escaping) becomes \"…\" (\"\" escaping)", () =>
{
   assert.equal(
      preprocess("function a::f(): Any[1]\n{\n  #TDS\n    id, 'my col'\n    1, '[1,2,3]'\n    2, 'it\\'s \"x\"'\n    3, plain\n  #\n}\n"),
      "function a::f(): Any[1]\n{\n  #TDS\n    id, 'my col'\n    1, \"[1,2,3]\"\n    2, \"it's \"\"x\"\"\"\n    3, plain\n  #\n}\n");
});

test("a TDS literal's cells are not read as strings, nor its # as the end when quoted", () =>
{
   assert.equal(
      preprocess("function a::f(): Any[1]\n{\n  #TDS\n    t\n    it's\n    '#1'\n  #->size()\n}\n"),
      "function a::f(): Any[1]\n{\n  #TDS\n    t\n    it's\n    \"#1\"\n  #->size()\n}\n");
});

test('an element stays on its line, whatever is rewritten above it', () =>
{
   const source = "'''\nDoc.\n\nMore.\n'''\nMeasure a::M\n{\n  *A: x -> $x;\n}\n\n'''Doc.'''\n\nfunction\n  <<a::p.s>>\n  a::f(): String[1]\n{\n  'x'\n}\n###Mapping\nMapping a::m\n(\n)\n###Pure\nClass a::C\n{\n}\n";
   const lineOf = (text, element) => text.slice(0, text.indexOf(element)).split('\n').length;
   const rewritten = preprocess(source);
   ['a::f()', 'Class a::C'].forEach((element) => assert.equal(lineOf(rewritten, element), lineOf(source, element)));
});
