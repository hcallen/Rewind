const assert = require('node:assert/strict');
const vm = require('node:vm');
let opts = null, state = 1;
class Player {
    constructor(id, o) { opts = o; }
    getPlayerState() { return state; }
    getCurrentTime() { return 5; }
    getDuration() { return 100; }
    getPlaybackRate() { return 1; }
    mute() {} unMute() {} setVolume() {} isMuted() { return false; }
    playVideo() {} pauseVideo() {} seekTo() {} loadModule() {} unloadModule() {}
    setPlaybackQuality() {}
    getIframe() { return iframe; }
}
const asked = [], listeners = [];
const iframe = {contentWindow: {postMessage(m, origin) { asked.push(m); }}};
const page = { YT: {Player}, setInterval() {}, addEventListener(type, fn) { if (type === 'message') listeners.push(fn); } };
page.window = page;
vm.runInNewContext(process.argv[2], page);
page.onYouTubeIframeAPIReady();
const rw = page.__rw;
// Not ready yet: nothing to show.
assert.equal(rw.state(false).f, false);
opts.events.onReady();
const playing = rw.state(false);
assert.equal(playing.f, true);
assert.equal(playing.t, 5);
assert.equal(playing.noembed, undefined);
// Quality goes to YouTube's frame (its embed API ignores setPlaybackQuality): the setting (0: best) once ready.
const plain = o => JSON.parse(JSON.stringify(o)); // made in the page's own context
assert.deepEqual(plain(asked), [{rwQuality: 0}]);
asked.length = 0;
rw.state(false);
assert.equal(asked.length, 0, "Stream health hidden: YouTube's frame isn't asked");
// Stream health showing: YouTube's frame is asked for the video's numbers, and its answer shows from the next poll.
assert.deepEqual(plain(rw.state(true).health), {speed: 1});
assert.deepEqual(plain(asked), [{rwHealth: 1}]);
for (const fn of listeners) fn({source: {}, data: {rwYt: {videoResolution: '1x1'}}}); // not YouTube's frame: ignored
for (const fn of listeners) fn({source: iframe.contentWindow, data: {rwYt: {videoResolution: '1920x1080', bufferSize: 6}}});
assert.deepEqual(plain(rw.state(true).health), {videoResolution: '1920x1080', bufferSize: 6, speed: 1});
assert.equal(asked.length, 2);
// And again when it starts playing (YouTube may have reset it), and when the setting changes.
asked.length = 0;
opts.events.onStateChange({data: 1});
rw.quality(720);
assert.deepEqual(plain(asked), [{rwQuality: 0}, {rwQuality: 720}]);
// Any other error (a removed video, say) doesn't send it to YouTube's page.
opts.events.onError({data: 100});
assert.equal(rw.state(false).noembed, undefined);
// The channel turned embedding off: Sidestream is told so it can play the video on YouTube's own page.
for (const code of [101, 150, 153]) {
    opts.events.onError({data: code});
    const s = rw.state(false);
    assert.equal(s.noembed, true, 'code ' + code);
    assert.equal(s.f, false);
}
