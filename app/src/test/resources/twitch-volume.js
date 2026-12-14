const assert = require('node:assert/strict');
const vm = require('node:vm');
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
        createAnalyser() { return {getFloatTimeDomainData: buf => buf.fill(0.25)}; }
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
