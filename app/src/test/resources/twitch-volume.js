const assert = require('node:assert/strict');
const vm = require('node:vm');
let amplitude = 0.25;
let copy, step, audio, videoStopped = 0, routed = false;
const video = {
    isConnected: true, muted: false, paused: false, currentSrc: 'blob:test', volume: 1,
    captureStream() {
        audio = {stop() { this.stopped = true; }};
        return copy = { getAudioTracks: () => [audio], getVideoTracks: () => [{stop() { videoStopped++; }}] };
    }
};
const node = () => ({connect() {}, disconnect() {}});
const page = {
    location: {hostname:'player.twitch.tv'},
    document: {getElementsByTagName: tag => tag === 'video' ? [video] : []},
    AudioContext: class {
        state = 'running';
        createMediaElementSource() { routed = true; }
        createMediaStreamSource() { return node(); }
        createBiquadFilter() { return {...node(),frequency:{}}; }
        createAnalyser() { return {getFloatTimeDomainData: buf => buf.fill(amplitude)}; }
    },
    MediaStream: class {},
    addEventListener() {},
    setInterval(fn) { step = fn; return 1; }, clearInterval() { step = null; }
};
page.window = page.parent = page;
vm.runInNewContext(process.argv[2], page);
function run() { for (let i = 0; i < 10; i++) step(); }
run();
assert.equal(routed, false);
assert.equal(videoStopped, 1);
copy.onaddtrack({track:audio});
assert(!audio.stopped);
assert(video.volume < 1 && video.volume > 0 && page.__rwEven.db() < 0);
// A gap must not amplify silence. A long, quiet programme should recover.
const loud = video.volume;
amplitude = 0;
run();
assert.equal(video.volume, loud);
amplitude = 0.01;
for (let i = 0; i < 30; i++) run();
assert(video.volume > 0.95 && video.volume <= 1);
assert.equal(routed, false);
amplitude = 0.25;
video.muted = true;
run();
assert(audio.stopped && video.volume === 1);
video.muted = false;
video.volume = 0;
run();
assert.equal(video.volume, 0);
video.volume = 1;
run();
assert(video.volume < 1);
page.__rwEven.sync(false);
assert(audio.stopped && video.volume === 1 && step === null);

// Old TV WebViews must not fall back to a Web Audio playback clock.
delete video.captureStream;
delete video.__rwEven;
page.__rwEven.sync(true);
run();
assert.equal(routed, false);
assert.equal(video.volume, 1);
