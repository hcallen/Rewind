// The real script, run as each page's frames would run it: argv[2].
const assert = require('node:assert/strict');
const vm = require('node:vm');
function load(hostname) {
    const added = [];
    const page = {
        location: {hostname},
        document: {
            createElement: tag => ({tag, textContent: ''}),
            documentElement: {appendChild: el => added.push(el)}
        }
    };
    vm.runInNewContext(process.argv[2], page);
    return added.map(el => el.textContent).join('');
}
// Twitch's player frame: only the video shows. Everything else (buttons and the boxes behind them, links, offline
// cards, the ad's banner and countdown) is hidden with visibility, never taken out, so Sidestream's scripts still press it.
const frame = load('player.twitch.tv');
assert.equal(frame, 'body *{visibility:hidden!important}body video{visibility:visible!important}');
// Twitch's own page (past streams, already trimmed to video and chat): the ad's banner and countdown with its bar, the
// boxes holding them (each in a rule of its own: one it can't read would drop a whole list) and the ad's button.
const site = load('www.twitch.tv');
assert.match(site, /button\[aria-label="Learn more about this ad"\],button\[aria-label="Install this app"\],/);
assert.match(site, /\[data-a-target="video-ad-label"\],\[data-a-target="video-ad-countdown"\],\[data-a-target="ad-countdown-progress-bar"\]\{display:none!important\}/);
assert.match(site, /\}:has\(> \[data-a-target="video-ad-label"\]\)\{display:none!important\}:has\(> \[data-a-target="video-ad-countdown"\]\)\{display:none!important\}$/);
assert.doesNotMatch(site, /,:has\(/);
assert.doesNotMatch(site, /body \*/); // the page's chat stays
// Every other site's frames are left alone.
assert.equal(load('www.youtube.com'), '');
assert.equal(load('localhost'), '');
