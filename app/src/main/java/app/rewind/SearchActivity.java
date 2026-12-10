package app.rewind;

import android.app.Activity;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.GridLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/** Find channels by name, across every service or filtered to a single service. */
public class SearchActivity extends Activity {
    static final String EXTRA_QUERY = "query";

    /** Opens the search screen, searching for q right away. */
    static void open(android.content.Context c, String q) {
        android.content.Intent i = new android.content.Intent(c, SearchActivity.class).putExtra(EXTRA_QUERY, q);
        if (!(c instanceof Activity)) i.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK);
        c.startActivity(i);
    }

    private static final int COLUMNS = 5;
    private final ExecutorService io = Executors.newFixedThreadPool(2);
    private final Handler main = new Handler(Looper.getMainLooper());
    private Store store;
    private ImageLoader images;
    private EditText field;
    private LinearLayout filters;
    private TextView recentTitle;
    private LinearLayout recentRow;
    private GridLayout grid;
    private TextView status;
    private Service filter; // null = all services
    private int generation;
    private final Runnable runSearch = this::search;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Provider.init(this);
        Ui.fullScreenBg(this);
        store = new Store(this);
        images = new ImageLoader();

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(Ui.dp(this, 48), Ui.dp(this, 28), Ui.dp(this, 48), Ui.dp(this, 40));
        col.setClipChildren(false);
        scroll.addView(col);

        field = new EditText(this);
        field.setHint("Search channels");
        field.setHintTextColor(Ui.MUTED);
        field.setTextColor(Ui.TEXT);
        field.setTextSize(22);
        field.setSingleLine(true);
        field.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        field.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        field.setBackground(Ui.rounded(Ui.CARD, Ui.dp(this, 10)));
        field.setPadding(Ui.dp(this, 18), Ui.dp(this, 12), Ui.dp(this, 18), Ui.dp(this, 12));
        field.setOnEditorActionListener((v, id, e) -> {
            if (id == EditorInfo.IME_ACTION_SEARCH || id == EditorInfo.IME_ACTION_DONE
                    || (e != null && e.getKeyCode() == KeyEvent.KEYCODE_ENTER && e.getAction() == KeyEvent.ACTION_DOWN)) {
                main.removeCallbacks(runSearch);
                String q = field.getText().toString().trim();
                if (!q.isEmpty()) store.addSearch(q);
                search();
                hideKeyboard();
                if (grid.getChildCount() > 0) grid.getChildAt(0).requestFocus();
                return true;
            }
            return false;
        });
        field.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void afterTextChanged(Editable s) {
                main.removeCallbacks(runSearch);
                main.postDelayed(runSearch, 450);
            }
        });
        col.addView(field);

        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        hs.setClipToPadding(false);
        hs.setClipChildren(false);
        hs.setPadding(0, Ui.dp(this, 14), 0, Ui.dp(this, 2));
        filters = new LinearLayout(this);
        filters.setOrientation(LinearLayout.HORIZONTAL);
        filters.setClipChildren(false);
        hs.addView(filters);
        col.addView(hs);
        fillFilters(false);

        recentTitle = Ui.text(this, "Recent searches", 15, Ui.MUTED, true);
        recentTitle.setPadding(Ui.dp(this, 4), Ui.dp(this, 10), 0, Ui.dp(this, 2));
        col.addView(recentTitle);
        HorizontalScrollView rhs = new HorizontalScrollView(this);
        rhs.setHorizontalScrollBarEnabled(false);
        rhs.setClipToPadding(false);
        rhs.setClipChildren(false);
        rhs.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 4));
        recentRow = new LinearLayout(this);
        recentRow.setOrientation(LinearLayout.HORIZONTAL);
        recentRow.setClipChildren(false);
        rhs.addView(recentRow);
        col.addView(rhs);
        fillRecent();

        status = Ui.message(this, "Type a channel name.");
        status.setPadding(Ui.dp(this, 4), Ui.dp(this, 10), 0, Ui.dp(this, 8));
        col.addView(status);
        grid = new GridLayout(this);
        grid.setColumnCount(COLUMNS);
        grid.setClipChildren(false);
        col.addView(grid);

        setContentView(scroll);
        field.requestFocus();
        String q = getIntent().getStringExtra(EXTRA_QUERY);
        if (q != null && !q.isEmpty()) {
            field.setText(q);
            field.setSelection(q.length());
            field.post(() -> field.onEditorAction(EditorInfo.IME_ACTION_SEARCH));
        }
    }

    private void fillFilters(boolean focusSelected) {
        filters.removeAllViews();
        List<Provider> ready = Provider.readyOnes();
        if (ready.size() <= 1) {
            ((View) filters.getParent()).setVisibility(View.GONE);
            return;
        }
        ((View) filters.getParent()).setVisibility(View.VISIBLE);
        View selView = addFilterChip("All services", null);
        for (Provider p : ready) {
            View v = addFilterChip(p.service().label, p.service());
            if (p.service() == filter) selView = v;
        }
        if (focusSelected && selView != null) selView.requestFocus();
    }

    private View addFilterChip(String label, Service svc) {
        boolean active = filter == svc;
        int accent = svc == null ? Ui.ACCENT : svc.color;
        int focusText = svc == null ? 0xFF0B0D0E : svc.textColor;
        TextView b = Ui.text(this, label, 14, active ? accent : Ui.TEXT, true);
        b.setGravity(Gravity.CENTER);
        b.setPadding(Ui.dp(this, 16), Ui.dp(this, 7), Ui.dp(this, 16), Ui.dp(this, 7));
        GradientDrawable focused = Ui.rounded(accent, Ui.dp(this, 22));
        GradientDrawable idle = Ui.rounded(active ? 0xFF22282E : 0xFF1B1F22, Ui.dp(this, 22));
        if (active) idle.setStroke(Ui.dp(this, 2), accent);
        StateListDrawable s = new StateListDrawable();
        s.addState(new int[]{android.R.attr.state_focused}, focused);
        s.addState(new int[]{}, idle);
        b.setBackground(s);
        b.setFocusable(true);
        b.setClickable(true);
        b.setTag(svc == null ? "all" : svc.name());
        b.setOnFocusChangeListener((v, has) -> ((TextView) v).setTextColor(has ? focusText : active ? accent : Ui.TEXT));
        b.setOnClickListener(v -> {
            if (filter == svc) return;
            filter = svc;
            fillFilters(true);
            main.removeCallbacks(runSearch);
            search();
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, Ui.dp(this, 4), Ui.dp(this, 10), Ui.dp(this, 4));
        filters.addView(b, lp);
        return b;
    }

    private View activeFilterChip() {
        String tag = filter == null ? "all" : filter.name();
        View v = filters.findViewWithTag(tag);
        return v != null ? v : (filters.getChildCount() > 0 ? filters.getChildAt(0) : null);
    }

    @Override
    protected void onDestroy() {
        io.shutdownNow();
        images.shutdown();
        super.onDestroy();
    }

    private void hideKeyboard() {
        InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (imm != null) imm.hideSoftInputFromWindow(field.getWindowToken(), 0);
    }

    private void fillRecent() {
        recentRow.removeAllViews();
        List<String> list = store.recentSearches();
        boolean show = !list.isEmpty() && field.getText().toString().trim().isEmpty();
        recentTitle.setVisibility(show ? View.VISIBLE : View.GONE);
        ((View) recentRow.getParent()).setVisibility(show ? View.VISIBLE : View.GONE);
        if (!show) return;
        for (String term : list) {
            TextView chip = Ui.button(this, term);
            chip.setOnClickListener(v -> {
                field.setText(term);
                field.setSelection(term.length());
                store.addSearch(term);
                main.removeCallbacks(runSearch);
                search();
                hideKeyboard();
            });
            chip.setOnLongClickListener(v -> {
                Sheet.show(this, term, rows -> {
                    rows.add(new Sheet.Row("🔎  Search \"" + term + "\"", null, () -> {
                        field.setText(term);
                        field.setSelection(term.length());
                        store.addSearch(term);
                        main.removeCallbacks(runSearch);
                        search();
                        hideKeyboard();
                    }, false));
                    rows.add(new Sheet.Row("✕  Remove from recent searches", null, () -> {
                        store.removeSearch(term);
                        fillRecent();
                    }, false));
                    rows.add(new Sheet.Row("🗑  Clear all recent searches", null, () -> {
                        store.clearSearches();
                        fillRecent();
                    }, false));
                });
                return true;
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.setMargins(0, Ui.dp(this, 4), Ui.dp(this, 10), Ui.dp(this, 4));
            recentRow.addView(chip, lp);
        }
    }

    private void search() {
        final String q = field.getText().toString().trim();
        final Service only = filter;
        final int gen = ++generation;
        fillRecent();
        if (q.isEmpty()) {
            grid.removeAllViews();
            status.setText(only == null ? "Type a channel name." : "Type a " + only.label + " channel name.");
            return;
        }
        status.setText(only == null ? "Searching…" : "Searching " + only.label + "…");
        List<Provider> providers = new ArrayList<>();
        for (Provider p : Provider.readyOnes()) if (only == null || p.service() == only) providers.add(p);
        io.execute(() -> {
            ExecutorService pool = Executors.newFixedThreadPool(4);
            List<Future<List<Channel>>> fs = new ArrayList<>();
            for (Provider p : providers) fs.add(pool.submit(() -> p.search(q)));
            List<List<Channel>> lists = new ArrayList<>();
            List<String> errors = new ArrayList<>();
            for (int i = 0; i < fs.size(); i++) {
                try {
                    lists.add(fs.get(i).get());
                } catch (Exception e) {
                    Throwable c = e.getCause() != null ? e.getCause() : e;
                    errors.add(providers.get(i).service().label + " (" + c.getMessage() + ")");
                }
            }
            pool.shutdown();
            // Mix the services: best match of each in turn.
            List<Channel> res = new ArrayList<>();
            for (int i = 0; ; i++) {
                boolean any = false;
                for (List<Channel> l : lists) if (i < l.size()) {
                    res.add(l.get(i));
                    any = true;
                }
                if (!any) break;
            }
            main.post(() -> {
                if (gen != generation || isFinishing()) return;
                grid.removeAllViews();
                String err = errors.isEmpty() ? "" : " · couldn't search " + Ui.join(errors.toArray(new String[0]));
                String empty = only == null ? "No channels found." : "No " + only.label + " channels found.";
                String title = only == null ? "Channels" : only.label + " channels";
                status.setText((res.isEmpty() ? empty : title) + err);
                float density = getResources().getDisplayMetrics().density;
                int availDp = Math.round(getResources().getDisplayMetrics().widthPixels / density) - 96;
                int w = Math.min(Ui.CHANNEL_W + 20, availDp / COLUMNS - 16);
                for (Channel c : res) {
                    String st = c.live ? "LIVE" : (c.followers > 0 ? Ui.count(c.followers) + " followers" : "");
                    LinearLayout card = Ui.channelCard(this, images, c.service, c.name, c.avatar, c.live, st);
                    card.setOnClickListener(v -> {
                        store.addSearch(q);
                        ChannelActivity.open(this, c);
                    });
                    GridLayout.LayoutParams lp = new GridLayout.LayoutParams();
                    lp.width = Ui.dp(this, w);
                    lp.setMargins(Ui.dp(this, 8), Ui.dp(this, 8), Ui.dp(this, 8), Ui.dp(this, 8));
                    grid.addView(card, lp);
                }
            });
        });
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        if (Sheet.key(this, e)) return true;
        if (e.getAction() == KeyEvent.ACTION_DOWN) {
            int k = e.getKeyCode();
            View f = getCurrentFocus();
            boolean hasFilters = ((View) filters.getParent()).getVisibility() == View.VISIBLE;
            boolean hasRecent = ((View) recentRow.getParent()).getVisibility() == View.VISIBLE && recentRow.getChildCount() > 0;
            if (k == KeyEvent.KEYCODE_DPAD_DOWN && f == field) {
                if (hasFilters) {
                    View chip = activeFilterChip();
                    if (chip != null) {
                        hideKeyboard();
                        chip.requestFocus();
                        return true;
                    }
                } else if (hasRecent) {
                    hideKeyboard();
                    recentRow.getChildAt(0).requestFocus();
                    return true;
                }
            }
            if (k == KeyEvent.KEYCODE_DPAD_DOWN && f != null && f.getParent() == filters) {
                if (hasRecent) {
                    recentRow.getChildAt(0).requestFocus();
                    return true;
                }
                if (grid.getChildCount() > 0) {
                    grid.getChildAt(0).requestFocus();
                    return true;
                }
            }
            if (k == KeyEvent.KEYCODE_DPAD_UP && f != null && f.getParent() == recentRow) {
                if (hasFilters) {
                    View chip = activeFilterChip();
                    if (chip != null) chip.requestFocus();
                } else field.requestFocus();
                return true;
            }
            if (k == KeyEvent.KEYCODE_DPAD_UP && f != null && f.getParent() == filters) {
                field.requestFocus();
                return true;
            }
            if (k == KeyEvent.KEYCODE_DPAD_UP && f != null && f.getParent() == grid && grid.indexOfChild(f) < COLUMNS) {
                if (hasFilters) {
                    View chip = activeFilterChip();
                    if (chip != null) chip.requestFocus();
                } else field.requestFocus();
                return true;
            }
        }
        return super.dispatchKeyEvent(e);
    }
}
