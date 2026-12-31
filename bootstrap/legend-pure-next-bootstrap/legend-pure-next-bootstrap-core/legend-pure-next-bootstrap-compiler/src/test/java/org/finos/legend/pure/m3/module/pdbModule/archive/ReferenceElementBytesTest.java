// ©2026 JP Morgan Chase & Co. All rights reserved.
//
// Licensed under the Apache License, Version 2.0 (the "License");
// you may not use this file except in compliance with the License.
// You may obtain a copy of the License at
//
//     http://www.apache.org/licenses/LICENSE-2.0
//
// Unless required by applicable law or agreed to in writing, software
// distributed under the License is distributed on an "AS IS" BASIS,
// WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
// See the License for the specific language governing permissions and
// limitations under the License.

package org.finos.legend.pure.m3.module.pdbModule.archive;

import org.eclipse.collections.api.factory.Lists;
import org.finos.legend.pure.m3.pureLanguage.PureLanguageSerialization;
import org.junit.jupiter.api.Test;
import platform.pure.metamodel.PackageImpl;
import platform.pure.metamodel.PackageableElement;
import platform.pure.metamodel.extension.ProfileImpl;
import platform.pure.metamodel.extension.StereotypeImpl;
import platform.pure.metamodel.type.generics.UserDefinedPackageableGenericTypeImpl;

import java.util.HexFormat;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * The bytes of a package and of a profile that point to each other. The Pure writer is held to the same ones: when they
 * change here, {@code refPackageBytes} and {@code refProfileBytes} of archiveTests.pure change with them.
 */
public class ReferenceElementBytesTest
{
    private final PackageImpl pkg = new PackageImpl();
    private final ProfileImpl profile = new ProfileImpl();

    public ReferenceElementBytesTest()
    {
        this.pkg._classifierGenericType(anchor());
        this.pkg._name("myPkg");
        this.pkg._children(Lists.mutable.with(this.profile));
        this.profile._classifierGenericType(anchor());
        this.profile._name("myProf");
        this.profile._package(this.pkg);
        StereotypeImpl stereotype = new StereotypeImpl();
        stereotype._classifierGenericType(anchor());
        stereotype._value("st1");
        stereotype._profile(this.profile);
        this.profile._p_stereotypes(Lists.mutable.with(stereotype));
    }

    @Test
    public void testPackage()
    {
        assertEquals("180000001400140013000C0000000000000008000000040014000000100000003000000040000000000000010100000004000000D8FFFFFF040000000100000004000000060000006D7950726F660000050000006D79506B670000000800080000000400080000000400000001000000040000000C00000074657374416E63686F72475400000000",
                hex(this.pkg));
    }

    @Test
    public void testProfile()
    {
        assertEquals("1C000000000016001800170010000000000000000C000800000004001600000014000000540000006C0000007C00000000000001010000001400000000000E00140013000C000000080004000E000000100000001C0000005000000000000001C0FFFFFF0400000001000000280000000300000073743100D8FFFFFF040000000100000004000000050000006D79506B67000000060000006D7950726F6600000800080000000400080000000400000001000000040000000C00000074657374416E63686F72475400000000",
                hex(this.profile));
    }

    private static UserDefinedPackageableGenericTypeImpl anchor()
    {
        return new UserDefinedPackageableGenericTypeImpl()._name("testAnchorGT");
    }

    private static String hex(PackageableElement element)
    {
        return HexFormat.of().withUpperCase().formatHex(new PureLanguageSerialization().serialize(element).data());
    }
}
