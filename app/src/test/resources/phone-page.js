// The phone page's own script (WebPage.PAGE, argv[2]) parses, and its HTML escaper escapes.
const assert = require('node:assert/strict');
const vm = require('node:vm');
const html = process.argv[2];
const a = html.lastIndexOf('<script>'), b = html.lastIndexOf('</script>');
assert.ok(a > 0 && b > a, 'the page has its script');
const src = html.slice(a + 8, b).replace(/\{\{[A-Z_]+\}\}/g, '0'); // placeholders as the TV fills them
new vm.Script(src); // throws a SyntaxError if the script can't run at all
const m = src.match(/function esc\(s\)\{[^\n]*\}/);
assert.ok(m, 'the page defines esc()');
const ctx = {};
vm.runInNewContext(m[0] + ';out=esc("<a href=\'x\'>\\"&</a>");none=esc(null);', ctx);
assert.equal(ctx.out, '&lt;a href=&#39;x&#39;&gt;&quot;&amp;&lt;/a&gt;');
assert.equal(ctx.none, '');

// A second identical playback snapshot must leave the DOM alone.
const nodes = {};
let writes = 0;
function element(id) {
    if (!nodes[id]) nodes[id] = new Proxy({hidden:true, appendChild(){writes++}}, {
        set(target,key,value){writes++;target[key]=value;return true}
    });
    return nodes[id];
}
const page = {$:element,nowRow:s=>s};
vm.runInNewContext(src.slice(src.indexOf('var nowKey='),src.indexOf("$('v').addEventListener('keydown'")),page);
const state = {watching:true,streams:[{title:'Demo'}],twitchPlayer:false,twitchLoginOpen:false};
page.showNow(state);
assert.equal(element('nowBox').hidden,false);
assert.equal(element('twTurboWrap').hidden,false);
assert.equal(element('twTurboDone').hidden,true);
writes=0;
page.showNow(state);
assert.equal(writes,0);
page.showNow({...state,watching:false,twitchPlayer:true});
assert.equal(element('nowBox').hidden,true);
assert.equal(element('twTurboDone').hidden,false);
