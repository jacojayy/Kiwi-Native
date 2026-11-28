package hernandez.kiwinative.kiwi.plugin;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InterruptedIOException;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.URL;
import java.util.function.BooleanSupplier;

/**
 * Downloads a bundle to a file, resumable: a partial file is continued with a Range request and kept when the transfer breaks or is cancelled, so the next
 * call carries on. The free space is checked once the size is known, before the first byte is written. https only (a loopback address may use http, for tests).
 * Whether this is a good moment (Wi-Fi) is the caller's decision.
 */
public final class PluginDownload {
    private PluginDownload() {}

    public interface Progress { void at(long done, long total); }

    private static final long MARGIN = 64L << 20;

    public static void fetch(URL url, File dest, Progress progress, BooleanSupplier cancelled) throws IOException {
        fetch(url, dest, progress, cancelled, true);
    }

    private static void fetch(URL url, File dest, Progress progress, BooleanSupplier cancelled, boolean retry) throws IOException {
        requireSecure(url);
        File dir = dest.getAbsoluteFile().getParentFile();
        java.nio.file.Files.createDirectories(dir.toPath());
        long have = dest.isFile() ? dest.length() : 0;
        HttpURLConnection c = (HttpURLConnection) url.openConnection();
        try {
            c.setConnectTimeout(15_000);
            c.setReadTimeout(30_000);
            if (have > 0) c.setRequestProperty("Range", "bytes=" + have + "-");
            int code = c.getResponseCode();
            long total;
            if (code == 206) {
                total = rangeTotal(c.getHeaderField("Content-Range"));
            } else if (code == 200) {
                total = c.getContentLengthLong();
                have = 0;
            } else if (code == 416 && have > 0 && retry) {
                java.nio.file.Files.delete(dest.toPath());
                fetch(url, dest, progress, cancelled, false);
                return;
            } else {
                throw new IOException("The server answered " + code);
            }
            if (total <= 0) throw new IOException("The server did not say how large the file is");
            if (dir.getUsableSpace() < total - have + MARGIN) throw new IOException("Not enough free space for the download");
            try (InputStream in = c.getInputStream(); FileOutputStream out = new FileOutputStream(dest, have > 0)) {
                byte[] b = new byte[1 << 16];
                long done = have;
                if (progress != null) progress.at(done, total);
                for (int n; (n = in.read(b)) > 0; ) {
                    if (cancelled != null && cancelled.getAsBoolean()) throw new InterruptedIOException("cancelled");
                    out.write(b, 0, n);
                    done += n;
                    if (progress != null) progress.at(done, total);
                }
            }
            if (dest.length() != total) throw new IOException("The download is incomplete");
        } finally {
            c.disconnect();
        }
    }

    private static long rangeTotal(String h) throws IOException {
        int s = h == null ? -1 : h.lastIndexOf('/');
        if (s < 0) throw new IOException("The server's range answer has no size");
        try { return Long.parseLong(h.substring(s + 1).trim()); } catch (NumberFormatException e) { throw new IOException("The server's range answer has no size"); }
    }

    /** https only; plain http only to a loopback address (tests) */
    static void requireSecure(URL u) throws IOException {
        if ("https".equals(u.getProtocol())) return;
        if ("http".equals(u.getProtocol())) {
            try { if (InetAddress.getByName(u.getHost()).isLoopbackAddress()) return; } catch (java.net.UnknownHostException ignored) { /* not loopback */ }
        }
        throw new IOException("Downloads must use https");
    }
}
