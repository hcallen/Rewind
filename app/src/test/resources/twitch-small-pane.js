const assert = require('node:assert/strict');
const vm = require('node:vm');

// The embed's own script in a page of the given CSS size; returns what it did.
function open(w, h) {
    const timers = [];
    let made = 0, viewport = 'width=device-width,initial-scale=1', viewportWhenMade = null;
    class Player {
        constructor() { made++; viewportWhenMade = viewport; }
        addEventListener() {}
    }
    for (const key of ['READY', 'ONLINE', 'ENDED', 'PLAYING']) Player[key] = key;
    const meta = { setAttribute(name, value) { assert.equal(name, 'content'); viewport = value; } };
    const listeners = {};
    const page = {
        Twitch: {Player}, setTimeout: fn => timers.push(fn), setInterval() {}, innerWidth: w, innerHeight: h,
        addEventListener: (type, fn) => { (listeners[type] = listeners[type] || []).push(fn); },
        document: { querySelector: q => { assert.equal(q, 'meta[name=viewport]'); return meta; } },
    };
    page.window = page;
    vm.runInNewContext(process.argv[2], page);
    const fire = type => (listeners[type] || []).forEach(fn => fn());
    return { timers, page, fire, made: () => made, viewport: () => viewport, viewportWhenMade: () => viewportWhenMade };
}
function settle(o) { for (let i = 0; i < 20 && o.timers.length; i++) o.timers.splice(0).forEach(fn => fn()); }

// A small Focus pane on a 2x TV (403x360 px): laid out 400 wide (then 357 high), and only then is the player made.
let o = open(201, 180);
assert.equal(o.made(), 0);
settle(o);
assert.equal(o.made(), 1);
assert.equal(o.viewportWhenMade(), 'width=400');

// Wide but short (two stacked panes beside the chat, 720x270): 800 wide makes it 300 high.
o = open(720, 270);
settle(o);
assert.equal(o.viewportWhenMade(), 'width=800');

// Narrow and tall (150x300): 400 wide.
o = open(150, 300);
settle(o);
assert.equal(o.viewportWhenMade(), 'width=400');

// Big enough already: left as it is.
o = open(960, 540);
settle(o);
assert.equal(o.made(), 1);
assert.equal(o.viewportWhenMade(), 'width=device-width,initial-scale=1');

// Not laid out yet (0x0): it waits for a size rather than starting at none.
o = open(0, 0);
o.timers.splice(0).forEach(fn => fn());
o.timers.splice(0).forEach(fn => fn());
assert.equal(o.made(), 0);
o.page.innerWidth = 201; o.page.innerHeight = 180;
settle(o);
assert.equal(o.made(), 1);
assert.equal(o.viewportWhenMade(), 'width=400');

// Started big (a player kept from full screen, or one stream of two), then its pane shrinks: laid out big enough again.
o = open(960, 540);
settle(o);
o.page.innerWidth = 201; o.page.innerHeight = 180;
o.fire('resize');
assert.equal(o.viewport(), 'width=400');
assert.equal(o.made(), 1); // the same player goes on
