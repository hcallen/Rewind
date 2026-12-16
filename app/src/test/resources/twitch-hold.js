// The recording's page, loaded ahead while live is paused: its video is paused once it plays, and the script says
// whether it is held, so the app can stop asking several times a second.
const assert = require('node:assert/strict');
const vm = require('node:vm');
let videos = [];
const page = {document: {getElementsByTagName: () => videos, querySelector: () => null}, Date};
page.window = page;
const hold = () => vm.runInNewContext(process.argv[2], page);
assert.equal(hold(), false, 'no video yet: not held');
const v = {paused: false, readyState: 4, isConnected: true, pauses: 0, pause() { this.paused = true; this.pauses++; }, play() { this.paused = false; }};
videos = [{paused: true, readyState: 0, isConnected: true}];
assert.equal(hold(), false, 'a video that has not started is not held');
videos = [v];
assert.equal(hold(), true, 'a playing video is paused and held');
assert.equal(v.pauses, 1);
assert.equal(hold(), true, 'still held');
assert.equal(v.pauses, 1, 'a held video is not pressed again');
v.paused = false; // the page starts it again by itself
assert.equal(hold(), true);
assert.equal(v.pauses, 2, 'held again');
v.isConnected = false; // the page swapped its video out
v.paused = true;
assert.equal(hold(), false, 'a video no longer on the page is not what is held');
