const assert = require('node:assert/strict');
const vm = require('node:vm');
const events = {};
const timers = [];
let channel = 'first', paused = false, changes = 0, muted = false;

class Player {
    addEventListener(key, callback) { events[key] = callback; }
    getChannel() { return channel; }
    setChannel() { changes++; }
    setMuted(value) { muted = value; }
    setVolume() {}
    getQuality() { return 'auto'; }
    getDuration() { return 10; }
    getCurrentTime() { return 2; }
    isPaused() { return paused; }
    pause() { paused = true; }
    play() { paused = false; }
}
for (const key of ['READY', 'ONLINE', 'ENDED', 'PLAYING']) Player[key] = key;
const page = { Twitch: {Player}, setTimeout: fn => timers.push(fn), setInterval() {} };
page.window = page;
vm.runInNewContext(process.argv[2], page);
const player = page.__rw;
events.READY();
events.PLAYING();
player.pause();
assert(paused);

// Reopen the same channel directly. No extra channel request or premature ready state.
player.channel('first', false, 0);
assert.equal(changes, 0);
assert(!paused && !player.state().f && player.state().resume);
player.pause();
assert(!player.state().resume);
player.play();
events.PLAYING();
assert(player.state().played);

// The previous channel's late events must not signal playback of the next channel.
player.channel('second', true, 0);
assert.equal(changes, 1);
events.READY();
events.PLAYING();
assert(!player.state().f);
channel = 'second';
events.PLAYING();
assert(player.state().f && muted);

player.channel('third', false, 0);
for (const callback of timers) callback();
assert(!player.state().f);
player.pause();
channel = 'third';
events.PLAYING();
assert(paused);
player.play();
events.PLAYING();
assert(player.state().played && !paused && !muted);
