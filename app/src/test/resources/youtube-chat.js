const assert = require('node:assert/strict');
const read = new (require('node:vm').Script)(process.argv[2]);
function card(id, kind, fields) {
    return {id, tagName: kind.toUpperCase(), getAttribute() { return ''; },
        querySelector(selector) {
            for (const key of selector.split(',')) {
                const textContent = key === '#author-name' ? 'Demo 42' : fields[key];
                if (textContent) return {textContent, firstChild: {nodeType: 3, nodeValue: textContent}};
            }
        }};
}
const lines = [
    card('a', 'yt-live-chat-text-message-renderer', {'#message': 'hello'}),
    card('b', 'yt-live-chat-paid-message-renderer', {'#purchase-amount': 'US$4.99'}),
    card('c', 'yt-live-chat-paid-message-renderer', {'#purchase-amount-chip': '2,50 €', '#message': 'hi'})
];
const support = [
    card('d', 'yt-live-chat-paid-sticker-renderer', {'#purchase-amount-chip': '₹100'}),
    card('e', 'yt-live-chat-membership-item-renderer', {}),
    card('f', 'ytd-sponsorships-live-chat-gift-purchase-announcement-renderer',
        {'#header-primary-text': 'Demo 42 gifted 5 memberships'})
];
const env = {window: {}, document: {
    querySelector() { return {}; },
    querySelectorAll(selector) { return selector.includes('text-message') ? lines : support; }
}};
const poll = () => JSON.parse(read.runInNewContext(env)).o;
const events = poll();
assert.deepEqual(events.map(e => e.k || (e.paid ? 'paid' : 'text')),
    ['text', 'paid', 'paid', 'sticker', 'member', 'gift']);
assert.deepEqual(events.map(e => e.a), ['', 'US$4.99', '2,50 €', '₹100', '', '']);
assert.equal(events[5].g, 5);
assert.deepEqual(poll(), []);
