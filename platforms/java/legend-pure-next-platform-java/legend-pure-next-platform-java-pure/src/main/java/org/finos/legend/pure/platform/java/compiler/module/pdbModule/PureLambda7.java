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

/** A Pure lambda value of seven parameters: see {@link PureLambdaValue}. */
public abstract class PureLambda7 extends PureLambdaValue implements org.finos.legend.pure.platform.java.runtime.PureFunction7
{
    @Override
    public abstract Object apply(Object first, Object second, Object third, Object fourth, Object fifth, Object sixth, Object seventh);
}
