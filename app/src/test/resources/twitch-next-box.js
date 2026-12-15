// The real D-pad script of the TV's Twitch sign-in page (argv[2]), on a made-up page: the phone's Next box (f = 1)
// goes to the next box on screen, past hidden ones, then to the button after the last box, and moves the green highlight.
const assert = require('node:assert/strict');
const vm = require('node:vm');
function el(tag, id, shown = true) {
    return {tagName: tag, id, style: {}, disabled: false, getBoundingClientRect: () => ({width: shown ? 100 : 0, height: shown ? 20 : 0}),
        scrollIntoView() {}, focus() { doc.activeElement = this; }, click() { this.clicked = true; }, blur() { if (doc.activeElement === this) doc.activeElement = null; }};
}
const user = el('INPUT', 'user', false), pin = el('INPUT', 'pin'), hidden = el('INPUT', 'old', false), back = el('A', 'back'), submit = el('BUTTON', 'submit');
const doc = {activeElement: null, querySelectorAll: () => [user, back, pin, hidden, submit]};
const page = {document: doc, window: {}, getComputedStyle: () => ({visibility: 'visible'})};
page.window = page;
const nav = vm.runInNewContext(process.argv[2], page);
const lit = () => [user, pin, hidden, back, submit].filter(e => e.style.outline).map(e => e.id);

pin.focus(); // the PIN typed from the phone into its box
nav(1, 1); // Next box
assert.equal(page.__rwEl, submit, 'no box after the PIN: on to the button');
assert.deepEqual(lit(), ['submit']);
assert.equal(doc.activeElement, null, 'the box was left');
nav(0); // OK / Enter on the TV
assert.equal(submit.clicked, true);

nav(1); // the D-pad on to the link (round from the button)
assert.equal(page.__rwEl, back);
nav(1, 1); // from the link: the next box, skipping none on screen
assert.equal(page.__rwEl, pin);
assert.equal(doc.activeElement, pin);
assert.deepEqual(lit(), ['pin'], 'the old highlight is cleared');

// The D-pad still steps through everything on screen, boxes and buttons alike.
page.__rwEl = pin; nav(1);
assert.equal(page.__rwEl, submit);
nav(1);
assert.equal(page.__rwEl, back, 'wraps round, past the hidden box');
