package app.rewind;

import android.view.View;
import android.widget.TextView;

/** An action's accessible name stays available when the remote moves away. */
final class CompactChip implements View.OnFocusChangeListener {
    private final String collapsed, expanded;

    CompactChip(String collapsed, String expanded) {
        this.collapsed = collapsed;
        this.expanded = expanded;
    }

    static void symbol(TextView chip, String name, String symbol) {
        bind(chip, name, symbol, symbol + "  " + name);
    }

    /** A Ui.button with a compound drawable already supplies the icon. */
    static void action(TextView chip, String name, boolean active) {
        active(chip, active);
        bind(chip, name, "", "  " + name);
    }

    static void active(TextView chip, boolean active) {
        if (chip.isSelected() != active) {
            chip.setSelected(active);
            Ui.chip(chip, Ui.ACCENT, active, false);
            chip.setCompoundDrawableTintList(chip.getTextColors());
        }
    }

    private static void bind(TextView chip, String name, String collapsed, String expanded) {
        if (name.equals(chip.getContentDescription())
                && chip.getOnFocusChangeListener() instanceof CompactChip) return;
        chip.setContentDescription(name);
        chip.setSingleLine(true);
        if (chip.getCompoundDrawablePadding() != 0) chip.setCompoundDrawablePadding(0);
        CompactChip listener = new CompactChip(collapsed, expanded);
        chip.setOnFocusChangeListener(listener);
        listener.onFocusChange(chip, chip.hasFocus());
    }

    String display(boolean focused) {
        return focused ? expanded : collapsed;
    }

    @Override public void onFocusChange(View view, boolean focused) {
        TextView chip = (TextView) view;
        String next = display(focused);
        if (!next.contentEquals(chip.getText())) chip.setText(next);
    }
}
