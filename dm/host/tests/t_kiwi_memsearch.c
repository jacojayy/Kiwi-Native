// Memory search (dm/kiwi/kiwi_memsearch.c) over a fake guest heap: the heap accessors are this file's own, over a malloc'd block that a test can resize like
// SetHeapSize does. Needs no game profile.
#include "../../kiwi/kiwi_memsearch.c"
#include <assert.h>
#include <unistd.h>

static uint8_t *g_h; static size_t g_hn;
void dm_guest_heap_range(uint64_t *base, size_t *open_len) { if (base) *base = (uint64_t)(uintptr_t)g_h; if (open_len) *open_len = g_hn; }
static int inside(uint64_t a, size_t n) { uint64_t b = (uint64_t)(uintptr_t)g_h; return g_h && a >= b && n <= g_hn && a - b <= g_hn - n; }
int dm_guest_heap_read(uint64_t a, void *out, size_t n) { if (!inside(a, n)) return 1; memcpy(out, (void *)(uintptr_t)a, n); return 0; }
int dm_guest_heap_write(uint64_t a, const void *src, size_t n) { if (!inside(a, n)) return 1; memcpy((void *)(uintptr_t)a, src, n); return 0; }

static void put(size_t off, int32_t v) { memcpy(g_h + off, &v, sizeof v); }
static void putf(size_t off, float f) { memcpy(g_h + off, &f, sizeof f); }
static int32_t get(size_t off) { int32_t v; memcpy(&v, g_h + off, sizeof v); return v; }
static uint64_t at(size_t off) { return (uint64_t)(uintptr_t)g_h + off; }
static ms_match_t R[MS_MAX_RESULTS];
static ms_match_t R2[MS_MAX_RESULTS];

int main(void) {
    g_hn = 3 * MS_CHUNK + 4096;
    g_h = calloc(1, g_hn);
    assert(g_h);

    // No heap yet: every call answers nothing
    { uint8_t *keep = g_h; size_t kn = g_hn; g_h = NULL; g_hn = 0;
      assert(nxhost_memsearch_search(7, MS_INT, 0, R, 10) == 0);
      assert(nxhost_memsearch_snapshot() == MS_NO_HEAP);
      assert(nxhost_memsearch_compare(MS_INCREASED, MS_INT, R, 10) == 0);
      g_h = keep; g_hn = kn; }

    // Ints: an aligned hit, an unaligned one, one across the first chunk's seam, one at the very end, and overlapping ones
    put(64, 1234567); put(1001, 1234567);
    put(MS_CHUNK - 2, 1234567);
    put(g_hn - 4, 1234567);
    memset(g_h + 5000, 0x11, 8);   // 0x11111111 at offsets 5000..5004: five overlapping starts in eight bytes
    size_t n = nxhost_memsearch_search(1234567, MS_INT, 0, R, MS_MAX_RESULTS);
    assert(n == 4);
    assert(R[0].addr == at(64) && R[1].addr == at(1001) && R[2].addr == at(MS_CHUNK - 2) && R[3].addr == at(g_hn - 4));
    for (size_t i = 0; i < n; i++) assert(R[i].val == 1234567);
    n = nxhost_memsearch_search(0x11111111, MS_INT, 0, R, MS_MAX_RESULTS);
    assert(n == 5 && R[0].addr == at(5000) && R[4].addr == at(5004));
    assert(nxhost_memsearch_search(1234567, MS_INT, 0, R, 2) == 2);   // cap

    // Floats: aligned only, within the tolerance, never NaN or infinity
    memset(g_h, 0, g_hn);
    putf(128, 87.3f); putf(256, 87.26f); putf(512, 87.4f); putf(1026, 87.3f);   // 1026 is unaligned: not looked at
    put(2048, 0x7fc00000); put(2052, 0x7f800000);
    int32_t bits; float f873 = 87.3f; memcpy(&bits, &f873, 4);
    n = nxhost_memsearch_search(bits, MS_FLOAT, 0.05f, R, MS_MAX_RESULTS);
    assert(n == 2 && R[0].addr == at(128) && R[1].addr == at(256));
    n = nxhost_memsearch_search(bits, MS_FLOAT, 0, R, MS_MAX_RESULTS);
    assert(n == 1 && R[0].addr == at(128));   // tolerance 0: the same bits
    assert(nxhost_memsearch_search(0x7fc00000, MS_FLOAT, 0, R, 10) == 0);   // a needle that is not a number
    // A float found 0.5 either side of "100": half a unit of the last digit typed
    memset(g_h, 0, g_hn);
    putf(64, 99.6f); putf(128, 100.4f); putf(192, 100.6f);
    float f100 = 100.0f; memcpy(&bits, &f100, 4);
    n = nxhost_memsearch_search(bits, MS_FLOAT, 0.5f, R, MS_MAX_RESULTS);
    assert(n == 2 && R[0].addr == at(64) && R[1].addr == at(128));

    // Refine, exact: a list narrows to the ones that still hold the value; a candidate whose address left the heap is dropped
    memset(g_h, 0, g_hn);
    put(64, 10); put(128, 10); put(192, 10); put(g_hn - 4, 10);
    n = nxhost_memsearch_search(10, MS_INT, 0, R, MS_MAX_RESULTS);
    assert(n == 4);
    put(128, 11); put(192, 12);
    size_t k = nxhost_memsearch_refine(R, n, MS_EXACT, 10, MS_INT, 0, R2);
    assert(k == 2 && R2[0].addr == at(64) && R2[1].addr == at(g_hn - 4));
    // Increased chains: each candidate against its own last value, and the new value is kept
    n = nxhost_memsearch_search(10, MS_INT, 0, R, MS_MAX_RESULTS);
    put(64, 20); put(128, 5);
    k = nxhost_memsearch_refine(R, n, MS_INCREASED, 0, MS_INT, 0, R2);
    assert(k == 1 && R2[0].addr == at(64) && R2[0].val == 20);
    put(64, 20);
    k = nxhost_memsearch_refine(R2, k, MS_UNCHANGED, 0, MS_INT, 0, R);
    assert(k == 1 && R[0].val == 20);
    put(64, 19);
    k = nxhost_memsearch_refine(R, k, MS_DECREASED, 0, MS_INT, 0, R2);
    assert(k == 1 && R2[0].val == 19);
    size_t shrunk = g_hn; g_hn = 100;   // the heap shrank under the candidate
    assert(nxhost_memsearch_refine(R2, 1, MS_UNCHANGED, 0, MS_INT, 0, R) == 1);
    g_hn = 60; assert(nxhost_memsearch_refine(R2, 1, MS_UNCHANGED, 0, MS_INT, 0, R) == 0);
    g_hn = shrunk;

    // Blind: a snapshot, a change, a comparison; it is used once
    memset(g_h, 0, g_hn);
    put(400, 50); put(404, 50); put(408, 50); put(MS_CHUNK + 8, 7);
    assert(nxhost_memsearch_snapshot() == 0);
    put(400, 60); put(404, 40); put(MS_CHUNK + 8, 9);
    n = nxhost_memsearch_compare(MS_INCREASED, MS_INT, R, MS_MAX_RESULTS);
    assert(n == 2 && R[0].addr == at(400) && R[0].val == 60 && R[1].addr == at(MS_CHUNK + 8) && R[1].val == 9);
    assert(nxhost_memsearch_compare(MS_INCREASED, MS_INT, R, MS_MAX_RESULTS) == 0);   // the snapshot is gone
    assert(nxhost_memsearch_snapshot() == 0);
    put(404, 41);
    n = nxhost_memsearch_compare(MS_UNCHANGED, MS_INT, R, 1);   // the cap holds
    assert(n == 1);
    // A float snapshot: NaN and infinity never count, a real increase does
    memset(g_h, 0, g_hn);
    putf(64, 1.5f); put(68, 0x7fc00000); putf(72, 2.0f);
    assert(nxhost_memsearch_snapshot() == 0);
    putf(64, 2.5f); put(68, 0x7fc00001); putf(72, 1.0f);
    n = nxhost_memsearch_compare(MS_INCREASED, MS_FLOAT, R, MS_MAX_RESULTS);
    assert(n == 1 && R[0].addr == at(64));
    // A snapshot of a heap that has moved is not compared
    assert(nxhost_memsearch_snapshot() == 0);
    uint8_t *moved = g_h; g_h = calloc(1, g_hn);
    assert(nxhost_memsearch_compare(MS_UNCHANGED, MS_INT, R, MS_MAX_RESULTS) == 0);
    free(g_h); g_h = moved;

    // Read and write: inside the heap, and refused outside it
    int32_t v = 0x12345678;
    assert(nxhost_memsearch_write(at(1000), &v, 4) == 0 && get(1000) == v);
    int32_t back = 0; assert(nxhost_memsearch_read(at(1000), &back, 4) == 0 && back == v);
    assert(nxhost_memsearch_write(at(g_hn - 2), &v, 4) == 1);
    assert(nxhost_memsearch_read(at(0) - 8, &back, 4) == 1);

    // Freeze: the value is written again after the game changes it, an address held twice keeps the last value, unfreeze lets go, and nothing runs when none are held
    memset(g_h, 0, g_hn);
    nxhost_memsearch_freeze(at(700), 5);
    nxhost_memsearch_freeze(at(600), 6);
    nxhost_memsearch_freeze(at(700), 7);
    assert(nxhost_memsearch_frozen(R, 10) == 2 && R[0].addr == at(600) && R[1].addr == at(700) && R[1].val == 7);
    usleep(30000);
    assert(get(600) == 6 && get(700) == 7);
    put(700, 99);
    usleep(300000);
    assert(get(700) == 7);   // held again
    nxhost_memsearch_unfreeze(at(700));
    put(700, 99);
    usleep(300000);
    assert(get(700) == 99 && get(600) == 6 && nxhost_memsearch_frozen(NULL, 0) == 1);
    nxhost_memsearch_unfreeze(at(12345));   // not frozen: nothing
    nxhost_memsearch_unfreeze(at(600));
    assert(nxhost_memsearch_frozen(NULL, 0) == 0 && !g_fz_live);
    // Frozen again after the thread ended, then all of it at once
    nxhost_memsearch_freeze(at(800), 3); nxhost_memsearch_freeze(at(804), 4);
    put(800, 0);
    usleep(300000);
    assert(get(800) == 3 && get(804) == 4);
    nxhost_memsearch_unfreeze_all();
    assert(nxhost_memsearch_frozen(NULL, 0) == 0 && !g_fz_live);
    put(800, 0); usleep(300000);
    assert(get(800) == 0);

    puts("t_kiwi_memsearch: ok");
    return 0;
}
