package hernandez.kiwinative.kiwi.plugin;

import java.io.IOException;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.PublicKey;
import java.security.Signature;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;

/**
 * The release index must carry a signature (index.json.sig: ECDSA P-256 with SHA-256, DER) made with the private key that only the release pipeline holds;
 * the app holds the public key. The index names the bundle's sha256, the bundle's manifest the library's, so one signature covers the chain: a changed index,
 * bundle or library, from a hijacked download address or a replaced release file, is refused before anything is installed.
 */
public final class PluginSignature {
    private PluginSignature() {}

    /** keyBase64: the X.509 SubjectPublicKeyInfo of the public key, in Base64; IOException unless the signature is valid for data */
    public static void verify(byte[] data, byte[] signature, String keyBase64) throws IOException {
        try {
            PublicKey key = KeyFactory.getInstance("EC").generatePublic(new X509EncodedKeySpec(Base64.getDecoder().decode(keyBase64.trim())));
            Signature s = Signature.getInstance("SHA256withECDSA");
            s.initVerify(key);
            s.update(data);
            if (!s.verify(signature)) throw new IOException("The release index is not signed by the expected key");
        } catch (GeneralSecurityException | IllegalArgumentException e) {
            throw new IOException("The release index's signature cannot be checked", e);
        }
    }
}
