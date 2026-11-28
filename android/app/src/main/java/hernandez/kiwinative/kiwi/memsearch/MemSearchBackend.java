package hernandez.kiwinative.kiwi.memsearch;

/**
 * What Memory search asks of the running game: the launcher's host (hernandez.kiwinative.MemSearchBridge, over Native.mem*) or Kiwi Core's library (CoreMemSearch,
 * over ExtNative.mem*). Values are 4 bytes; a match list is long[] pairs [address, value, address, value, ...], the value being the memory's 32 bits. A call blocks:
 * the card runs them off the UI thread. null from a list call: the build has no Memory search.
 */
public interface MemSearchBackend {
    /** The value is a 32-bit integer */
    int INT = 0;
    /** The value is a 32-bit float (a needle is its bits) */
    int FLOAT = 1;
    /** What a narrowing keeps: values above, below or equal to the candidate's last one, or equal to the needle */
    int INCREASED = 0, DECREASED = 1, UNCHANGED = 2, EXACT = -1;
    /** What snapshot answers besides 0: the game has no heap yet, memory ran out, no such call in this build */
    int NO_HEAP = -1, NO_MEMORY = -2, NOT_HERE = -3;

    /** Every place the game's heap holds needle; a float within tol of it */
    long[] search(int needle, int type, float tol);
    /** A blind search's first step: the heap's contents now */
    int snapshot();
    /** A blind search's second step: what satisfies cmp against the snapshot, which is used up */
    long[] compare(int cmp, int type);
    /** The next scan: the candidates that still qualify, each with its value now */
    long[] refine(long[] candidates, int cmp, int needle, int type, float tol);
    /** Four bytes (little-endian) at an address of the heap; false when it is not inside it */
    boolean write(long address, byte[] value);
    /** The value is written again about every 100 ms, until unfreeze */
    void freeze(long address, int value);
    void unfreeze(long address);
    /** What is frozen now, as a match list */
    long[] frozen();
}
