package hernandez.kiwinative.kiwi.plugin;

import android.view.Surface;

/**
 * What the add-on's shared library (the bundle's bin/<abi>/ file) exports, called only in the add-on's own process (ExtActivity, android:process=":ext"): the
 * app never loads it into the process that holds the launcher or the primary host. The library is loaded from files/plugins/ with System.load (Android does not let
 * an app run a downloaded program file, but it does load a library from its own folder). Its JNI symbols are Java_hernandez_kiwinative_kiwi_plugin_ExtNative_<name>.
 * A library that answers another abiVersion than ABI is refused before boot: that is the handshake. Sound is played by the library itself (it opens the device's
 * audio output in the add-on's process), so no audio crosses a process boundary.
 */
public final class ExtNative {
    private ExtNative() {}

    /** Bumped when a function below changes in a way an older library cannot answer */
    public static final int ABI = 1;
    /** input kinds: a key (code: Android key code, value: 1 down / 0 up), a stick or trigger axis (code: MotionEvent axis, x: its value), a touch (code: pointer id, value: 0 down / 1 up / 2 move, x and y in surface pixels) */
    public static final int KEY = 0, AXIS = 1, TOUCH = 2;

    public static void load(String path) { System.load(path); }

    public static native int abiVersion();
    /** Starts the title (a dump folder or file the library reads), saves in saveDir, its own working files in dataDir; false when it cannot start. Returns at once: the title runs on the library's own threads, waiting for a surface */
    public static native boolean boot(String gamePath, String saveDir, String dataDir);
    /**
     * Settings › Kiwi Core: lines "key=value" for the settings the player set (CoreSettings.lines), applied before {@link #boot}; returns how many were set. A library made
     * before this call has none: it throws UnsatisfiedLinkError, and the title starts with the library's own defaults. No ABI bump: nothing else in the handshake changed
     */
    public static native int applySettings(String lines);

    // Quick save and load (ExtActivity's Save and Load buttons). Both wait for a moment the game can be loaded back from: call them off the main thread. A library made before
    // them throws UnsatisfiedLinkError, and the buttons are not shown. quickSave: 1 saved, 0 failed, 2 no safe moment, 3 no space. quickLoad: 1 loaded, 0 nothing to load,
    // 2 something changed since that cannot be undone, 3 no safe moment, 4 the game is still loading, 5 nothing saved in this run, 6 the game moved past the save.
    // quickSlots: how many saves are kept
    public static native int quickSave();
    public static native int quickLoad();
    public static native int quickSlots();
    /** The panel's readings, about once a second: {system fps, the game's fps, frame time in seconds, emulation speed}, all zero before the title runs. A library made before it throws UnsatisfiedLinkError: the panel shows no frame rate */
    public static native double[] perfStats();
    /**
     * The GPU driver to draw with (Settings › GPU driver): hookDir holds the adrenotools hook libraries, driverDir the driver's folder (with its trailing slash) and library
     * its .so; called before {@link #boot}. Without a call the library uses the phone's own driver. A library made before this call has none: UnsatisfiedLinkError
     */
    public static native void setGpuDriver(String hookDir, String driverDir, String library);
    /** The window to draw into (null, 0, 0 when it is gone) */
    public static native void setSurface(Surface surface, int width, int height);
    public static native void input(int kind, int pad, int code, int value, float x, float y);
    public static native void pause();
    public static native void resume();
    /** Stops the title and returns when it is stopped (saves written) */
    public static native void shutdown();

    // Memory search (CoreMemSearch, the Search button of ExtActivity): the same calls as the launcher's host (Native.mem*) over the library's own scanner. A library made before
    // them has none: a call throws UnsatisfiedLinkError, and the title just has no Search. No ABI bump for that: nothing else in the handshake changed. A match list is long[]
    // pairs [address, value, ...] (the value's 32 bits); type 0 integer, 1 float; cmp 0 increased, 1 decreased, 2 unchanged, -1 equal to the needle (refine)
    public static native long[] memSearch(int needle, int type, float tol);
    public static native int memSnapshot();
    public static native long[] memCompare(int cmp, int type);
    public static native long[] memRefine(long[] candidates, int cmp, int needle, int type, float tol);
    public static native boolean memWrite(long address, byte[] value);
    public static native void memFreeze(long address, int value);
    public static native void memUnfreeze(long address);
    public static native long[] memFrozen();
}
