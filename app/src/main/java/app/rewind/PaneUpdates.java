package app.rewind;

/** Each pane reports on resume, but the phone page needs one snapshot of the whole screen. */
final class PaneUpdates {
    private final Runnable publish;
    private boolean resuming;

    PaneUpdates(Runnable publish) {
        this.publish = publish;
    }

    void resumeAll(Runnable resume) {
        resuming = true;
        try {
            resume.run();
        } finally {
            resuming = false;
        }
        report();
    }

    void report() {
        if (!resuming) publish.run();
    }

    static boolean resized(int width, int height, int oldWidth, int oldHeight) {
        return width != oldWidth || height != oldHeight;
    }
}
