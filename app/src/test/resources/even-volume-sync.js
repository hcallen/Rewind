// Even volume: the top page tells its frames the setting only when it changes (not with every poll), and a frame
// that loads later asks for it.
const assert = require('node:assert/strict');
const vm = require('node:vm');
function page(parent, frames) {
    const p = {
        location: {hostname: 'localhost'}, posted: [], listeners: [],
        document: {getElementsByTagName: tag => tag === 'iframe' ? frames : []},
        addEventListener(type, fn) { if (type === 'message') p.listeners.push(fn); },
        postMessage(m) { p.posted.push(m); },
        setInterval() { return 1; }, clearInterval() {}
    };
    p.window = p;
    p.parent = parent || p;
    return p;
}
const told = [];
const frame = {contentWindow: {postMessage: m => told.push(m)}};
const top = page(null, [frame]);
vm.runInNewContext(process.argv[2], top); // starts on
for (let i = 0; i < 5; i++) top.__rwEven.sync(true);
assert.equal(told.length, 0, 'nothing changed: the frames are not told again');
top.__rwEven.sync(false);
assert.equal(JSON.stringify(told), '[{"__rwEven":false}]', 'a change is passed down, once');
top.__rwEven.sync(false);
assert.equal(told.length, 1);
// A frame that loads later asks its parent, and is answered with the setting as it is now.
const child = page(top, []);
vm.runInNewContext(process.argv[2], child);
assert.equal(JSON.stringify(top.posted), '[{"__rwEvenAsk":1}]', 'a new frame asks');
const answers = [];
top.listeners.forEach(fn => fn({data: {__rwEvenAsk: 1}, source: {postMessage: m => answers.push(m)}}));
assert.equal(JSON.stringify(answers), '[{"__rwEven":false}]');
// The top page asks nobody.
assert.equal(child.posted.length, 0);
