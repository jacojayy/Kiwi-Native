package hernandez.kiwinative;

import hernandez.kiwinative.kiwi.memsearch.MemSearchBackend;

/**
 * KIWI: Memory search over the launcher's own host (Native.mem*, dm/kiwi/kiwi_memsearch.c), for the in-game panel's Search tab. A Kiwi Native file in upstream's
 * launcher package because Native is package-private, as CheatsBridge.java. A host without the calls answers null (and NOT_HERE for the snapshot).
 */
public final class MemSearchBridge implements MemSearchBackend {
    @Override public long[] search(int needle, int type, float tol) {
        try { return Native.memSearch(needle, type, tol); } catch (UnsatisfiedLinkError e) { return null; }
    }
    @Override public int snapshot() {
        try { return Native.memSnapshot(); } catch (UnsatisfiedLinkError e) { return NOT_HERE; }
    }
    @Override public long[] compare(int cmp, int type) {
        try { return Native.memCompare(cmp, type); } catch (UnsatisfiedLinkError e) { return null; }
    }
    @Override public long[] refine(long[] candidates, int cmp, int needle, int type, float tol) {
        try { return Native.memRefine(candidates, cmp, needle, type, tol); } catch (UnsatisfiedLinkError e) { return null; }
    }
    @Override public boolean write(long address, byte[] value) {
        try { return Native.memWrite(address, value); } catch (UnsatisfiedLinkError e) { return false; }
    }
    @Override public void freeze(long address, int value) {
        try { Native.memFreeze(address, value); } catch (UnsatisfiedLinkError e) { /* no such call: nothing is held */ }
    }
    @Override public void unfreeze(long address) {
        try { Native.memUnfreeze(address); } catch (UnsatisfiedLinkError e) { /* as freeze */ }
    }
    @Override public long[] frozen() {
        try { return Native.memFrozen(); } catch (UnsatisfiedLinkError e) { return null; }
    }

    /** Whether this host answers Memory search (a build of the host without kiwi_memsearch.c has none) */
    public static boolean here() {
        try { return Native.memFrozen() != null; } catch (UnsatisfiedLinkError e) { return false; }
    }
}
