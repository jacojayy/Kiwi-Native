package hernandez.kiwinative.kiwi.plugin;

import hernandez.kiwinative.kiwi.memsearch.MemSearchBackend;

/**
 * Memory search over Kiwi Core's library (ExtNative.mem*), for ExtActivity's Search button; the card (kiwi.memsearch.MemSearchCard) is the launcher's own. A library
 * made before these calls throws UnsatisfiedLinkError: every call answers as a build without Memory search then (null, NOT_HERE), and {@link #here} says so first.
 */
public final class CoreMemSearch implements MemSearchBackend {
    @Override public long[] search(int needle, int type, float tol) {
        try { return ExtNative.memSearch(needle, type, tol); } catch (UnsatisfiedLinkError e) { return null; }
    }
    @Override public int snapshot() {
        try { return ExtNative.memSnapshot(); } catch (UnsatisfiedLinkError e) { return NOT_HERE; }
    }
    @Override public long[] compare(int cmp, int type) {
        try { return ExtNative.memCompare(cmp, type); } catch (UnsatisfiedLinkError e) { return null; }
    }
    @Override public long[] refine(long[] candidates, int cmp, int needle, int type, float tol) {
        try { return ExtNative.memRefine(candidates, cmp, needle, type, tol); } catch (UnsatisfiedLinkError e) { return null; }
    }
    @Override public boolean write(long address, byte[] value) {
        try { return ExtNative.memWrite(address, value); } catch (UnsatisfiedLinkError e) { return false; }
    }
    @Override public void freeze(long address, int value) {
        try { ExtNative.memFreeze(address, value); } catch (UnsatisfiedLinkError e) { /* no such call: nothing is held */ }
    }
    @Override public void unfreeze(long address) {
        try { ExtNative.memUnfreeze(address); } catch (UnsatisfiedLinkError e) { /* as freeze */ }
    }
    @Override public long[] frozen() {
        try { return ExtNative.memFrozen(); } catch (UnsatisfiedLinkError e) { return null; }
    }

    /** Whether the loaded library answers Memory search */
    public static boolean here() {
        try { return ExtNative.memFrozen() != null; } catch (UnsatisfiedLinkError e) { return false; }
    }
}
