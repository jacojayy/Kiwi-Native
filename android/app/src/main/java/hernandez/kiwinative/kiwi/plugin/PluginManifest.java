package hernandez.kiwinative.kiwi.plugin;

import java.io.IOException;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * manifest.json of an add-on bundle: id, version, abi, upstream_commit, sha256 (of the binary), min_app, size (of the binary) and entry (the binary's path in
 * the bundle). Every field is checked on parse, because id, version and entry become paths on the phone.
 */
public final class PluginManifest {
    private static final Pattern ID = Pattern.compile("[a-z0-9_-]{1,32}");
    private static final Pattern VERSION = Pattern.compile("[0-9A-Za-z._-]{1,32}");
    private static final Pattern ABI = Pattern.compile("[a-z0-9_-]{1,32}");
    private static final Pattern HEX64 = Pattern.compile("[0-9a-f]{64}");
    private static final Pattern COMMIT = Pattern.compile("[0-9a-f]{7,40}");

    public final String id, version, abi, upstreamCommit, sha256, entry;
    public final long minApp, size;

    private PluginManifest(String id, String version, String abi, String upstreamCommit, String sha256, String entry, long minApp, long size) {
        this.id = id; this.version = version; this.abi = abi; this.upstreamCommit = upstreamCommit; this.sha256 = sha256; this.entry = entry;
        this.minApp = minApp; this.size = size;
    }

    public static boolean validId(String s) { return s != null && ID.matcher(s).matches(); }
    public static boolean validVersion(String s) { return s != null && VERSION.matcher(s).matches() && !s.equals(".") && !s.equals(".."); }

    public static PluginManifest parse(String json) throws IOException {
        Map<String, String> m = PluginJson.flat(json);
        String id = need(m, "id"), version = need(m, "version"), abi = need(m, "abi"), commit = need(m, "upstream_commit");
        String sha = need(m, "sha256").toLowerCase(java.util.Locale.ROOT), entry = need(m, "entry");
        if (!validId(id)) throw new IOException("manifest: bad id");
        if (!validVersion(version)) throw new IOException("manifest: bad version");
        if (!ABI.matcher(abi).matches()) throw new IOException("manifest: bad abi");
        if (!COMMIT.matcher(commit).matches()) throw new IOException("manifest: bad upstream_commit");
        if (!HEX64.matcher(sha).matches()) throw new IOException("manifest: bad sha256");
        if (!safeName(entry) || !entry.startsWith("bin/" + abi + "/") || entry.endsWith("/")) throw new IOException("manifest: bad entry");
        long minApp = number(m, "min_app"), size = number(m, "size");
        if (size <= 0) throw new IOException("manifest: bad size");
        return new PluginManifest(id, version, abi, commit, sha, entry, minApp, size);
    }

    /** The host's checks before anything is extracted or started: its abi, and an app new enough (min_app) */
    public void checkHost(String hostAbi, long appVersion) throws IOException {
        if (!abi.equals(hostAbi)) throw new IOException("This add-on is for " + abi + ", this phone runs " + hostAbi);
        if (appVersion < minApp) throw new IOException("This add-on needs app version " + minApp + " or newer");
    }

    /** A relative path that stays where it is put: no leading /, no backslash, no empty, . or .. segment */
    static boolean safeName(String n) {
        if (n.isEmpty() || n.startsWith("/") || n.indexOf('\\') >= 0 || n.indexOf('\0') >= 0) return false;
        for (String seg : n.endsWith("/") ? n.substring(0, n.length() - 1).split("/", -1) : n.split("/", -1))
            if (seg.isEmpty() || seg.equals(".") || seg.equals("..")) return false;
        return true;
    }

    private static String need(Map<String, String> m, String k) throws IOException {
        String v = m.get(k);
        if (v == null || v.isEmpty() || v.equals("null")) throw new IOException("manifest: " + k + " missing");
        return v;
    }

    private static long number(Map<String, String> m, String k) throws IOException {
        try { long v = Long.parseLong(need(m, k)); if (v < 0) throw new IOException("manifest: bad " + k); return v; }
        catch (NumberFormatException e) { throw new IOException("manifest: bad " + k); }
    }
}
