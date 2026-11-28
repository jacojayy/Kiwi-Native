package hernandez.kiwinative.kiwi.plugin;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

/**
 * The two build properties (where the release index is, the public key that signs it) are stored in BuildConfig as a masked string, not as readable text, so
 * the address does not show in a plain strings dump of the app. This is only masking, not secrecy: what protects the download is the signature (PluginSignature),
 * the checksums and the app-private folder.
 */
public final class ExtConfig {
    private ExtConfig() {}

    /** What build.gradle does to a value: XOR with the build's own random mask (maskHex, made fresh for each build, in no source file), then Base64 */
    public static String encode(String plain, String maskHex) {
        return Base64.getEncoder().encodeToString(xor(plain.getBytes(StandardCharsets.UTF_8), mask(maskHex)));
    }

    /** The value back; "" for an empty or damaged one, or without a mask */
    public static String decode(String masked, String maskHex) {
        if (masked == null || masked.isEmpty()) return "";
        try {
            return new String(xor(Base64.getDecoder().decode(masked), mask(maskHex)), StandardCharsets.UTF_8);
        } catch (IllegalArgumentException e) {
            return "";
        }
    }

    private static byte[] mask(String hex) {
        if (hex == null || hex.length() < 16 || hex.length() % 2 != 0 || !hex.matches("[0-9a-f]+")) throw new IllegalArgumentException("mask");
        byte[] m = new byte[hex.length() / 2];
        for (int i = 0; i < m.length; i++) m[i] = (byte) Integer.parseInt(hex.substring(2 * i, 2 * i + 2), 16);
        return m;
    }

    private static byte[] xor(byte[] b, byte[] mask) {
        byte[] out = new byte[b.length];
        for (int i = 0; i < b.length; i++) out[i] = (byte) ((b[i] ^ mask[i % mask.length]) & 0xff);
        return out;
    }
}
