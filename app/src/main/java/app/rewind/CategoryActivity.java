package app.rewind;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.GridLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/** Browse live streams by category or topic across every service at once. */
public class CategoryActivity extends Activity {
    static final String EXTRA_CATEGORY = "category";
    private static final int COLUMNS = 3;
    private static final List<String> DEFAULT_CATS = Arrays.asList(
            "Just Chatting", "Gaming", "News", "Politics", "Sports", "Music", "Podcasts", "Finance", "IRL", "Tech");

    private final ExecutorService io = Executors.newFixedThreadPool(5);
    private final Handler main = new Handler(Looper.getMainLooper());
    private ImageLoader images;

    private final List<String> categories = new ArrayList<>(DEFAULT_CATS);
    private String selected;
    private int loadGen;

    private LinearLayout header;
    private LinearLayout chips;
    private TextView heading;
    private TextView status;
    private GridLayout grid;

    static void open(Context c, String category) {
        Intent i = new Intent(c, CategoryActivity.class);
        if (category != null && !category.isEmpty()) i.putExtra(EXTRA_CATEGORY, category);
        if (!(c instanceof Activity)) i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        c.startActivity(i);
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Provider.init(this);
        Ui.fullScreenBg(this);
        images = new ImageLoader();

        String initial = getIntent().getStringExtra(EXTRA_CATEGORY);
        if (initial != null && !initial.trim().isEmpty()) {
            selected = initial.trim();
            addCategoryIfNew(selected, true);
        } else {
            selected = categories.get(0);
        }

        ScrollView scroll = new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setFillViewport(true);
        scroll.setFocusable(false);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(0, Ui.dp(this, 22), 0, Ui.dp(this, 40));
        col.setClipChildren(false);
        scroll.addView(col);

        header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(Ui.dp(this, 48), 0, Ui.dp(this, 48), Ui.dp(this, 10));
        TextView title = Ui.text(this, "Categories", 24, Ui.ACCENT, true);
        header.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        TextView custom = Ui.button(this, "Any topic…");
        custom.setOnClickListener(v -> customTopicSheet());
        header.addView(custom);
        TextView refresh = Ui.button(this, "Refresh");
        refresh.setOnClickListener(v -> loadCategory(selected));
        header.addView(refresh, Ui.gap(this));
        col.addView(header);

        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        hs.setClipToPadding(false);
        hs.setClipChildren(false);
        hs.setPadding(Ui.dp(this, 44), Ui.dp(this, 4), Ui.dp(this, 44), Ui.dp(this, 8));
        chips = new LinearLayout(this);
        chips.setOrientation(LinearLayout.HORIZONTAL);
        chips.setClipChildren(false);
        hs.addView(chips);
        col.addView(hs);

        heading = Ui.text(this, selected, 20, Ui.TEXT, true);
        heading.setPadding(Ui.dp(this, 48), Ui.dp(this, 10), Ui.dp(this, 48), Ui.dp(this, 2));
        col.addView(heading);
        status = Ui.message(this, "Loading…");
        col.addView(status);

        grid = new GridLayout(this);
        grid.setColumnCount(COLUMNS);
        grid.setPadding(Ui.dp(this, 40), Ui.dp(this, 4), Ui.dp(this, 40), 0);
        grid.setClipChildren(false);
        col.addView(grid);

        setContentView(scroll);
        fillChips(true);
        loadTopCategories();
        loadCategory(selected);
    }

    private void addCategoryIfNew(String name, boolean front) {
        for (String existing : categories) if (existing.equalsIgnoreCase(name)) return;
        if (front) categories.add(0, name);
        else categories.add(name);
    }

    private void fillChips(boolean focusSelected) {
        chips.removeAllViews();
        View selView = null;
        for (int i = 0; i < categories.size(); i++) {
            String cat = categories.get(i);
            boolean active = cat.equalsIgnoreCase(selected);
            TextView b = chipButton(cat, active);
            b.setOnClickListener(v -> select(cat));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.setMargins(Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 8), Ui.dp(this, 4));
            chips.addView(b, lp);
            if (active) selView = b;
        }
        if (focusSelected && selView != null) selView.requestFocus();
    }

    private TextView chipButton(String label, boolean active) {
        TextView b = Ui.text(this, label, 14, active ? Ui.ACCENT : Ui.TEXT, true);
        b.setGravity(Gravity.CENTER);
        b.setPadding(Ui.dp(this, 16), Ui.dp(this, 8), Ui.dp(this, 16), Ui.dp(this, 8));
        GradientDrawable focused = Ui.rounded(Ui.ACCENT, Ui.dp(this, 22));
        GradientDrawable idle = Ui.rounded(active ? 0xFF1E3224 : 0xFF23282D, Ui.dp(this, 22));
        if (active) idle.setStroke(Ui.dp(this, 2), Ui.ACCENT);
        StateListDrawable s = new StateListDrawable();
        s.addState(new int[]{android.R.attr.state_focused}, focused);
        s.addState(new int[]{}, idle);
        b.setBackground(s);
        b.setFocusable(true);
        b.setClickable(true);
        b.setOnFocusChangeListener((v, has) -> ((TextView) v).setTextColor(has ? 0xFF0B0D0E : active ? Ui.ACCENT : Ui.TEXT));
        return b;
    }

    private void select(String cat) {
        selected = cat;
        addCategoryIfNew(cat, true);
        heading.setText(cat);
        fillChips(true);
        loadCategory(cat);
    }

    private void customTopicSheet() {
        final String[] typed = {""};
        final Sheet[] ref = {null};
        ref[0] = Sheet.show(this, "Browse any game or topic", rows -> {
            String q = typed[0].trim();
            if (!q.isEmpty()) {
                rows.add(new Sheet.Row("🔎  Browse \"" + q + "\"", "Live streams across every service", () -> select(q), false));
            }
            String ql = q.toLowerCase(Locale.ROOT);
            for (String cat : categories) {
                if (!ql.isEmpty() && !cat.toLowerCase(Locale.ROOT).contains(ql)) continue;
                rows.add(new Sheet.Row(cat, cat.equalsIgnoreCase(selected) ? "Showing now" : null, () -> select(cat), false));
            }
        }).search("Type a game or topic (or from phone)", text -> {
            typed[0] = text;
            if (ref[0] != null) ref[0].refresh();
        });
    }

    private void loadTopCategories() {
        List<Provider> providers = Provider.readyOnes();
        io.execute(() -> {
            List<String> extra = new ArrayList<>();
            for (Provider p : providers) {
                try {
                    extra.addAll(p.topCategories());
                } catch (Exception ignored) {
                }
            }
            if (extra.isEmpty()) return;
            main.post(() -> {
                if (isFinishing()) return;
                int before = categories.size();
                for (String c : extra) {
                    if (categories.size() >= 28) break;
                    addCategoryIfNew(c, false);
                }
                if (categories.size() > before) {
                    View f = getCurrentFocus();
                    boolean inChips = f != null && f.getParent() == chips;
                    fillChips(inChips);
                }
            });
        });
    }

    private void loadCategory(String cat) {
        final int gen = ++loadGen;
        heading.setText(cat);
        grid.removeAllViews();
        status.setVisibility(View.VISIBLE);
        status.setText("Loading live streams in " + cat + "…");
        List<Provider> providers = Provider.readyOnes();
        io.execute(() -> {
            ExecutorService pool = Executors.newFixedThreadPool(4);
            List<Future<List<Channel>>> fs = new ArrayList<>();
            for (Provider p : providers) fs.add(pool.submit(() -> Store.dropHidden(p.liveInCategory(cat))));
            List<List<Channel>> lists = new ArrayList<>();
            for (Future<List<Channel>> f : fs) {
                try {
                    lists.add(f.get());
                } catch (Exception ignored) {
                }
            }
            pool.shutdown();
            // Interleave services so every service shows up near the top.
            List<Channel> mixed = new ArrayList<>();
            Set<String> seen = new HashSet<>();
            for (int i = 0; ; i++) {
                boolean any = false;
                for (List<Channel> l : lists) {
                    if (i < l.size()) {
                        any = true;
                        Channel c = l.get(i);
                        if (seen.add(c.key().toLowerCase(Locale.ROOT))) mixed.add(c);
                    }
                }
                if (!any) break;
            }
            main.post(() -> {
                if (gen != loadGen || isFinishing()) return;
                fillGrid(cat, mixed);
            });
        });
    }

    private void fillGrid(String cat, List<Channel> list) {
        grid.removeAllViews();
        if (list.isEmpty()) {
            status.setVisibility(View.VISIBLE);
            status.setText("No live streams found in " + cat + " right now.");
            return;
        }
        status.setVisibility(View.GONE);
        float density = getResources().getDisplayMetrics().density;
        int availDp = Math.round(getResources().getDisplayMetrics().widthPixels / density) - 80;
        int cardWdp = availDp / COLUMNS - 16;
        for (Channel c : list) {
            String sub = Ui.join(c.name, c.viewers > 0 ? Ui.count(c.viewers) + " watching" : null);
            LinearLayout card = Ui.tag(Ui.wideCard(this, cardWdp, images, c.thumbUrl(), "LIVE", Ui.LIVE, 0,
                    c.liveTitle.isEmpty() ? c.name : c.liveTitle, sub), c.service);
            card.setOnClickListener(v -> Ui.openLive(this, c));
            card.setOnLongClickListener(v -> {
                ChannelActivity.open(this, c);
                return true;
            });
            GridLayout.LayoutParams lp = new GridLayout.LayoutParams();
            lp.width = Ui.dp(this, cardWdp);
            lp.setMargins(Ui.dp(this, 8), Ui.dp(this, 8), Ui.dp(this, 8), Ui.dp(this, 8));
            grid.addView(card, lp);
        }
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        if (Sheet.key(this, e)) return true;
        if (e.getAction() == KeyEvent.ACTION_DOWN && e.getKeyCode() == KeyEvent.KEYCODE_DPAD_DOWN) {
            View f = getCurrentFocus();
            if (f != null && f.getParent() == chips && grid.getChildCount() > 0) {
                grid.getChildAt(0).requestFocus();
                return true;
            }
        }
        return super.dispatchKeyEvent(e);
    }

    @Override
    protected void onDestroy() {
        io.shutdownNow();
        images.shutdown();
        super.onDestroy();
    }
}
