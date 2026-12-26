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

package org.finos.legend.pure.truffle.execution.ast;

import com.oracle.truffle.api.exception.AbstractTruffleException;
import com.oracle.truffle.api.nodes.Node;

/**
 * Truffle-native exception for Pure runtime errors.
 * Carries the source Node location so Truffle builds proper guest language stack traces
 * with Pure file:line information.
 *
 * Use subclasses for specific error categories:
 * <ul>
 *   <li>{@link AssertionError} — Pure assert/assertEquals failures</li>
 *   <li>{@link PureException} — general runtime errors (unknown variable, toOne, cast, etc.)</li>
 * </ul>
 */
public class PureException extends AbstractTruffleException
{
    public PureException(String message, Node location)
    {
        super(message, location);
    }

    /** A Java exception, placed at the node it was raised by. */
    public PureException(String message, Throwable cause, Node location)
    {
        super(message, cause, UNLIMITED_STACK_TRACE, location);
    }

    /** Pure assertion failure — thrown by assert/assertEquals/assertIs. */
    public static final class AssertionError extends PureException
    {
        public AssertionError(String message, Node location)
        {
            super(message, location);
        }
    }
}
