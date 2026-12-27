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

lexer grammar RelationalLexer;

// ==========================================================================
// The `###Relational` section, as legend-engine's RelationalLexerGrammar reads a Database.
//
// Token order matters: a keyword before VALID_STRING, and INTEGER before VALID_STRING, which may
// start with a digit. Every keyword is also a name (RelationalParser: unquotedIdentifier).
// ==========================================================================

// What the extension puts before the text of the block of a mapping.
MAPPING_BLOCK : '###Mapping\n';

DATABASE          : 'Database';
INCLUDE           : 'include';
SCHEMA            : 'Schema';
TABLE             : 'Table';
VIEW              : 'View';
TABULAR_FUNCTION  : 'TabularFunction';
FILTER            : 'Filter';
MULTIGRAIN_FILTER : 'MultiGrainFilter';
JOIN              : 'Join';

FILTER_CMD   : '~filter';
DISTINCT_CMD : '~distinct';
GROUP_BY_CMD : '~groupBy';

PRIMARY_KEY_CMD     : '~primaryKey';
MAIN_TABLE_CMD      : '~mainTable';
SCOPE               : 'scope';
ENUMERATION_MAPPING : 'EnumerationMapping';
ASSOCIATION_MAPPING : 'AssociationMapping';
OTHERWISE           : 'Otherwise';
INLINE              : 'Inline';
BINDING             : 'Binding';

TARGET      : '{target}';
PRIMARY_KEY : 'PRIMARY KEY';
NOT_NULL    : 'NOT NULL';
IS_NULL     : 'is null';
IS_NOT_NULL : 'is not null';
AND         : 'and';
OR          : 'or';

MILESTONING              : 'milestoning';
BUSINESS                 : 'business';
BUS_FROM                 : 'BUS_FROM';
BUS_THRU                 : 'BUS_THRU';
THRU_IS_INCLUSIVE        : 'THRU_IS_INCLUSIVE';
BUS_SNAPSHOT_DATE        : 'BUS_SNAPSHOT_DATE';
PROCESSING               : 'processing';
PROCESSING_IN            : 'PROCESSING_IN';
PROCESSING_OUT           : 'PROCESSING_OUT';
OUT_IS_INCLUSIVE         : 'OUT_IS_INCLUSIVE';
INFINITY_DATE            : 'INFINITY_DATE';
PROCESSING_SNAPSHOT_DATE : 'PROCESSING_SNAPSHOT_DATE';

BOOLEAN : 'true' | 'false';
DATE    : '%' '-'? [0-9]+ ('-' [0-9]+ ('-' [0-9]+ ('T' [0-9]+ (':' [0-9]+ (':' [0-9]+ ('.' [0-9]+)?)?)? ([+-] [0-9] [0-9] [0-9] [0-9])?)?)?)?;
FLOAT   : [+-]? [0-9]* '.' [0-9]+ ([eE] [+-]? [0-9]+)? [fF]?;
INTEGER : [+-]? [0-9]+;

// 'a string', and "a name keeping its quotes".
STRING        : '\'' ('\\' . | ~['\r\n\\])* '\'';
QUOTED_STRING : '"' ('\\' . | ~["\r\n\\])* '"';

PATH_SEPARATOR   : '::';
COMMA            : ',';
COLON            : ':';
DOT_DOT          : '..';
DOT              : '.';
STAR             : '*';
PLUS             : '+';
PIPE             : '|';
AT               : '@';
EQUAL            : '=';
TEST_NOT_EQUAL   : '!=';
NOT_EQUAL        : '<>';
LESS_OR_EQUAL    : '<=';
GREATER_OR_EQUAL : '>=';
LESS_THAN        : '<';
GREATER_THAN     : '>';
BRACE_OPEN       : '{';
BRACE_CLOSE      : '}';
BRACKET_OPEN     : '[';
BRACKET_CLOSE    : ']';
PAREN_OPEN       : '(';
PAREN_CLOSE      : ')';

VALID_STRING : [A-Za-z0-9_] [A-Za-z0-9_$]*;

LINE_COMMENT  : '//' ~[\r\n]* -> skip;
BLOCK_COMMENT : '/*' .*? '*/' -> skip;
WS            : [ \t\r\n]+ -> skip;

// Anything else is a token no rule takes: a parse error where it is.
INVALID : .;
