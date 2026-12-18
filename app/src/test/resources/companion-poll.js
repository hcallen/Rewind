const assert = require('node:assert/strict');
const timers = new Set(), requests = [], updates=[];
let visibility, ok=true, reloads=0;
const document = {hidden:true, body:{classList:{add(){}}},addEventListener(name, fn){if(name==='visibilitychange') visibility=fn}};
function schedule(fn){timers.add(fn); return fn}
function fetch(path){requests.push(path);return Promise.resolve({ok,text:async()=>'',json:async()=>({watching:true})})}
require('node:vm').runInNewContext(process.argv[2]+'\npoll()', {
    document, fetch, K:'', setInterval:schedule, setTimeout:schedule,
    clearTimeout:fn=>timers.delete(fn),clearInterval:fn=>timers.delete(fn),
    showNow:o=>updates.push(o.watching), location:{reload(){reloads++}}, $:()=>({})
});
const settle=()=>new Promise(resolve=>setImmediate(resolve));
(async()=>{
    for(const fn of [...timers]) fn();
    await settle();
    assert.deepEqual(requests, []);
    document.hidden=false;
    visibility();
    await settle();
    assert.deepEqual(requests, ['/now']);
    assert.deepEqual(updates,[true]);
    assert.equal(timers.size,1);
    document.hidden=true;
    visibility();
    assert.equal(timers.size,0);
    document.hidden=false;
    visibility();
    document.hidden=true;
    visibility();
    await settle();
    assert.deepEqual(requests,['/now','/now']);
    assert.equal(updates.length,1);
    assert.equal(timers.size,0);
    document.hidden=false;
    ok=false;
    visibility();
    await settle();
    assert.equal(timers.size,1);
    assert.equal(updates.length,1);
    ok=true;
    visibility();
    await settle();
    assert.equal(reloads,1);
})().catch(e=>{console.error(e);process.exitCode=1});
