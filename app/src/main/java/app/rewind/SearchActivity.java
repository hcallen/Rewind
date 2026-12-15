package app.rewind;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.os.Build;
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
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/**
 * Search and browse in one screen: type to find channels (and live streams about what you typed),
 * or leave the box empty to browse live streams by category. Filters: service, following only and
 * stream language.
 */
public class SearchActivity extends Activity {
    static final String EXTRA_QUERY = "query";
    static final String EXTRA_CATEGORY = "category";

    /** Opens the screen searching for q right away. */
    static void open(Context c, String q) {
        Intent i = new Intent(c, SearchActivity.class).putExtra(EXTRA_QUERY, q);
        if (!(c instanceof Activity)) i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        c.startActivity(i);
    }

    /** Opens the screen browsing a category (or the first one when null). */
    static void browse(Context c, String category) {
        Intent i = new Intent(c, SearchActivity.class);
        if (category != null && !category.isEmpty()) i.putExtra(EXTRA_CATEGORY, category);
        if (!(c instanceof Activity)) i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        c.startActivity(i);
    }

    private static final int CHANNEL_COLUMNS = 5;
    private static final int LIVE_COLUMNS = 3;
    private static final List<String> DEFAULT_CATS = Arrays.asList(
            "Just Chatting", "Gaming", "News", "Politics", "Sports", "Music", "Podcasts", "Finance", "IRL", "Tech");
    /** Rumble's own sections (rumble.com/category/…); it has no Just Chatting or IRL. */
    private static final List<String> RUMBLE_CATS = Arrays.asList(
            "Gaming", "News", "Podcasts", "Sports", "Music", "Finance", "Entertainment", "Viral", "Vlogs");
    /** YouTube looks a category up as a search, so anything works except site-specific names. */
    private static final List<String> YOUTUBE_CATS = Arrays.asList(
            "Gaming", "News", "Politics", "Sports", "Music", "Podcasts", "Finance", "Tech");

    /** The chips to start from for a service filter: Kick and Twitch then add their own popular categories. */
    private static List<String> startingCategories(Service s) {
        if (s == Service.RUMBLE) return RUMBLE_CATS;
        if (s == Service.YOUTUBE) return YOUTUBE_CATS;
        if (s == Service.KICK || s == Service.TWITCH || s == Service.ODYSEE) return Collections.emptyList(); // their real categories load next
        if (s == Service.VAUGHN || s == Service.BITCHUTE) return Collections.emptyList(); // no categories to list
        return DEFAULT_CATS;
    }

    private final ExecutorService io = Executors.newFixedThreadPool(4);
    private final Handler main = new Handler(Looper.getMainLooper());
    private Store store;
    private ImageLoader images;

    private LinearLayout top;
    private EditText field;
    private TextView clearBtn;
    private TextView followBtn, langBtn;
    private LinearLayout filters, recentRow, catRow;
    private TextView recentTitle, catTitle, channelTitle, liveTitle;
    /** Live streams being fetched: the screen's pill says so (with a channel search, whichever began last). */
    private void liveLoading(boolean on) {
        ProgressPill pill = ProgressPill.of(this);
        if (on) pill.begin("live", I18n.t("Loading live streams…"));
        else pill.end("live");
    }
    private GridLayout channelGrid, liveGrid;

    private Service filter; // null = all services
    private boolean followingOnly;
    private final List<String> categories = new ArrayList<>();
    private final Map<String, Service> catServices = new java.util.HashMap<>();
    private String selectedCat;
    private volatile int searchGen, liveGen;
    private Future<?> channelJob, liveJob;
    private final Runnable runSearch = this::refreshAll;

    /** Followed channels with live status, reused for a minute so moving between categories stays quick. */
    private List<Channel> followedLive;
    private long followedAt;
    private String followedFor = "";

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Provider.init(this);
        Ui.fullScreenBg(this);
        store = new Store(this);
        images = new ImageLoader();
        filter = store.categoryService();
        followingOnly = store.categoryFollowingOnly();
        String cat = getIntent().getStringExtra(EXTRA_CATEGORY);
        // null = no category: what's popular live right now.
        selectedCat = cat != null && !cat.trim().isEmpty() ? cat.trim() : null;
        Service catSvc = activeCategoryService();
        if (catSvc != null) {
            for (String c : startingCategories(catSvc)) addCategory(c, false, catSvc);
        }
        if (selectedCat != null) addCategory(selectedCat, true, catSvc);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(Ui.dp(this, 40), Ui.dp(this, 24), Ui.dp(this, 40), Ui.dp(this, 40));
        col.setClipChildren(false);
        scroll.addView(col);

        // Search box with the two toggles beside it.
        top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(Ui.dp(this, 8), 0, Ui.dp(this, 8), 0);
        field = new EditText(this);
        field.setHint(I18n.t("Search channels, games or topics"));
        field.setHintTextColor(Ui.MUTED);
        field.setTextColor(Ui.TEXT);
        field.setTextSize(20);
        field.setSingleLine(true);
        field.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        field.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        field.setShowSoftInputOnFocus(false);
        field.setOnClickListener(v -> showKeyboard());
        field.setBackground(Ui.fieldBg(this, Ui.CARD, 2)); // outlined while it has focus, like every text box
        field.setPadding(Ui.dp(this, 18), Ui.dp(this, 10), Ui.dp(this, 18), Ui.dp(this, 10));
        field.setOnEditorActionListener((v, id, e) -> {
            if (id == EditorInfo.IME_ACTION_SEARCH || id == EditorInfo.IME_ACTION_DONE
                    || (e != null && e.getKeyCode() == KeyEvent.KEYCODE_ENTER && e.getAction() == KeyEvent.ACTION_DOWN)) {
                main.removeCallbacks(runSearch);
                String q = query();
                if (!q.isEmpty()) store.addSearch(q);
                refreshAll();
                hideKeyboard();
                View first = firstResult();
                if (first != null) first.requestFocus();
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
                if (clearBtn != null) clearShown();
            }
        });
        top.addView(field, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        followBtn = Ui.button(this, "");
        followBtn.setOnClickListener(v -> {
            followingOnly = !followingOnly;
            store.setCategoryFollowingOnly(followingOnly);
            labels();
            refreshAll();
        });
        top.addView(followBtn, Ui.gap(this));
        langBtn = Ui.button(this, "");
        langBtn.setOnClickListener(v -> languageSheet(this, () -> {
            labels();
            loadLive();
        }));
        top.addView(langBtn, Ui.gap(this));
        TextView refresh = Ui.button(this, "Refresh", R.drawable.ic_refresh);
        refresh.setOnClickListener(v -> {
            synchronized (this) {
                followedLive = null;
            }
            liveSeen.clear();
            refreshAll();
        });
        top.addView(refresh, Ui.gap(this));
        clearBtn = Ui.button(this, "Clear", R.drawable.ic_clear);
        clearBtn.setOnClickListener(v -> clearAll());
        top.addView(clearBtn, Ui.gap(this));
        col.addView(top);
        labels();

        filters = chipRow(col, Ui.dp(this, 12));
        fillFilters(false);

        recentTitle = label(col, "Recent searches");
        recentRow = chipRow(col, 0);

        catTitle = label(col, "Browse live by category");
        catRow = chipRow(col, 0);

        channelTitle = label(col, "");
        channelGrid = new GridLayout(this);
        channelGrid.setColumnCount(CHANNEL_COLUMNS);
        channelGrid.setClipChildren(false);
        col.addView(channelGrid);

        liveTitle = label(col, "");
        liveTitle.setTextSize(20);
        liveTitle.setTextColor(Ui.TEXT);
        liveGrid = new GridLayout(this);
        liveGrid.setColumnCount(LIVE_COLUMNS);
        liveGrid.setClipChildren(false);
        col.addView(liveGrid);

        setContentView(scroll);
        fillCategories(false);
        loadTopCategories();
        String q = getIntent().getStringExtra(EXTRA_QUERY);
        if (q != null && !q.isEmpty()) {
            field.setText(q);
            field.setSelection(q.length());
            main.removeCallbacks(runSearch);
            store.addSearch(q);
            refreshAll();
            field.requestFocus();
        } else {
            refreshAll();
            if (cat != null) catRow.post(() -> {
                View v = selectedCat == null ? null : catRow.findViewWithTag(selectedCat.toLowerCase(Locale.ROOT));
                if (v != null) v.requestFocus();
            });
            else field.requestFocus();
        }
    }

    private String query() {
        return field.getText().toString().trim();
    }

    private TextView label(LinearLayout col, String text) {
        TextView t = Ui.text(this, text, 15, Ui.MUTED, true);
        t.setPadding(Ui.dp(this, 12), Ui.dp(this, 12), 0, Ui.dp(this, 2));
        col.addView(t);
        return t;
    }

    private LinearLayout chipRow(LinearLayout col, int topPad) {
        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        hs.setClipToPadding(false);
        hs.setClipChildren(false);
        hs.setPadding(Ui.dp(this, 8), topPad, Ui.dp(this, 8), Ui.dp(this, 2));
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setClipChildren(false);
        hs.addView(row);
        col.addView(hs);
        return row;
    }

    private void labels() {
        followBtn.setText(I18n.t(followingOnly ? "✓ Following only" : "Following only"));
        langBtn.setText("🌐 " + I18n.t(Provider.languageName(Provider.language())) + " ▾");
        // Only where it means something: a service that says what language its streams are in, or all of them
        // when one of those is among them. Other services' lists never apply it.
        boolean langs = false;
        if (filter != null) langs = filter.languages();
        else for (Provider p : Provider.readyOnes()) langs |= p.service().languages();
        if (langBtn.hasFocus() && !langs) followBtn.requestFocus();
        langBtn.setVisibility(langs ? View.VISIBLE : View.GONE);
        clearShown();
    }

    /** Clear shows only while there's something to clear: a search term, a service, a category or Following only. */
    private void clearShown() {
        boolean any = clearable(query(), filter, selectedCat, followingOnly);
        if (!any && clearBtn.hasFocus()) field.requestFocus();
        clearBtn.setVisibility(any ? View.VISIBLE : View.GONE);
    }

    static boolean clearable(String query, Service filter, String category, boolean followingOnly) {
        return !query.isEmpty() || filter != null || category != null || followingOnly;
    }

    /** Back to a fresh Search: no search term, all services, no category, not only followed channels. */
    private void clearAll() {
        field.setText("");
        main.removeCallbacks(runSearch);
        followingOnly = false;
        store.setCategoryFollowingOnly(false);
        selectedCat = null;
        pendingCat = null;
        setFilter(null, false);
        field.requestFocus();
    }

    /** Picks the language for live lists (Kick, Odysee and Twitch say what language a stream is in). */
    static void languageSheet(Activity a, Runnable after) {
        String now = Provider.language();
        Sheet.show(a, "Live streams in", rows -> {
            rows.add(new Sheet.Row((now.isEmpty() ? "✓  " : "     ") + "Any language", "Kick, Odysee and Twitch say what language a stream is in; streams on the other services always show", () -> {
                Provider.setLanguage("");
                after.run();
            }, false));
            for (String code : Provider.LANGUAGES) {
                rows.add(new Sheet.Row((code.equals(now) ? "✓  " : "     ") + Provider.languageName(code),
                        null, () -> {
                    Provider.setLanguage(code);
                    after.run();
                }, false));
            }
        });
    }

    // ---------------- service chips ----------------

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
        TextView b = chip(label, active, accent, focusText);
        b.setTag(svc == null ? "all" : svc.name());
        b.setOnClickListener(v -> {
            if (filter != svc) setFilter(svc, true);
        });
        filters.addView(b, chipLp());
        return b;
    }

    /** Lists only this service's streams (null: all), with its categories. */
    private void setFilter(Service svc, boolean focusChip) {
        filter = svc;
        store.setCategoryService(svc);
        fillFilters(focusChip);
        labels(); // the language choice shows only for services that say a stream's language
        // Categories only show once an explicit service is filtered on.
        categories.clear();
        catServices.clear();
        pendingCat = null;
        Service catSvc = activeCategoryService();
        if (catSvc == null) {
            selectedCat = null;
        } else {
            for (String c : startingCategories(catSvc)) addCategory(c, false, catSvc);
            if (selectedCat != null && catSvc != Service.KICK && catSvc != Service.TWITCH && catSvc != Service.ODYSEE) {
                boolean has = false;
                for (String c : categories) has |= c.equalsIgnoreCase(selectedCat);
                if (!has) selectedCat = null; // e.g. Just Chatting when switching to Rumble
            } else if (selectedCat != null) {
                pendingCat = selectedCat; // kept if that service's categories have it
            }
        }
        fillCategories(false);
        loadTopCategories();
        main.removeCallbacks(runSearch);
        refreshAll();
        clearShown();
    }

    private TextView chip(String label, boolean active, int accent, int focusText) {
        return chip(label, active, accent, focusText, false);
    }

    private TextView chip(String label, boolean active, int accent, int focusText, boolean tintIdle) {
        TextView b = Ui.text(this, label, 14, active ? accent : Ui.TEXT, true);
        b.setGravity(Gravity.CENTER);
        b.setPadding(Ui.dp(this, 16), Ui.dp(this, 7), Ui.dp(this, 16), Ui.dp(this, 7));
        GradientDrawable focused = Ui.rounded(accent, Ui.dp(this, 22));
        GradientDrawable idle = Ui.rounded(active ? 0xFF22282E : 0xFF1B1F22, Ui.dp(this, 22));
        if (active) idle.setStroke(Ui.dp(this, 2), accent);
        else if (tintIdle) idle.setStroke(Ui.dp(this, 1), (accent & 0x00FFFFFF) | 0x77000000);
        StateListDrawable s = new StateListDrawable();
        s.addState(new int[]{android.R.attr.state_focused}, focused);
        s.addState(new int[]{}, idle);
        b.setBackground(s);
        b.setFocusable(true);
        b.setClickable(true);
        b.setOnFocusChangeListener((v, has) -> ((TextView) v).setTextColor(has ? focusText : active ? accent : Ui.TEXT));
        return b;
    }

    /** The service whose categories should show, or null when browsing "All services" with multiple services enabled. */
    private Service activeCategoryService() {
        if (filter != null) return filter;
        List<Provider> ready = Provider.readyOnes();
        return ready.size() == 1 ? ready.get(0).service() : null;
    }

    private boolean showCategories() {
        return query().isEmpty() && (activeCategoryService() != null || selectedCat != null);
    }

    private LinearLayout.LayoutParams chipLp() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, Ui.dp(this, 4), Ui.dp(this, 10), Ui.dp(this, 4));
        return lp;
    }

    private List<Provider> providers() {
        List<Provider> out = Provider.readyOnes();
        if (filter != null) out.removeIf(p -> p.service() != filter);
        return out;
    }

    // ---------------- recent searches & categories ----------------

    private void fillRecent() {
        recentRow.removeAllViews();
        List<String> list = store.recentSearches();
        boolean show = !list.isEmpty() && query().isEmpty();
        recentTitle.setVisibility(show ? View.VISIBLE : View.GONE);
        ((View) recentRow.getParent()).setVisibility(show ? View.VISIBLE : View.GONE);
        if (!show) return;
        for (String term : list) {
            TextView chip = Ui.button(this, term);
            chip.setOnClickListener(v -> runTerm(term));
            chip.setOnLongClickListener(v -> {
                Sheet.show(this, term, rows -> {
                    rows.add(new Sheet.Row("🔎  Search \"" + term + "\"", null, () -> runTerm(term), false));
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
            recentRow.addView(chip, chipLp());
        }
    }

    private void runTerm(String term) {
        field.setText(term);
        field.setSelection(term.length());
        store.addSearch(term);
        main.removeCallbacks(runSearch);
        refreshAll();
        hideKeyboard();
    }

    private void addCategory(String name, boolean front, Service svc) {
        String key = name.toLowerCase(Locale.ROOT);
        if (svc != null && !catServices.containsKey(key)) catServices.put(key, svc);
        for (String existing : categories) if (existing.equalsIgnoreCase(name)) return;
        if (front) categories.add(0, name);
        else categories.add(name);
    }

    private void fillCategories(boolean focusSelected) {
        catRow.removeAllViews();
        View sel = null;
        Service fallbackSvc = activeCategoryService();
        for (String cat : categories) {
            boolean active = cat.equalsIgnoreCase(selectedCat);
            Service svc = catServices.get(cat.toLowerCase(Locale.ROOT));
            if (svc == null) svc = fallbackSvc;
            int accent = svc != null ? svc.color : Ui.ACCENT;
            int focusText = svc != null ? svc.textColor : 0xFF0B0D0E;
            TextView b = chip(cat, active, accent, focusText, svc != null);
            b.setTag(cat.toLowerCase(Locale.ROOT));
            b.setOnClickListener(v -> {
                pendingCat = null;
                selectedCat = active ? null : cat; // choosing the selected one again clears it
                fillCategories(true);
                clearShown();
                if (selectedCat == null) {
                    View again = catRow.findViewWithTag(cat.toLowerCase(Locale.ROOT));
                    if (again != null) again.requestFocus();
                }
                loadLive();
            });
            catRow.addView(b, chipLp());
            if (active) sel = b;
        }
        if (focusSelected && sel != null) sel.requestFocus();
        catsShown();
    }

    /** No heading over an empty list (a service without categories, like Vaughn). */
    private void catsShown() {
        if (catRow.getChildCount() == 0) catTitle.setVisibility(View.GONE);
        else if (showCategories()) catTitle.setVisibility(View.VISIBLE);
    }

    private int catGen;
    /** A category chosen before switching to Kick or Twitch: kept selected if that service has it. */
    private String pendingCat;

    private void loadTopCategories() {
        final int gen = ++catGen;
        if (activeCategoryService() == null) return;
        List<Provider> providers = providers();
        if (io.isShutdown()) return;
        io.execute(() -> {
            Map<String, Service> extra = new LinkedHashMap<>();
            for (Provider p : providers) {
                try {
                    for (String c : p.topCategories()) extra.putIfAbsent(c, p.service());
                } catch (Exception ignored) {
                }
            }
            main.post(() -> {
                if (gen != catGen || isFinishing() || isDestroyed()) return;
                int before = categories.size();
                for (Map.Entry<String, Service> e : extra.entrySet()) {
                    if (categories.size() >= 28) break;
                    addCategory(e.getKey(), false, e.getValue());
                }
                if (pendingCat != null) {
                    String keep = null;
                    for (String c : categories) if (c.equalsIgnoreCase(pendingCat)) keep = c;
                    pendingCat = null;
                    if (keep == null && selectedCat != null) {
                        selectedCat = null;
                        loadLive();
                    }
                    before = -1;
                }
                if (categories.size() > before) {
                    View f = getCurrentFocus();
                    fillCategories(f != null && f.getParent() == catRow);
                }
            });
        });
    }

    // ---------------- results ----------------

    private void refreshAll() {
        boolean showCats = showCategories();
        fillRecent();
        catTitle.setVisibility(showCats ? View.VISIBLE : View.GONE);
        ((View) catRow.getParent()).setVisibility(showCats ? View.VISIBLE : View.GONE);
        catsShown();
        searchChannels();
        loadLive();
    }

    private void searchChannels() {
        final String q = query();
        final Service only = filter;
        final boolean mine = followingOnly;
        final int gen = ++searchGen;
        if (channelJob != null) channelJob.cancel(true);
        ProgressPill.of(this).end("channels"); // an earlier search's
        channelGrid.removeAllViews();
        if (q.isEmpty()) {
            channelTitle.setVisibility(View.GONE);
            return;
        }
        channelTitle.setVisibility(View.VISIBLE);
        if (mine) {
            // Following only: match the names of channels you follow, no waiting on the network.
            List<Channel> res = new ArrayList<>();
            String ql = q.toLowerCase(Locale.ROOT);
            for (Store.Followed f : store.allFollowed()) {
                if (!Provider.shown(f.service)) continue;
                if (only != null && f.service != only) continue;
                if (f.name.toLowerCase(Locale.ROOT).contains(ql) || f.id.toLowerCase(Locale.ROOT).contains(ql)) {
                    Channel c = new Channel();
                    c.service = f.service;
                    c.id = f.id;
                    c.login = f.id;
                    c.name = f.name;
                    c.avatar = f.avatar;
                    res.add(c);
                }
            }
            showChannels(q, res, res.isEmpty() ? "None of the channels you follow match \"" + q + "\"." : "Channels you follow");
            return;
        }
        channelTitle.setVisibility(View.GONE); // until there's something to head
        ProgressPill.of(this).begin("channels", only == null ? I18n.t("Searching channels…") : I18n.f("Searching %s…", only.label));
        List<Provider> providers = providers();
        channelJob = io.submit(() -> {
            if (gen != searchGen) return;
            List<java.util.concurrent.Callable<List<Channel>>> asks = new ArrayList<>();
            for (Provider p : providers) asks.add(() -> p.search(q));
            // Each service's channels show as soon as it answers; the title says when all have.
            Workers.asTheyFinish(asks, (sofar, failures, last) -> {
                if (gen != searchGen) return false;
                List<Channel> res = interleave(answered(sofar));
                List<String> errors = new ArrayList<>();
                if (last) for (int i = 0; i < sofar.size(); i++) if (sofar.get(i) == null) errors.add(providers.get(i).service().label);
                main.post(() -> {
                    if (gen != searchGen || isFinishing()) return;
                    String err = errors.isEmpty() ? "" : " · couldn't search " + Ui.join(errors.toArray(new String[0]));
                    String title = res.isEmpty() ? (only == null ? "No channels found." : "No " + only.label + " channels found.")
                            : (only == null ? "Channels" : I18n.f("%s channels", only.label));
                    if (last) ProgressPill.of(this).end("channels");
                    if (last || !res.isEmpty()) {
                        channelTitle.setVisibility(View.VISIBLE);
                        keepFocus(channelGrid, () -> showChannels(q, res, title + err));
                    }
                });
                return true;
            });
        });
    }

    /** Hold OK on a tile: watch, open the channel, or hide it (the tile goes). */
    private void tileOptions(Channel c, Runnable gone) {
        Ui.channelSheet(this, store, c, () -> {
            if (store.isHidden(c)) gone.run();
        });
    }

    private void showChannels(String q, List<Channel> res, String title) {
        channelTitle.setText(title);
        channelGrid.removeAllViews();
        float density = getResources().getDisplayMetrics().density;
        int availDp = Math.round(getResources().getDisplayMetrics().widthPixels / density) - 96;
        int w = Math.min(Ui.CHANNEL_W + 20, availDp / CHANNEL_COLUMNS - 16);
        for (Channel c : res) {
            String st = c.live ? "LIVE" : (c.followers > 0 ? I18n.f("%s followers", Ui.count(c.followers)) : "");
            LinearLayout card = Ui.channelCard(this, images, c.service, c.name, c.avatar, c.live, st);
            card.setTag(c.key()); // focus stays on it while more results arrive
            card.setOnClickListener(v -> {
                store.addSearch(q);
                ChannelActivity.open(this, c);
            });
            card.setOnLongClickListener(v -> {
                tileOptions(c, () -> {
                    channelGrid.removeView(card);
                    if (channelGrid.getChildCount() > 0) channelGrid.getChildAt(0).requestFocus();
                });
                return true;
            });
            GridLayout.LayoutParams lp = new GridLayout.LayoutParams();
            lp.width = Ui.dp(this, w);
            lp.setMargins(Ui.dp(this, 8), Ui.dp(this, 8), Ui.dp(this, 8), Ui.dp(this, 8));
            channelGrid.addView(card, lp);
        }
    }

    /** A live list as it was shown, with the categories followed channels were in (Following only). */
    private static final class LiveList {
        final List<Channel> channels;
        final Map<String, Service> cats;

        LiveList(List<Channel> channels, Map<String, Service> cats) {
            this.channels = channels;
            this.cats = cats;
        }
    }

    /** The last few live lists, for five minutes: Clear (or a filter and back) shows them again without loading. Refresh empties it. */
    private final Recent<LiveList> liveSeen = new Recent<>(6, 5 * 60_000);

    /** Live streams: in the chosen category, or about what was typed. */
    private void loadLive() {
        final String q = query();
        final String topic = q.isEmpty() ? selectedCat : q; // null: popular live, no category
        final boolean mine = followingOnly;
        final int gen = ++liveGen;
        if (liveJob != null) liveJob.cancel(true);
        liveLoading(false); // an earlier list's
        final Service only = filter;
        liveGrid.removeAllViews();
        String where = only == null ? "" : " on " + only.label;
        liveTitle.setText((topic == null ? I18n.t("Popular live now") : q.isEmpty() ? I18n.t(topic) : "Live now: \"" + topic + "\"") + where + (mine ? " · channels you follow" : ""));
        final String seenKey = (topic == null ? "" : topic.toLowerCase(Locale.ROOT)) + "|" + mine + "|" + only + "|" + Provider.language();
        LiveList seen = liveSeen.get(seenKey, System.currentTimeMillis());
        if (seen != null) {
            if (mine && showCategories()) frontCategories(seen.cats);
            fillLive(topic, Store.dropHidden(seen.channels), mine, false); // hidden since: still left out
            return;
        }
        List<Provider> providers = providers();
        if (io.isShutdown()) return;
        liveLoading(true);
        liveJob = io.submit(() -> {
            if (gen != liveGen) return;
            final List<Channel> followed = mine ? followedLive(only) : null;
            List<java.util.concurrent.Callable<List<Channel>>> asks = new ArrayList<>();
            for (Provider p : providers) asks.add(() -> Store.dropHidden(topic == null ? p.liveNow() : p.liveInCategory(topic)));
            // Each service's streams show as soon as it answers (a service that didn't answer: the others still show).
            Workers.asTheyFinish(asks, (sofar, failures, last) -> {
                if (gen != liveGen) return false;
                liveAnswered(gen, q, topic, mine, followed, answered(sofar), failures, last, providers.size(), seenKey);
                return true;
            });
        });
    }

    private void liveAnswered(int gen, String q, String topic, boolean mine, List<Channel> followed, List<List<Channel>> lists,
                              int failures, boolean last, int asked, String seenKey) {
        List<Channel> res;
        Map<String, Service> theirCats = new LinkedHashMap<>();
        if (mine) {
            Map<String, Channel> out = new LinkedHashMap<>();
            String tl = topic == null ? "" : topic.toLowerCase(Locale.ROOT);
            for (Channel c : followed) {
                if (topic == null || matches(c.liveCategory, topic) || (!q.isEmpty() && (c.liveTitle.toLowerCase(Locale.ROOT).contains(tl) || c.name.toLowerCase(Locale.ROOT).contains(tl)))) {
                    out.put(c.key().toLowerCase(Locale.ROOT), c);
                }
                if (!c.liveCategory.isEmpty()) theirCats.putIfAbsent(c.liveCategory, c.service);
            }
            java.util.Set<String> followedKeys = store.followedKeys();
            for (List<Channel> l : lists) for (Channel c : l) {
                String k = c.key().toLowerCase(Locale.ROOT);
                if (followedKeys.contains(k)) out.putIfAbsent(k, c);
            }
            res = new ArrayList<>(out.values());
            Collections.sort(res, (a, b) -> Long.compare(b.viewers, a.viewers));
        } else {
            res = interleave(lists);
        }
        final boolean allFailed = last && asked > 0 && failures == asked;
        final boolean whole = last && failures == 0;
        main.post(() -> {
            if (gen != liveGen || isFinishing()) return;
            if (whole) liveSeen.put(seenKey, new LiveList(res, theirCats), System.currentTimeMillis()); // a list missing a service isn't kept
            if (mine && showCategories()) frontCategories(theirCats);
            if (!last && res.isEmpty()) return; // still loading: not "no live streams" yet
            keepFocus(liveGrid, () -> fillLive(topic, res, mine, allFailed));
            if (last) liveLoading(false); // else more to come
        });
    }

    /** The lists that came back (a service still to answer, or that failed, left out). */
    private static List<List<Channel>> answered(List<List<Channel>> sofar) {
        List<List<Channel>> out = new ArrayList<>();
        for (List<Channel> l : sofar) if (l != null) out.add(l);
        return out;
    }

    /** Redraws a grid of channels; focus inside it stays on the same channel (or its first tile, if that one's gone). */
    private void keepFocus(GridLayout grid, Runnable redraw) {
        View f = getCurrentFocus();
        boolean inside = false;
        Object key = null;
        for (View v = f; v != null && v.getParent() instanceof View; v = (View) v.getParent()) {
            if (v.getParent() == grid) {
                inside = true;
                key = v.getTag();
                break;
            }
        }
        redraw.run();
        if (!inside) return;
        View same = key == null ? null : grid.findViewWithTag(key);
        if (same != null) same.requestFocus();
        else if (grid.getChildCount() > 0) grid.getChildAt(0).requestFocus();
    }

    /** Following only: what followed channels are streaming now goes to the front of the chips. */
    private void frontCategories(Map<String, Service> theirs) {
        List<Map.Entry<String, Service>> list = new ArrayList<>(theirs.entrySet());
        boolean changed = false;
        for (int i = list.size() - 1; i >= 0; i--) {
            String cat = list.get(i).getKey();
            Service svc = list.get(i).getValue();
            boolean have = false;
            for (String existing : categories) have |= existing.equalsIgnoreCase(cat);
            if (!have) {
                addCategory(cat, true, svc);
                changed = true;
            } else if (svc != null) {
                catServices.putIfAbsent(cat.toLowerCase(Locale.ROOT), svc);
            }
        }
        if (changed) {
            View f = getCurrentFocus();
            fillCategories(f != null && f.getParent() == catRow);
        }
    }

    private void fillLive(String topic, List<Channel> list, boolean mine, boolean couldntLoad) {
        liveGrid.removeAllViews();
        if (list.isEmpty()) {
            String where = filter == null ? "" : " on " + filter.label;
            if (couldntLoad) { // not "nothing is live": the service didn't answer
                liveTitle.setText(I18n.f("Couldn't reach %s. Choose Refresh to try again.", filter == null ? I18n.t("the services") : filter.label));
                return;
            }
            liveTitle.setText(topic == null ? (mine ? "None of the channels you follow are live" + where + " right now."
                    : "No live streams" + where + " right now.")
                    : mine ? "None of the channels you follow are live in " + topic + where + " right now."
                    : "No live streams in " + topic + where + " right now.");
            return;
        }
        float density = getResources().getDisplayMetrics().density;
        int availDp = Math.round(getResources().getDisplayMetrics().widthPixels / density) - 96;
        int cardWdp = availDp / LIVE_COLUMNS - 16;
        for (Channel c : list) {
            LinearLayout card = Ui.liveCard(this, cardWdp, images, c, store);
            card.setTag(c.key()); // focus stays on it while more streams arrive
            card.setOnClickListener(v -> Ui.openLive(this, c, store));
            card.setOnLongClickListener(v -> {
                tileOptions(c, () -> {
                    liveGrid.removeView(card);
                    if (liveGrid.getChildCount() > 0) liveGrid.getChildAt(0).requestFocus();
                });
                return true;
            });
            GridLayout.LayoutParams lp = new GridLayout.LayoutParams();
            lp.width = Ui.dp(this, cardWdp);
            lp.setMargins(Ui.dp(this, 8), Ui.dp(this, 8), Ui.dp(this, 8), Ui.dp(this, 8));
            liveGrid.addView(card, lp);
        }
    }

    /** Mixes the services: the best of each in turn, without repeats. */
    private static List<Channel> interleave(List<List<Channel>> lists) {
        List<Channel> out = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (int i = 0; ; i++) {
            boolean any = false;
            for (List<Channel> l : lists) {
                if (i < l.size()) {
                    any = true;
                    if (seen.add(l.get(i).key().toLowerCase(Locale.ROOT))) out.add(l.get(i));
                }
            }
            if (!any) break;
        }
        return out;
    }

    /** Does a stream's category belong under the chip? ("Grand Theft Auto V (GTA)" for "GTA" too.) */
    private static boolean matches(String streamCat, String cat) {
        if (streamCat == null || streamCat.isEmpty()) return false;
        String a = streamCat.toLowerCase(Locale.ROOT), b = cat.toLowerCase(Locale.ROOT);
        return a.equals(b) || a.contains(b) || (b.length() > 3 && b.contains(a));
    }

    /** Followed channels (for the chosen service) that are live; cached for a minute. */
    private List<Channel> followedLive(Service only) {
        List<Store.Followed> all = store.allFollowed();
        StringBuilder kb = new StringBuilder(only == null ? "all" : only.name()).append('|');
        for (Store.Followed f : all) {
            if (Provider.usable(f.service) && (only == null || f.service == only)) {
                kb.append(f.key().toLowerCase(Locale.ROOT)).append(',');
            }
        }
        String key = kb.toString();
        synchronized (this) {
            if (followedLive != null && key.equals(followedFor) && System.currentTimeMillis() - followedAt < 60_000) return followedLive;
        }
        Map<Service, List<Store.Followed>> byService = new EnumMap<>(Service.class);
        for (Store.Followed f : all) {
            if (!Provider.usable(f.service) || (only != null && f.service != only)) continue;
            List<Store.Followed> l = byService.get(f.service);
            if (l == null) byService.put(f.service, l = new ArrayList<>());
            l.add(f);
        }
        List<Channel> out = new ArrayList<>();
        Workers.Batch pool = Workers.batch();
        try {
            List<Future<List<Channel>>> fs = new ArrayList<>();
            for (Map.Entry<Service, List<Store.Followed>> e : byService.entrySet()) fs.add(pool.submit(() -> Provider.of(e.getKey()).refresh(e.getValue())));
            for (Future<List<Channel>> f : fs) {
                try {
                    for (Channel c : f.get()) if (c.live) out.add(c);
                } catch (InterruptedException cancelled) {
                    Thread.currentThread().interrupt();
                    return out;
                } catch (Exception ignored) {
                }
            }
        } finally {
            pool.shutdownNow();
        }
        synchronized (this) {
            followedLive = out;
            followedAt = System.currentTimeMillis();
            followedFor = key;
        }
        return out;
    }

    // ---------------- keys ----------------

    private boolean keyboardOpen, eatBackUp;

    /**
     * Asked for by a press of OK, so it's an explicit request: a full-screen keyboard (the Fire TV's) turns implicit
     * ones down, while Android still counts the keyboard as shown.
     */
    private void showKeyboard() {
        InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (imm != null) imm.showSoftInput(field, 0);
        keyboardOpen = true;
    }

    private void hideKeyboard() {
        InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (imm != null) imm.hideSoftInputFromWindow(field.getWindowToken(), 0);
        keyboardOpen = false;
    }

    /** Whether the on-screen keyboard is up (Android 11+ says so; before that, whether we opened it). */
    private boolean keyboardShowing() {
        if (Build.VERSION.SDK_INT >= 30) {
            android.view.WindowInsets in = getWindow().getDecorView().getRootWindowInsets();
            if (in != null && in.isVisible(android.view.WindowInsets.Type.ime())) return true;
        }
        return keyboardOpen && field.hasFocus();
    }

    private View firstResult() {
        if (channelGrid.getChildCount() > 0) return channelGrid.getChildAt(0);
        if (liveGrid.getChildCount() > 0) return liveGrid.getChildAt(0);
        return null;
    }

    /** The screen's rows, top to bottom, that are showing and have something to focus. */
    private List<ViewGroup> rows() {
        List<ViewGroup> out = new ArrayList<>();
        out.add(top);
        for (ViewGroup g : new ViewGroup[]{filters, recentRow, catRow}) {
            if (((View) g.getParent()).getVisibility() == View.VISIBLE && g.getChildCount() > 0) out.add(g);
        }
        if (channelGrid.getChildCount() > 0) out.add(channelGrid);
        if (liveGrid.getChildCount() > 0) out.add(liveGrid);
        return out;
    }

    /** Where focus lands when moving into a row: the selected chip, or the first item. */
    private View entry(ViewGroup row) {
        if (row == top) return field;
        if (row == filters) {
            View v = filters.findViewWithTag(filter == null ? "all" : filter.name());
            if (v != null) return v;
        }
        if (row == catRow && selectedCat != null) {
            View v = catRow.findViewWithTag(selectedCat.toLowerCase(Locale.ROOT));
            if (v != null) return v;
        }
        return row.getChildAt(0);
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        ImageLoader.navigation(e);
        if (Sheet.key(this, e)) return true;
        if (Ui.menuKey(this, e)) return true;
        int k = e.getKeyCode();
        // Back closes the keyboard first; only the next Back leaves Search.
        if (k == KeyEvent.KEYCODE_BACK) {
            if (e.getAction() == KeyEvent.ACTION_DOWN && keyboardShowing()) {
                hideKeyboard();
                eatBackUp = true;
                return true;
            }
            if (e.getAction() == KeyEvent.ACTION_UP && eatBackUp) {
                eatBackUp = false;
                return true;
            }
        }
        if (e.getAction() == KeyEvent.ACTION_DOWN && (k == KeyEvent.KEYCODE_DPAD_DOWN || k == KeyEvent.KEYCODE_DPAD_UP)) {
            View f = getCurrentFocus();
            List<ViewGroup> rows = rows();
            int at = -1;
            for (View v = f; v != null && v.getParent() instanceof View; v = (View) v.getParent()) {
                at = rows.indexOf(v.getParent());
                if (at >= 0) {
                    // Inside a grid, ▲▼ move between its rows as usual.
                    ViewGroup row = rows.get(at);
                    if (row instanceof GridLayout) {
                        int cols = ((GridLayout) row).getColumnCount(), i = row.indexOfChild(v), n = row.getChildCount();
                        if (k == KeyEvent.KEYCODE_DPAD_DOWN && i + cols < n) return super.dispatchKeyEvent(e);
                        if (k == KeyEvent.KEYCODE_DPAD_DOWN && i / cols < (n - 1) / cols) {
                            row.getChildAt(n - 1).requestFocus();
                            return true;
                        }
                        if (k == KeyEvent.KEYCODE_DPAD_UP && i >= cols) return super.dispatchKeyEvent(e);
                    }
                    break;
                }
            }
            if (at >= 0) {
                int to = at + (k == KeyEvent.KEYCODE_DPAD_DOWN ? 1 : -1);
                if (to >= 0 && to < rows.size()) {
                    if (f == field) hideKeyboard();
                    entry(rows.get(to)).requestFocus();
                }
                return true;
            }
        }
        return super.dispatchKeyEvent(e);
    }

    @Override
    protected void onDestroy() {
        searchGen++;
        liveGen++;
        main.removeCallbacksAndMessages(null);
        io.shutdownNow();
        images.shutdown();
        super.onDestroy();
    }
}
