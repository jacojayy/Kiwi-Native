package hernandez.kiwinative.kiwi.plugin;

import java.io.IOException;
import java.util.Map;

/**
 * The release index the app asks first (a small JSON file next to the bundles): id, version, abi, url (https, the bundle), bundle_sha256 (of the bundle file, so a
 * damaged or swapped download is refused before anything is read from it), size (of the bundle) and min_app. Which version is newer is decided here.
 */
public final class PluginIndex {
    public final String id, version, abi, url, bundleSha256;
    public final long size, minApp;

    private PluginIndex(String id, String version, String abi, String url, String sha, long size, long minApp) {
        this.id = id; this.version = version; this.abi = abi; this.url = url; this.bundleSha256 = sha; this.size = size; this.minApp = minApp;
    }

    public static PluginIndex parse(String json) throws IOException {
        Map<String, String> m = PluginJson.flat(json);
        String id = m.get("id"), version = m.get("version"), abi = m.get("abi"), url = m.get("url"), sha = m.get("bundle_sha256");
        if (!PluginManifest.validId(id)) throw new IOException("index: bad id");
        if (!PluginManifest.validVersion(version)) throw new IOException("index: bad version");
        if (abi == null || !abi.matches("[a-z0-9_-]{1,32}")) throw new IOException("index: bad abi");
        if (url == null || !url.startsWith("https://") || url.length() > 2048 || url.indexOf(' ') >= 0) throw new IOException("index: bad url");
        if (sha == null || !sha.toLowerCase(java.util.Locale.ROOT).matches("[0-9a-f]{64}")) throw new IOException("index: bad bundle_sha256");
        return new PluginIndex(id, version, abi, url, sha.toLowerCase(java.util.Locale.ROOT), number(m, "size", 1), number(m, "min_app", 0));
    }

    /** Whether this release is newer than the installed version */
    public boolean newerThan(String installed) { return compare(version, installed) > 0; }

    /** Dotted versions: numbers compare as numbers (0.10 after 0.9), a missing part is 0, other text compares as text */
    static int compare(String a, String b) {
        String[] x = a.split("[.-]"), y = b.split("[.-]");
        for (int i = 0; i < Math.max(x.length, y.length); i++) {
            String p = i < x.length ? x[i] : "0", q = i < y.length ? y[i] : "0";
            boolean pn = p.matches("[0-9]{1,18}"), qn = q.matches("[0-9]{1,18}");
            int c = pn && qn ? Long.compare(Long.parseLong(p), Long.parseLong(q)) : p.compareTo(q);
            if (c != 0) return c;
        }
        return 0;
    }

    private static long number(Map<String, String> m, String k, long min) throws IOException {
        try {
            long v = Long.parseLong(String.valueOf(m.get(k)));
            if (v < min) throw new IOException("index: bad " + k);
            return v;
        } catch (NumberFormatException e) {
            throw new IOException("index: bad " + k);
        }
    }
}
