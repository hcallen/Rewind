// WebStream.YT_FILTER on a replay page's rows: with support hidden, support with words is drawn plain, without it hidden.
const assert = require('node:assert/strict');
function row(tag, user, message) {
    const attrs = {};
    return {
        tagName: tag.toUpperCase(), nodeType: 1, attrs,
        querySelector(s) {
            if (s === '#author-name') return {textContent: user};
            if (s === '#message') return message === undefined ? null : {textContent: message};
            return null;
        },
        setAttribute(k) { attrs[k] = true; },
        removeAttribute(k) { delete attrs[k]; },
    };
}
const rows = [
    row('yt-live-chat-text-message-renderer', 'a', 'hello'),
    row('yt-live-chat-paid-message-renderer', 'b', 'thanks for the stream'),
    row('yt-live-chat-paid-message-renderer', 'c', ''),
    row('yt-live-chat-membership-item-renderer', 'd', 'a year already'),
    row('yt-live-chat-membership-item-renderer', 'e'),
    row('yt-live-chat-paid-sticker-renderer', 'f'),
    row('ytd-sponsorships-live-chat-gift-redemption-announcement-renderer', 'g'),
];
const doc = {body: {}, querySelectorAll: () => rows};
const ctx = {window: {}, document: doc, MutationObserver: class { observe() {} disconnect() {} }};
const run = (names, nosup) => require('node:vm').runInNewContext(process.argv[2] + '(' + JSON.stringify(names) + ',' + nosup + ')', ctx);
const state = () => rows.map(r => r.attrs['data-rw-hidden'] ? 'hidden' : r.attrs['data-rw-plain'] ? 'plain' : 'as is').join(',');
run([], true);
// Words with support: drawn like any message. Support with nothing said (a Super Chat too, as in live chat): hidden.
assert.equal(state(), 'as is,plain,hidden,plain,hidden,hidden,hidden');
run(['d'], true);
assert.equal(state(), 'as is,plain,hidden,hidden,hidden,hidden,hidden');
run([], false); // support shown: every row as YouTube draws it
assert.equal(state(), 'as is,as is,as is,as is,as is,as is,as is');
run(['b'], false);
assert.equal(state(), 'as is,hidden,as is,as is,as is,as is,as is');
