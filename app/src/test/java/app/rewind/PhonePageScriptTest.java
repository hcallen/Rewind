package app.rewind;

import org.junit.Test;

/** The phone page's script runs: one syntax slip (a Java rename reaching it) would kill the remote, settings and sync. */
public class PhonePageScriptTest {
    @Test public void pageScriptParsesAndEscapes() throws Exception {
        EmbedTest.runScript("/phone-page.js", WebPage.PAGE);
    }
}
