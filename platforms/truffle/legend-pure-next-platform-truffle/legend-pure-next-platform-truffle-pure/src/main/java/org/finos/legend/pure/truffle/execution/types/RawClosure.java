// Copyright 2024 Goldman Sachs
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

package org.finos.legend.pure.truffle.execution.types;

import com.oracle.truffle.api.RootCallTarget;

/**
 * A Pure closure carrying raw (unboxed) captured values.
 *
 * <p>Replaces the Java-evaluator's {@code Closure} (which extends
 * {@code LambdaFunctionImpl} and stores captured scope as
 * {@code Map<String, ValueSpecification>}). {@code RawClosure} is a plain
 * POJO — no metamodel inheritance, no {@code ValueSpecification} types.</p>
 *
 * <p>At capture time, {@code RawLambdaCaptureNode} snapshots open-variable
 * values from the enclosing frame's slots into {@link #capturedValues}.
 * At invocation time, {@code RawLambdaRootNode} writes them back into the
 * callee's frame at the corresponding slot indices before executing the
 * body.</p>
 *
 * @param lambda         the IR reference from the PDB (carries parameter
 *                       declarations, expression sequence, open-variable
 *                       list)
 * @param capturedValues raw Java values (Long, String, DynamicInstance,
 *                       etc.) parallel to {@link #capturedNames}
 * @param capturedNames  variable names parallel to {@link #capturedValues},
 *                       used by the callee's {@code FrameLayout} to find
 *                       the right slot
 * @param callTarget     compiled Truffle {@link RootCallTarget} for this
 *                       lambda, or {@code null} if compilation failed and
 *                       the fallback path should be used
 */
public record RawClosure(
        Object lambda,
        Object[] capturedValues,
        String[] capturedNames,
        RootCallTarget callTarget)
{
    /** What a copy copies: a lambda's definition, any other value itself. */
    public static Object copied(Object value)
    {
        return value instanceof RawClosure closure ? closure.lambda() : value;
    }

    /**
     * A copy of {@code original}, with what it captured when it is a lambda: the variables the copy's definition says it reads, in
     * that order (the order its compiled body binds them in). Its body is compiled when it is called.
     */
    @com.oracle.truffle.api.CompilerDirectives.TruffleBoundary
    public static Object capturingAs(Object original, Object copy, String[] openVariables)
    {
        if (!(original instanceof RawClosure closure))
        {
            return copy;
        }
        java.util.List<String> names = java.util.List.of(closure.capturedNames());
        Object[] values = new Object[openVariables.length];
        for (int i = 0; i < values.length; i++)
        {
            int captured = names.indexOf(openVariables[i]);
            values[i] = captured < 0 ? null : closure.capturedValues()[captured];
        }
        return new RawClosure(copy, values, openVariables, null);
    }
}
