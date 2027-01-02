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

package org.finos.legend.pure.platform.java.compiler.module.pdbModule;

import org.finos.legend.pure.m3.platform.pure.metamodel.function.LambdaFunction;
import org.finos.legend.pure.m3.platform.pure.metamodel.function.LambdaFunctionValue;

import java.util.Collections;
import java.util.Map;
import java.util.function.Supplier;

/**
 * A Pure lambda VALUE on the Java platform: the translator emits one anonymous subclass of {@link PureLambda0} ..
 * {@link PureLambda7} for each lambda that anything may read (one stored, returned, or passed to a user function).
 *
 * <p>The object is the Java closure and nothing more: its only state is what the lambda captured, as javac keeps
 * it. Calling it is a virtual call on the subclass. It is also a {@code LambdaFunction}: every metamodel method
 * (the generated {@link LambdaFunctionValue}) forwards to {@link #_ast()}, which finds the lambda in the metadata by
 * where it was written ({@link #_owner()}, {@link #_index()}) the first time one is called. So metadata costs
 * whoever reads it, and a program that only calls its lambdas never pays for it.</p>
 *
 * <p>NO FIELD HERE MAY BE VISIBLE TO A SUBCLASS: inside the anonymous class a name is looked up among inherited
 * members before the enclosing method's locals, so a protected or public field named like a Pure variable would
 * silently capture every use of that variable in the lambda body.</p>
 */
public abstract class PureLambdaValue extends LambdaFunctionValue implements Supplier<Object>
{
    private LambdaFunction ast;

    /** The function the lambda is written in. */
    public abstract String _owner();

    /** Its index among that function's lambdas ({@code lambdasInFunction}). */
    public abstract long _index();

    /** What it captured, by name ({@code openVariableValues}): overridden by a lambda that captures something. */
    public Map<?, ?> _captures()
    {
        return Collections.emptyMap();
    }

    @Override
    public final LambdaFunction _ast()
    {
        if (ast == null)
        {
            ast = (LambdaFunction) PureLambda.astOf(_owner(), _index());
        }
        return ast;
    }

    /** A copy is one of the definition, and has what this lambda captured. */
    @Override
    public LambdaFunction _copy()
    {
        return (LambdaFunction) PureLambda.capturing(super._copy(), _captures());
    }

    /** Only a lambda of no parameter is called this way ({@link PureLambda0}). */
    @Override
    public Object get()
    {
        throw new ClassCastException(this + " takes parameters: it cannot be called without any");
    }

    @Override
    public String toString()
    {
        return _owner() + "$lambda/" + _index();
    }
}
