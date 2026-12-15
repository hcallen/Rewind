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
// A change of source (YouTube does it on each quality change) adds new tracks and ends the old: the new sound is
// measured from then on, never the old, silent one. Found on the Google TV, 2026-12-15: Even volume read nothing.
const firstCopy = copy, oldAudio = audio, newAudio = {kind: 'audio', stop() { this.stopped = true; }}, newVideo = {kind: 'video', stop() { this.stopped = true; }};
firstCopy.onaddtrack({track: newVideo});
assert(newVideo.stopped, 'a new picture track is stopped');
firstCopy.onaddtrack({track: newAudio});
assert(oldAudio.stopped && !newAudio.stopped, 'the new sound track takes over');
audio = newAudio;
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
const late = {kind: 'audio', stop() { this.stopped = true; }};
firstCopy.onaddtrack({track: late});
assert(late.stopped, 'after release, a track added to the old copy is stopped');

// Old TV WebViews must not fall back to a Web Audio playback clock.
delete video.captureStream;
delete video.__rwEven;
page.__rwEven.sync(true);
run();
assert.equal(routed, false);
assert.equal(video.volume, 1);

// Found on the Google TV Streamer (2026-12-15): its Web Audio plays in 8192-sample chunks (0.17 s), and a YouTube video
// whose sound went through it dropped 11% of its frames (0.7% without). Such a TV measures a copy, as Twitch does.
function youtube(baseLatency, level = () => 0.25, ticks = 10) {
    let rerouted = false, copied = false, copies = 0, stopped = 0, tick = null;
    const v = {isConnected: true, muted: false, paused: false, currentSrc: 'blob:yt', volume: 1,
        captureStream() { copied = true; copies++; return {getAudioTracks: () => [{readyState: 'live', stop() { stopped++; }}], getVideoTracks: () => []}; }};
    const p = {
        location: {hostname: 'www.youtube.com'},
        document: {getElementsByTagName: tag => tag === 'video' ? [v] : []},
        AudioContext: class {
            state = 'running'; baseLatency = baseLatency; destination = node();
            createMediaElementSource() { rerouted = true; return node(); }
            createMediaStreamSource() { return node(); }
            createBiquadFilter() { return {...node(), frequency: {}}; }
            createAnalyser() { return {...node(), getFloatTimeDomainData: buf => buf.fill(level())}; }
            createGain() { return {...node(), gain: {value: 1, setTargetAtTime() {}}}; }
            createDynamicsCompressor() { return {...node(), threshold: {}, knee: {}, ratio: {}, attack: {}, release: {}}; }
        },
        MediaStream: class {}, addEventListener() {},
        setInterval(fn) { tick = fn; return 1; }, clearInterval() { tick = null; }
    };
    p.window = p.parent = p;
    vm.runInNewContext(process.argv[2], p);
    for (let i = 0; i < ticks && tick; i++) tick();
    return {rerouted, copied, copies, stopped, volume: v.volume};
}
const chunky = youtube(8192 / 48000);
assert.equal(chunky.rerouted, false, 'chunky Web Audio: the sound is never rerouted');
assert.ok(chunky.copied && chunky.volume < 1, 'it is measured from a copy and evened with the player volume');
const fine = youtube(0.01);
assert.equal(fine.rerouted, true, 'fine-grained Web Audio keeps the full path (boost and limiter)');
assert.equal(youtube(undefined).rerouted, true, 'a WebView that does not say keeps it too');

// Found on the Google TV (2026-12-15): a copy taken as YouTube starts playing can stay pure zero. After 3 s of that a
// fresh copy is taken; real sound keeps the first one.
let n = 0;
const dead = youtube(8192 / 48000, () => (n++ < 400 ? 0 : 0.25), 80);
assert.ok(dead.copies >= 2 && dead.stopped >= 1, 'a silent copy is replaced: ' + JSON.stringify(dead));
assert.equal(youtube(8192 / 48000, () => 0.25, 80).copies, 1, 'one that carries sound is kept');
