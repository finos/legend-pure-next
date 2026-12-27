// Copyright 2026 Goldman Sachs
// ©2026 JP Morgan Chase & Co. All rights reserved.
//
// Licensed under the Apache License, Version 2.0 (the "License");
// you may not use this file except in compliance with the License.
// You may obtain a copy of the License at
//
//      http://www.apache.org/licenses/LICENSE-2.0

package org.finos.legend.pure.truffle.execution.natives.lang;

import com.oracle.truffle.api.CompilerDirectives.TruffleBoundary;
import com.oracle.truffle.api.frame.VirtualFrame;
import com.oracle.truffle.api.nodes.NodeInfo;
import org.finos.legend.pure.truffle.execution.ast.PureNode;
import org.finos.legend.pure.truffle.execution.types.RawClosure;
import org.finos.legend.pure.truffle.execution.ast.call.RawLambdaCallNode;
import org.finos.legend.pure.truffle.execution.PureStackFormatter;
import org.finos.legend.pure.truffle.execution.TruffleInstanceFactory;
import org.finos.legend.pure.truffle.compiler.module.MetadataAccess;
import org.finos.legend.pure.truffle.compiler.helper._Any;
import org.finos.legend.pure.truffle.execution.types.ObjectSequence;
import org.finos.legend.pure.truffle.execution.types.PureSequence;

/**
 * {@code tryEval(Function<{->V[m]}>[1]) : TryResult<V|m>[1]} — run the closure
 * and return a TryResult carrying either the closure's return (success) or a
 * captured Error with message + Pure stack frames (failure).
 *
 * <p>Used by the Pure test runners ({@code runTests}, {@code runPCTTests}) so
 * a single failing test doesn't unwind the whole run.</p>
 */
@NodeInfo(shortName = "tryEval")
public final class TryEvalNode extends PureNode
{
    private static final String TRY_RESULT_PATH = "platform::pure::functions::lang::TryResult";
    private static final String ERROR_PATH = "platform::pure::functions::lang::Error";
    private static final String LAMBDA_PATH = "platform::pure::metamodel::function::LambdaFunction";
    private static final String STACK_HEADER = "\nPure stack trace:";

    @Child
    private PureNode fnArg;

    @Child
    private RawLambdaCallNode bodyCallNode = new RawLambdaCallNode();

    public TryEvalNode(PureNode fnArg)
    {
        this.fnArg = fnArg;
    }

    @Override
    public Object executeGeneric(VirtualFrame frame)
    {
        return doTryEval(fnArg.executeGeneric(frame), getResolver());
    }

    @TruffleBoundary
    private Object doTryEval(Object rawFn, MetadataAccess resolver)
    {
        Object tryResult = TruffleInstanceFactory.createInstance(TRY_RESULT_PATH, resolver);
        try
        {
            Object value = invokeClosure(rawFn);
            _Any.write(tryResult, "value", value);
        }
        catch (Throwable t)
        {
            _Any.write(tryResult, "failure", buildError(t, this, resolver));
        }
        return tryResult;
    }

    private Object invokeClosure(Object rawFn)
    {
        if (rawFn instanceof RawClosure rc)
        {
            return bodyCallNode.call(rc);
        }
        if (_Any.pureTypeIs(rawFn, LAMBDA_PATH))
        {
            return bodyCallNode.call(new RawClosure(rawFn, new Object[0], new String[0], null));
        }
        throw new RuntimeException("tryEval: argument is not a function: "
                + (rawFn == null ? "null" : rawFn.getClass().getName()));
    }

    private static Object buildError(Throwable t, PureNode catching, MetadataAccess resolver)
    {
        Object error = TruffleInstanceFactory.createInstance(ERROR_PATH, resolver);
        String msg = t.getMessage() != null ? t.getMessage() : t.getClass().getName();
        // Strip "\nPure stack trace:..." suffix — frames live in Error.stack
        // now; the message shouldn't duplicate the stack.
        int idx = msg.indexOf(STACK_HEADER);
        if (idx >= 0)
        {
            msg = msg.substring(0, idx);
        }
        _Any.write(error, "message", msg);
        java.util.List<String> frames = PureStackFormatter.frames(t, catching);
        _Any.write(error, "stack",
                frames.isEmpty() ? PureSequence.EMPTY : new ObjectSequence(frames.toArray()));
        return error;
    }
}
