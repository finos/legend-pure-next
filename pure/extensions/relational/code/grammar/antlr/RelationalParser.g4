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

parser grammar RelationalParser;

options
{
    tokenVocab = RelationalLexer;
}

// legend-engine's RelationalParserGrammar. The hosts know one entry rule: it reads a section, or the block of a mapping behind
// its marker (RelationalLexer.g4). `include <type> <path>` is not here: there is no
// other kind of store. Milestoning is its four forms, where the engine takes any tokens and leaves them to an extension.
section
    : database* EOF
    | MAPPING_BLOCK (associationBlock | classBlock) EOF
    ;

database
    : DATABASE stereotypes? taggedValues? qualifiedName
      PAREN_OPEN
        include*
        (schema | table | view | tabularFunction | join | filter | multiGrainFilter)*
      PAREN_CLOSE
    ;

include
    : INCLUDE qualifiedName
    ;

// ---- Names ----

// A keyword is a name wherever a name is expected.
unquotedIdentifier
    : VALID_STRING
    | DATABASE | INCLUDE | SCHEMA | TABLE | VIEW | TABULAR_FUNCTION | FILTER | MULTIGRAIN_FILTER | JOIN
    | AND | OR
    | SCOPE | ENUMERATION_MAPPING | ASSOCIATION_MAPPING | OTHERWISE | INLINE | BINDING
    | MILESTONING | BUSINESS | BUS_FROM | BUS_THRU | THRU_IS_INCLUSIVE | BUS_SNAPSHOT_DATE
    | PROCESSING | PROCESSING_IN | PROCESSING_OUT | OUT_IS_INCLUSIVE | INFINITY_DATE | PROCESSING_SNAPSHOT_DATE
    ;

identifier
    : unquotedIdentifier
    | STRING
    ;

// What a relation or a column is named in an operation: there, 'a' is a string.
relationalIdentifier
    : unquotedIdentifier
    | QUOTED_STRING
    ;

anyIdentifier
    : unquotedIdentifier
    | STRING
    | QUOTED_STRING
    ;

qualifiedName
    : identifier (PATH_SEPARATOR identifier)*
    ;

databasePointer
    : BRACKET_OPEN qualifiedName BRACKET_CLOSE
    ;

// ---- Stereotypes and tagged values, shaped as the `###Pure` grammar has them: its rules read them ----

stereotypes
    : LESS_THAN LESS_THAN stereotype (COMMA stereotype)* GREATER_THAN GREATER_THAN
    ;

stereotype
    : qualifiedName DOT identifier
    ;

taggedValues
    : BRACE_OPEN taggedValue (COMMA taggedValue)* BRACE_CLOSE
    ;

taggedValue
    : qualifiedName DOT identifier EQUAL STRING
    ;

// ---- Schema, table, tabular function ----

schema
    : SCHEMA stereotypes? taggedValues? anyIdentifier PAREN_OPEN (table | view | tabularFunction)* PAREN_CLOSE
    ;

table
    : TABLE stereotypes? taggedValues? relationalIdentifier
      PAREN_OPEN milestoneSpec? (columnDefinition (COMMA columnDefinition)*)? PAREN_CLOSE
    ;

tabularFunction
    : TABULAR_FUNCTION relationalIdentifier PAREN_OPEN (columnDefinition (COMMA columnDefinition)*)? PAREN_CLOSE
    ;

columnDefinition
    : relationalIdentifier stereotypes? taggedValues? columnType (PRIMARY_KEY | NOT_NULL)?
    ;

columnType
    : identifier (PAREN_OPEN INTEGER (COMMA INTEGER)? PAREN_CLOSE)?
    ;

// ---- Milestoning ----

milestoneSpec
    : MILESTONING PAREN_OPEN (milestoning (COMMA milestoning)*)? PAREN_CLOSE
    ;

milestoning
    : BUSINESS PAREN_OPEN (businessMilestoningFromThru | businessSnapshotDate) PAREN_CLOSE
    | PROCESSING PAREN_OPEN (processingMilestoningInOut | processingSnapshotDate) PAREN_CLOSE
    ;

businessMilestoningFromThru
    : BUS_FROM EQUAL anyIdentifier COMMA BUS_THRU EQUAL anyIdentifier
      (COMMA THRU_IS_INCLUSIVE EQUAL BOOLEAN)? (COMMA INFINITY_DATE EQUAL DATE)?
    ;

businessSnapshotDate
    : BUS_SNAPSHOT_DATE EQUAL anyIdentifier
    ;

processingMilestoningInOut
    : PROCESSING_IN EQUAL anyIdentifier COMMA PROCESSING_OUT EQUAL anyIdentifier
      (COMMA OUT_IS_INCLUSIVE EQUAL BOOLEAN)? (COMMA INFINITY_DATE EQUAL DATE)?
    ;

processingSnapshotDate
    : PROCESSING_SNAPSHOT_DATE EQUAL anyIdentifier
    ;

// ---- View ----

view
    : VIEW stereotypes? taggedValues? relationalIdentifier
      PAREN_OPEN viewFilter? viewGroupBy? DISTINCT_CMD? (viewColumn (COMMA viewColumn)*)? PAREN_CLOSE
    ;

viewFilter
    : FILTER_CMD (viewFilterJoin | databasePointer)? identifier
    ;

viewFilterJoin
    : databasePointer joinSequence PIPE databasePointer
    ;

viewGroupBy
    : GROUP_BY_CMD PAREN_OPEN (operation (COMMA operation)*)? PAREN_CLOSE
    ;

viewColumn
    : anyIdentifier targetSet? COLON operation PRIMARY_KEY?
    ;

targetSet
    : BRACKET_OPEN identifier BRACKET_CLOSE
    ;

// ---- Join and filter ----

join
    : JOIN identifier PAREN_OPEN operation PAREN_CLOSE
    ;

filter
    : FILTER identifier PAREN_OPEN operation PAREN_CLOSE
    ;

multiGrainFilter
    : MULTIGRAIN_FILTER identifier PAREN_OPEN operation PAREN_CLOSE
    ;

// ---- Operations ----

// `and` and `or` bind the same, to the right: `a and b or c` is `a and (b or c)`.
operation
    : atomicOperation (booleanOperator operation)?
    ;

booleanOperator
    : AND
    | OR
    ;

atomicOperation
    : primaryOperation (atomicOperator atomicOperation | atomicSelfOperator)?
    ;

primaryOperation
    : groupOperation
    | databasePointer? functionOperation
    | databasePointer? columnReference
    | joinOperation
    | constant
    ;

atomicOperator
    : EQUAL | TEST_NOT_EQUAL | NOT_EQUAL | GREATER_THAN | LESS_THAN | GREATER_OR_EQUAL | LESS_OR_EQUAL
    ;

atomicSelfOperator
    : IS_NULL
    | IS_NOT_NULL
    ;

groupOperation
    : PAREN_OPEN operation PAREN_CLOSE
    ;

constant
    : STRING
    | INTEGER
    | FLOAT
    ;

functionOperation
    : identifier PAREN_OPEN (functionArgument (COMMA functionArgument)*)? PAREN_CLOSE
    ;

functionArgument
    : operation
    | functionArgumentArray
    ;

functionArgumentArray
    : BRACKET_OPEN (functionArgument (COMMA functionArgument)*)? BRACKET_CLOSE
    ;

// `{target}.column`, or `schema.relation.column` whose schema is optional. A column alone is refused by the rules, which
// have a better message than a syntax error.
columnReference
    : target DOT relationalIdentifier
    | relationalIdentifier (DOT relationalIdentifier (DOT relationalIdentifier)?)?
    ;

target
    : TARGET
    ;

joinOperation
    : databasePointer? joinSequence (PIPE operation)?
    ;

joinSequence
    : joinType? joinPointer (GREATER_THAN joinStep)*
    ;

joinStep
    : joinType? databasePointer? joinPointer
    ;

joinType
    : PAREN_OPEN identifier PAREN_CLOSE
    ;

joinPointer
    : AT identifier
    ;

// ---- The kind `Relational` of mapping: legend-engine's rules ----

associationBlock
    : ASSOCIATION_MAPPING PAREN_OPEN propertyMapping (COMMA propertyMapping)* PAREN_CLOSE
    ;

classBlock
    : viewFilter? DISTINCT_CMD? viewGroupBy? primaryKey? mainTable? (propertyMapping (COMMA propertyMapping)*)?
    ;

primaryKey
    : PRIMARY_KEY_CMD PAREN_OPEN (operation (COMMA operation)*)? PAREN_CLOSE
    ;

mainTable
    : MAIN_TABLE_CMD databasePointer relationName
    ;

relationName
    : relationalIdentifier (DOT relationalIdentifier)?
    ;

propertyMapping
    : scopedProperties
    | singleProperty
    ;

scopedProperties
    : SCOPE PAREN_OPEN databasePointer relationName? PAREN_CLOSE
      PAREN_OPEN singleProperty (COMMA singleProperty)* PAREN_CLOSE
    ;

singleProperty
    : PLUS propertyName COLON localType operationProperty
    | propertyName propertyIds? (operationProperty | inlineProperty | embeddedProperty)
    ;

propertyName
    : identifier
    ;

propertyIds
    : BRACKET_OPEN identifier (COMMA identifier)? BRACKET_CLOSE
    ;

localType
    : qualifiedName BRACKET_OPEN ((INTEGER | STAR) DOT_DOT)? (INTEGER | STAR) BRACKET_CLOSE
    ;

operationProperty
    : COLON (enumerationReference | bindingReference)? operation
    ;

enumerationReference
    : ENUMERATION_MAPPING identifier COLON
    ;

// Read to be refused where it is.
bindingReference
    : BINDING qualifiedName COLON
    ;

inlineProperty
    : PAREN_OPEN PAREN_CLOSE INLINE BRACKET_OPEN identifier BRACKET_CLOSE
    ;

embeddedProperty
    : PAREN_OPEN (primaryKey? singleProperty (COMMA singleProperty)*)? PAREN_CLOSE otherwise?
    ;

otherwise
    : OTHERWISE PAREN_OPEN BRACKET_OPEN identifier BRACKET_CLOSE COLON databasePointer? joinSequence PAREN_CLOSE
    ;
