package hernandez.kiwinative.kiwi.memsearch;

import java.math.BigDecimal;
import java.math.MathContext;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.HashSet;
import java.util.regex.Pattern;

/**
 * Memory search without a screen: the candidate list, the type it is read as, a blind search waiting for its comparison and what is frozen, with the steps that
 * change them (each one blocks on the backend, so a caller runs it off the UI thread) and how a value is typed and shown. MemSearchCard is its screen, and
 * MemSearchJvmTest reads it. The steps are the usual Cheat Engine ones: a first scan for a number (or a blind snapshot when it is not known), then narrowing
 * by what the number did, until a few addresses are left, then writing or holding one.
 */
public final class MemSearchModel {
    /** Candidates shown; the list behind them holds every one the host kept */
    public static final int DISPLAY_LIMIT = 100;

    /** How a step ended */
    public enum Outcome { OK, NOT_HERE, NO_HEAP, NO_MEMORY, BAD_VALUE, FAILED }

    /** A place in the heap and the 32 bits it held at the last read */
    public static final class Match {
        public final long address;
        public final int value;
        public Match(long address, int value) { this.address = address; this.value = value; }
    }

    /** What was typed, as the host takes it: the bits and, for a float, how far a stored one may be from it and still count */
    public static final class Needle {
        public final int bits;
        public final float tolerance;
        Needle(int bits, float tolerance) { this.bits = bits; this.tolerance = tolerance; }
    }

    private static final Pattern WHOLE = Pattern.compile("[+-]?\\d{1,10}");
    private static final Pattern DECIMAL = Pattern.compile("[+-]?(\\d+\\.?\\d*|\\.\\d+)([eE][+-]?\\d+)?");

    private final MemSearchBackend be;
    private int type = MemSearchBackend.INT;
    private List<Match> matches = new ArrayList<>();
    private boolean awaitingBlind;
    private final Map<Long, Integer> frozen = new TreeMap<>();
    private final Set<Long> frozenFloat = new HashSet<>();   // frozen as floats: the Frozen list keeps showing them so after the type is moved

    public MemSearchModel(MemSearchBackend be) { this.be = be; }

    public synchronized int type() { return type; }
    public synchronized boolean floatType() { return type == MemSearchBackend.FLOAT; }
    public synchronized boolean awaitingBlind() { return awaitingBlind; }
    public synchronized int total() { return matches.size(); }
    public synchronized boolean hasMatches() { return !matches.isEmpty(); }
    public synchronized boolean isFrozen(long address) { return frozen.containsKey(address); }
    public synchronized int frozenCount() { return frozen.size(); }
    public synchronized Set<Long> frozenAddresses() { return new HashSet<>(frozen.keySet()); }

    /** The same bits mean different things as an integer and as a float, so a new type starts the list over (a blind snapshot is raw memory and stays). True when a list was dropped */
    public synchronized boolean setType(int t) {
        if (t == type) return false;
        type = t;
        boolean had = !matches.isEmpty();
        matches = new ArrayList<>();
        return had;
    }

    // ---- What is typed and what is shown ----

    /** The text as a needle of the current type; null when it is not a number of that kind */
    public synchronized Needle parse(String text) { return parse(text, type == MemSearchBackend.FLOAT); }

    static Needle parse(String text, boolean asFloat) {
        String t = text == null ? "" : text.trim();
        if (!asFloat) {
            if (!WHOLE.matcher(t).matches()) return null;
            try { return new Needle(Integer.parseInt(t.startsWith("+") ? t.substring(1) : t), 0f); } catch (NumberFormatException e) { return null; }
        }
        // A game seldom stores what was typed, or shows it rounded: "87.3" accepts 87.25 up to 87.35 (half a unit of the last digit typed), "100" 99.5 up to 100.5
        String n = t.replace(',', '.');
        if (!DECIMAL.matcher(n).matches()) return null;
        float v;
        try { v = Float.parseFloat(n); } catch (NumberFormatException e) { return null; }
        if (Float.isNaN(v) || Float.isInfinite(v)) return null;
        int dot = n.indexOf('.'), decimals = 0;
        if (dot >= 0) while (dot + 1 + decimals < n.length() && Character.isDigit(n.charAt(dot + 1 + decimals))) decimals++;
        return new Needle(Float.floatToRawIntBits(v), (float) (0.5 * Math.pow(10, -decimals)));
    }

    /** Raw 32 bits as a float is shown: seven significant digits, no trailing zeros, an exponent only for the very large and the very small */
    public static String formatFloat(int bits) {
        float v = Float.intBitsToFloat(bits);
        if (Float.isNaN(v) || Float.isInfinite(v)) return Float.toString(v);
        if (v == 0f) return "0";
        float mag = Math.abs(v);
        if (mag >= 1e7f || mag < 1e-4f) return String.format(Locale.ROOT, "%.4e", v);
        return new BigDecimal((double) v).round(new MathContext(7)).stripTrailingZeros().toPlainString();
    }

    /** An address's value as the player reads it: a float if the list is of floats (the Frozen list: if that is how it was frozen), a whole number otherwise */
    public synchronized String format(long address, int bits, boolean inFrozenList) {
        return asFloat(address, inFrozenList) ? formatFloat(bits) : Integer.toString(bits);
    }

    /** Whether an address's value is read as a float: when the list is of floats; in the Frozen list, when it was frozen as one */
    public synchronized boolean asFloat(long address, boolean inFrozenList) {
        return inFrozenList ? frozenFloat.contains(address) : type == MemSearchBackend.FLOAT;
    }

    public static String formatAddress(long address) { return String.format(Locale.ROOT, "0x%016X", address); }

    // ---- The list ----

    /** The first 100 candidates (the rows), in address order as the host returns them */
    public synchronized List<Match> shown() { return new ArrayList<>(matches.subList(0, Math.min(DISPLAY_LIMIT, matches.size()))); }

    /** What is frozen, by address */
    public synchronized List<Match> frozenRows() {
        List<Match> rows = new ArrayList<>();
        for (Map.Entry<Long, Integer> e : frozen.entrySet()) rows.add(new Match(e.getKey(), e.getValue()));
        return rows;
    }

    static List<Match> decode(long[] pairs) {
        List<Match> out = new ArrayList<>(pairs == null ? 0 : pairs.length / 2);
        for (int i = 0; pairs != null && i + 1 < pairs.length; i += 2) out.add(new Match(pairs[i], (int) pairs[i + 1]));
        return out;
    }

    static long[] encode(List<Match> list) {
        long[] out = new long[list.size() * 2];
        for (int i = 0; i < list.size(); i++) { out[i * 2] = list.get(i).address; out[i * 2 + 1] = list.get(i).value; }
        return out;
    }

    // ---- Steps ----

    /** A first scan for the needle (new search) */
    public Outcome search(Needle n) {
        int t; synchronized (this) { t = type; }
        long[] r = be.search(n.bits, t, n.tolerance);
        if (r == null) return Outcome.NOT_HERE;
        synchronized (this) { awaitingBlind = false; matches = decode(r); }
        return Outcome.OK;
    }

    /** Of the list, the ones that still hold the needle */
    public Outcome refine(Needle n) {
        long[] cand; int t;
        synchronized (this) { cand = encode(matches); t = type; }
        long[] r = be.refine(cand, MemSearchBackend.EXACT, n.bits, t, n.tolerance);
        if (r == null) return Outcome.NOT_HERE;
        synchronized (this) { matches = decode(r); }
        return Outcome.OK;
    }

    /** A blind search's first step: the heap now, for Increased / Decreased / Unchanged to compare with. The list is emptied */
    public Outcome blind() {
        int r = be.snapshot();
        if (r == MemSearchBackend.NO_HEAP) return Outcome.NO_HEAP;
        if (r == MemSearchBackend.NO_MEMORY) return Outcome.NO_MEMORY;
        if (r != 0) return Outcome.NOT_HERE;
        synchronized (this) { awaitingBlind = true; matches = new ArrayList<>(); }
        return Outcome.OK;
    }

    /** Increased, Decreased or Unchanged: against the snapshot right after a blind search, against each candidate's own last value after that (so it chains) */
    public Outcome compare(int cmp) {
        boolean blind; int t; long[] cand;
        synchronized (this) { blind = awaitingBlind; t = type; cand = blind ? null : encode(matches); }
        long[] r = blind ? be.compare(cmp, t) : be.refine(cand, cmp, 0, t, 0f);
        if (r == null) return Outcome.NOT_HERE;
        synchronized (this) { awaitingBlind = false; matches = decode(r); }
        return Outcome.OK;
    }

    /**
     * An address set to the typed value (as a float when asFloat). One that is frozen has its held value changed instead: the host writes it again every 100 ms,
     * so a plain write would be undone by the old one. The row shows the new value at once
     */
    public Outcome write(long address, String typed, boolean asFloat) {
        Needle n = parse(typed, asFloat);
        if (n == null) return Outcome.BAD_VALUE;
        boolean held; synchronized (this) { held = frozen.containsKey(address); }
        if (held) {
            be.freeze(address, n.bits);
            synchronized (this) { frozen.put(address, n.bits); }
        } else if (!be.write(address, ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(n.bits).array())) {
            return Outcome.FAILED;
        }
        synchronized (this) {
            for (int i = 0; i < matches.size(); i++) if (matches.get(i).address == address) matches.set(i, new Match(address, n.bits));
        }
        return Outcome.OK;
    }

    /** Hold the value an address has now (as a float if the list is of floats), or let it go */
    public void toggleFreeze(long address, int value) {
        boolean held; boolean asFloat;
        synchronized (this) { held = frozen.containsKey(address); asFloat = type == MemSearchBackend.FLOAT; }
        if (held) {
            be.unfreeze(address);
            synchronized (this) { frozen.remove(address); frozenFloat.remove(address); }
        } else {
            be.freeze(address, value);
            synchronized (this) { frozen.put(address, value); if (asFloat) frozenFloat.add(address); }
        }
    }

    /** What the host holds, again (a panel that opens in a game that already holds some) */
    public void reloadFrozen() {
        long[] r = be.frozen();
        if (r == null) return;
        List<Match> list = decode(r);
        synchronized (this) {
            frozen.clear();
            for (Match m : list) frozen.put(m.address, m.value);
            frozenFloat.retainAll(frozen.keySet());
        }
    }
}
