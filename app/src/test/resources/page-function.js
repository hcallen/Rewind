// A polled page function goes to the page once: a call on a page without it says so, the install runs it, later calls
// are only the short call; a new page (a fresh window) is told again.
const assert = require('node:assert/strict');
const vm = require('node:vm');
const [call, installAndCall, marker] = process.argv.slice(2);
let page = {};
page.window = page;
const run = code => vm.runInNewContext(code, page);
assert.equal(run(call), marker, 'a page without the function says so');
assert.equal(run(installAndCall), 'sum 5', 'installing runs it too');
assert.equal(typeof page.__rwTest, 'function');
page.calls = 0;
const installed = page.__rwTest;
assert.equal(run(call), 'sum 5');
assert.equal(page.__rwTest, installed, 'a call does not send the function again');
page = {};
page.window = page; // the page loaded again
assert.equal(run(call), marker);
