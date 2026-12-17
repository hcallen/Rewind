const assert = require('node:assert/strict');
const timers = new Set(), requests = [];
let visibility;
const document = {hidden:true, addEventListener(name, fn){if(name==='visibilitychange') visibility=fn}};
function schedule(fn){timers.add(fn); return fn}
function fetch(path){requests.push(path);return Promise.resolve({ok:true,text:async()=>''})}
require('node:vm').runInNewContext(process.argv[2]+'\npoll()', {
    document, fetch, K:'', setInterval:schedule, setTimeout:schedule,
    clearTimeout:fn=>timers.delete(fn),clearInterval:fn=>timers.delete(fn),
    pollNow:()=>requests.push('/now')
});
const settle=()=>new Promise(resolve=>setImmediate(resolve));
(async()=>{
    for(const fn of [...timers]) fn();
    await settle();
    assert.deepEqual(requests, []);
    document.hidden=false;
    visibility();
    await settle();
    assert.deepEqual(requests, ['/status','/now']);
    assert.ok(timers.size);
    document.hidden=true;
    visibility();
    assert.equal(timers.size,0);
    document.hidden=false;
    visibility();
    document.hidden=true;
    visibility();
    await settle();
    assert.deepEqual(requests,['/status','/now','/status']);
    assert.equal(timers.size,0);
})().catch(e=>{console.error(e);process.exitCode=1});
