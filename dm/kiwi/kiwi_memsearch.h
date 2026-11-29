// KIWI: Memory search, a value scanner over the running game's heap (the Cheat Engine kind: find a number, change it in the game, narrow the list, write or hold it).
// It is the host's half of the in-game panel's Search tab (hernandez.kiwinative.kiwi.memsearch); Kiwi Core has the same tool in its own library.
//
// Values are 4 bytes, read as a signed integer or as an IEEE float; a match carries the raw 32 bits and the type says how to read them. The heap is the one the game
// opened with SetHeapSize (dm_guest_heap_range): long-lived game values (health, coins, timers) live there, and the rest of the guest's memory (code, stack,
// module data) is several times more to read for little gain. Everything goes through dm_guest_heap_read / dm_guest_heap_write, the cheat VM's accessors: they
// hold the memory lock, so the heap cannot shrink under a read, and a write is seen by the dirty tracking. A read takes a chunk at a time so the lock is never
// held for a whole heap.
//
// Symbols are nxhost_memsearch_* so that libnxhost.map exports them and nxlaunch.c reaches them weakly (a host without this file answers "not here").
#pragma once
#include <stddef.h>
#include <stdint.h>

typedef struct { uint64_t addr; int32_t val; } ms_match_t;

// The host is built with -fvisibility=hidden and libnxhost.map only lists what is visible: these are the launcher's, so each is marked (a first build without it had none of them in
// libnxhost.so and the Search tab never showed)
#define MS_API __attribute__((visibility("default")))

enum { MS_INT = 0, MS_FLOAT = 1 };               // the value's type
enum { MS_INCREASED = 0, MS_DECREASED = 1, MS_UNCHANGED = 2, MS_EXACT = -1 };   // what refine and compare keep

#define MS_MAX_RESULTS 300000   // candidates tracked; the panel shows far fewer. A safety valve against a value that matches most of the heap

// What a call answers when it has no heap yet (the game has not opened one), or the host has no such call (the JNI layer)
#define MS_NO_HEAP (-1)
#define MS_NO_MEMORY (-2)

// The guest heap's accessors (hle_svc.c, dm.h): 0 = ok, 1 = a byte outside the opened span
void dm_guest_heap_range(uint64_t *base, size_t *open_len);
int dm_guest_heap_read(uint64_t addr, void *out, size_t len);
int dm_guest_heap_write(uint64_t addr, const void *src, size_t len);

// Exact match for needle (the raw 32 bits). An int is looked for at every byte offset (overlapping matches too); a float only at 4-byte-aligned addresses, and it
// matches within tol (0: the same bits), never as NaN or infinity. Up to cap matches into out, the number found (cap at most)
MS_API size_t nxhost_memsearch_search(int32_t needle, int type, float tol, ms_match_t *out, size_t cap);

// A blind search's first step: the heap's contents now, kept for one nxhost_memsearch_compare. 0, MS_NO_HEAP or MS_NO_MEMORY (the old snapshot is gone either way)
MS_API int nxhost_memsearch_snapshot(void);

// A blind search's second step: every aligned word whose value now satisfies cmp (MS_INCREASED / DECREASED / UNCHANGED) against the snapshot. The snapshot is freed.
// Matches into out (up to cap), the number found; 0 without a snapshot
MS_API size_t nxhost_memsearch_compare(int cmp, int type, ms_match_t *out, size_t cap);

// The next scan: of the n candidates in, the ones that still qualify, into out (room for n), each with its value now. cmp MS_EXACT: equal to needle (a float: within
// tol); otherwise cmp against the candidate's own value in, so Increased / Decreased chain across passes. Reads 4 bytes per candidate and nothing else
MS_API size_t nxhost_memsearch_refine(const ms_match_t *in, size_t n, int cmp, int32_t needle, int type, float tol, ms_match_t *out);

// One value at an address: 0 ok, 1 not inside the opened heap. len bytes, a value written is not held (see freeze)
MS_API int nxhost_memsearch_read(uint64_t addr, void *out, size_t len);
MS_API int nxhost_memsearch_write(uint64_t addr, const void *src, size_t len);

// Freeze: val is written at addr again about every 100 ms by a thread that starts with the first frozen address and ends with the last. Freezing an address that is
// frozen already changes the value held
MS_API void nxhost_memsearch_freeze(uint64_t addr, int32_t val);
MS_API void nxhost_memsearch_unfreeze(uint64_t addr);
MS_API void nxhost_memsearch_unfreeze_all(void);
// The frozen set by address (up to cap), the number in it
MS_API size_t nxhost_memsearch_frozen(ms_match_t *out, size_t cap);
