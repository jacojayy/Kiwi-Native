package hernandez.kiwinative.kiwi.memsearch;

import android.app.Activity;
import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import hernandez.kiwinative.MemSearchBridge;
import hernandez.kiwinative.kiwi.KiwiPrefs;
import hernandez.kiwinative.kiwi.ingame.Look;

/**
 * The in-game panel's Search tab (hernandez.kiwinative.ModsPanel puts it between Mods and Controls): what Memory search is, and the button that opens its card
 * (MemSearchCard) over the game. The card is the tool; the tab is only the way to it from the panel, which closes so the game shows.
 */
public final class MemSearchTab {
    private MemSearchTab() {}

    /** Whether the panel has the tab: the host has Memory search, and the player has not hidden the in-game tabs (Settings › App › Mods tab, or the game's Show in the game) */
    public static boolean wanted(Context c, String titleId) { return allowed(c, titleId) && MemSearchBridge.here(); }

    /** The player's side of it: the in-game tabs are not hidden (Kiwi Core's Search button asks only this, and its own library for the rest) */
    public static boolean allowed(Context c, String titleId) { return KiwiPrefs.modsTabAll(c) && KiwiPrefs.modsTab(c, titleId); }

    /** The tab's content into box; close shuts the panel, style gives views added now the panel's look */
    public static void fill(Activity a, LinearLayout box, Runnable close, java.util.function.Consumer<View> style) {
        FrameLayout content = a.findViewById(android.R.id.content);
        float dp = a.getResources().getDisplayMetrics().density;
        TextView about = note(a, "Find a number the game keeps in memory, such as health or coins: type it, change it in the game, and narrow the list by what it did "
                + "until a few places are left. Then set a new value or freeze it so the game cannot change it.");
        box.addView(about);
        Button open = new Button(a);
        open.setAllCaps(false);
        open.setTextSize(14);
        update(open, MemSearchCard.shown(content));
        open.setOnClickListener(v -> {
            if (MemSearchCard.shown(content)) { MemSearchCard.hide(content); update(open, false); return; }
            close.run();
            MemSearchCard.show(a, content, new MemSearchBridge());
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.round(48 * dp));
        lp.topMargin = Math.round(14 * dp);
        box.addView(open, lp);
        box.addView(note(a, "A value changed here is stored when the game saves. Keep a copy of the save first (Back up the save in the game menu)."));
        style.accept(box);
    }

    private static void update(Button b, boolean shown) {
        b.setText(shown ? "Hide Memory search" : "Open Memory search");
        GradientDrawable d = new GradientDrawable();
        d.setColor(Look.YELLOW);
        d.setCornerRadius(999);
        b.setBackground(d);
        b.setTextColor(Look.ON_YELLOW);
    }

    /** A note as SidePanel.note makes it */
    private static TextView note(Context c, String s) {
        TextView n = new TextView(c);
        n.setText(s);
        n.setTextSize(12);
        n.setTextColor(Color.LTGRAY);
        n.setPadding(0, Math.round(10 * c.getResources().getDisplayMetrics().density), 0, 0);
        return n;
    }
}
