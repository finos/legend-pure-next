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

parser grammar MappingParser;

options
{
    tokenVocab = MappingLexer;
}

// legend-engine's MappingParserGrammar, and its grammars of enumeration mappings and of the kind `Pure`. The hosts know one
// entry rule: it reads a section, or a block behind its marker (MappingLexer.g4).
section
    : mapping* EOF
    | PURE_BLOCK pureBlock EOF
    | ENUMERATION_BLOCK enumerationBlock EOF
    | OPERATION_BLOCK operationBlock EOF
    | XSTORE_BLOCK xstoreBlock EOF
    ;

mapping
    : MAPPING qualifiedName PAREN_OPEN include* mappingElement* mappingTests* PAREN_CLOSE
    ;

// `include mapping x::m`: the type is read to refuse any other.
include
    : INCLUDE includeType? qualifiedName (BRACKET_OPEN (substitution (COMMA substitution)*)? BRACKET_CLOSE)?
    ;

includeType
    : VALID_STRING
    ;

substitution
    : qualifiedName ARROW qualifiedName
    ;

mappingElement
    : enumerationElement
    | element
    ;

element
    : STAR? qualifiedName elementId? elementExtends? COLON kindName block
    ;

elementId
    : BRACKET_OPEN identifier BRACKET_CLOSE
    ;

elementExtends
    : EXTENDS BRACKET_OPEN identifier BRACKET_CLOSE
    ;

kindName
    : VALID_STRING
    ;

enumerationElement
    : qualifiedName COLON ENUMERATION_MAPPING identifier? block
    ;

block
    : BLOCK_OPEN blockText BLOCK_CLOSE
    ;

blockText
    : (BLOCK_TEXT | BLOCK_INNER_OPEN blockText BLOCK_CLOSE)*
    ;

// Read to be refused where they are.
mappingTests
    : (MAPPING_TESTS | TEST_SUITES COLON) BRACKET_OPEN testToken* BRACKET_CLOSE
    ;

testToken
    : ~(BRACKET_OPEN | BRACKET_CLOSE)
    | BRACKET_OPEN testToken* BRACKET_CLOSE
    ;

// A keyword is a name wherever a name is expected.
identifier
    : VALID_STRING
    | STRING
    | MAPPING | INCLUDE | EXTENDS | ENUMERATION_MAPPING | MAPPING_TESTS | TEST_SUITES
    ;

qualifiedName
    : identifier (PATH_SEPARATOR identifier)*
    ;

// ---- Enumeration mappings ----

enumerationBlock
    : (enumerationValue (COMMA enumerationValue)*)?
    ;

enumerationValue
    : identifier COLON (enumerationSource | BRACKET_OPEN enumerationSource (COMMA enumerationSource)* BRACKET_CLOSE)
    ;

enumerationSource
    : STRING
    | INTEGER
    | qualifiedName DOT identifier
    ;

// ---- The kind `Pure` ----

pureBlock
    : (pureSource | pureFilter)* (pureProperty (COMMA pureProperty)*)?
    ;

pureSource
    : SRC_CMD qualifiedName
    ;

pureFilter
    : FILTER_CMD expression
    ;

pureProperty
    : (PLUS identifier COLON localType | identifier propertyIds?) STAR? COLON enumerationReference? expression
    ;

propertyIds
    : BRACKET_OPEN identifier (COMMA identifier)? BRACKET_CLOSE
    ;

localType
    : localTypeToken+ BRACKET_OPEN nestedToken* BRACKET_CLOSE
    ;

localTypeToken
    : VALID_STRING | STRING | PATH_SEPARATOR | SYMBOL | COMMA
    ;

enumerationReference
    : ENUMERATION_MAPPING identifier COLON
    ;

// ---- The kind `Operation` ----

// `union(a, b)`, or `merge([a, b], {x: my::A[1], y: my::B[1] | …})`. The compiler knows the names, and what each takes.
operationBlock
    : identifier PAREN_OPEN (operationIds | BRACKET_OPEN operationIds BRACKET_CLOSE COMMA expression)? PAREN_CLOSE
    ;

operationIds
    : identifier (COMMA identifier)*
    ;

// ---- The kind `XStore` ----

xstoreBlock
    : (xstoreProperty (COMMA xstoreProperty)*)?
    ;

xstoreProperty
    : identifier propertyIds? COLON expression
    ;

// ---- Expressions ----

// An expression is read here only to know where it ends: at a comma, or where a property begins, outside any bracket. The parser
// of Pure reads its text.
expression
    : expressionToken+
    ;

expressionToken
    : VALID_STRING | STRING | PATH_SEPARATOR | STAR | PLUS | COLUMN | DATE | SYMBOL | ENUMERATION_MAPPING
    | PAREN_OPEN nestedToken* PAREN_CLOSE
    | BRACKET_OPEN nestedToken* BRACKET_CLOSE
    | BRACE_OPEN nestedToken* BRACE_CLOSE
    ;

nestedToken
    : expressionToken
    | COLON | COMMA | SEMICOLON | SRC_CMD | FILTER_CMD
    ;
