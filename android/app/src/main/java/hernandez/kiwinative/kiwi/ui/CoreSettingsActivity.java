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
import android.widget.LinearLayout;
import android.widget.TextView;

import hernandez.kiwinative.KiwiBackgroundView;
import hernandez.kiwinative.R;
import hernandez.kiwinative.kiwi.plugin.CoreSettings;
import hernandez.kiwinative.kiwi.plugin.CoreSettingsCatalog;

/**
 * Settings › Kiwi Core: every setting the game components have, by section. A setting starts at the library's own default ("Default": nothing is written) and each
 * row sets one value or puts it back; a change applies at the game's next start on Kiwi Core (CoreSettings.lines). Back closes a section, then the page.
 */
public final class CoreSettingsActivity extends Activity {
    private static final String TAG = "kiwi";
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

    private void sections() {
        content.addView(PUi.header(this, PUi.back(this, v -> finish()), "Kiwi Core", pill("Reset all", v -> confirmResetAll())));
        PUi.add(content, PUi.body(this, "These apply to games that start on Kiwi Core, for every game, from their next start. A setting that says Default is not written: "
                + "Kiwi Core keeps its own default for it."), 4);
        LinearLayout list = PUi.add(content, PUi.listCard(this), 12);
        for (String s : CoreSettingsCatalog.SECTIONS) {
            int total = 0;
            for (CoreSettingsCatalog.Item i : CoreSettingsCatalog.ITEMS) if (i.section.equals(s)) total++;
            int changed = CoreSettings.changed(this, s);
            list.addView(new PUi.Setting(this, "⚙️", s, v -> { section = s; render(); })
                    .value(total + (total == 1 ? " setting" : " settings") + (changed == 0 ? "" : ", " + changed + " changed")).chevron(this).view);
        }
    }

    private void items() {
        content.addView(PUi.header(this, PUi.back(this, v -> { section = null; render(); }), section, null));
        String group = null;
        LinearLayout list = null;
        for (CoreSettingsCatalog.Item i : CoreSettingsCatalog.ITEMS) {
            if (!i.section.equals(section)) continue;
            if (list == null || !i.group.equals(group)) {
                group = i.group;
                if (!group.isEmpty()) PUi.add(content, PUi.section(this, group), PUi.SECTION_GAP);
                list = PUi.add(content, PUi.listCard(this), 8);
            }
            list.addView(row(i));
        }
    }

    private View row(CoreSettingsCatalog.Item i) {
        String value = CoreSettings.get(this, i.key);
        String now = CoreSettings.words(i, value);
        PUi.Setting s = new PUi.Setting(this, CoreSettings.valid(i, value) ? "✔️" : "⚙️", i.title, v -> edit(i)).chevron(this);
        s.value(i.description.isEmpty() ? now : now + "\n" + i.description);
        return s.view;
    }

    private void changed() { render(); }

    private void edit(CoreSettingsCatalog.Item i) {
        String stored = CoreSettings.get(this, i.key);
        switch (i.kind) {
            case CoreSettingsCatalog.SWITCH:
                pick(i, new String[] {"Default", "On", "Off"}, new String[] {null, "true", "false"}, stored);
                break;
            case CoreSettingsCatalog.CHOICE: {
                String[] labels = new String[i.labels.length + 1], values = new String[i.values.length + 1];
                labels[0] = "Default";
                for (int k = 0; k < i.labels.length; k++) { labels[k + 1] = i.labels[k]; values[k + 1] = i.values[k]; }
                pick(i, labels, values, stored);
                break;
            }
            default:
                type(i, stored);
        }
    }

    /** A list of the words (the first is Default): the one tapped is stored, Default puts the setting back */
    private void pick(CoreSettingsCatalog.Item i, String[] labels, String[] values, String stored) {
        int at = 0;
        for (int k = 0; k < values.length; k++) if (values[k] != null && values[k].equals(stored)) at = k;
        new AlertDialog.Builder(this).setTitle(i.title)
                .setSingleChoiceItems(labels, at, (d, which) -> { CoreSettings.set(this, i.key, values[which]); d.dismiss(); changed(); })
                .setNegativeButton("Cancel", null).show();
    }

    /** A number (within its range) or a text */
    private void type(CoreSettingsCatalog.Item i, String stored) {
        boolean number = i.kind == CoreSettingsCatalog.NUMBER;
        EditText box = new EditText(this);
        box.setSingleLine(true);
        box.setInputType(number ? InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_SIGNED : InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        if (stored != null) { box.setText(stored); box.setSelection(stored.length()); }
        box.setHint(number ? i.min + " to " + i.max + (i.units.isEmpty() ? "" : " " + i.units) : "Default");
        FrameLayout wrap = new FrameLayout(this);
        int p = PUi.dp(this, 20);
        wrap.setPadding(p, PUi.dp(this, 8), p, 0);
        wrap.addView(box);
        AlertDialog d = new AlertDialog.Builder(this).setTitle(i.title).setMessage(i.description.isEmpty() ? null : i.description).setView(wrap)
                .setPositiveButton("Set", null)
                .setNeutralButton("Default", (x, w) -> { CoreSettings.set(this, i.key, null); changed(); })
                .setNegativeButton("Cancel", null).create();
        d.setOnShowListener(x -> d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String text = box.getText().toString().trim();
            if (!CoreSettings.valid(i, text)) { box.setError(number ? "A number from " + i.min + " to " + i.max : "Type a value, or choose Default"); return; }
            CoreSettings.set(this, i.key, text);
            d.dismiss();
            changed();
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
