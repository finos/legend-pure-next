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

parser grammar GraphParser;

options
{
    tokenVocab = GraphLexer;
}

graph
    : BRACE_OPEN qualifiedName properties BRACE_CLOSE EOF
    ;

properties
    : BRACE_OPEN (property (COMMA property)*)? BRACE_CLOSE
    ;

property
    : alias? propertyName parameters? subType? properties?
    ;

alias
    : STRING COLON
    ;

propertyName
    : identifier
    ;

parameters
    : PAREN_OPEN (parameter (COMMA parameter)*)? PAREN_CLOSE
    ;

subType
    : ARROW SUB_TYPE PAREN_OPEN AT qualifiedName PAREN_CLOSE
    ;

// The parser of Pure reads what it holds: this only says what a parameter can be.
parameter
    : value
    | BRACKET_OPEN (value (COMMA value)*)? BRACKET_CLOSE
    ;

value
    : (PLUS | MINUS)? NUMBER
    | STRING
    | BOOLEAN
    | DATE
    | LATEST_DATE
    | DOLLAR identifier
    | qualifiedName DOT identifier
    ;

qualifiedName
    : (identifier PATH_SEPARATOR)* identifier
    ;

identifier
    : VALID_STRING
    | STRING
    | SUB_TYPE
    | BOOLEAN
    ;
