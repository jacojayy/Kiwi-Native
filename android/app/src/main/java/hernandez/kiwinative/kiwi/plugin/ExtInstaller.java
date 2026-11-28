package hernandez.kiwinative.kiwi.plugin;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;

import hernandez.kiwinative.BuildConfig;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;

/**
 * Sets up the game components (the add-on) on the first start and keeps them current: asks the release index (BuildConfig.NX_EXT_SOURCE, -PnxExtSource), downloads
 * the bundle when the index has a newer one than is installed (resumable, a free-space check, on Wi-Fi or another unmetered network unless the caller needs it
 * now), checks its sha256 against the index and installs it (PluginStore). One run at a time; callers that arrive meanwhile join it. A phone that is offline or on a
 * metered network with the components already installed just keeps them. The index is asked at most every 3 hours.
 */
public final class ExtInstaller {
    private ExtInstaller() {}

    public interface Listener {
        /** percent is -1 when there is no number to show; called on the main thread */
        void progress(String text, int percent);
        /** error is null when the run ended without a failure (the components may still be absent: a metered network that was left alone); main thread */
        void done(String error);
    }

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final List<Listener> LISTENERS = new ArrayList<>();
    private static boolean running;
    private static final long CHECK_EVERY_MS = 3L * 3600 * 1000;
    private static final int MAX_INDEX = 64 * 1024;

    /** Whether this build says where the components come from and which key signs them (-PnxExtSource=<https URL of the release index>, -PnxExtKey=<public key>) */
    public static boolean configured() { return !source().isEmpty() && !key().isEmpty(); }

    private static String source() { return ExtConfig.decode(BuildConfig.NX_EXT_SOURCE, BuildConfig.NX_EXT_MASK); }

    private static String key() { return ExtConfig.decode(BuildConfig.NX_EXT_KEY, BuildConfig.NX_EXT_MASK); }

    public static File root(Context c) { return new File(c.getFilesDir(), "plugins"); }

    public static boolean installed(Context c) { return PluginStore.current(root(c)) != null; }

    /** Starts a run unless one is going (then l joins it). allowMetered: the caller needs the components now, so a metered network is used too */
    public static void ensure(Context c, boolean allowMetered, Listener l) {
        Context app = c.getApplicationContext();
        if (!configured()) { if (l != null) MAIN.post(() -> l.done("Game components are not available in this build.")); return; }
        synchronized (LISTENERS) {
            if (l != null) LISTENERS.add(l);
            if (running) return;
            running = true;
        }
        new Thread(() -> {
            String error = null;
            try {
                run(app, allowMetered);
            } catch (IOException e) {
                error = e.getMessage() == null ? e.toString() : e.getMessage();
                android.util.Log.w("nxnative", "[RED] game components: " + e);
            }
            final String err = error;
            List<Listener> ls;
            synchronized (LISTENERS) {
                ls = new ArrayList<>(LISTENERS);
                LISTENERS.clear();
                running = false;
            }
            MAIN.post(() -> { for (Listener x : ls) x.done(err); });
        }, "ext-install").start();
    }

    private static void run(Context app, boolean allowMetered) throws IOException {
        File root = root(app);
        PluginStore.Installed have = PluginStore.current(root);
        SharedPreferences p = app.getSharedPreferences("ext", Context.MODE_PRIVATE);
        long now = System.currentTimeMillis(), checked = p.getLong("checked", 0), appVersion = appVersion(app);
        // asked at most every 3 hours, and at once after the app itself was updated (a new app may want a newer bundle)
        if (have != null && checked <= now && now - checked < CHECK_EVERY_MS && p.getLong("app", -1) == appVersion) return;
        Boolean metered = metered(app);
        if (metered == null) {
            if (have != null) return;
            throw new IOException("The game components download when the phone is online.");
        }
        if (metered && !allowMetered) return;   // kept for an unmetered network, or for a game that needs them now
        byte[] indexBytes = fetchBytes(new URL(source()));
        PluginSignature.verify(indexBytes, fetchBytes(new URL(source() + ".sig")), key());   // before a byte of the index is read as data
        PluginIndex ix = PluginIndex.parse(new String(indexBytes, java.nio.charset.StandardCharsets.UTF_8));
        p.edit().putLong("checked", now).putLong("app", appVersion).apply();
        if (!supportsAbi(ix.abi)) {
            if (have != null) return;
            throw new IOException("The game components are not available for this phone.");
        }
        if (have != null && !ix.newerThan(have.version)) return;
        if (ix.minApp > appVersion) {
            if (have != null) return;
            throw new IOException("The game components need a newer version of this app.");
        }
        File dest = new File(new File(app.getCacheDir(), "ext"), ix.id + "-" + ix.version + ".knp");
        int[] last = {-1};
        post("Downloading game components", 0);
        PluginDownload.fetch(new URL(ix.url), dest, (done, total) -> {
            int pct = (int) (done * 100 / total);
            if (pct != last[0]) { last[0] = pct; post("Downloading game components", pct); }
        }, null);
        post("Setting up game components", -1);
        if (!PluginStore.sha256(dest).equals(ix.bundleSha256)) {
            if (!dest.delete()) android.util.Log.w("nxnative", "game components: cannot delete " + dest);
            throw new IOException("The downloaded game components are damaged. They will be downloaded again.");
        }
        PluginStore.install(dest, root, ix.abi, appVersion);
        if (!dest.delete()) android.util.Log.w("nxnative", "game components: cannot delete " + dest);
    }

    private static void post(String text, int percent) {
        List<Listener> ls;
        synchronized (LISTENERS) { ls = new ArrayList<>(LISTENERS); }
        MAIN.post(() -> { for (Listener x : ls) x.progress(text, percent); });
    }

    private static boolean supportsAbi(String abi) {
        for (String a : Build.SUPPORTED_ABIS) if (a.equals(abi)) return true;
        return false;
    }

    private static long appVersion(Context c) throws IOException {
        try {
            return c.getPackageManager().getPackageInfo(c.getPackageName(), 0).getLongVersionCode();
        } catch (android.content.pm.PackageManager.NameNotFoundException e) {
            throw new IOException(e);
        }
    }

    /** True: connected on a metered network; false: on an unmetered one; null: not connected */
    private static Boolean metered(Context c) {
        ConnectivityManager cm = (ConnectivityManager) c.getSystemService(Context.CONNECTIVITY_SERVICE);
        if (cm == null) return null;
        Network n = cm.getActiveNetwork();
        NetworkCapabilities nc = n == null ? null : cm.getNetworkCapabilities(n);
        if (nc == null || !nc.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) return null;
        return !nc.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED);
    }

    private static byte[] fetchBytes(URL url) throws IOException {
        PluginDownload.requireSecure(url);
        HttpURLConnection c = (HttpURLConnection) url.openConnection();
        try {
            c.setConnectTimeout(15_000);
            c.setReadTimeout(30_000);
            if (c.getResponseCode() != 200) throw new IOException("The release index answered " + c.getResponseCode());
            try (InputStream in = c.getInputStream()) {
                ByteArrayOutputStream o = new ByteArrayOutputStream();
                byte[] b = new byte[8192];
                for (int n; (n = in.read(b)) > 0; ) {
                    if (o.size() + n > MAX_INDEX) throw new IOException("The release index is too large");
                    o.write(b, 0, n);
                }
                return o.toByteArray();
            }
        } finally {
            c.disconnect();
        }
    }
}
