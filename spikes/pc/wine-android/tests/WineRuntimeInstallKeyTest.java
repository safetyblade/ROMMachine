package com.swordfish.lemuroid.app.pc;

import java.nio.charset.StandardCharsets;

public final class WineRuntimeInstallKeyTest {
    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    public static void main(String[] args) throws Exception {
        byte[] manifest = "N\tsha\tpath\tlib\t1\n".getBytes(StandardCharsets.UTF_8);
        String first = WineRuntimeInstallKey.compute(manifest, "/data/app/old/lib/arm64");
        require(first.matches("[0-9a-f]{64}"), "safe versioned directory name");
        require(first.equals("64cc649141842d343804ec975f6f9247a9f6083334763e7a8b7b9a2589efce19"),
                "runtime status and installer share the golden install key");
        require(first.equals(WineRuntimeInstallKey.compute(manifest.clone(), "/data/app/old/lib/arm64")),
                "unchanged install reuses existing runtime");
        require(!first.equals(WineRuntimeInstallKey.compute(manifest, "/data/app/new/lib/arm64")),
                "install-over relocation stages a new runtime");
        require(!first.equals(WineRuntimeInstallKey.compute(new byte[]{1}, "/data/app/old/lib/arm64")),
                "new manifest stages a new runtime");
        require(!WineRuntimeInstallKey.compute(new byte[]{'a'}, "bc").equals(
                WineRuntimeInstallKey.compute(new byte[]{'a', 'b'}, "c")),
                "length-framed inputs cannot be ambiguously concatenated");
        System.out.println("PASS: Wine runtime install key");
    }
}
