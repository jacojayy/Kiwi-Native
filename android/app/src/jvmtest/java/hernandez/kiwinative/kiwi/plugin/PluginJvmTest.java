// KIWI: the add-on store, download, wire and routing rules on the JVM; dm/tools/tests/test_android_plugin.py compiles and runs it
package hernandez.kiwinative.kiwi.plugin;

import com.sun.net.httpserver.HttpServer;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InterruptedIOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.Random;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * The rules of the add-on pieces that need no phone (no argument; prints "ok" or throws):
 * <ul>
 * <li>an install: the binary extracted and runnable, the registry naming it, an update replacing the old version, remove clearing both;</li>
 * <li>refused, with the previous install untouched: a wrong checksum, a wrong size, another abi, a newer app needed, a path that leaves the folder, no manifest,
 *     a damaged zip, a binary longer than its manifest says;</li>
 * <li>a damaged registry or a registry whose binary is gone reads as nothing installed;</li>
 * <li>the download: whole, continued from a partial file, restarted when the server ignores Range, cancelled and kept, plain http refused off loopback;</li>
 * <li>the index's signature: valid, a changed index, a changed or wrong-key signature, a junk key; the masked build properties;</li>
 * <li>the release index: its fields, which version is newer (0.10 after 0.9), what it refuses;</li>
 * <li>the routing: a title with a profile stays on the primary path, any other goes to the add-on, set up first when it is not there.</li>
 * </ul>
 */
public final class PluginJvmTest {
    private static final String ABI = "arm64-v8a";

    private static void check(boolean ok, String what) { if (!ok) throw new AssertionError(what); }

    private static void refused(IOException x, String what) { check(x != null, what + ": refused"); }

    private static String hex(byte[] b) throws Exception {
        StringBuilder s = new StringBuilder();
        for (byte x : MessageDigest.getInstance("SHA-256").digest(b)) s.append(String.format("%02x", x & 0xff));
        return s.toString();
    }

    private static String manifest(String version, String abi, long minApp, String sha, long size) {
        return "{\"id\":\"ext\",\"version\":\"" + version + "\",\"abi\":\"" + abi + "\",\"upstream_commit\":\"0123abc\",\"sha256\":\"" + sha + "\",\"min_app\":" + minApp
            + ",\"size\":" + size + ",\"entry\":\"bin/" + ABI + "/ext-daemon\"}";
    }

    private static File bundle(File f, String manifest, byte[] bin, String... extra) throws Exception {
        try (ZipOutputStream z = new ZipOutputStream(new FileOutputStream(f))) {
            if (manifest != null) put(z, "manifest.json", manifest.getBytes(StandardCharsets.UTF_8));
            if (bin != null) put(z, "bin/" + ABI + "/ext-daemon", bin);
            put(z, "src/core/readme.txt", "source".getBytes(StandardCharsets.UTF_8));
            for (String e : extra) put(z, e, "x".getBytes(StandardCharsets.UTF_8));
        }
        return f;
    }

    private static void put(ZipOutputStream z, String name, byte[] b) throws IOException {
        z.putNextEntry(new ZipEntry(name));
        z.write(b);
        z.closeEntry();
    }

    private static byte[] bytes(int n, int seed) { byte[] b = new byte[n]; new Random(seed).nextBytes(b); return b; }

    private static IOException install(File bundle, File root, String abi, long app) {
        try { PluginStore.install(bundle, root, abi, app); return null; } catch (IOException e) { return e; }
    }

    static void store(File d) throws Exception {
        File root = new File(d, "plugins");
        byte[] v1 = bytes(300_000, 1), v2 = bytes(310_000, 2);
        PluginStore.Installed i = PluginStore.install(bundle(new File(d, "a.knp"), manifest("0.1.0", ABI, 3, hex(v1), v1.length), v1), root, ABI, 5);
        check(i.id.equals("ext") && i.version.equals("0.1.0"), "install: id and version");
        check(Arrays.equals(Files.readAllBytes(i.binary.toPath()), v1), "install: the binary's bytes");
        check(i.binary.canExecute() && !i.binary.canWrite(), "install: runnable, and read-only");
        check(PluginStore.verify(i), "verify: the installed library matches its checksum");
        check(!new File(i.dir, "src").exists(), "install: the source tree stays in the bundle");
        check(i.binary.equals(new File(root, "ext/0.1.0/bin/" + ABI + "/ext-daemon")), "install: where the binary is");
        PluginStore.Installed cur = PluginStore.current(root);
        check(cur != null && cur.version.equals("0.1.0") && cur.binary.equals(i.binary), "registry names it");

        // refusals leave the install as it was
        IOException x = install(bundle(new File(d, "b.knp"), manifest("0.2.0", ABI, 3, hex(v1), v2.length), v2), root, ABI, 5);
        refused(x, "wrong checksum");
        check(x.getMessage().contains("checksum"), "wrong checksum: says so");
        refused(install(bundle(new File(d, "c.knp"), manifest("0.2.0", ABI, 3, hex(v2), v2.length + 1), v2), root, ABI, 5), "wrong size");
        refused(install(bundle(new File(d, "c2.knp"), manifest("0.2.0", ABI, 3, hex(v2), v2.length - 1), v2), root, ABI, 5), "a binary longer than its manifest says");
        File good2 = bundle(new File(d, "e.knp"), manifest("0.2.0", ABI, 9, hex(v2), v2.length), v2);
        refused(install(good2, root, ABI, 5), "app too old");
        refused(install(good2, root, "x86_64", 99), "another abi");
        refused(install(bundle(new File(d, "f.knp"), manifest("0.2.0", ABI, 3, hex(v2), v2.length), v2, "bin/../../evil"), root, ABI, 5), "path leaving the folder");
        refused(install(bundle(new File(d, "g.knp"), null, v2), root, ABI, 5), "no manifest");
        refused(install(bundle(new File(d, "h.knp"), manifest("0.2.0", ABI, 3, hex(v2), v2.length), null), root, ABI, 5), "no binary");
        File junk = new File(d, "junk.knp");
        Files.write(junk.toPath(), bytes(1000, 3));
        refused(install(junk, root, ABI, 5), "a damaged zip");
        check(!new File(root, "evil").exists() && !new File(d, "evil").exists(), "nothing written outside");
        cur = PluginStore.current(root);
        check(cur != null && cur.version.equals("0.1.0") && Arrays.equals(Files.readAllBytes(cur.binary.toPath()), v1), "refusals leave the install");
        check(!new File(root, "ext/0.2.0.part").exists() && !new File(root, "ext/0.2.0").exists(), "refusals leave no part folder");

        // a library changed after install is caught before it is loaded
        File bin = cur.binary;
        check(bin.setWritable(true) && Files.write(bin.toPath(), bytes(300_000, 99)) != null, "tamper: changed");
        check(!PluginStore.verify(cur), "verify: a changed library is refused");
        PluginStore.install(bundle(new File(d, "a2.knp"), manifest("0.1.0", ABI, 3, hex(v1), v1.length), v1), root, ABI, 5);
        cur = PluginStore.current(root);
        check(cur != null && PluginStore.verify(cur), "verify: installing again puts the right library back");

        // update replaces the old version
        PluginStore.install(bundle(new File(d, "u.knp"), manifest("0.2.0", ABI, 3, hex(v2), v2.length), v2), root, ABI, 5);
        cur = PluginStore.current(root);
        check(cur != null && cur.version.equals("0.2.0"), "update: registry");
        check(!new File(root, "ext/0.1.0").exists() && new File(root, "ext/0.2.0").isDirectory(), "update: old version removed");

        // a bad registry reads as nothing
        File reg = new File(root, "registry.json");
        Files.write(reg.toPath(), "{\"id\":\"../x\",\"version\":\"1\",\"entry\":\"bin/a\"}".getBytes(StandardCharsets.UTF_8));
        check(PluginStore.current(root) == null, "registry with a path in its id");
        Files.write(reg.toPath(), "{\"id\":\"ext\",\"version\":\"0.2.0\",\"entry\":\"../../a\"}".getBytes(StandardCharsets.UTF_8));
        check(PluginStore.current(root) == null, "registry with a path in its entry");
        Files.write(reg.toPath(), "not json".getBytes(StandardCharsets.UTF_8));
        check(PluginStore.current(root) == null, "damaged registry");
        Files.write(reg.toPath(), "{\"id\":\"ext\",\"version\":\"9.9.9\",\"entry\":\"bin/arm64-v8a/ext-daemon\"}".getBytes(StandardCharsets.UTF_8));
        check(PluginStore.current(root) == null, "registry whose binary is gone");

        PluginStore.install(bundle(new File(d, "u2.knp"), manifest("0.3.0", ABI, 3, hex(v2), v2.length), v2), root, ABI, 5);
        check(PluginStore.remove(root), "remove: there was one");
        check(PluginStore.current(root) == null && !new File(root, "ext").exists() && !reg.exists(), "remove clears both");
        check(!PluginStore.remove(root), "remove: nothing the second time");
    }

    static void json() throws Exception {
        check(PluginJson.flat("{\"a\":\"x\\\"y\\u0041\",\"b\":12, \"c\":null}").get("a").equals("x\"yA"), "json: escapes");
        for (String bad : new String[] {"", "{", "{\"a\":1,\"a\":2}", "{\"a\":[1]}", "{\"a\":{}}", "{\"a\":1} x", "{\"a\":01x}", "[1]", "{\"a\":\"\\q\"}"})
            try { PluginJson.flat(bad); throw new AssertionError("json: accepted " + bad); } catch (IOException expected) { /* refused */ }
        check(PluginJson.flat("{\"k\":" + PluginJson.quote("q\"\\\n\u0001") + "}").get("k").equals("q\"\\\n\u0001"), "json: quote round trip");
        try { PluginManifest.parse("{\"id\":\"../x\",\"version\":\"1\",\"abi\":\"arm64-v8a\",\"upstream_commit\":\"0123abc\",\"sha256\":\"" + "0".repeat(64) + "\",\"min_app\":1,\"size\":5,\"entry\":\"bin/arm64-v8a/d\"}"); throw new AssertionError("manifest: bad id"); } catch (IOException expected) { /* refused */ }
        try { PluginManifest.parse("{\"id\":\"ext\",\"version\":\"1\",\"abi\":\"arm64-v8a\",\"upstream_commit\":\"0123abc\",\"sha256\":\"" + "0".repeat(64) + "\",\"min_app\":1,\"size\":5,\"entry\":\"bin/x86_64/d\"}"); throw new AssertionError("manifest: entry outside the abi's folder"); } catch (IOException expected) { /* refused */ }
    }

    static void download(File d) throws Exception {
        byte[] data = bytes(2_000_000, 7);
        AtomicInteger honorRange = new AtomicInteger(1), requests = new AtomicInteger();
        HttpServer s = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        s.createContext("/f", ex -> {
            requests.incrementAndGet();
            String r = ex.getRequestHeaders().getFirst("Range");
            int from = 0;
            if (r != null && honorRange.get() == 1) from = Integer.parseInt(r.replace("bytes=", "").replace("-", ""));
            if (from > 0) {
                ex.getResponseHeaders().add("Content-Range", "bytes " + from + "-" + (data.length - 1) + "/" + data.length);
                ex.sendResponseHeaders(206, data.length - from);
            } else {
                ex.sendResponseHeaders(200, data.length);
            }
            ex.getResponseBody().write(data, from, data.length - from);
            ex.close();
        });
        s.start();
        try {
            URL u = new URL("http://127.0.0.1:" + s.getAddress().getPort() + "/f");
            File out = new File(d, "dl/a.knp");
            PluginDownload.fetch(u, out, null, null);
            check(Arrays.equals(Files.readAllBytes(out.toPath()), data), "download: whole");

            File part = new File(d, "dl/b.knp");
            Files.write(part.toPath(), Arrays.copyOf(data, 700_000));
            long[] first = {-1};
            PluginDownload.fetch(u, part, (done, total) -> { if (first[0] < 0) first[0] = done; check(total == data.length, "download: total"); }, null);
            check(first[0] == 700_000, "download: continued from the partial file");
            check(Arrays.equals(Files.readAllBytes(part.toPath()), data), "download: continued bytes");

            honorRange.set(0);
            File ign = new File(d, "dl/c.knp");
            Files.write(ign.toPath(), Arrays.copyOf(data, 100));
            PluginDownload.fetch(u, ign, null, null);
            check(Arrays.equals(Files.readAllBytes(ign.toPath()), data), "download: restarted when Range is ignored");

            honorRange.set(1);
            File cut = new File(d, "dl/d.knp");
            try {
                PluginDownload.fetch(u, cut, (done, total) -> { }, () -> cut.length() > 300_000);
                throw new AssertionError("download: not cancelled");
            } catch (InterruptedIOException expected) { /* cancelled */ }
            check(cut.length() > 0 && cut.length() < data.length, "download: the partial file is kept");
            PluginDownload.fetch(u, cut, null, null);
            check(Arrays.equals(Files.readAllBytes(cut.toPath()), data), "download: resumed after a cancel");

            File whole = new File(d, "dl/e.knp");
            Files.write(whole.toPath(), data);
            int before = requests.get();
            PluginDownload.fetch(u, whole, null, null);   // the server answers 416-like (from == length) with an empty 206 or a restart; the file must end whole
            check(requests.get() > before && Arrays.equals(Files.readAllBytes(whole.toPath()), data), "download: an already complete file stays whole");
        } finally {
            s.stop(0);
        }
        try { PluginDownload.fetch(new URL("http://example.invalid/f"), new File(d, "dl/z"), null, null); throw new AssertionError("http accepted"); }
        catch (IOException expected) { check(expected.getMessage().contains("https"), "download: plain http refused"); }
    }

    static void signature() throws Exception {
        java.security.KeyPairGenerator g = java.security.KeyPairGenerator.getInstance("EC");
        g.initialize(new java.security.spec.ECGenParameterSpec("secp256r1"));
        java.security.KeyPair kp = g.generateKeyPair(), other = g.generateKeyPair();
        byte[] data = "{\"id\":\"ext\"}".getBytes(StandardCharsets.UTF_8);
        java.security.Signature s = java.security.Signature.getInstance("SHA256withECDSA");
        s.initSign(kp.getPrivate());
        s.update(data);
        byte[] sig = s.sign();
        String pub = java.util.Base64.getEncoder().encodeToString(kp.getPublic().getEncoded());
        PluginSignature.verify(data, sig, pub);
        byte[] changed = data.clone();
        changed[3] ^= 1;
        byte[] badSig = sig.clone();
        badSig[badSig.length - 1] ^= 1;
        for (Object[] c : new Object[][] {{changed, sig, pub}, {data, badSig, pub}, {data, sig, java.util.Base64.getEncoder().encodeToString(other.getPublic().getEncoded())},
                {data, sig, "not a key"}, {data, new byte[0], pub}, {data, sig, ""}})
            try { PluginSignature.verify((byte[]) c[0], (byte[]) c[1], (String) c[2]); throw new AssertionError("signature accepted"); } catch (IOException expected) { /* refused */ }
        String m1 = "00112233445566778899aabbccddeeff", m2 = "ffeeddccbbaa99887766554433221100";
        String url = "https://example.org/a/index.json";
        check(ExtConfig.decode(ExtConfig.encode(url, m1), m1).equals(url), "config: mask round trip");
        check(!ExtConfig.encode(url, m1).contains("example") && !ExtConfig.encode(url, m1).equals(ExtConfig.encode(url, m2)), "config: masked, and another mask gives another text");
        check(!ExtConfig.decode(ExtConfig.encode(url, m1), m2).equals(url) && ExtConfig.decode("", m1).isEmpty() && ExtConfig.decode("%%%", m1).isEmpty(), "config: wrong mask or damaged text does not read back");
        check(ExtConfig.decode(ExtConfig.encode(url, m1), "").isEmpty() && ExtConfig.decode(ExtConfig.encode(url, m1), "zz").isEmpty(), "config: no usable mask reads as empty");
        try { ExtConfig.encode(url, ""); throw new AssertionError("config: encoded without a mask"); } catch (IllegalArgumentException expected) { /* refused */ }
    }

    static void index() throws Exception {
        String sha = "ab".repeat(32);
        PluginIndex ix = PluginIndex.parse("{\"id\":\"ext\",\"version\":\"0.10.0\",\"abi\":\"arm64-v8a\",\"url\":\"https://example.org/ext-0.10.0.knp\",\"bundle_sha256\":\"" + sha.toUpperCase() + "\",\"size\":5,\"min_app\":2}");
        check(ix.bundleSha256.equals(sha) && ix.minApp == 2 && ix.size == 5, "index: fields");
        check(ix.newerThan("0.9.0") && !ix.newerThan("0.10") && !ix.newerThan("0.10.0") && !ix.newerThan("0.10.1") && !ix.newerThan("1.0"), "index: 0.10 is after 0.9");
        check(PluginIndex.compare("1.0", "1.0.0") == 0 && PluginIndex.compare("1.0.1", "1.0") > 0, "index: a missing part is 0");
        String ok = "{\"id\":\"ext\",\"version\":\"1\",\"abi\":\"arm64-v8a\",\"url\":\"https://e.org/a\",\"bundle_sha256\":\"" + sha + "\",\"size\":5,\"min_app\":0}";
        PluginIndex.parse(ok);
        for (String bad : new String[] {ok.replace("https://", "http://"), ok.replace("\"size\":5", "\"size\":0"), ok.replace(sha, "zz"), ok.replace("\"id\":\"ext\"", "\"id\":\"../x\""),
                ok.replace("\"min_app\":0", "\"min_app\":-1"), ok.replace("\"abi\":\"arm64-v8a\",", ""), "{}"})
            try { PluginIndex.parse(bad); throw new AssertionError("index accepted " + bad); } catch (IOException expected) { /* refused */ }
    }

    static void route() {
        check(PluginRoute.decide(true, false) == PluginRoute.Outcome.RUN_PRIMARY && PluginRoute.decide(true, true) == PluginRoute.Outcome.RUN_PRIMARY, "route: supported runs on the primary path");
        check(PluginRoute.decide(false, true) == PluginRoute.Outcome.RUN_EXTENDED, "route: unsupported, installed");
        check(PluginRoute.decide(false, false) == PluginRoute.Outcome.INSTALL_FIRST, "route: unsupported, not installed: set up first");
    }

    public static void main(String[] args) throws Exception {
        File d = Files.createTempDirectory("plugin-test").toFile();
        try {
            json(); store(d); download(d); signature(); index(); route();
        } finally {
            PluginStore.deleteTree(d);
        }
        System.out.println("ok");
    }
}
