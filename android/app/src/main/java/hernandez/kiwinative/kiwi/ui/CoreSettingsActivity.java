package hernandez.kiwinative.kiwi.ui;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.os.Bundle;
import android.text.InputType;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import hernandez.kiwinative.KiwiBackgroundView;
import hernandez.kiwinative.R;
import hernandez.kiwinative.kiwi.plugin.CoreDefaults;
import hernandez.kiwinative.kiwi.plugin.CoreSettings;
import hernandez.kiwinative.kiwi.plugin.CoreSettingsCatalog;

/**
 * Settings › Kiwi Core: every setting the game components have, in a few sections (Graphics first: what most players change; the rare ones are in Advanced graphics and
 * Debug). A setting nobody changed shows what it is ("On (default)", from the library's own list: CoreDefaults) and is not written; a change applies at the game's next
 * start on Kiwi Core (CoreSettings.lines). Back closes a section, then the page.
 */
public final class CoreSettingsActivity extends Activity {
    private static final String TAG = "kiwi";
    private static final String[][] SECTION_LOOK = {   // section, its icon, what it holds
            {"Graphics", "core_section_graphics", "Resolution, picture, quality and speed"},
            {"Performance", "core_section_performance", "Speed limit and clocks"},
            {"System", "core_section_system", "Language, region, sound, quick saves and applets"},
            {"Advanced graphics", "core_section_advanced", "Textures, shaders, synchronization, extensions and fixes"},
            {"Debug", "core_section_debug", "Logging and developer options: leave them unless you were asked"}};
    private LinearLayout content;
    private String section;   // the open section, null for the list of sections

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        FrameLayout frame = new FrameLayout(this);
        frame.setBackgroundColor(PUi.col(this, R.color.bn_bg));
        frame.addView(new KiwiBackgroundView(this), new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        setContentView(frame);
        content = PUi.page(this, frame, 760);
        ((View) content.getParent()).setFocusable(false);
        try {   // a controller: Settings' focus frame (PadFocus, package-private)
            java.lang.reflect.Method m = Class.forName("hernandez.kiwinative.PadFocus").getDeclaredMethod("watch", android.view.Window.class);
            m.setAccessible(true);
            m.invoke(null, getWindow());
        } catch (ReflectiveOperationException | RuntimeException e) { Log.w(TAG, "focus frame: " + e); }
        render();
    }

    @Override public void onBackPressed() {
        if (section != null) { section = null; render(); return; }
        super.onBackPressed();
    }

    @Override public boolean onKeyUp(int keyCode, android.view.KeyEvent e) {
        if (keyCode == android.view.KeyEvent.KEYCODE_BUTTON_B) { onBackPressed(); return true; }   // B is Back, as on Settings
        return super.onKeyUp(keyCode, e);
    }

    private void render() {
        content.removeAllViews();
        if (section == null) sections(); else items();
    }

    private TextView pill(String s, View.OnClickListener l) {
        TextView t = PUi.text(this, s, 14, R.color.bn_text, 700);
        t.setPadding(PUi.dp(this, 12), PUi.dp(this, 8), PUi.dp(this, 12), PUi.dp(this, 8));
        t.setBackground(PUi.ripple(this, PUi.round(PUi.col(this, R.color.bn_tint), PUi.dp(this, 999), 0, 0)));
        t.setOnClickListener(l);
        t.setFocusable(true);
        return t;
    }

    private String[] look(String s) {
        for (String[] l : SECTION_LOOK) if (l[0].equals(s)) return l;
        return new String[] {s, "core_section_system", ""};
    }

    /** A row's tile shows the section's picture in place of the emoji PUi.Setting starts with */
    private PUi.Setting withIcon(PUi.Setting s, String icon) {
        int id = getResources().getIdentifier(icon, "drawable", getPackageName());
        if (id == 0) return s;
        ImageView img = new ImageView(this);
        img.setImageDrawable(PUi.icon(this, id, R.color.bn_text));
        int pad = PUi.dp(this, 9);
        img.setPadding(pad, pad, pad, pad);
        img.setBackground(PUi.round(PUi.col(this, R.color.bn_tint), PUi.dp(this, 12), 0, 0));
        img.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        s.view.removeViewAt(0);
        s.view.addView(img, 0, new LinearLayout.LayoutParams(PUi.dp(this, 40), PUi.dp(this, 40)));
        return s;
    }

    private void sections() {
        content.addView(PUi.header(this, PUi.back(this, v -> finish()), "Kiwi Core", pill("Reset all", v -> confirmResetAll())));
        PUi.add(content, PUi.body(this, "These apply to games that start on Kiwi Core, for every game, from their next start. A setting you did not change shows its own value "
                + "marked (default) and is not written."), 4);
        int mode = CoreSettings.mode(this);
        LinearLayout modeCard = PUi.add(content, PUi.listCard(this), 12);
        modeCard.addView(withIcon(new PUi.Setting(this, "", "Mode", v -> chooseMode()).value((mode < 0 ? "Custom" : CoreSettings.MODE_NAMES[mode])
                + "\nSpeed, Normal or Quality: the picture settings in one tap").chevron(this), "core_section_performance").view);
        LinearLayout list = PUi.add(content, PUi.listCard(this), 12);
        for (String s : CoreSettingsCatalog.SECTIONS) {
            int changed = CoreSettings.changed(this, s);
            String[] lk = look(s);
            list.addView(withIcon(new PUi.Setting(this, "", s, v -> { section = s; render(); })
                    .value(lk[2] + (changed == 0 ? "" : "\n" + changed + " changed")).chevron(this), lk[1]).view);
        }
    }

    /** Speed, Normal or Quality: resolution, filter, anti-aliasing, GPU mode and async shaders together */
    private void chooseMode() {
        String[] labels = new String[3];
        for (int k = 0; k < 3; k++) labels[k] = CoreSettings.MODE_NAMES[k] + ": " + CoreSettings.MODE_WORDS[k];
        new AlertDialog.Builder(this).setTitle("Mode")
                .setSingleChoiceItems(labels, CoreSettings.mode(this), (d, which) -> { CoreSettings.applyMode(this, which); d.dismiss(); render(); })
                .setNegativeButton("Cancel", null).show();
    }

    private void items() {
        content.addView(PUi.header(this, PUi.back(this, v -> { section = null; render(); }), section, null));
        String icon = look(section)[1];
        String group = null;
        LinearLayout list = null;
        for (CoreSettingsCatalog.Item i : CoreSettingsCatalog.ITEMS) {
            if (!i.section.equals(section)) continue;
            if (list == null || !i.group.equals(group)) {
                group = i.group;
                if (!group.isEmpty()) PUi.add(content, PUi.section(this, group), PUi.SECTION_GAP);
                list = PUi.add(content, PUi.listCard(this), 8);
            }
            list.addView(withIcon(new PUi.Setting(this, "", i.title, v -> edit(i)).value(shown(i)).chevron(this), icon).view);
        }
    }

    /** What a row says it is now: the value, marked (default) when it is what nobody changed. A setting with no known default says Default */
    private String shown(CoreSettingsCatalog.Item i) {
        String stored = CoreSettings.get(this, i.key);
        String def = CoreDefaults.words(i);
        if (CoreSettings.valid(i, stored)) {
            String w = CoreSettings.words(i, stored);
            return def != null && w.equals(def) ? w + " (default)" : w;
        }
        return def != null ? def + " (default)" : "Default";
    }

    private void edit(CoreSettingsCatalog.Item i) {
        String[] labels, values;   // the words and what each stores; a null value puts the setting back to its default
        String def = CoreSettingsCatalog.defaultOf(i.key);
        boolean known = def != null && CoreSettings.valid(i, def);
        switch (i.kind) {
            case CoreSettingsCatalog.SWITCH:
                labels = new String[] {"On", "Off"};
                values = new String[] {"true", "false"};
                break;
            case CoreSettingsCatalog.CHOICE:
                labels = i.labels.clone();
                values = i.values.clone();
                break;
            default:
                type(i, known ? def : null);
                return;
        }
        String stored = CoreSettings.get(this, i.key);
        int at = -1;
        String now = CoreSettings.valid(i, stored) ? stored : known ? def : null;
        for (int k = 0; k < values.length; k++) if (values[k].equals(now)) at = k;
        if (known) {   // the default's own row is the way back to it: nothing is stored
            for (int k = 0; k < values.length; k++) if (values[k].equals(def)) { labels[k] = labels[k] + " (default)"; values[k] = null; }
        } else {   // not known yet: a first row says Default
            String[] l2 = new String[labels.length + 1], v2 = new String[values.length + 1];
            l2[0] = "Default";
            for (int k = 0; k < labels.length; k++) { l2[k + 1] = labels[k]; v2[k + 1] = values[k]; }
            labels = l2; values = v2;
            at = CoreSettings.valid(i, stored) ? at + 1 : 0;
        }
        final String[] vals = values;
        new AlertDialog.Builder(this).setCustomTitle(titleView(i))
                .setSingleChoiceItems(labels, at, (d, which) -> { CoreSettings.set(this, i.key, vals[which]); d.dismiss(); render(); })
                .setNegativeButton("Cancel", null).show();
    }

    /** The dialog's title, with the setting's own explanation under it */
    private View titleView(CoreSettingsCatalog.Item i) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int p = PUi.dp(this, 20);
        box.setPadding(p, PUi.dp(this, 18), p, PUi.dp(this, 6));
        TextView t = PUi.text(this, i.title, 20, R.color.bn_text, 700);
        box.addView(t);
        if (!i.description.isEmpty()) {
            TextView d = PUi.small(this, i.description);
            d.setPadding(0, PUi.dp(this, 6), 0, 0);
            box.addView(d);
        }
        return box;
    }

    /** A number (within its range) or a text; def is the default in words when it is known */
    private void type(CoreSettingsCatalog.Item i, String def) {
        boolean number = i.kind == CoreSettingsCatalog.NUMBER;
        String stored = CoreSettings.get(this, i.key);
        EditText box = new EditText(this);
        box.setSingleLine(true);
        box.setInputType(number ? InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_SIGNED : InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        if (stored != null) { box.setText(stored); box.setSelection(stored.length()); }
        box.setHint(def != null ? def + " (default)" : number ? i.min + " to " + i.max + (i.units.isEmpty() ? "" : " " + i.units) : "Default");
        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);
        int p = PUi.dp(this, 20);
        wrap.setPadding(p, PUi.dp(this, 4), p, 0);
        if (number) {
            TextView range = PUi.small(this, "From " + i.min + " to " + i.max + (i.units.isEmpty() ? "" : " " + i.units));
            range.setPadding(0, 0, 0, PUi.dp(this, 4));
            wrap.addView(range);
        }
        wrap.addView(box);
        AlertDialog d = new AlertDialog.Builder(this).setCustomTitle(titleView(i)).setView(wrap)
                .setPositiveButton("Set", null)
                .setNeutralButton(def != null ? "Use default" : "Default", (x, w) -> { CoreSettings.set(this, i.key, null); render(); })
                .setNegativeButton("Cancel", null).create();
        d.setOnShowListener(x -> d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String text = box.getText().toString().trim();
            if (!CoreSettings.valid(i, text)) { box.setError(number ? "A number from " + i.min + " to " + i.max : "Type a value, or choose Default"); return; }
            CoreSettings.set(this, i.key, text);
            d.dismiss();
            render();
        }));
        d.show();
    }

    private void confirmResetAll() {
        new AlertDialog.Builder(this).setTitle("Reset all").setMessage("Every Kiwi Core setting goes back to its default.")
                .setPositiveButton("Reset all", (d, w) -> { CoreSettings.resetAll(this); render(); }).setNegativeButton("Cancel", null).show();
    }

    /** The page, from Settings */
    public static void open(Context c) { c.startActivity(new android.content.Intent(c, CoreSettingsActivity.class)); }
}
