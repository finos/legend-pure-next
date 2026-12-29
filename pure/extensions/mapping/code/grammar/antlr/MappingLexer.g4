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

lexer grammar MappingLexer;

// ==========================================================================
// The `###Mapping` section, and what is between the braces of an enumeration mapping and of the kinds this extension has.
//
// In a section, a block is a text: the braces inside it are paired, those in a string or in a comment aside (mode BLOCK). What
// reads that text puts a marker before it, `###Pure`, which no section can hold: there, it starts another section.
// ==========================================================================

PURE_BLOCK        : '###Pure' -> pushMode(PURE);
ENUMERATION_BLOCK : '###EnumerationMapping' -> pushMode(ENUMERATION);
OPERATION_BLOCK   : '###Operation' -> pushMode(PURE);
XSTORE_BLOCK      : '###XStore' -> pushMode(PURE);

MAPPING             : 'Mapping';
INCLUDE             : 'include';
EXTENDS             : 'extends';
ENUMERATION_MAPPING : 'EnumerationMapping';
MAPPING_TESTS       : 'MappingTests';
TEST_SUITES         : 'testSuites';

STRING : '\'' ('\\' . | ~['\r\n\\])* '\'';

PATH_SEPARATOR : '::';
COLON          : ':';
COMMA          : ',';
STAR           : '*';
ARROW          : '->';
PAREN_OPEN     : '(';
PAREN_CLOSE    : ')';
BRACKET_OPEN   : '[';
BRACKET_CLOSE  : ']';
BLOCK_OPEN     : '{' -> pushMode(BLOCK);

VALID_STRING : [A-Za-z0-9_] [A-Za-z0-9_$]*;

LINE_COMMENT  : '//' ~[\r\n]* -> skip;
BLOCK_COMMENT : '/*' .*? '*/' -> skip;
WS            : [ \t\r\n]+ -> skip;

// Anything else is a token no rule takes: a parse error where it is.
INVALID : .;

// ---- The text of a block, comments and spaces included ----

mode BLOCK;

BLOCK_INNER_OPEN : '{' -> pushMode(BLOCK);
BLOCK_CLOSE      : '}' -> popMode;
BLOCK_TEXT
    : '\'' ('\\' . | ~['\r\n\\])* '\''
    | '"' ('\\' . | ~["\r\n\\])* '"'
    | '//' ~[\r\n]*
    | '/*' .*? '*/'
    | ~[{}'"/]+
    | ['"/]
    ;

// ---- An enumeration mapping ----

mode ENUMERATION;

INTEGER : [+-]? [0-9]+;
DOT     : '.';

ENUMERATION_STRING         : '\'' ('\\' . | ~['\r\n\\])* '\'' -> type(STRING);
ENUMERATION_PATH_SEPARATOR : '::' -> type(PATH_SEPARATOR);
ENUMERATION_COLON          : ':' -> type(COLON);
ENUMERATION_COMMA          : ',' -> type(COMMA);
ENUMERATION_BRACKET_OPEN   : '[' -> type(BRACKET_OPEN);
ENUMERATION_BRACKET_CLOSE  : ']' -> type(BRACKET_CLOSE);
ENUMERATION_VALID_STRING   : [A-Za-z0-9_] [A-Za-z0-9_$]* -> type(VALID_STRING);

ENUMERATION_LINE_COMMENT  : '//' ~[\r\n]* -> skip;
ENUMERATION_BLOCK_COMMENT : '/*' .*? '*/' -> skip;
ENUMERATION_WS            : [ \t\r\n]+ -> skip;
ENUMERATION_INVALID       : . -> type(INVALID);

// ---- What the kinds which hold Pure read: `Pure`, `Operation`, `XStore` ----

mode PURE;

SRC_CMD    : '~src';
FILTER_CMD : '~filter';
// `~srcCode` is a column of an expression.
COLUMN     : '~' [A-Za-z0-9_]+;
PLUS       : '+';
BRACE_OPEN  : '{';
BRACE_CLOSE : '}';

PURE_ENUMERATION_MAPPING : 'EnumerationMapping' -> type(ENUMERATION_MAPPING);
PURE_STRING         : '\'' ('\\' . | ~['\r\n\\])* '\'' -> type(STRING);
PURE_PATH_SEPARATOR : '::' -> type(PATH_SEPARATOR);
PURE_COLON          : ':' -> type(COLON);
PURE_COMMA          : ',' -> type(COMMA);
PURE_STAR           : '*' -> type(STAR);
PURE_PAREN_OPEN     : '(' -> type(PAREN_OPEN);
PURE_PAREN_CLOSE    : ')' -> type(PAREN_CLOSE);
PURE_BRACKET_OPEN   : '[' -> type(BRACKET_OPEN);
PURE_BRACKET_CLOSE  : ']' -> type(BRACKET_CLOSE);
PURE_VALID_STRING   : [A-Za-z0-9_] [A-Za-z0-9_$]* -> type(VALID_STRING);

// The colons of a time do not begin a property.
DATE : '%' '-'? [0-9]+ ([-:.T] [0-9]+)* ([+-] [0-9]+)?;

PURE_LINE_COMMENT  : '//' ~[\r\n]* -> skip;
PURE_BLOCK_COMMENT : '/*' .*? '*/' -> skip;
PURE_WS            : [ \t\r\n]+ -> skip;

SEMICOLON : ';';
// What only an expression has: `$`, `|`, `=`, …
SYMBOL    : .;
