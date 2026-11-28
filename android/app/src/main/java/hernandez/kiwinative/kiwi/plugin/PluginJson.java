package hernandez.kiwinative.kiwi.plugin;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The one JSON shape the plugin files and the wire headers use: a flat object of strings, integers and the literals. Nothing nested, no duplicate keys, nothing
 * after the closing brace; anything else is an IOException, so a damaged or hostile file is refused instead of half read. Pure Java (no org.json) so the JVM tests
 * run it as it is.
 */
final class PluginJson {
    private PluginJson() {}

    private static final int MAX = 1 << 20;

    static Map<String, String> flat(String s) throws IOException {
        if (s.length() > MAX) throw new IOException("json too long");
        Map<String, String> out = new LinkedHashMap<>();
        int[] p = {0};
        ws(s, p);
        expect(s, p, '{');
        ws(s, p);
        if (peek(s, p) == '}') { p[0]++; return end(s, p, out); }
        while (true) {
            ws(s, p);
            String k = string(s, p);
            ws(s, p);
            expect(s, p, ':');
            ws(s, p);
            String v = peek(s, p) == '"' ? string(s, p) : token(s, p);
            if (out.put(k, v) != null) throw new IOException("duplicate key " + k);
            ws(s, p);
            char c = peek(s, p);
            p[0]++;
            if (c == '}') return end(s, p, out);
            if (c != ',') throw new IOException("json: , or } expected");
        }
    }

    /** s as a JSON string literal, quotes included */
    static String quote(String s) {
        StringBuilder b = new StringBuilder(s.length() + 2).append('"');
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '"' || c == '\\') b.append('\\').append(c);
            else if (c < 0x20) b.append(String.format("\\u%04x", (int) c));
            else b.append(c);
        }
        return b.append('"').toString();
    }

    private static Map<String, String> end(String s, int[] p, Map<String, String> out) throws IOException {
        ws(s, p);
        if (p[0] != s.length()) throw new IOException("json: text after the object");
        return out;
    }

    private static char peek(String s, int[] p) throws IOException {
        if (p[0] >= s.length()) throw new IOException("json: truncated");
        return s.charAt(p[0]);
    }

    private static void expect(String s, int[] p, char c) throws IOException {
        if (peek(s, p) != c) throw new IOException("json: " + c + " expected");
        p[0]++;
    }

    private static void ws(String s, int[] p) {
        while (p[0] < s.length() && (s.charAt(p[0]) == ' ' || s.charAt(p[0]) == '\n' || s.charAt(p[0]) == '\r' || s.charAt(p[0]) == '\t')) p[0]++;
    }

    private static String string(String s, int[] p) throws IOException {
        expect(s, p, '"');
        StringBuilder b = new StringBuilder();
        while (true) {
            char c = peek(s, p);
            p[0]++;
            if (c == '"') return b.toString();
            if (c < 0x20) throw new IOException("json: control character in a string");
            if (c != '\\') { b.append(c); continue; }
            char e = peek(s, p);
            p[0]++;
            switch (e) {
                case '"': case '\\': case '/': b.append(e); break;
                case 'n': b.append('\n'); break;
                case 't': b.append('\t'); break;
                case 'r': b.append('\r'); break;
                case 'b': b.append('\b'); break;
                case 'f': b.append('\f'); break;
                case 'u':
                    if (p[0] + 4 > s.length()) throw new IOException("json: truncated escape");
                    try { b.append((char) Integer.parseInt(s.substring(p[0], p[0] + 4), 16)); } catch (NumberFormatException x) { throw new IOException("json: bad escape"); }
                    p[0] += 4;
                    break;
                default: throw new IOException("json: bad escape");
            }
        }
    }

    /** An integer or true / false / null, kept as its text */
    private static String token(String s, int[] p) throws IOException {
        int a = p[0];
        while (p[0] < s.length() && ",} \n\r\t".indexOf(s.charAt(p[0])) < 0) p[0]++;
        String t = s.substring(a, p[0]);
        if (!t.matches("-?[0-9]{1,18}") && !t.equals("true") && !t.equals("false") && !t.equals("null")) throw new IOException("json: value not allowed here");
        return t;
    }
}
