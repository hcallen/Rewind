package app.rewind;

import android.app.Activity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.List;

/** Shared group actions on Home and the Groups screen. */
final class GroupBar {
    private GroupBar() {
    }

    static TextView pill(Activity a, String label, boolean active, View.OnClickListener action) {
        return serviceFilterPill(a, label, Ui.ACCENT, active, action);
    }

    static TextView serviceFilterPill(Activity a, String label, int color, boolean active, View.OnClickListener onClick) {
        TextView tv = Ui.text(a, label, 12, Ui.TEXT, true);
        tv.setSingleLine(true);
        tv.setPadding(Ui.dp(a, 12), Ui.dp(a, 5), Ui.dp(a, 12), Ui.dp(a, 5));
        Ui.chip(tv, color, active, false);
        tv.setOnClickListener(onClick);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.rightMargin = Ui.dp(a, 8);
        tv.setLayoutParams(lp);
        return tv;
    }

    static TextView iconPill(Activity a, String icon) {
        TextView tv = Ui.text(a, "", 12, Ui.TEXT, true);
        tv.setGravity(android.view.Gravity.CENTER);
        tv.setSingleLine(true);
        tv.setPadding(Ui.dp(a, 12), Ui.dp(a, 5), Ui.dp(a, 12), Ui.dp(a, 5));
        Ui.chip(tv, Ui.ACCENT, false, false);
        if (icon != null) {
            tv.setCompoundDrawablesRelative(Icons.drawable(a, icon, 16), null, null, null);
            tv.setCompoundDrawablePadding(0);
            tv.setCompoundDrawableTintList(tv.getTextColors());
        }
        return tv;
    }

    private static TextView groupAction(Activity a, String icon, String label, boolean active, View.OnClickListener action) {
        TextView chip = pill(a, "", active, action);
        CompactChip.symbol(chip, label, icon);
        return chip;
    }

    static int randomIndex(int size) {
        return java.util.concurrent.ThreadLocalRandom.current().nextInt(size);
    }

    static void add(Activity a, LinearLayout bar, Store store, Store.Group g, boolean several,
                    List<Channel> together, List<GroupCard> choices, Runnable refresh) {
        if (several) bar.addView(groupAction(a, "⇅", I18n.f("Sort: %s", I18n.t(GroupSort.label(g.sort))) + " ▾",
                !GroupSort.DEFAULT.equals(g.sort), v -> Ui.sortGroup(a, v, store, g, refresh)));
        bar.addView(groupAction(a, "✎", I18n.t("Edit") + " ▾", false, v -> Ui.editGroup(a, store, g, refresh)));
        if (GroupCard.multi(together.size())) bar.addView(groupAction(a, "▦", I18n.t("Multi-view"), false,
                v -> MultiView.openChannels(a, together, store.multiFocus())));
        if (choices.size() > 1) bar.addView(groupAction(a, "🎲", I18n.t("Random"), false, v -> {
            GroupCard pick = choices.get(randomIndex(choices.size()));
            if (pick.video == null) Ui.openLive(a, pick.channel, store);
            else Ui.openVideo(a, pick.video, store);
        }));
    }
}
