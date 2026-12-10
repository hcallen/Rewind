package app.rewind;

import android.app.Activity;

/** Step-by-step Twitch setup: registering a client ID, then signing in at twitch.tv/activate. */
final class TwitchGuide {
    /** Each step: a title and what to do. Shared by the TV and the phone & computer page. */
    static final String[][] STEPS = {
            {"1. Open the Twitch developer console", "On a computer, go to dev.twitch.tv/console and sign in with your Twitch account. Twitch asks you to turn on two-factor authentication first if it isn't on yet."},
            {"2. Register an application", "Choose Applications → Register Your Application. Name: something unique, like YourName-Rewind (Twitch won't accept a name that's taken). OAuth Redirect URL: http://localhost, then Add. Category: Application Integration. Client Type: Public. Then Create."},
            {"3. Copy the Client ID", "Under Applications, choose Manage next to your app and copy the Client ID. It's not a password: Rewind only needs the ID: no client secret."},
            {"4. Give it to Rewind", "On the computer, open the phone & computer page (Settings → Keys & phone shows the address), paste it into Twitch client ID under Your API keys, and Save keys."},
            {"5. Start the sign-in", "Either on the TV (Settings → Twitch → Sign in to Twitch: it shows a short code and a QR code), or on the phone & computer page (Twitch → Sign in with Twitch: it shows the code and a button to Twitch)."},
            {"6. Link Rewind at twitch.tv/activate", "Scan the QR code, use the button on the phone & computer page (the code is filled in for you), or go to twitch.tv/activate and type the code. Sign in to Twitch if asked. Twitch then shows your app's name and asks to let it see the channels you follow: choose Authorize."},
            {"7. Done", "Within a few seconds Rewind says you're signed in, and Twitch works in search, live lists and channels. Rewind stays signed in (it renews the sign-in by itself) and keeps it when Rewind updates. To follow the same channels as on Twitch, choose Import my follows."},
    };


    private TwitchGuide() {
    }

    static void show(Activity a) {
        Sheet.show(a, "Set up Twitch", rows -> {
            for (String[] s : STEPS) rows.add(new Sheet.Row(s[0], s[1], () -> {
            }, true));
        });
    }

    /** The same steps for the phone & computer page. */
    static String html() {
        StringBuilder b = new StringBuilder("<details><summary>How to set up Twitch (about 5 minutes)</summary><ol class=steps>");
        for (String[] s : STEPS) {
            b.append("<li><b>").append(android.text.Html.escapeHtml(s[0].replaceFirst("^\\d+\\. ", ""))).append("</b><br>")
                    .append(android.text.Html.escapeHtml(s[1])).append("</li>");
        }
        b.append("</ol></details>");
        return b.toString()
                .replace("dev.twitch.tv/console", "<a style='color:#5ee37a' href='https://dev.twitch.tv/console' target='_blank'>dev.twitch.tv/console</a>")
                .replace("go to twitch.tv/activate", "go to <a style='color:#5ee37a' href='https://www.twitch.tv/activate' target='_blank'>twitch.tv/activate</a>");
    }
}
