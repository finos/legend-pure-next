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

lexer grammar GraphLexer;

SUB_TYPE    : 'subType';
BOOLEAN     : 'true' | 'false';
LATEST_DATE : '%latest';
DATE        : '%' '-'? [0-9]+ ([-:.T] [0-9]+)* ([+-] [0-9]+)?;
NUMBER      : ([0-9]+ ('.' [0-9]+)? | '.' [0-9]+) ([eE] [+-]? [0-9]+)? [dDfF]?;
STRING      : '\'' ('\\' . | ~['\r\n\\])* '\'';

PATH_SEPARATOR : '::';
COLON          : ':';
COMMA          : ',';
DOT            : '.';
DOLLAR         : '$';
PLUS           : '+';
ARROW          : '->';
MINUS          : '-';
AT             : '@';
PAREN_OPEN     : '(';
PAREN_CLOSE    : ')';
BRACKET_OPEN   : '[';
BRACKET_CLOSE  : ']';
BRACE_OPEN     : '{';
BRACE_CLOSE    : '}';

VALID_STRING : [A-Za-z0-9_] [A-Za-z0-9_$]*;

LINE_COMMENT  : '//' ~[\r\n]* -> skip;
BLOCK_COMMENT : '/*' .*? '*/' -> skip;
WS            : [ \t\r\n]+ -> skip;

INVALID : .;
