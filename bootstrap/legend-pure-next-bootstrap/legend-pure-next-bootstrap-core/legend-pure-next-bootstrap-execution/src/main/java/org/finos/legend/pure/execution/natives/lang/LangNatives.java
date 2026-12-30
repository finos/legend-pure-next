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

package org.finos.legend.pure.execution.natives.lang;

import platform.pure.metamodel.valuespecification.AtomicValue;
import platform.pure.metamodel.valuespecification.ValueSpecification;
import org.eclipse.collections.impl.factory.Lists;
import org.finos.legend.pure.execution.DynamicInstance;
import org.finos.legend.pure.execution.natives.NativeRegistry;
import org.finos.legend.pure.execution.natives.NativeRegistry.LazyNativeImpl;
import org.finos.legend.pure.execution.natives.NativeRegistry.NativeImpl;
import org.finos.legend.pure.execution._E_ValueSpecification;
import org.finos.legend.pure.m3.module.MetadataAccess;
import org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.helper._GenericType;
import org.finos.legend.pure.m3.pureLanguage.pureLanguageCompiler.helper._Type;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public class LangNatives
{
    public static void register(Map<String, NativeImpl> natives,
                                Map<String, LazyNativeImpl> lazyNatives,
                                MetadataAccess resolver)
    {
        // letFunction — binds a variable in the current scope
        natives.put("platform::pure::functions::lang::letFunction_String_1__T_m__T_m_", (args, eval, genericType, multiplicity) ->
        {
            String varName = (String) _E_ValueSpecification.unwrap(args.get(0));
            ValueSpecification value = args.get(1);
            eval.currentScope().put(varName, value);
            return value;
        });

        // if — branches return their own typed VS; pass through unchanged
        natives.put("platform::pure::functions::lang::if_Boolean_1__Function_1__Function_1__T_m_", (args, eval, genericType, multiplicity) ->
        {
            boolean condition = (Boolean) _E_ValueSpecification.unwrap(args.get(0));
            ValueSpecification branch = condition ? args.get(1) : args.get(2);
            return eval.executeFunction(branch, List.of());
        });

        // Multi-clause if(Pair<{->Bool[1]}, {->T[m]}>[*], {->T[m]}[1]) : T[m]
        // Walks the pair list, calling each pair's first lambda; the first
        // one returning true wins and we run its second lambda. If none
        // match, run the default. Native (not Pure-side `find`) so the
        // Truffle/AOT lowering doesn't have to dispatch through `find`'s
        // closure — see if.pure.
        //
        // Pair stores raw (unwrapped) values — pair.get("first") returns
        // the bare Closure/LambdaFunction, not a ValueSpecification — so
        // we re-wrap before handing to executeFunction.
        natives.put("platform::pure::functions::lang::if_Pair_MANY__Function_1__T_m_", (args, eval, genericType, multiplicity) ->
        {
            for (ValueSpecification pairVS : _E_ValueSpecification.toCollection(args.get(0), resolver)._values())
            {
                Object pairUnwrapped = _E_ValueSpecification.unwrap(pairVS);
                if (!(pairUnwrapped instanceof DynamicInstance pair))
                {
                    continue;
                }
                Object firstRaw = pair.get("first");
                Object secondRaw = pair.get("second");
                ValueSpecification condFn = _E_ValueSpecification.wrap(firstRaw,
                        org.finos.legend.pure.execution.PureTypeResolver.getClassifierGenericType(firstRaw, resolver),
                        null, resolver);
                ValueSpecification bodyFn = _E_ValueSpecification.wrap(secondRaw,
                        org.finos.legend.pure.execution.PureTypeResolver.getClassifierGenericType(secondRaw, resolver),
                        null, resolver);
                ValueSpecification condResult = eval.executeFunction(condFn, List.of());
                if (Boolean.TRUE.equals(_E_ValueSpecification.unwrap(condResult)))
                {
                    return eval.executeFunction(bodyFn, List.of());
                }
            }
            return eval.executeFunction(args.get(1), List.of());
        });

        // eval natives — return VS directly from the evaluator
        natives.put("platform::pure::functions::lang::eval_Function_1__V_m_", (args, eval, genericType, multiplicity) ->
            eval.executeFunction(args.get(0), List.of())
        );

        natives.put("platform::pure::functions::lang::eval_Function_1__T_n__U_p__V_m_", (args, eval, genericType, multiplicity) ->
            eval.executeFunction(args.get(0), args.subList(1, args.size()))
        );

        natives.put("platform::pure::functions::lang::eval_Function_1__T_n__U_p__W_q__V_m_", (args, eval, genericType, multiplicity) ->
            eval.executeFunction(args.get(0), args.subList(1, args.size()))
        );

        natives.put("platform::pure::functions::lang::eval_Function_1__T_n__V_m_", (args, eval, genericType, multiplicity) ->
            eval.executeFunction(args.get(0), args.subList(1, args.size()))
        );

        // eval with four to seven parameters: each arity is a native of its own
        org.eclipse.collections.api.factory.Lists.immutable.of(
                "platform::pure::functions::lang::eval_Function_1__T_n__U_p__W_q__X_r__V_m_",
                "platform::pure::functions::lang::eval_Function_1__T_n__U_p__W_q__X_r__Y_s__V_m_",
                "platform::pure::functions::lang::eval_Function_1__T_n__U_p__W_q__X_r__Y_s__Z_t__V_m_",
                "platform::pure::functions::lang::eval_Function_1__S_n__T_o__U_p__W_q__X_r__Y_s__Z_t__V_m_")
            .forEach(id -> natives.put(id, (args, eval, genericType, multiplicity) ->
                eval.executeFunction(args.get(0), args.subList(1, args.size()))));

        // rawEvalProperty(property, object) : the values the object holds for the property, never its default
        natives.put("platform::pure::functions::lang::rawEvalProperty_Property_1__T_1__V_MANY_", (args, eval, genericType, multiplicity) ->
            eval.rawEvalProperty(args.get(0), args.get(1), genericType, multiplicity)
        );

        // memoize(f, args...) : f->eval(args...), once per execution for a given function and arguments
        NativeImpl memoize = (args, eval, genericType, multiplicity) -> eval.memoize(args.get(0), args.subList(1, args.size()));
        natives.put("platform::pure::functions::lang::memoize_AddressableFunction_1__T_n__V_m_", memoize);
        natives.put("platform::pure::functions::lang::memoize_AddressableFunction_1__T_n__U_o__V_m_", memoize);
        natives.put("platform::pure::functions::lang::memoize_AddressableFunction_1__T_n__U_o__W_p__V_m_", memoize);

        // tryEval(Function<{->V[m]}>[1]) : TryResult<V|m>[1]
        // Run the closure catching any exception. On success: TryResult.value
        // is the closure's return; failure is empty. On failure: TryResult.value
        // unset, failure carries an Error(message, stack).
        natives.put("platform::pure::functions::lang::tryEval_Function_1__TryResult_1_", (args, eval, genericType, multiplicity) ->
        {
            DynamicInstance tryResult = new DynamicInstance("platform::pure::functions::lang::TryResult");
            // genericType is the TryResult<V|m> classifier from the call site —
            // cast preserves V's GT and m bindings.
            if (genericType instanceof platform.pure.metamodel.type.generics.GenericTypeValue gtv)
            {
                tryResult.setClassifierGenericType(gtv);
            }
            try
            {
                ValueSpecification value = eval.executeFunction(args.get(0), List.of());
                tryResult.put("value", value);
            }
            catch (Exception e)
            {
                String msg = e.getMessage() != null ? e.getMessage() : e.getClass().getName();
                // Strip any "\nPure stack trace:..." suffix — we now expose
                // frames as Error.stack and don't want the message to duplicate.
                int stackHeaderIdx = msg.indexOf("\nPure stack trace:");
                // the frames of where it was raised: the stack is unwound to this call by now
                List<String> frames = eval.getCallStackFrames();
                if (stackHeaderIdx >= 0)
                {
                    frames = Lists.mutable.with(msg.substring(stackHeaderIdx + "\nPure stack trace:".length()).split("\n    at ")).select(frame -> !frame.isEmpty());
                    msg = msg.substring(0, stackHeaderIdx);
                }
                DynamicInstance error = new DynamicInstance("platform::pure::functions::lang::Error");
                platform.pure.metamodel.type.Type errorType =
                        (platform.pure.metamodel.type.Type) resolver.getElement("platform::pure::functions::lang::Error");
                error.setClassifierGenericType(
                        new platform.pure.metamodel.type.generics.InferredGenericTypeImpl(resolver)._type(errorType));
                error.put("message", _E_ValueSpecification.wrap(msg, null, null, resolver));
                error.put("stack", _E_ValueSpecification.wrap(frames, null, null, resolver));
                tryResult.put("failure", _E_ValueSpecification.wrap(error, null, null, resolver));
            }
            return _E_ValueSpecification.wrap(tryResult, genericType, multiplicity, resolver);
        });

        // evaluate(Function[1], List[*]) : Any[*]
        natives.put("platform::pure::functions::lang::evaluate_Function_1__List_MANY__Any_MANY_", (args, eval, genericType, multiplicity) ->
        {
            List<ValueSpecification> fnArgs = new ArrayList<>();
            for (ValueSpecification item : _E_ValueSpecification.toCollection(args.get(1), resolver)._values())
            {
                if (item instanceof AtomicValue av && av._value() instanceof DynamicInstance di)
                {
                    Object valuesRaw = di.get("values");
                    if (valuesRaw == null)
                    {
                        fnArgs.add(org.finos.legend.pure.execution.natives.collection.CollectionNatives.makeCollection(List.of(), resolver));
                    }
                    else if (valuesRaw instanceof Iterable<?> it)
                    {
                        List<ValueSpecification> wrappedList = new ArrayList<>();
                        for (Object v : it)
                        {
                            wrappedList.add(_E_ValueSpecification.wrap(v, org.finos.legend.pure.execution.PureTypeResolver.getClassifierGenericType(v, resolver), null, resolver));
                        }
                        fnArgs.add(org.finos.legend.pure.execution.natives.collection.CollectionNatives.makeCollection(wrappedList, resolver));
                    }
                    else
                    {
                        ValueSpecification valuesVS = _E_ValueSpecification.wrap(valuesRaw, org.finos.legend.pure.execution.PureTypeResolver.getClassifierGenericType(valuesRaw, resolver), null, resolver);
                        if (valuesVS != null)
                        {
                            fnArgs.add(valuesVS);
                        }
                    }
                }
                else
                {
                    fnArgs.add(item);
                }
            }
            if (_E_ValueSpecification.unwrap(args.get(0)) instanceof platform.pure.metamodel.function.FunctionWithParameters function)
            {
                int taken = function._parameters() == null ? 0 : function._parameters().size();
                if (taken != fnArgs.size())
                {
                    throw new IllegalArgumentException("The function takes " + taken + " argument(s), got " + fnArgs.size());
                }
            }
            return eval.executeFunction(args.get(0), fnArgs);
        });

        // match — type- and multiplicity-based dispatch
        natives.put("platform::pure::functions::lang::match_Any_MANY__Function_$1_MANY$__T_m_", (args, eval, genericType, multiplicity) ->
        {
            org.eclipse.collections.api.list.MutableList<platform.pure.metamodel.type.Type> valueTypes = valueTypes(args.get(0), resolver);
            int valueCount = getValueCount(_E_ValueSpecification.unwrap(args.get(0)));
            platform.pure.metamodel.valuespecification.Collection matchFuncCol = _E_ValueSpecification.toCollection(args.get(1), resolver);

            for (ValueSpecification mfVS : matchFuncCol._values())
            {
                Object mf = _E_ValueSpecification.unwrap(mfVS);
                if (!matchesBranch(mf, valueTypes, valueCount, resolver))
                {
                    continue;
                }
                return eval.executeFunction(mfVS, List.of(args.get(0)));
            }
            throw matchFailure(args.get(0), resolver);
        });

        // match with extra parameter — match(Any[*], Function[1..*], P[o]) : T[m]
        natives.put("platform::pure::functions::lang::match_Any_MANY__Function_$1_MANY$__P_o__T_m_", (args, eval, genericType, multiplicity) ->
        {
            org.eclipse.collections.api.list.MutableList<platform.pure.metamodel.type.Type> valueTypes = valueTypes(args.get(0), resolver);
            int valueCount = getValueCount(_E_ValueSpecification.unwrap(args.get(0)));
            platform.pure.metamodel.valuespecification.Collection matchFuncCol = _E_ValueSpecification.toCollection(args.get(1), resolver);

            for (ValueSpecification mfVS : matchFuncCol._values())
            {
                Object mf = _E_ValueSpecification.unwrap(mfVS);
                if (!matchesBranch(mf, valueTypes, valueCount, resolver))
                {
                    continue;
                }
                if (mf instanceof platform.pure.metamodel.function.FunctionDefinition fd2
                        && fd2._parameters() != null && fd2._parameters().size() >= 2)
                {
                    return eval.executeFunction(mfVS, List.of(args.get(0), args.get(2)));
                }
                return eval.executeFunction(mfVS, List.of(args.get(0)));
            }
            throw matchFailure(args.get(0), resolver);
        });
    }

    // What a match no arm takes fails with: the value and its type (42 instanceOf Integer), between brackets when there
    // is not exactly one.
    private static RuntimeException matchFailure(ValueSpecification value, MetadataAccess resolver)
    {
        org.eclipse.collections.api.list.MutableList<String> values = org.eclipse.collections.impl.utility.ListIterate.collect(
                _E_ValueSpecification.toCollection(value, resolver)._values(),
                v -> NativeRegistry.pureToString(v) + " instanceOf " + typeName(_E_ValueSpecification.getValueOriginalType(v, resolver)));
        return new RuntimeException("Match failure: " + (values.size() == 1 ? values.getFirst() : values.makeString("[", ", ", "]")));
    }

    private static String typeName(platform.pure.metamodel.type.Type type)
    {
        return type instanceof platform.pure.metamodel.PackageableElement element ? element._name() : "Any";
    }

    /** The types of the values, each once: values are of a type when each of them is, whatever type is found above them all. */
    private static org.eclipse.collections.api.list.MutableList<platform.pure.metamodel.type.Type> valueTypes(ValueSpecification value, MetadataAccess resolver)
    {
        return getValueCount(_E_ValueSpecification.unwrap(value)) == 1
                ? org.eclipse.collections.api.factory.Lists.mutable.with(_E_ValueSpecification.getValueOriginalType(value, resolver))
                : _E_ValueSpecification.toCollection(value, resolver)._values().collect(v -> _E_ValueSpecification.getValueOriginalType(v, resolver)).distinct();
    }

    /**
     * Returns the count of values for multiplicity matching.
     */
    private static int getValueCount(Object value)
    {
        if (value == null)
        {
            return 0;
        }
        if (value instanceof List<?> list)
        {
            return list.size();
        }
        return 1;
    }

    /**
     * Check if a match branch (function) accepts the given value type and count.
     * A branch matches if:
     * 1. The type of each value is a subtype of the parameter's declared type
     * 2. The value count is within the parameter's declared multiplicity bounds
     */
    private static boolean matchesBranch(Object mf,
                                         org.eclipse.collections.api.list.MutableList<platform.pure.metamodel.type.Type> valueTypes,
                                         int valueCount,
                                         MetadataAccess resolver)
    {
        if (!(mf instanceof platform.pure.metamodel.function.FunctionDefinition fd)
                || fd._parameters() == null || fd._parameters().isEmpty())
        {
            return true; // No parameters — matches anything
        }

        platform.pure.metamodel.valuespecification.VariableExpression param = fd._parameters().getFirst();

        // Check type
        if (param._genericType() != null)
        {
            platform.pure.metamodel.type.Type paramType = _GenericType.type(param._genericType());
            if (paramType != null && valueTypes.anySatisfy(valueType -> !_Type.subtypeOf(valueType, paramType, resolver)))
            {
                return false;
            }
        }

        // Check multiplicity
        if (param._multiplicity() != null)
        {
            if (!multiplicityAccepts(param._multiplicity(), valueCount))
            {
                return false;
            }
        }

        return true;
    }

    /**
     * Check if a multiplicity accepts the given count.
     * ConcreteMultiplicity has lowerBound and upperBound (null upper = unbounded).
     */
    private static boolean multiplicityAccepts(platform.pure.metamodel.multiplicity.Multiplicity mult, int count)
    {
        if (!(mult instanceof platform.pure.metamodel.multiplicity.ConcreteMultiplicity cm))
        {
            // MultiplicityParameter or unknown — accept anything
            return true;
        }

        // Get lower bound
        long lower = 0;
        if (cm._lowerBound() != null)
        {
            lower = cm._lowerBound()._value();
        }

        // Get upper bound (-1 means unbounded)
        long upper = -1;
        if (cm._upperBound() != null)
        {
            upper = cm._upperBound()._value();
        }

        if (count < lower)
        {
            return false;
        }
        if (upper != -1 && count > upper)
        {
            return false;
        }
        return true;
    }
}

