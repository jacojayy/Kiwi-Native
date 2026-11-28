// KIWI: Memory search over the game's heap (kiwi_memsearch.h)
#define _GNU_SOURCE
#include "kiwi_memsearch.h"
#include <errno.h>
#include <math.h>
#include <pthread.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <time.h>

#define MS_CHUNK ((size_t)1 << 20)   // bytes a read takes under the memory lock; a multiple of 4, so a float's alignment holds across chunks
#define MS_FREEZE_MS 100             // a frozen value is written again this often

#define MS_LOG(...) do { flockfile(stderr); fprintf(stderr, "[dm] memsearch: " __VA_ARGS__); fputc('\n', stderr); funlockfile(stderr); } while (0)

static float ms_float(int32_t bits) { float f; memcpy(&f, &bits, sizeof f); return f; }
static int32_t ms_word(const uint8_t *p) { int32_t v; memcpy(&v, p, sizeof v); return v; }
static uint64_t ms_now_ms(void) { struct timespec t; clock_gettime(CLOCK_MONOTONIC, &t); return (uint64_t)t.tv_sec * 1000 + (uint64_t)t.tv_nsec / 1000000; }

// A float counts only when it is a real number: a heap is full of integers and pointers whose bits read as NaN, infinity or noise. tol 0: the same value
static int ms_float_is(int32_t cur, float needle, float tol) {
    float c = ms_float(cur);
    if (!isfinite(c)) return 0;
    return tol > 0.0f ? fabsf(c - needle) <= tol : c == needle;
}

// cur against prev as cmp says; a float's two readings must both be real numbers
static int ms_cmp(int cmp, int type, int32_t prev, int32_t cur) {
    int64_t a = prev, b = cur;
    if (type == MS_FLOAT) {
        float fp = ms_float(prev), fc = ms_float(cur);
        if (!isfinite(fp) || !isfinite(fc)) return 0;
        return cmp == MS_INCREASED ? fc > fp : cmp == MS_DECREASED ? fc < fp : fc == fp;
    }
    return cmp == MS_INCREASED ? b > a : cmp == MS_DECREASED ? b < a : b == a;
}

size_t nxhost_memsearch_search(int32_t needle, int type, float tol, ms_match_t *out, size_t cap) {
    uint64_t base; size_t len, n = 0;
    dm_guest_heap_range(&base, &len);
    if (cap > MS_MAX_RESULTS) cap = MS_MAX_RESULTS;
    if (!base || !len || !out) return 0;
    float fneedle = ms_float(needle);
    if (type == MS_FLOAT && !isfinite(fneedle)) return 0;
    uint8_t *buf = malloc(MS_CHUNK + 3);
    if (!buf) return 0;
    uint64_t t0 = ms_now_ms(), read = 0;
    for (size_t off = 0; off < len && n < cap; off += MS_CHUNK) {
        size_t want = len - off < MS_CHUNK + 3 ? len - off : MS_CHUNK + 3;   // 3 bytes of the next chunk, so a match across the seam is found
        if (want < sizeof(int32_t) || dm_guest_heap_read(base + off, buf, want)) continue;   // not every part is readable end to end: skip it, not the whole search
        read += want;
        if (type == MS_FLOAT) {
            size_t words = (want < MS_CHUNK ? want : MS_CHUNK) / sizeof(int32_t);
            for (size_t i = 0; i < words && n < cap; i++) {
                int32_t cur = ms_word(buf + i * sizeof(int32_t));
                if (ms_float_is(cur, fneedle, tol)) { out[n].addr = base + off + i * sizeof(int32_t); out[n].val = cur; n++; }
            }
            continue;
        }
        // Ints: every byte offset, advancing by one past a hit so overlapping occurrences are found
        for (const uint8_t *at = buf; n < cap && (at = memmem(at, want - (size_t)(at - buf), &needle, sizeof needle)); at++) {
            out[n].addr = base + off + (uint64_t)(at - buf); out[n].val = needle; n++;
        }
    }
    free(buf);
    MS_LOG("search: %zu bytes read, %zu match(es) in %llu ms", (size_t)read, n, (unsigned long long)(ms_now_ms() - t0));
    return n;
}

// ---- Blind search: one snapshot of the heap at a time ----
static pthread_mutex_t g_snap_lock = PTHREAD_MUTEX_INITIALIZER;
static uint8_t *g_snap; static uint64_t g_snap_base; static size_t g_snap_len;

static void snap_free(void) { free(g_snap); g_snap = NULL; g_snap_len = 0; }   // g_snap_lock held

int nxhost_memsearch_snapshot(void) {
    uint64_t base; size_t len;
    dm_guest_heap_range(&base, &len);
    pthread_mutex_lock(&g_snap_lock);
    snap_free();
    if (!base || !len) { pthread_mutex_unlock(&g_snap_lock); return MS_NO_HEAP; }
    uint64_t t0 = ms_now_ms();
    // The snapshot holds the whole heap in host memory next to the game's own, often gigabytes: on a phone with little room this fails, and the answer says so
    // instead of the process being killed for it
    uint8_t *data = malloc(len);
    if (!data) {
        MS_LOG("snapshot: %zu bytes do not fit in memory", len);
        pthread_mutex_unlock(&g_snap_lock);
        return MS_NO_MEMORY;
    }
    size_t got = 0;
    while (got < len) {
        size_t n = len - got < MS_CHUNK ? len - got : MS_CHUNK;
        if (dm_guest_heap_read(base + got, data + got, n)) break;   // the heap shrank: what was read is the snapshot
        got += n;
    }
    g_snap = data; g_snap_base = base; g_snap_len = got;
    MS_LOG("snapshot: %zu bytes read in %llu ms", got, (unsigned long long)(ms_now_ms() - t0));
    pthread_mutex_unlock(&g_snap_lock);
    return 0;
}

size_t nxhost_memsearch_compare(int cmp, int type, ms_match_t *out, size_t cap) {
    size_t n = 0;
    if (cap > MS_MAX_RESULTS) cap = MS_MAX_RESULTS;
    pthread_mutex_lock(&g_snap_lock);
    uint64_t base; size_t len;
    dm_guest_heap_range(&base, &len);
    if (g_snap && out && base == g_snap_base) {
        if (len > g_snap_len) len = g_snap_len;
        uint8_t *buf = malloc(MS_CHUNK);
        uint64_t t0 = ms_now_ms();
        for (size_t off = 0; buf && off < len && n < cap; off += MS_CHUNK) {
            size_t want = len - off < MS_CHUNK ? len - off : MS_CHUNK;
            if (dm_guest_heap_read(base + off, buf, want)) continue;
            for (size_t i = 0; i + sizeof(int32_t) <= want && n < cap; i += sizeof(int32_t)) {
                int32_t prev = ms_word(g_snap + off + i), cur = ms_word(buf + i);
                if (ms_cmp(cmp, type, prev, cur)) { out[n].addr = base + off + i; out[n].val = cur; n++; }
            }
        }
        free(buf);
        MS_LOG("compare: %zu match(es) in %llu ms", n, (unsigned long long)(ms_now_ms() - t0));
    }
    snap_free();   // one use: the caller has a candidate list now (each match holds its value), and the next narrowing is a refine
    pthread_mutex_unlock(&g_snap_lock);
    return n;
}

size_t nxhost_memsearch_refine(const ms_match_t *in, size_t n, int cmp, int32_t needle, int type, float tol, ms_match_t *out) {
    size_t kept = 0;
    if (!in || !out) return 0;
    float fneedle = ms_float(needle);
    uint64_t t0 = ms_now_ms();
    // Each candidate is read where it is (4 bytes), not by walking the heap again: candidates scattered over most of the heap would read all of it
    for (size_t i = 0; i < n; i++) {
        uint8_t b[sizeof(int32_t)];
        if (dm_guest_heap_read(in[i].addr, b, sizeof b)) continue;
        int32_t cur = ms_word(b);
        int keep = cmp == MS_EXACT ? (type == MS_FLOAT ? ms_float_is(cur, fneedle, tol) : cur == needle) : ms_cmp(cmp, type, in[i].val, cur);
        if (keep) { out[kept].addr = in[i].addr; out[kept].val = cur; kept++; }
    }
    MS_LOG("refine: %zu candidate(s) in, %zu kept in %llu ms", n, kept, (unsigned long long)(ms_now_ms() - t0));
    return kept;
}

int nxhost_memsearch_read(uint64_t addr, void *out, size_t len) { return dm_guest_heap_read(addr, out, len); }
int nxhost_memsearch_write(uint64_t addr, const void *src, size_t len) { return dm_guest_heap_write(addr, src, len); }

// ---- Freeze ----
// The set is a sorted array. The thread is joined after the lock is let go: it takes the lock at the top of every tick, so joining while holding it would wait
// for a thread that waits for the lock. A thread belongs to a generation; ending bumps it, so a thread that is being joined never takes the next one's work
static pthread_mutex_t g_fz_lock = PTHREAD_MUTEX_INITIALIZER;
static pthread_cond_t g_fz_cond;
static pthread_once_t g_fz_once = PTHREAD_ONCE_INIT;
static ms_match_t *g_fz; static size_t g_fz_n, g_fz_cap;
static pthread_t g_fz_thread; static int g_fz_live; static unsigned g_fz_gen;

static void fz_init(void) {
    pthread_condattr_t a;
    pthread_condattr_init(&a);
    pthread_condattr_setclock(&a, CLOCK_MONOTONIC);
    pthread_cond_init(&g_fz_cond, &a);
    pthread_condattr_destroy(&a);
}

static void *fz_loop(void *arg) {
    unsigned gen = (unsigned)(uintptr_t)arg;
    pthread_setname_np(pthread_self(), "MemSearchFreeze");
    pthread_mutex_lock(&g_fz_lock);
    while (g_fz_gen == gen) {
        // A tick that misses (the address is not readable just then) is not worth a line every 100 ms: the next one tries again
        for (size_t i = 0; i < g_fz_n; i++) (void)dm_guest_heap_write(g_fz[i].addr, &g_fz[i].val, sizeof g_fz[i].val);
        struct timespec t;
        clock_gettime(CLOCK_MONOTONIC, &t);
        t.tv_nsec += (long)MS_FREEZE_MS * 1000000L;
        if (t.tv_nsec >= 1000000000L) { t.tv_sec++; t.tv_nsec -= 1000000000L; }
        pthread_cond_timedwait(&g_fz_cond, &g_fz_lock, &t);
    }
    pthread_mutex_unlock(&g_fz_lock);
    return NULL;
}

static size_t fz_find(uint64_t addr) {   // the first index whose address is not below addr; g_fz_lock held
    size_t lo = 0, hi = g_fz_n;
    while (lo < hi) { size_t m = lo + (hi - lo) / 2; if (g_fz[m].addr < addr) lo = m + 1; else hi = m; }
    return lo;
}

// Ends the thread when the set is empty (or unconditionally); returns the thread to join, if any. g_fz_lock held
static int fz_end(pthread_t *t) {
    if (!g_fz_live) return 0;
    g_fz_gen++;
    g_fz_live = 0;
    *t = g_fz_thread;
    pthread_cond_broadcast(&g_fz_cond);
    return 1;
}

void nxhost_memsearch_freeze(uint64_t addr, int32_t val) {
    pthread_once(&g_fz_once, fz_init);
    pthread_mutex_lock(&g_fz_lock);
    size_t i = fz_find(addr);
    if (i < g_fz_n && g_fz[i].addr == addr) g_fz[i].val = val;
    else {
        if (g_fz_n == g_fz_cap) {
            size_t cap = g_fz_cap ? g_fz_cap * 2 : 16;
            ms_match_t *g = realloc(g_fz, cap * sizeof *g);
            if (!g) { pthread_mutex_unlock(&g_fz_lock); return; }
            g_fz = g; g_fz_cap = cap;
        }
        memmove(&g_fz[i + 1], &g_fz[i], (g_fz_n - i) * sizeof *g_fz);
        g_fz[i].addr = addr; g_fz[i].val = val; g_fz_n++;
    }
    if (!g_fz_live && pthread_create(&g_fz_thread, NULL, fz_loop, (void *)(uintptr_t)g_fz_gen) == 0) g_fz_live = 1;
    pthread_mutex_unlock(&g_fz_lock);
}

void nxhost_memsearch_unfreeze(uint64_t addr) {
    pthread_once(&g_fz_once, fz_init);
    pthread_t t; int join = 0;
    pthread_mutex_lock(&g_fz_lock);
    size_t i = fz_find(addr);
    if (i < g_fz_n && g_fz[i].addr == addr) { memmove(&g_fz[i], &g_fz[i + 1], (g_fz_n - i - 1) * sizeof *g_fz); g_fz_n--; }
    if (!g_fz_n) join = fz_end(&t);
    pthread_mutex_unlock(&g_fz_lock);
    if (join) pthread_join(t, NULL);
}

void nxhost_memsearch_unfreeze_all(void) {
    pthread_once(&g_fz_once, fz_init);
    pthread_t t;
    pthread_mutex_lock(&g_fz_lock);
    g_fz_n = 0;
    int join = fz_end(&t);
    pthread_mutex_unlock(&g_fz_lock);
    if (join) pthread_join(t, NULL);
}

size_t nxhost_memsearch_frozen(ms_match_t *out, size_t cap) {
    pthread_mutex_lock(&g_fz_lock);
    size_t n = g_fz_n;
    if (out) { size_t k = n < cap ? n : cap; if (k) memcpy(out, g_fz, k * sizeof *out); }
    pthread_mutex_unlock(&g_fz_lock);
    return n;
}
