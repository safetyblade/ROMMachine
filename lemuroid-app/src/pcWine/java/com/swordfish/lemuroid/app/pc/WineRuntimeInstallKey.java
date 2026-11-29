package com.swordfish.lemuroid.app.pc;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Locale;

/** Cache identity for a manifest whose native links depend on the installed APK path. */
final class WineRuntimeInstallKey {
    private WineRuntimeInstallKey() {}

    static String compute(byte[] manifest, String nativeDirectory) throws NoSuchAlgorithmException {
        byte[] directory = nativeDirectory.getBytes(StandardCharsets.UTF_8);
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        digest.update("cartdeck-wine-runtime-v2".getBytes(StandardCharsets.US_ASCII));
        digest.update(ByteBuffer.allocate(4).putInt(manifest.length).array());
        digest.update(manifest);
        digest.update(ByteBuffer.allocate(4).putInt(directory.length).array());
        digest.update(directory);
        StringBuilder key = new StringBuilder(64);
        for (byte value : digest.digest()) {
            key.append(String.format(Locale.ROOT, "%02x", value & 255));
        }
        return key.toString();
    }
}
