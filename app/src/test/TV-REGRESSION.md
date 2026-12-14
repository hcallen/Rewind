# Rewind TV regression tests

Use an idle gumtv_test emulator with a clean demo profile. Use public demo streams only. Leave other Android profiles alone. Run the release unit tests and lint first.

1. Play a 60 fps Twitch stream with stream health visible. Let playback settle. Compare two uninterrupted 30-second intervals with Even volume off and on. Record the change in dropped frames per second and check that toggling it does not change the selected quality. Check Auto under a height cap, then remove the cap.
2. Put a near-live recording beside another stream. Focus the other stream and let the recording catch up. Only the recording pane should change. Repeat while seeking back or pausing during the countdown. The recording should stay put.
3. Let a recording end with Up next enabled. Move to another pane or background the app within ten seconds. Verify the other pane stays unchanged and nothing starts in the background.
4. Background a native stream for 35 seconds. Check that the saved position and last-watched time stay fixed after the final save. Resume and verify watch time and position advance once.
5. Open and close two panes with column chat enabled ten times. Check that chat returns to its original pane after disabling the column. In a heap inspection, verify the static chat maps retain no destroyed activities.
6. Seek over a large preview sheet. Hold the cursor still and verify network activity stops once the fine picture appears. Open the same Kick replay twice and close both panes. Verify sampling stops after in-flight requests finish.
7. With saved demo chat stats, open History, leave immediately and return. Verify focus stays in History and the count loads. Clear recent searches and verify the cursor stays on that row. Open the saved entries and download the JSON. Check combined counts and entries against the demo sessions.
8. Cancel device sign-in while polling, then wait beyond the poll interval. Verify no success notification or restored account. Repeat while signing out during refresh using a test account.
9. Restore a demo backup, then try the same backup with the wrong setting type. Verify rejection leaves all original values intact. Send a demo transfer between isolated test instances and accept near the confirmation deadline. Verify the sender receives the final result.
