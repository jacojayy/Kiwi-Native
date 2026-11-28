// KIWI: MemSearchModel on the JVM (dm/tools/tests/test_android_memsearch.py); prints "ok" or throws
package hernandez.kiwinative.kiwi.memsearch;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

public final class MemSearchJvmTest {
    private static void check(boolean ok, String what) { if (!ok) throw new AssertionError(what); }

    /** A heap of 32-bit words by address, answering the way the host does */
    static final class Fake implements MemSearchBackend {
        final Map<Long, Integer> mem = new TreeMap<>();
        final Map<Long, Integer> held = new TreeMap<>();
        Map<Long, Integer> snap;
        boolean heap = true, room = true, here = true;

        @Override public long[] search(int needle, int type, float tol) {
            if (!here) return null;
            List<Long> out = new ArrayList<>();
            for (Map.Entry<Long, Integer> e : mem.entrySet()) if (type == FLOAT ? near(e.getValue(), needle, tol) : e.getValue() == needle) { out.add(e.getKey()); out.add((long) e.getValue()); }
            return arr(out);
        }
        boolean near(int cur, int needle, float tol) {
            float c = Float.intBitsToFloat(cur), n = Float.intBitsToFloat(needle);
            return !Float.isNaN(c) && !Float.isInfinite(c) && (tol > 0 ? Math.abs(c - n) <= tol : c == n);
        }
        @Override public int snapshot() { if (!here) return NOT_HERE; if (!heap) return NO_HEAP; if (!room) return NO_MEMORY; snap = new TreeMap<>(mem); return 0; }
        @Override public long[] compare(int cmp, int type) {
            if (snap == null) return new long[0];
            List<Long> out = new ArrayList<>();
            for (Map.Entry<Long, Integer> e : snap.entrySet()) if (ok(cmp, e.getValue(), mem.get(e.getKey()))) { out.add(e.getKey()); out.add((long) mem.get(e.getKey())); }
            snap = null;
            return arr(out);
        }
        boolean ok(int cmp, int prev, int cur) { return cmp == INCREASED ? cur > prev : cmp == DECREASED ? cur < prev : cur == prev; }
        @Override public long[] refine(long[] cand, int cmp, int needle, int type, float tol) {
            List<Long> out = new ArrayList<>();
            for (int i = 0; i + 1 < cand.length; i += 2) {
                Integer cur = mem.get(cand[i]);
                if (cur == null) continue;
                boolean keep = cmp == EXACT ? (type == FLOAT ? near(cur, needle, tol) : cur == needle) : ok(cmp, (int) cand[i + 1], cur);
                if (keep) { out.add(cand[i]); out.add((long) cur); }
            }
            return arr(out);
        }
        @Override public boolean write(long address, byte[] v) {
            if (!mem.containsKey(address) || v.length != 4) return false;
            mem.put(address, (v[0] & 0xFF) | (v[1] & 0xFF) << 8 | (v[2] & 0xFF) << 16 | (v[3] & 0xFF) << 24);
            return true;
        }
        @Override public void freeze(long address, int value) { held.put(address, value); }
        @Override public void unfreeze(long address) { held.remove(address); }
        @Override public long[] frozen() { List<Long> out = new ArrayList<>(); for (Map.Entry<Long, Integer> e : held.entrySet()) { out.add(e.getKey()); out.add((long) e.getValue()); } return arr(out); }
        static long[] arr(List<Long> l) { long[] a = new long[l.size()]; for (int i = 0; i < a.length; i++) a[i] = l.get(i); return a; }
    }

    static int bits(float f) { return Float.floatToRawIntBits(f); }

    public static void main(String[] args) {
        // What is typed
        check(MemSearchModel.parse("42", false).bits == 42, "an integer");
        check(MemSearchModel.parse(" -7 ", false).bits == -7, "a negative integer, trimmed");
        check(MemSearchModel.parse("+5", false).bits == 5, "a plus sign");
        check(MemSearchModel.parse("2.5", false) == null && MemSearchModel.parse("", false) == null && MemSearchModel.parse("abc", false) == null, "not a whole number");
        check(MemSearchModel.parse("99999999999", false) == null, "too big for 32 bits");
        MemSearchModel.Needle n = MemSearchModel.parse("87.3", true);
        check(n.bits == bits(87.3f) && Math.abs(n.tolerance - 0.05f) < 1e-6, "87.3: half a unit of the last digit");
        check(Math.abs(MemSearchModel.parse("100", true).tolerance - 0.5f) < 1e-6, "100: half a unit");
        check(Math.abs(MemSearchModel.parse("87,25", true).tolerance - 0.005f) < 1e-6 && MemSearchModel.parse("87,25", true).bits == bits(87.25f), "a decimal comma");
        check(MemSearchModel.parse("1e3", true).bits == bits(1000f), "an exponent");
        check(MemSearchModel.parse("NaN", true) == null && MemSearchModel.parse("Infinity", true) == null && MemSearchModel.parse("1.5f", true) == null && MemSearchModel.parse("1e99", true) == null, "not a real float");

        // What is shown
        check(MemSearchModel.formatFloat(bits(87.30000305f)).equals("87.3"), "87.3");
        check(MemSearchModel.formatFloat(bits(0f)).equals("0") && MemSearchModel.formatFloat(bits(-0.5f)).equals("-0.5"), "zero and a half");
        check(MemSearchModel.formatFloat(bits(1234567.9f)).equals("1234568"), "seven digits");
        check(MemSearchModel.formatFloat(bits(1.5e9f)).equals("1.5000e+09"), "a large one has an exponent");
        check(MemSearchModel.formatFloat(bits(0.00001f)).equals("1.0000e-05"), "a small one has an exponent");
        check(MemSearchModel.formatFloat(0x7fc00000).equals("NaN"), "NaN");
        check(MemSearchModel.formatAddress(0x1A2B3C4DL).equals("0x000000001A2B3C4D"), "an address is 16 digits");

        // Search, refine, compare
        Fake f = new Fake();
        MemSearchModel m = new MemSearchModel(f);
        for (long a = 0x1000; a < 0x1000 + 40; a += 4) f.mem.put(a, 100);
        f.mem.put(0x2000L, 77); f.mem.put(0x2004L, 77);
        check(m.search(m.parse("100")) == MemSearchModel.Outcome.OK && m.total() == 10, "a first scan keeps ten");
        check(m.shown().size() == 10 && m.shown().get(0).address == 0x1000, "shown in the host's order");
        f.mem.put(0x1000L, 101); f.mem.put(0x1004L, 100); f.mem.put(0x1008L, 99);
        check(m.compare(MemSearchBackend.INCREASED) == MemSearchModel.Outcome.OK && m.total() == 1 && m.shown().get(0).address == 0x1000 && m.shown().get(0).value == 101, "increased, against each one's own last value");
        f.mem.put(0x1000L, 90);
        check(m.compare(MemSearchBackend.DECREASED) == MemSearchModel.Outcome.OK && m.total() == 1 && m.shown().get(0).value == 90, "decreased chains");
        check(m.refine(m.parse("5")) == MemSearchModel.Outcome.OK && m.total() == 0 && !m.hasMatches(), "a refine to a value nothing holds empties the list");
        check(m.refine(m.parse("100")) == MemSearchModel.Outcome.OK && m.total() == 0, "refining an empty list stays empty");

        // More than the rows show
        Fake big = new Fake();
        MemSearchModel mb = new MemSearchModel(big);
        for (long a = 0; a < 250 * 4; a += 4) big.mem.put(a, 5);
        mb.search(mb.parse("5"));
        check(mb.total() == 250 && mb.shown().size() == MemSearchModel.DISPLAY_LIMIT, "250 candidates, 100 rows");

        // Blind: nothing is listed until the first comparison
        Fake bf = new Fake();
        MemSearchModel b = new MemSearchModel(bf);
        bf.mem.put(0x10L, 5); bf.mem.put(0x14L, 5); bf.mem.put(0x18L, 5);
        check(b.blind() == MemSearchModel.Outcome.OK && b.awaitingBlind() && b.total() == 0, "a snapshot lists nothing");
        bf.mem.put(0x10L, 6); bf.mem.put(0x14L, 4);
        check(b.compare(MemSearchBackend.UNCHANGED) == MemSearchModel.Outcome.OK && !b.awaitingBlind() && b.total() == 1 && b.shown().get(0).address == 0x18L, "unchanged against the snapshot");
        bf.heap = false;
        check(b.blind() == MemSearchModel.Outcome.NO_HEAP, "no heap yet");
        bf.heap = true; bf.room = false;
        check(b.blind() == MemSearchModel.Outcome.NO_MEMORY, "no room for the snapshot");
        bf.here = false;
        check(b.blind() == MemSearchModel.Outcome.NOT_HERE && b.search(b.parse("1")) == MemSearchModel.Outcome.NOT_HERE, "a build without it");

        // Floats: the type changes the list, the tolerance finds the rounded value
        Fake ff = new Fake();
        MemSearchModel fm = new MemSearchModel(ff);
        ff.mem.put(0x40L, bits(87.30000305f)); ff.mem.put(0x44L, bits(87.26f)); ff.mem.put(0x48L, bits(87.5f)); ff.mem.put(0x4CL, 0x7fc00000);
        fm.search(fm.parse("87"));
        check(fm.setType(MemSearchBackend.FLOAT) == (fm.total() == 0 ? false : true) && !fm.hasMatches(), "a new type starts the list over");
        check(fm.parse("87.3") != null && fm.parse("abc") == null, "a float is parsed now");
        check(fm.search(fm.parse("87.3")) == MemSearchModel.Outcome.OK && fm.total() == 2, "87.3 finds 87.30000305 and 87.26");
        check(fm.format(0x40L, ff.mem.get(0x40L), false).equals("87.3"), "shown as a float");
        check(!fm.setType(MemSearchBackend.FLOAT), "the same type changes nothing");

        // Write: a plain one, a bad one, one at a place that is gone; a frozen address gets a new held value instead
        Fake wf = new Fake();
        MemSearchModel w = new MemSearchModel(wf);
        wf.mem.put(0x80L, 10); wf.mem.put(0x84L, 10);
        w.search(w.parse("10"));
        check(w.write(0x80L, "55", false) == MemSearchModel.Outcome.OK && wf.mem.get(0x80L) == 55, "written");
        check(w.shown().get(0).value == 55, "the row shows what was written");
        check(w.write(0x80L, "x", false) == MemSearchModel.Outcome.BAD_VALUE, "a bad value writes nothing");
        check(w.write(0x9000L, "1", false) == MemSearchModel.Outcome.FAILED, "a place outside the heap");
        w.toggleFreeze(0x84L, 10);
        check(w.isFrozen(0x84L) && wf.held.get(0x84L) == 10 && w.frozenCount() == 1, "frozen at its value");
        check(w.write(0x84L, "999", false) == MemSearchModel.Outcome.OK && wf.held.get(0x84L) == 999 && wf.mem.get(0x84L) == 10 && w.frozenRows().get(0).value == 999, "a frozen address gets a new held value, not a write the freeze would undo");
        w.toggleFreeze(0x84L, 999);
        check(!w.isFrozen(0x84L) && wf.held.isEmpty(), "unfrozen");
        // A write of a float: the bits, little-endian
        w.write(0x84L, "1.5", true);
        check(wf.mem.get(0x84L) == bits(1.5f), "a float's bits");
        // Frozen as a float stays a float after the type moves
        w.setType(MemSearchBackend.FLOAT);
        w.toggleFreeze(0x80L, bits(2.5f));
        w.setType(MemSearchBackend.INT);
        check(w.asFloat(0x80L, true) && !w.asFloat(0x80L, false) && w.format(0x80L, bits(2.5f), true).equals("2.5"), "the Frozen list keeps showing it as a float");
        // A card made again finds what the host already holds
        MemSearchModel again = new MemSearchModel(wf);
        again.reloadFrozen();
        check(again.frozenCount() == 1 && again.isFrozen(0x80L), "frozen values come back from the host");
        wf.here = false;
        wf.held.clear();
        again.reloadFrozen();
        check(again.frozenCount() == 0, "the host holds none now");

        System.out.println("ok");
    }
}
