// Copyright 2026 Goldman Sachs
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

parser grammar M3Parser;

options
{
    tokenVocab = M3Lexer;
}


identifier: VALID_STRING | CLASS | PRIMITIVE | FUNCTION | NATIVE | EXTENDS | PROFILE | ASSOCIATION | ENUM | STEREOTYPES | TAGS | IMPORT | LET | AGGREGATION_TYPE | PATH_SEPARATOR | AS | ALL | ENFORCEMENT_LEVEL
;

qualifiedName: packagePath? identifier
;

packagePath: (identifier PATH_SEPARATOR)+
;

definition:
            (
                  profile
                | classDefinition
                | primitiveDefinition
                | association
                | enumDefinition
                | nativeFunction
                | functionDefinition
            )*
            EOF
;

classDefinition: CLASS stereotypes? taggedValues? qualifiedName typeVariableParameters? typeParametersWithVarianceAndMultiplicityParameters?
              ( EXTENDS type (COMMA type)* )?
              constraints?
              classBody
;

typeVariableParameters: GROUP_OPEN (functionVariableExpression (COMMA functionVariableExpression)*)? GROUP_CLOSE
;

primitiveDefinition: PRIMITIVE stereotypes? taggedValues? qualifiedName typeVariableParameters? EXTENDS type
                     constraints?
;



classBody: CURLY_BRACKET_OPEN
                properties
           CURLY_BRACKET_CLOSE
;

properties: ( property | qualifiedProperty )*
;

propertyName: (identifier | STRING)
;

property: stereotypes? taggedValues? aggregation? propertyName COLON propertyReturnType defaultValue? END_LINE
;

qualifiedProperty:  stereotypes? taggedValues? identifier qualifiedPropertyBody COLON propertyReturnType  END_LINE
;

qualifiedPropertyBody:
                    GROUP_OPEN
                        (functionVariableExpression (COMMA functionVariableExpression)*)?
                    GROUP_CLOSE
                    CURLY_BRACKET_OPEN
                        codeBlock
                    CURLY_BRACKET_CLOSE
;

association: ASSOCIATION stereotypes? taggedValues? qualifiedName associationBody
;

associationBody:
                 CURLY_BRACKET_OPEN
                     properties
                 CURLY_BRACKET_CLOSE
;

enumDefinition: ENUM stereotypes? taggedValues? qualifiedName
      CURLY_BRACKET_OPEN
         enumValue (COMMA enumValue)*
      CURLY_BRACKET_CLOSE
;

enumValue: stereotypes? taggedValues? identifier
;

nativeFunction: NATIVE FUNCTION stereotypes? taggedValues? qualifiedName typeAndMultiplicityParameters? functionTypeSignature END_LINE
;

functionTypeSignature: GROUP_OPEN (functionVariableExpression (COMMA functionVariableExpression)*)? GROUP_CLOSE COLON type multiplicity
;

functionDefinition: FUNCTION stereotypes? taggedValues? qualifiedName typeAndMultiplicityParameters? functionTypeSignature
          constraints?
          CURLY_BRACKET_OPEN
             codeBlock
          CURLY_BRACKET_CLOSE
;



nonArrowOrEqualExpression:
        (
            sliceExpression
            |
            atomicExpression
            |
            expressionsArray
            |
            ( GROUP_OPEN combinedExpression GROUP_CLOSE )
        )
;

expression: openExpression | chain
;

chain: nonArrowOrEqualExpression propertyOrFunctionExpression*
;

// What has no end of its own: the calls that follow belong to its last expression, `x|$x->size()` is
// `x|($x->size())`. They are read there only: were they allowed here too, the parser would read each of them twice.
openExpression: openLambda | notExpression | signedExpression
;

// A lambda that ends with `;` has an end: `x|$x + 1;->eval(1)` calls the lambda.
openLambda: lambdaParam? PIPE (programLine (moreLines propertyOrFunctionExpression*)?)?
;

moreLines: END_LINE (programLine END_LINE)*
;

propertyReturnType: type multiplicity
;

stereotypes: LESSTHAN LESSTHAN stereotype (COMMA stereotype)* GREATERTHAN GREATERTHAN
;

stereotype: qualifiedName DOT identifier
;

taggedValues: CURLY_BRACKET_OPEN taggedValue (COMMA taggedValue)* CURLY_BRACKET_CLOSE
;

taggedValue: qualifiedName DOT identifier EQUAL STRING (PLUS STRING)*
;

defaultValue: EQUAL combinedExpression
;

profile: PROFILE stereotypes? taggedValues? qualifiedName
         CURLY_BRACKET_OPEN
            stereotypeDefinitions?
            tagDefinitions?
         CURLY_BRACKET_CLOSE
;

stereotypeDefinitions: (STEREOTYPES COLON BRACKET_OPEN identifier (COMMA identifier)* BRACKET_CLOSE END_LINE)
;

tagDefinitions: (TAGS COLON BRACKET_OPEN identifier (COMMA identifier)* BRACKET_CLOSE END_LINE)
;

codeBlock: programLine (END_LINE (programLine END_LINE)*)?
;

programLine: combinedExpression | letExpression
;

letExpression: LET identifier EQUAL combinedExpression
;

// Operator precedence is encoded in the grammar as a rule ladder
// (lowest precedence at the top, highest at the bottom). Each level
// is left-associative; the visitor walks left-to-right and folds.
// Order: || < && < ==,!= < <,<=,>,>= < +,- < *,/ < unary/property/atomic
combinedExpression: orExpression
;

orExpression: andExpression (OR andExpression)*
;

andExpression: equalityExpression (AND equalityExpression)*
;

equalityExpression: relationalExpression ((TEST_EQUAL | TEST_NOT_EQUAL) relationalExpression)*
;

relationalExpression: additiveExpression ((LESSTHAN | LESSTHANEQUAL | GREATERTHAN | GREATERTHANEQUAL) additiveExpression)*
;

additiveExpression: multiplicativeExpression ((PLUS | MINUS) multiplicativeExpression)*
;

multiplicativeExpression: expression ((STAR | DIVIDE) expression)*
;

expressionsArray: BRACKET_OPEN ( combinedExpression (COMMA combinedExpression)* )? BRACKET_CLOSE
;

propertyOrFunctionExpression: propertyExpression | functionExpression
;

propertyExpression: DOT propertyName (functionExpressionLatestMilestoningDateParameter | functionExpressionParameters)?
;

functionExpression: ARROW qualifiedName functionExpressionParameters
;

functionExpressionLatestMilestoningDateParameter: GROUP_OPEN LATEST_DATE (COMMA LATEST_DATE)? GROUP_CLOSE
;

functionExpressionParameters: GROUP_OPEN (combinedExpression (COMMA combinedExpression)*)? GROUP_CLOSE
;

atomicExpression:
                 dsl
                 | instanceLiteralToken
                 | expressionInstance
                 | variable
                 | columnBuilders
                 | parentReference
                 | (AT (type? (PIPE multiplicityArgument)? | multiplicity))
                 | lambdaFunction
                 | instanceReference
;

columnBuilders: TILDE (oneColSpec | (BRACKET_OPEN (oneColSpec(COMMA oneColSpec)*)? BRACKET_CLOSE))
;
oneColSpec: columnName (COLON (type multiplicity? | anyLambda) extraFunction?)?
;
extraFunction: (COLON anyLambda)
;

instanceReference: (PATH_SEPARATOR | qualifiedName) allOrFunction?
;

anyLambda : lambdaPipe | lambdaFunction | lambdaParam lambdaPipe
;

lambdaFunction: CURLY_BRACKET_OPEN (lambdaParam (COMMA lambdaParam)* )? lambdaPipe CURLY_BRACKET_CLOSE
;

variable: DOLLAR identifier
;

allOrFunction:  allFunction
              | allVersionsFunction
              | allVersionsInRangeFunction
              | allFunctionWithMilestoning
              | functionExpressionParameters
;

allFunction: DOT ALL GROUP_OPEN GROUP_CLOSE
;

allVersionsFunction: DOT ALL_VERSIONS GROUP_OPEN GROUP_CLOSE
;

allVersionsInRangeFunction: DOT ALL_VERSIONS_IN_RANGE GROUP_OPEN buildMilestoningVariableExpression COMMA buildMilestoningVariableExpression GROUP_CLOSE
;

allFunctionWithMilestoning: DOT ALL GROUP_OPEN buildMilestoningVariableExpression (COMMA buildMilestoningVariableExpression)? GROUP_CLOSE
;

buildMilestoningVariableExpression: LATEST_DATE | DATE | variable
;

expressionInstance: NEW_SYMBOL
                          (variable | qualifiedName | combinedExpression)
                          (LESSTHAN typeArguments? (PIPE multiplicityArguments)? GREATERTHAN)? (identifier)?
                          (typeVariableValues)?
                          GROUP_OPEN
                              expressionInstanceParserPropertyAssignment? (COMMA expressionInstanceParserPropertyAssignment)*
                          GROUP_CLOSE
;

expressionInstanceRightSide: combinedExpression
;

parentReference: TILDE parentReferenceStep*
;

// Each step after the leading ~ is either another tilde (one more parent
// level) or a property name. Splitting them as distinct alt branches lets
// the DSL fold uniformly: VariableExpression(name="~") as the seed, and a
// DotApplication wrapping the accumulator per step — functionName="~" for
// the parent step, functionName=propertyName.text for the property step.
parentReferenceStep: DOT (TILDE | propertyName)
;

// parentReference is now an atomicExpression alternative so chains like
// `~.foo->map(...)` parse naturally through combinedExpression. The plain
// `~`, `~.~`, `~.foo` forms still parse, just via the combinedExpression branch.

// Deep-path syntax (e.g. `firm.legalName = 'X'`) is intentionally not part
// of the grammar. To set a nested value, instantiate it inline at the top
// level: `firm = ^LA_Firm(legalName='X', ...)`.
expressionInstanceParserPropertyAssignment: propertyName PLUS? EQUAL expressionInstanceRightSide
;

sliceExpression: BRACKET_OPEN ( (COLON expression) | (expression COLON expression) |  (expression COLON expression COLON expression) ) BRACKET_CLOSE
;

constraints: BRACKET_OPEN  constraint (COMMA constraint)* BRACKET_CLOSE
;

constraint:  simpleConstraint | complexConstraint
;

simpleConstraint: constraintId? combinedExpression
;

complexConstraint:  VALID_STRING
                    GROUP_OPEN
                        constraintOwner?
                        constraintExternalId?
                        constraintFunction
                        constraintEnforcementLevel?
                        constraintMessage?
                    GROUP_CLOSE
;

constraintOwner: CONSTRAINT_OWNER COLON VALID_STRING
;

constraintExternalId: CONSTRAINT_EXTERNAL_ID COLON STRING
;

constraintFunction: CONSTRAINT_FUNCTION COLON combinedExpression
;

constraintEnforcementLevel: CONSTRAINT_ENFORCEMENT COLON ENFORCEMENT_LEVEL
;

constraintMessage: CONSTRAINT_MESSAGE COLON combinedExpression
;

constraintId : VALID_STRING COLON
;

notExpression: NOT expression
;

signedExpression: (MINUS | PLUS) expression
;

lambdaPipe: PIPE codeBlock
;

lambdaParam: identifier lambdaParamType?
;

lambdaParamType: COLON type multiplicity
;

instanceLiteral: instanceLiteralToken | (MINUS INTEGER) | (MINUS FLOAT) | (MINUS DECIMAL) | (PLUS INTEGER) | (PLUS FLOAT) | (PLUS DECIMAL)
;

instanceLiteralToken: STRING | STRING_TRIPLE | INTEGER | FLOAT | DECIMAL | DATE | BOOLEAN | STRICTTIME | BINARY
;

functionVariableExpression: identifier COLON type multiplicity
;

type: ( qualifiedName (LESSTHAN (typeArguments? (PIPE multiplicityArguments)?) GREATERTHAN)?) typeVariableValues?
      |
      (
        typeAndMultiplicityParameters?
        CURLY_BRACKET_OPEN
            functionTypePureType? (COMMA functionTypePureType)*
            ARROW type multiplicity
        CURLY_BRACKET_CLOSE
      )
      |
      (
        GROUP_OPEN
            columnType (COMMA columnType)*
        GROUP_CLOSE
      )
;

typeVariableValues: GROUP_OPEN instanceLiteral (COMMA instanceLiteral)* GROUP_CLOSE
;

columnType: mayColumnName COLON mayColumnType multiplicity?
;

mayColumnName: (QUESTION | columnName)
;

mayColumnType: (QUESTION | type)
;

columnName: identifier | STRING
;

multiplicity: BRACKET_OPEN multiplicityArgument BRACKET_CLOSE
;

fromMultiplicity: INTEGER;

toMultiplicity: INTEGER | STAR;



functionTypePureType: type multiplicity
;

typeAndMultiplicityParameters: LESSTHAN ((typeParameters multiplictyParameters?) | multiplictyParameters) GREATERTHAN
;

// `<=` is one token: it opens the parameters of a class whose first one is invariant, `Class A<=T>`
typeParametersWithVarianceAndMultiplicityParameters: ((LESSTHAN ((typeParametersWithVariance multiplicityParametersWithVariance?) | multiplicityParametersWithVariance))
                                                      | (LESSTHANEQUAL typeParameter (COMMA typeParametersWithVariance)? multiplicityParametersWithVariance?)) GREATERTHAN
;

typeParameters: typeParameter (COMMA typeParameter)*
;

typeParameter: identifier
;

typeParametersWithVariance: typeParameterWithVariance (COMMA typeParameterWithVariance)*
;

typeParameterWithVariance: (MINUS | EQUAL)? identifier
;

multiplicityParametersWithVariance: PIPE multiplicityParameterWithVariance (COMMA multiplicityParameterWithVariance)*
;

multiplicityParameterWithVariance: (MINUS | EQUAL)? identifier
;

multiplicityArguments: multiplicityArgument (COMMA multiplicityArgument)*
;

multiplicityArgument: QUESTION | NOT | identifier | ((fromMultiplicity DOTDOT)? toMultiplicity)
;

typeArguments: typeOrUndefined (COMMA typeOrUndefined)*
;

typeOrUndefined: (QUESTION | typeWithOperation)
;

typeWithOperation : type equalType? (typeAddSubOperation)* subsetType?
;

typeAddSubOperation: addType | subType
;

addType: PLUS type
;

subType: MINUS type
;

subsetType: SUBSET type
;

equalType: EQUAL type
;

multiplictyParameters: PIPE identifier (COMMA identifier)*
;

dsl: DSL_TEXT
;

aggregation: GROUP_OPEN AGGREGATION_TYPE GROUP_CLOSE
;


