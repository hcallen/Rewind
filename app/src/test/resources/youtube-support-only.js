const assert = require('node:assert/strict');
const ctx = {};
require('node:vm').runInNewContext(process.argv[2] + ';this.supportOnly=supportOnly;', ctx);
function row(tag, message) {
    return {tagName: tag.toUpperCase(), querySelector(s) { return s === '#message' && message !== undefined ? {textContent: message} : null; }};
}
assert.equal(ctx.supportOnly(row('yt-live-chat-paid-sticker-renderer')), true);
assert.equal(ctx.supportOnly(row('ytd-sponsorships-live-chat-gift-purchase-announcement-renderer')), true);
assert.equal(ctx.supportOnly(row('yt-live-chat-membership-item-renderer')), true);
assert.equal(ctx.supportOnly(row('yt-live-chat-membership-item-renderer', '  ')), true);
assert.equal(ctx.supportOnly(row('yt-live-chat-membership-item-renderer', '12 months!')), false); // a milestone with words
assert.equal(ctx.supportOnly(row('yt-live-chat-paid-message-renderer', 'hi')), false); // a Super Chat: words
assert.equal(ctx.supportOnly(row('yt-live-chat-paid-message-renderer', ' ')), true); // a Super Chat with nothing said
assert.equal(ctx.supportOnly(row('yt-live-chat-paid-message-renderer')), true);
assert.equal(ctx.supportOnly(row('ytd-sponsorships-live-chat-gift-redemption-announcement-renderer')), true);
assert.equal(ctx.supportOnly(row('yt-live-chat-text-message-renderer', 'hi')), false);
