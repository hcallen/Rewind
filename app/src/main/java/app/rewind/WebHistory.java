package app.rewind;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/** The phone &amp; computer page's History & storage tab: the same choices as Settings → History & storage on the TV. */
final class WebHistory {
    private WebHistory() {
    }

    /** Does what the page asked ("do=<id>", "cache", "max=<MB>") on the TV's main thread; null when it's fine. */
    static String apply(String body) {
        String b = body == null ? "" : body.trim();
        if (b.equals("cache")) {
            CountDownLatch done = new CountDownLatch(1);
            CacheLimit.clearAll(done::countDown);
            await(done, 20);
            return null;
        }
        if (b.startsWith("max=")) {
            try {
                int mb = Integer.parseInt(b.substring(4));
                for (int s : CacheLimit.SIZES_MB) if (s == mb) CacheLimit.setMaxMb(mb);
            } catch (NumberFormatException ignored) {
            }
            return null;
        }
        if (b.startsWith("do=")) {
            String id = b.substring(3);
            CountDownLatch done = new CountDownLatch(1);
            PhoneLink.onMain(() -> {
                try {
                    HistoryActions.Item it = HistoryActions.find(new Store(Provider.app), id);
                    if (it != null && it.any) it.run.run();
                } finally {
                    done.countDown();
                }
            });
            await(done, 5);
            return null;
        }
        return "Bad request";
    }

    private static void await(CountDownLatch l, int seconds) {
        try {
            l.await(seconds, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    static String pageHtml() {
        Store store = new Store(Provider.app);
        StringBuilder b = new StringBuilder();
        String group = "";
        boolean open = false;
        for (HistoryActions.Item it : HistoryActions.items(store)) {
            String g = it.group == null ? "" : it.group;
            if (!open || !g.equals(group)) {
                if (open) b.append("</div>");
                if (!g.isEmpty()) b.append("<div class=grp>").append(esc(I18n.t(g))).append("</div>");
                b.append("<div class=card>");
                open = true;
                group = g;
            }
            String label = I18n.t(it.label);
            b.append("<div class=hrow><div><b>").append(esc(label)).append("</b><p class=sub>")
                    .append(esc(it.any ? I18n.t(it.note) : I18n.t("Nothing to clear"))).append("</p></div>")
                    .append("<button class=ghost").append(it.any ? "" : " disabled")
                    .append(" onclick=\"histDo('do=").append(it.id).append("','").append(jsq(label)).append("')\">")
                    .append(esc(I18n.t(it.id.equals("stats") ? "Reset" : "Clear"))).append("</button></div>");
        }
        if (open) b.append("</div>");
        Diagnostics.Storage storage = new Diagnostics.Storage();
        long size = storage.cache;
        b.append(WebPage.diagnostics("Storage dashboard", storage.rows));
        b.append("<div class=grp>").append(esc(I18n.t("Storage"))).append("</div><div class=card>")
                .append("<div class=hrow><div><b>").append(esc(I18n.t("Clear cache"))).append(" · ").append(esc(Stats.bytes(size)))
                .append("</b><p class=sub>").append(esc(I18n.t("Saved pictures, emotes, hype maps and web pages · they download again when needed")))
                .append("</p></div><button class=ghost onclick=\"histDo('cache','").append(jsq(I18n.t("Clear cache"))).append("')\">")
                .append(esc(I18n.t("Clear"))).append("</button></div>")
                .append("<div class=hrow><div><b>").append(esc(SettingsActivity.label("cacheMax"))).append("</b><p class=sub>")
                .append(esc(SettingsActivity.note("cacheMax"))).append("</p></div><select onchange=\"histDo('max='+this.value)\">");
        for (int mb : CacheLimit.SIZES_MB) {
            b.append("<option value=").append(mb).append(mb == CacheLimit.maxMb() ? " selected" : "").append('>')
                    .append(esc(CacheLimit.label(mb))).append("</option>");
        }
        b.append("</select></div></div>");
        return b.toString();
    }

    private static String jsq(String s) {
        return esc(s).replace("\\", "\\\\").replace("&#39;", "\\&#39;");
    }

    private static String esc(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;").replace("'", "&#39;");
    }
}
