package hernandez.kiwinative.kiwi.plugin;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Enumeration;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * The add-on store under files/plugins/: the bundle (a zip) verified and extracted to <id>/<version>/, and registry.json naming the one installed add-on.
 * The bundle's manifest says the abi, the oldest app and the binary's sha256 and size; nothing is moved into place before the binary matches them, and the
 * registry is written last, so a failed or interrupted install leaves the previous add-on as it was. Only manifest.json and bin/ are extracted; the bundle's
 * source tree stays in the bundle.
 */
public final class PluginStore {
    private PluginStore() {}

    private static final int MAX_MANIFEST = 64 * 1024;
    private static final long MARGIN = 64L << 20;
    private static final int MAX_ENTRIES = 100_000;

    /** The installed add-on: where its binary is */
    public static final class Installed {
        public final String id, version, sha256;
        public final File dir, binary;

        Installed(String id, String version, File dir, String entry, String sha256) {
            this.id = id; this.version = version; this.dir = dir; this.binary = new File(dir, entry); this.sha256 = sha256;
        }
    }

    /** Verifies and installs the bundle under root; returns what is installed. A bundle for another abi or a newer app, a damaged one, a full disk: IOException */
    public static Installed install(File bundle, File root, String hostAbi, long appVersion) throws IOException {
        try (ZipFile z = new ZipFile(bundle)) {
            ZipEntry me = z.getEntry("manifest.json");
            if (me == null) throw new IOException("The bundle has no manifest.json");
            PluginManifest m = PluginManifest.parse(new String(readLimited(z.getInputStream(me), MAX_MANIFEST), StandardCharsets.UTF_8));
            m.checkHost(hostAbi, appVersion);
            ZipEntry bin = z.getEntry(m.entry);
            if (bin == null || bin.isDirectory()) throw new IOException("The bundle lacks " + m.entry);
            Files.createDirectories(root.toPath());
            if (root.getUsableSpace() < m.size + MARGIN) throw new IOException("Not enough free space for the add-on");

            File idDir = new File(root, m.id), part = new File(idDir, m.version + ".part"), dest = new File(idDir, m.version);
            deleteTree(part);
            Files.createDirectories(part.toPath());
            try {
                int n = 0;
                for (Enumeration<? extends ZipEntry> e = z.entries(); e.hasMoreElements(); ) {
                    ZipEntry ze = e.nextElement();
                    if (++n > MAX_ENTRIES) throw new IOException("The bundle has too many files");
                    String name = ze.getName();
                    if (!PluginManifest.safeName(name)) throw new IOException("The bundle has an unsafe path");
                    if (ze.isDirectory() || !(name.equals("manifest.json") || name.startsWith("bin/"))) continue;
                    File out = new File(part, name);
                    if (!out.getCanonicalPath().startsWith(part.getCanonicalPath() + File.separator)) throw new IOException("The bundle has an unsafe path");
                    Files.createDirectories(out.getParentFile().toPath());
                    long cap = name.equals(m.entry) ? m.size : MAX_MANIFEST;
                    try (InputStream in = z.getInputStream(ze); OutputStream os = new FileOutputStream(out)) { copyLimited(in, os, cap); }
                }
                File bf = new File(part, m.entry);
                if (!bf.isFile() || bf.length() != m.size) throw new IOException("The add-on's size does not match its manifest");
                if (!sha256(bf).equals(m.sha256)) throw new IOException("The add-on does not match its checksum");
                if (!bf.setExecutable(true, false)) throw new IOException("Cannot make the add-on runnable");
                if (!bf.setWritable(false, false)) throw new IOException("Cannot make the add-on read-only");   // Android also refuses to load a library its own app can still change
                deleteTree(dest);
                Files.move(part.toPath(), dest.toPath(), StandardCopyOption.ATOMIC_MOVE);
            } catch (IOException | RuntimeException x) {
                deleteTree(part);
                throw x;
            }
            writeRegistry(root, m);
            File[] old = idDir.listFiles();
            if (old != null) for (File f : old) if (!f.getName().equals(m.version)) deleteTree(f);
            return new Installed(m.id, m.version, dest, m.entry, m.sha256);
        } catch (java.util.zip.ZipException x) {
            throw new IOException("The bundle is damaged: " + x.getMessage(), x);
        }
    }

    /** The installed add-on, or null when none is registered, the registry is damaged or its binary is gone */
    public static Installed current(File root) {
        File reg = new File(root, "registry.json");
        if (!reg.isFile() || reg.length() > MAX_MANIFEST) return null;
        try {
            Map<String, String> m = PluginJson.flat(new String(Files.readAllBytes(reg.toPath()), StandardCharsets.UTF_8));
            String id = m.get("id"), version = m.get("version"), entry = m.get("entry"), sha = m.get("sha256");
            if (!PluginManifest.validId(id) || !PluginManifest.validVersion(version) || entry == null || !PluginManifest.safeName(entry) || sha == null || !sha.matches("[0-9a-f]{64}")) return null;
            Installed i = new Installed(id, version, new File(new File(root, id), version), entry, sha);
            return i.binary.isFile() ? i : null;
        } catch (IOException e) {
            return null;
        }
    }

    /** Whether the installed library is still the one that was verified at install: its bytes hash to the registry's sha256 (read before every load) */
    public static boolean verify(Installed i) {
        try {
            return i.binary.isFile() && sha256(i.binary).equals(i.sha256);
        } catch (IOException e) {
            return false;
        }
    }

    /** Removes the add-on and its registry entry; true when there was one */
    public static boolean remove(File root) throws IOException {
        Installed i = current(root);
        File reg = new File(root, "registry.json");
        boolean had = reg.exists();
        if (i != null) deleteTree(new File(root, i.id));
        Files.deleteIfExists(reg.toPath());
        return had;
    }

    private static void writeRegistry(File root, PluginManifest m) throws IOException {
        String json = "{\"id\":" + PluginJson.quote(m.id) + ",\"version\":" + PluginJson.quote(m.version) + ",\"entry\":" + PluginJson.quote(m.entry) + ",\"sha256\":" + PluginJson.quote(m.sha256) + "}\n";
        File tmp = new File(root, "registry.json.tmp");
        Files.write(tmp.toPath(), json.getBytes(StandardCharsets.UTF_8));
        Files.move(tmp.toPath(), new File(root, "registry.json").toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
    }

    static String sha256(File f) throws IOException {
        MessageDigest md;
        try { md = MessageDigest.getInstance("SHA-256"); } catch (NoSuchAlgorithmException e) { throw new IOException(e); }
        try (InputStream in = Files.newInputStream(f.toPath())) {
            byte[] b = new byte[1 << 16];
            for (int n; (n = in.read(b)) > 0; ) md.update(b, 0, n);
        }
        StringBuilder s = new StringBuilder();
        for (byte x : md.digest()) s.append(String.format("%02x", x & 0xff));
        return s.toString();
    }

    private static byte[] readLimited(InputStream in, int max) throws IOException {
        try (InputStream i = in) {
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            copyLimited(i, o, max);
            return o.toByteArray();
        }
    }

    /** At most cap bytes: a longer entry (a zip bomb, or a binary longer than its manifest says) is refused */
    private static void copyLimited(InputStream in, OutputStream out, long cap) throws IOException {
        byte[] b = new byte[1 << 16];
        long total = 0;
        for (int n; (n = in.read(b)) > 0; ) {
            total += n;
            if (total > cap) throw new IOException("A file in the bundle is larger than it says");
            out.write(b, 0, n);
        }
    }

    static void deleteTree(File f) throws IOException {
        if (!Files.exists(f.toPath(), java.nio.file.LinkOption.NOFOLLOW_LINKS)) return;
        if (f.isDirectory() && !Files.isSymbolicLink(f.toPath())) {
            File[] k = f.listFiles();
            if (k != null) for (File c : k) deleteTree(c);
        }
        Files.delete(f.toPath());
    }
}
