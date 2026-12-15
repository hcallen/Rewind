package app.rewind;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Intent;
import android.graphics.Bitmap;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.webkit.WebChromeClient;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import org.json.JSONObject;
import org.json.JSONTokener;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * A Twitch or YouTube stream, live or past, in the site's own player with TV controls on top:
 * the official embedded player, or Twitch's video page (trimmed to the video and its chat replay)
 * when chat replay is on. The position is read every second and saved, so past streams can be
 * resumed. A page that asks for a click first (Twitch's mature-content notice) gets it on its own.
 */
final class WebStream extends StreamView {
    private static final long POLL_MS = 1000;
    /** A pause this short just plays on at live on Twitch; after a longer one its recording carries on from there. */
    private static final long TWITCH_KEEPS_MS = 5_000;
    /** When a pause gets the recording ready: it runs a little behind live, so not at once. */
    private static final long READY_AFTER_MS = 15_000;
    /** While playing (pausing, seeking and leaving save at once): each save rewrites the positions file. */
    private static final long SAVE_EVERY_MS = 15_000;
    private static final long OVERLAY_MS = 4000;
    private static final long SEEK_APPLY_MS = 700;
    /** With no playable video by then, show the page so the viewer can see what it wants. */
    private static final long PAGE_HELP_AFTER_MS = 30000;
    /** Live recordings: how close to live counts as caught up. */
    private static final long CAUGHT_UP_MS = 60_000;

    private static final String EMBED_POLL = "(function(){return JSON.stringify(window.__rw?window.__rw.state(%b):{f:false});})()";

    /**
     * Odysee's embedded player and vaughn.live's page: shows only the page's video, full size, and gives it the
     * same window.__rw controls as the embeds. %b: start muted.
     */
    private static final String SITE_POLL = "(function(M,health){var d=document;if(!window.__rw){"
            + "var st=d.createElement('style');st.textContent='html.__rwon,html.__rwon body{background:#000!important;overflow:hidden!important}"
            + "html.__rwon body *{visibility:hidden!important}html.__rwon body video.__rwv{visibility:visible!important;position:fixed!important;left:0!important;"
            + "top:0!important;width:100vw!important;height:100vh!important;max-width:none!important;max-height:none!important;"
            + "z-index:2147483640!important;object-fit:contain!important;background:#000!important;transform:none!important;"
            + "margin:0!important;padding:0!important;border:0!important;opacity:1!important}video::-webkit-media-controls{display:none!important}';"
            + "(d.head||d.documentElement).appendChild(st);window.__rwM=M;window.__rwWant=true;"
            + "window.__rw={v:function(){var vs=[].slice.call(d.querySelectorAll('video')),b=null,ba=-1;"
            + "vs.forEach(function(x){var a=(x.videoWidth||1)*(x.videoHeight||1)+(x.src||x.currentSrc?1:0);if(a>ba){ba=a;b=x;}});"
            + "vs.forEach(function(x){if(x!==b)x.classList.remove('__rwv');});"
            // Until there's a video the page shows as it is (a check the site asks for can be answered).
            + "d.documentElement.classList.toggle('__rwon',!!b);if(b){b.classList.add('__rwv');"
            // A scaled or transformed box around the video would shrink "full screen" to that box.
            + "for(var e=b.parentElement;e&&e!==d.documentElement;e=e.parentElement){var s=e.style;"
            + "['transform','filter','perspective','contain','zoom'].forEach(function(k){s.setProperty(k,k==='zoom'?'1':'none','important');});}}return b;},"
            + "state:function(health){var v=this.v();if(!v)return{f:false};if(v.muted!==window.__rwM)v.muted=window.__rwM;"
            + "if(window.__rwWant&&v.paused&&v.readyState>1){var p=v.play();if(p&&p.catch)p.catch(function(){});}"
            + "var du=v.duration;return{health:health?health(v):null,f:true,t:v.currentTime||0,d:isFinite(du)?du:0,p:v.paused,e:v.ended,ad:false,r:v.readyState};},"
            + "seek:function(s){var v=this.v();if(v)v.currentTime=s;},"
            + "play:function(){window.__rwWant=true;var v=this.v();if(v){var p=v.play();if(p&&p.catch)p.catch(function(){});}},"
            + "pause:function(){window.__rwWant=false;var v=this.v();if(v)v.pause();},"
            + "mute:function(b){window.__rwM=b;var v=this.v();if(v)v.muted=b;},quality:function(h){}};}"
            + "return JSON.stringify(window.__rw.state(health));})(%b,%s)";

    @Override
    boolean qualityAdjustable() {
        return !sitePlayer() && super.qualityAdjustable();
    }

    /** Odysee live and Vaughn play in their own sites' players. */
    private boolean sitePlayer() {
        Service sv = video != null ? video.service : channel != null ? channel.service : null;
        return sv == Service.ODYSEE || sv == Service.VAUGHN || (sv == Service.YOUTUBE && youTubePage);
    }

    /** The channel turned off YouTube's embedded player for this video: it plays on YouTube's own page instead. */
    private boolean youTubePage;

    static String youTubePageUrl(String id, long ms) {
        return "https://m.youtube.com/watch?v=" + Http.enc(id) + (ms >= 1000 ? "&t=" + ms / 1000 + "s" : "");
    }

    /** Trims twitch.tv/videos/<id> to just the video and Twitch's synchronized VOD chat replay panel. */
    private static final String TWITCH_VOD_CSS =
            "html.__tw_on,html.__tw_on body{background:#000!important;overflow:hidden!important}"
                    + "html.__tw_on body *{visibility:hidden!important}"
                    + "html.__tw_on video.__tw_v{visibility:visible!important;position:fixed!important;left:var(--tw-vl,0)!important;top:var(--tw-vt,0)!important;"
                    + "right:auto!important;bottom:auto!important;width:var(--tw-vw,100vw)!important;height:var(--tw-vh,100vh)!important;max-width:none!important;"
                    + "max-height:none!important;min-width:0!important;min-height:0!important;margin:0!important;padding:0!important;"
                    + "z-index:2147483640!important;object-fit:contain!important;background:#000!important;transform:none!important;"
                    + "opacity:1!important;border:0!important}"
                    + "html.__tw_on video::-webkit-media-controls{display:none!important}"
                    + "html.__tw_on.__tw_showchat .__tw_chat{visibility:visible!important;position:fixed!important;"
                    + "left:var(--tw-cl,auto)!important;right:var(--tw-cr,0)!important;top:var(--tw-ct,0)!important;bottom:var(--tw-cb,auto)!important;"
                    + "width:var(--tw-cw,25vw)!important;height:var(--tw-ch,100vh)!important;max-width:none!important;max-height:none!important;"
                    + "min-width:0!important;z-index:2147483645!important;background:var(--tw-cbg,#0e0e10)!important;color:#efeff1!important;"
                    + "overflow-y:auto!important;overflow-x:hidden!important;scrollbar-width:none!important;transform:none!important;opacity:var(--tw-co,1)!important;"
                    + "border-radius:var(--tw-crad,0)!important;border:0!important;padding:8px 10px!important;box-sizing:border-box!important;"
                    + "font-size:var(--tw-cfs,14px)!important;line-height:1.35!important;text-shadow:var(--tw-csh,none)!important}"
                    + "html.__tw_on.__tw_showchat .__tw_chat::-webkit-scrollbar{display:none!important}"
                    + "html.__tw_on.__tw_showchat .__tw_chat *{visibility:visible!important;font-size:inherit!important;line-height:inherit!important}"
                    + "html.__tw_on.__tw_showchat.__tw_clear .__tw_chat :is(div,ul,li){background-color:transparent!important}"
                    + "html.__tw_on.__tw_showchat .__tw_chat ul{width:100%!important;max-width:100%!important;margin:0!important;padding:0!important;list-style:none!important}"
                    + "html.__tw_on.__tw_showchat .__tw_chat img{vertical-align:middle!important}"
                    + "html.__tw_on.__tw_showchat .__tw_chat button,"
                    + "html.__tw_on.__tw_showchat .__tw_chat .__tw_ts,"
                    + "html.__tw_on.__tw_showchat .__tw_chat [data-test-selector='message-timestamp'],"
                    + "html.__tw_on.__tw_showchat .__tw_chat [class*='timestamp'],"
                    + "html.__tw_on.__tw_showchat .__tw_chat [class*='vod-message__header'],"
                    + "html.__tw_on.__tw_showchat .__tw_chat a[href*='?t='],"
                    + "html.__tw_on.__tw_showchat .__tw_chat button[aria-label*='Jump' i],"
                    + "html.__tw_on.__tw_showchat .__tw_chat .video-chat__header,"
                    + "html.__tw_on.__tw_showchat .__tw_chat [data-a-target='video-chat-header'],"
                    + "html.__tw_on.__tw_showchat .__tw_chat .video-chat__input,"
                    + "html.__tw_on.__tw_showchat .__tw_chat [data-test-selector='video-chat-input'],"
                    + "html.__tw_on.__tw_showchat .__tw_chat [data-a-target='right-column__toggle-collapse-btn'],"
                    + "html.__tw_on.__tw_showchat .__tw_chat textarea{display:none!important}"
                    + "html.__tw_on.__tw_showchat .__tw_chat button[data-a-target='chat-badge']{display:inline!important}"
                    + "html.__rw_nobadges .__tw_chat [data-a-target='chat-badge'],html.__rw_nobadges .__tw_chat .chat-badge{display:none!important}";

    private static final String TWITCH_VOD_POLL_JS =
            "(function(on,showChat,vl,vw,cl,cr,ct,cb,cw,ch,co,crad,cbg,cfs,csh,badges,scrape,health,count){var w=window,d=document,K=w.__ktv;if(!K){K=w.__ktv={mod:[]};}"
                    + "var R=d.documentElement;R.classList.add('tw-root--theme-dark');R.classList.remove('tw-root--theme-light');"
                    + "if(!d.getElementById('__tw_css')){var st=d.createElement('style');st.id='__tw_css';st.textContent=" + JSONObject.quote(TWITCH_VOD_CSS) + ";(d.head||R).appendChild(st);}"
                    + "var P=['transform','filter','perspective','contain','clip-path','backdrop-filter','will-change'];"
                    + "var vs=[].slice.call(d.querySelectorAll('video')),m=null,best=-1,i;"
                    + "for(i=0;i<vs.length;i++){var du=isFinite(vs[i].duration)?vs[i].duration:0;if(du>best){best=du;m=vs[i];}}"
                    + "var a=m;for(i=0;i<vs.length;i++){var x=vs[i];if(x!==m&&!x.paused&&!x.ended&&x.readyState>2)a=x;}"
                    + "for(i=0;i<vs.length;i++)vs[i].classList.toggle('__tw_v',vs[i]===a);if(a&&on&&a.controls)a.controls=false;"
                    + "K.main=m;"
                    // A stream that's still going: its recording grows, but the page's seek bars keep the length from when
                    // the page loaded and pause the video there. So they're told each new length.
                    + "if(m&&isFinite(m.duration)&&m.duration!==K.len){var sb=d.querySelectorAll('[data-a-target=\"player-seekbar\"]');"
                    + "for(i=0;i<sb.length;i++){var fk=Object.keys(sb[i]).find(function(x){return x.indexOf('__reactFiber$')===0;}),fb=fk&&sb[i][fk],up=0;"
                    + "for(;fb&&up<60;fb=fb.return,up++){var sn=fb.stateNode;if(sn&&sn.setState&&sn.state&&typeof sn.state.vodLength==='number'){"
                    + "K.len=m.duration;if(sn.state.vodLength<K.len)sn.setState({vodLength:K.len});break;}}}}"
                    + "if(showChat||scrape||count){var exp=d.querySelector('[data-a-target=\"right-column__toggle-collapse-btn\"]');if(exp&&/expand/i.test(exp.getAttribute('aria-label')||''))exp.click();}"
                    + "var c=d.querySelector('.video-chat__message-list-wrapper')||d.querySelector('[class*=\"video-chat__message-list\"]')"
                    + "||d.querySelector('[data-test-selector=\"video-chat-wrapper\"]')||d.querySelector('.video-chat')"
                    + "||d.querySelector('[data-test-selector=\"chat-scrollable-area__message-container\"]');"
                    // The chat replay stops there too: so the page is asked for the messages that came since.
                    + "if(m&&isFinite(m.duration)){if(!K.d0)K.d0=m.duration;var now=Date.now();"
                    + "if(c&&(showChat||scrape||count)&&m.duration>K.d0+1&&now-(K.more||0)>8000){"
                    + "var ck=Object.keys(c).find(function(x){return x.indexOf('__reactFiber$')===0;}),cf=ck&&c[ck],q=null;"
                    + "for(var cu=0;cf&&cu<80;cf=cf.return,cu++){var cs=cf.stateNode;if(cs&&cs.props&&cs.props.onUpdateBegan&&cs.props.offsetRange&&cs.props.cursor){q=cs.props;break;}}"
                    + "if(q&&q.hasFetchedComments){var ce=q.offsetRange.endSec,ct=m.currentTime;if(ct>ce+1||(q.cursor.next===''&&ct>ce-3)){K.more=now;"
                    + "q.onUpdateBegan(Object.assign({},q,{cursor:Object.assign({},q.cursor,{next:'more'}),currentVideoTime:Math.round(Math.max(ce+1,ct-30)),data:{}}),q);}}}}"
                    + "var oldC=d.querySelector('.__tw_chat');if(oldC&&oldC!==c)oldC.classList.remove('__tw_chat');"
                    + "if(c)c.classList.add('__tw_chat');"
                    + "if(c&&c.querySelector('li .chat-author__display-name,li .video-chat__message'))K.hadChat=1;var hasChat=!!(showChat&&c&&K.hadChat);"
                    + "function hideTs(root){if(!root||!root.querySelectorAll)return;var ts=root.querySelectorAll('a,button,span,div');for(var k=0;k<ts.length;k++){var el=ts[k];"
                    + "if(!el.classList.contains('__tw_ts')&&el.children.length<=1&&/^\\d+:\\d{2}(:\\d{2})?$/.test((el.textContent||'').trim())){"
                    + "el.classList.add('__tw_ts');if(el.parentElement&&el.parentElement!==c&&el.parentElement.children.length===1)el.parentElement.classList.add('__tw_ts');}}}"
                    + "if(hasChat){hideTs(c);if(!c.__twObs&&w.MutationObserver){c.__twObs=new MutationObserver(function(ms){"
                    + "for(var j=0;j<ms.length;j++){var ns=ms[j].addedNodes;for(var q=0;q<ns.length;q++)hideTs(ns[q]);}"
                    + "if(c.scrollHeight>c.clientHeight)c.scrollTop=c.scrollHeight;});c.__twObs.observe(c,{childList:true,subtree:true});}}"
                    + "R.classList.toggle('__rw_nobadges',!badges);R.classList.toggle('__tw_on',on);R.classList.toggle('__tw_showchat',on&&hasChat);"
                    + "R.style.setProperty('--tw-vl',hasChat?vl:'0');R.style.setProperty('--tw-vw',hasChat?vw:'100vw');"
                    // A video box taller than the picture shows black on some TVs (a tall multi-view tile): it gets the picture's shape.
                    + "var aw=w.innerWidth*(hasChat?parseFloat(vw)/100:1),ah=w.innerHeight,ar=a&&a.videoWidth&&a.videoHeight?a.videoWidth/a.videoHeight:16/9;"
                    + "var bh=aw/ah<ar?aw/ar:ah,sz=aw+'x'+ah+'x'+bh;if(K.sz!==sz){K.sz=sz;K.nudge=4;}"
                    // After the tile changes size the picture can stay black until its box changes: so it changes, by a pixel, a few times.
                    + "if(K.nudge>0){K.nudge--;bh-=K.nudge%2;}"
                    + "R.style.setProperty('--tw-vh',bh+'px');R.style.setProperty('--tw-vt',((ah-bh)/2)+'px');"
                    + "R.style.setProperty('--tw-cl',cl);R.style.setProperty('--tw-cr',cr);R.style.setProperty('--tw-ct',ct);R.style.setProperty('--tw-cb',cb);"
                    + "R.style.setProperty('--tw-cw',cw);R.style.setProperty('--tw-ch',ch);R.style.setProperty('--tw-co',co);R.style.setProperty('--tw-crad',crad);"
                    + "R.classList.toggle('__tw_clear',cbg==='transparent');"
                    + "R.style.setProperty('--tw-cbg',cbg);R.style.setProperty('--tw-cfs',cfs);R.style.setProperty('--tw-csh',csh);"
                    + "function clearAnc(el){for(var e=el&&el.parentElement;e&&e!==d.body&&e!==R;e=e.parentElement){if(!e.__ktvm){e.__ktvm=1;K.mod.push(e);"
                    + "for(var j=0;j<P.length;j++)e.style.setProperty(P[j],P[j]==='will-change'?'auto':'none','important');}}}"
                    + "if(on){if(a)clearAnc(a);if(hasChat){clearAnc(c);if(c.scrollHeight>c.clientHeight)c.scrollTop=c.scrollHeight;}}"
                    + "if(!on&&K.mod.length){K.mod.forEach(function(e){for(var j=0;j<P.length;j++)e.style.removeProperty(P[j]);e.__ktvm=0;});K.mod=[];}"
                    // Multi-view: chat is shown by Rewind, so the messages the page adds are read off it (each once).
                    + "var ms=[];if((scrape||count)&&c){var lis=c.querySelectorAll('li');for(var z=0;z<lis.length;z++){var li=lis[z];if(li.__rw)continue;li.__rw=1;"
                    + "var au=li.querySelector('.chat-author__display-name,[data-a-target=\"chat-message-username\"]');if(!au)continue;"
                    + "var bd=[],bi=li.querySelectorAll('img.chat-badge,[data-a-target=\"chat-badge\"] img');for(var y=0;y<bi.length;y++)bd.push([bi[y].alt||'',bi[y].currentSrc||bi[y].src||'']);"
                    // A line the page rewrote (a sub, a cheer: see TWITCH_EMOTES_JS) is read as Twitch wrote it, so it counts as support.
                    + "var ps=[],rw=li.__rwRaw,st=!!rw,tw=d.createTreeWalker(rw||li,5),nd;while((nd=tw.nextNode())){if(!st){if(nd===au)st=true;continue;}if(au.contains(nd))continue;"
                    + "var pe=nd.nodeType===3?nd.parentElement:nd;if(pe&&pe.closest&&pe.closest('.__tw_ts,button,[class*=\"timestamp\"]'))continue;"
                    + "if(nd.nodeType===3){if(nd.nodeValue)ps.push(['t',nd.nodeValue]);}else if(nd.tagName==='IMG')ps.push(['e',nd.alt||'',nd.currentSrc||nd.src||'']);}"
                    + "ms.push({u:(au.textContent||'').trim(),c:getComputedStyle(au).color,b:bd,p:ps});}if(ms.length>60)ms=ms.slice(-60);}"
                    + "return JSON.stringify({health:health?health(m):null,ms:ms,f:!!m,t:m?m.currentTime:0,d:m&&isFinite(m.duration)?m.duration:0,p:m?m.paused:true,"
                    + "e:m?m.ended:false,ad:!!(a&&a!==m),r:m?m.readyState:0,ch:!!c,cm:!!(c&&c.querySelector('li .chat-author__display-name,li .video-chat__message'))});})";

    private ImageLoader images;
    private Video video;     // a video or recording; null when watching live
    private Channel channel; // live (Twitch, YouTube)
    private boolean twitchVodPage;
    private boolean twitchChatFound;
    /** A message has been in it at some point: still true while the page reloads. */
    private boolean twitchHadChat;
    /** Twitch's chat replay page: emote words (Twitch / 7TV) sent to the page once loaded. */
    private java.util.Map<String, String> twitchEmoteWords;
    /** …and the names of its cheers, which the page writes as words. */
    private java.util.Set<String> twitchCheers;
    /** The words the page has now (null after a reload). */
    private java.util.Map<String, String> sentEmoteWords;
    private boolean emotesRequested;

    /**
     * In Twitch's chat replay: turns the channel's Twitch and 7TV emote words into pictures, marks lines
     * that are only emotes, and hides those when "hide emote-only messages" is on. New lines are handled
     * as they arrive.
     */
    /** The start spot counts once the page plays there (within 15 s of it, with enough loaded to play). */
    static boolean startTrusted(long nowMs, long startMs, int readyState) {
        return Math.abs(nowMs - startMs) < 15000 && readyState >= 3;
    }

    static final String TWITCH_EMOTES_JS =
            "(function(words,hide,bots,botNames,users,nosup,cheers,bitsOne,bitsMany,subRe,subs,noticeRe){var w=window,d=document;"
                    + "w.__rwE={words:words||{},hide:hide,bots:bots,names:botNames,users:users||[],nosup:nosup,cheers:cheers||[],one:bitsOne,many:bitsMany,"
                    + "subRe:new RegExp(subRe,'i'),subs:subs,noticeRe:new RegExp(noticeRe,'i')};"
                    + "var L=/[\\p{L}\\p{N}]/u;"
                    + "function fix(li){if(!li||li.nodeType!==1||li.tagName!=='LI')return;var E=w.__rwE;"
                    + "if(!li.__rwe){li.__rwe=1;var fs=li.querySelectorAll('.text-fragment');"
                    + "for(var i=0;i<fs.length;i++){var f=fs[i],t=f.textContent||'',ps=t.split(/(\\s+)/),hit=false;"
                    + "for(var k=0;k<ps.length;k++)if(E.words[ps[k]]){hit=true;break;}"
                    + "if(!hit)continue;var frag=d.createDocumentFragment();"
                    + "ps.forEach(function(p){var u=E.words[p];if(u){var im=d.createElement('img');im.src=u;im.alt=p;im.className='chat-line__message--emote __rw7';"
                    + "im.style.cssText='height:1.6em;width:auto;vertical-align:middle;margin:0 1px';frag.appendChild(im);}else if(p)frag.appendChild(d.createTextNode(p));});"
                    + "f.textContent='';f.appendChild(frag);}"
                    + "var m=li.querySelector('.video-chat__message');var txt='';"
                    // Cheers are written as words ("Cheer100"): they become the line's Bits, shown like live chat's ("💎 100 Bits").
                    + "if(m&&E.cheers.length){var re=new RegExp('^('+E.cheers.join('|')+')(\\\\d{1,7})$','i'),bits=0,fr=m.querySelectorAll('.text-fragment');"
                    + "for(var i=0;i<fr.length;i++){var ns=[].slice.call(fr[i].childNodes);for(var q=0;q<ns.length;q++){var n=ns[q];if(n.nodeType!==3)continue;"
                    + "var ps=n.nodeValue.split(/(\\s+)/),keep=[],cut=false;for(var k=0;k<ps.length;k++){var x=re.exec(ps[k]);"
                    + "if(x){bits+=+x[2];cut=true;if(ps[k+1]&&/^\\s+$/.test(ps[k+1]))k++;}else keep.push(ps[k]);}if(cut){if(!li.__rwRaw)li.__rwRaw=m.cloneNode(true);n.nodeValue=keep.join('');}}}"
                    + "if(bits>0){var lab=d.createElement('span');lab.className='__rwBits';"
                    + "lab.textContent=bits===1?E.one:E.many.replace('%%s',bits.toLocaleString('en-US'));lab.style.display='block';"
                    + "var c0=m.querySelector('.text-fragment');if(c0)c0.parentNode.insertBefore(lab,c0);else m.appendChild(lab);li.__rwBits=lab;}}"
                    + "if(m){var ts=m.querySelectorAll('.text-fragment,.mention-fragment,a');for(var j=0;j<ts.length;j++){"
                    + "var c=ts[j].cloneNode(true);[].forEach.call(c.querySelectorAll('img'),function(x){x.remove();});txt+=c.textContent||'';}}"
                    // A cheer (Bits: a picture from Twitch's /actions/ path) is support, never emote-only.
                    + "var cheer=!!li.__rwBits||(!!m&&[].some.call(m.querySelectorAll('img'),function(x){return /\\/actions\\//.test(x.src||'');}));"
                    + "li.__rwOnly=!!m&&!cheer&&!L.test(txt)&&(!!m.querySelector('img')||txt.trim().length>0);"
                    // A cheer with no words beside it (amounts are only digits) is support on its own: hidden while support is.
                    + "li.__rwSup=cheer&&!/\\p{L}/u.test(txt);"
                    // A sub, resub or gift: Twitch writes it as a line from the person, starting with their own name.
                    + "var who0=((li.querySelector('.chat-author__display-name,[data-a-target=chat-message-username]')||{}).textContent||'').trim().toLowerCase();"
                    + "if(who0&&txt.trim().toLowerCase().indexOf(who0+' ')===0&&E.noticeRe.test(txt.trim().slice(who0.length).trim())){li.__rwSup=true;"
                    // Said as live chat says it (Support.pageSub, from the same pattern and labels): the name once, Twitch's sentence gone.
                    + "var rest=txt.trim().slice(who0.length).trim(),x=E.subRe.exec(rest),lab=rest;"
                    + "if(x){var pl=x[1]||'Prime',n=+(x[2]||0);lab=!n?E.subs.sub[pl]:n>1?E.subs.resubN[pl].replace('%%s',n.toLocaleString('en-US')):E.subs.resub[pl];}"
                    // Twitch's own words are kept (__rwRaw) for the line reader, which reads it as support from them. The page puts
                    // no space after the name's ":", so the label starts with a break point (zero width): a long line wraps
                    // between the name and the label, never inside a word.
                    + "if(!li.__rwRaw)li.__rwRaw=m.cloneNode(true);"
                    + "var sf=m.querySelectorAll('.text-fragment,.mention-fragment,a');if(sf.length){sf[0].textContent='\\u200b'+lab;for(var j=1;j<sf.length;j++)sf[j].remove();}}"
                    + "var au=li.querySelector('.chat-author__display-name,[data-a-target=chat-message-username]');var who=((au&&au.textContent)||'').trim().toLowerCase();"
                    + "li.__rwWho=who;li.__rwBot=E.names.indexOf(who)>=0||/^![\\p{L}\\p{N}]/u.test(txt.trim());}"
                    + "if(li.__rwBits)li.__rwBits.style.display=E.nosup?'none':'block';" // its own line: what they said starts under it
                    + "li.style.display=E.users.indexOf(li.__rwWho)>=0||(E.hide&&li.__rwOnly)||(E.bots&&li.__rwBot)||(E.nosup&&li.__rwSup)?'none':'';}"
                    // Twitch rebuilds the list after a seek: __rwFix (run with each poll) finds the new one.
                    + "w.__rwFix=function(){var ul=d.querySelector('.__tw_chat ul')||d.querySelector('.video-chat__message-list-wrapper ul');if(!ul)return false;"
                    + "[].forEach.call(ul.children,fix);"
                    + "if(ul.__rwObs!==ul){ul.__rwObs=ul;new MutationObserver(function(ms){ms.forEach(function(x){[].forEach.call(x.addedNodes,fix);});})"
                    + ".observe(ul,{childList:true});}"
                    + "return true;};return w.__rwFix();})(%s,%s,%s,%s,%s,%s,%s,%s,%s,%s,%s,%s)";

    private String hiddenChattersJson(Service service) {
        return new org.json.JSONArray(store.hiddenChatters(service)).toString();
    }

    @Override
    LiveChat liveChatView() {
        return liveChat;
    }

    @Override
    ChatStats chatStatsView() {
        return chatStats;
    }

    @Override
    boolean replayChatHere() {
        return replayChatThere();
    }

    @Override
    boolean ownReplayPanel() {
        return chat != null || twitchVodPage;
    }

    @Override
    ChatSource replayChatSource() {
        return video == null ? null : Provider.of(video.service).chat(video);
    }

    @Override
    void toggleReplayChat() {
        toggleChat(false);
        if (video.service == Service.TWITCH && chatWanted(false)) openVodPage();
    }

    @Override
    void applyLiveChat() {
        if (liveChat != null) liveChat.relayout();
        syncLiveBarMargin();
    }

    @Override
    void applyReplayChat() {
        applyChatLayout();
    }

    @Override
    void rehint() {
        if (overlay != null) overlay.hint(seekHint());
        if (liveBar != null) liveBar.setSeveral(several());
    }

    @Override
    void chatTextSizeChanged() {
        if (chat != null) chat.applyTextSize();
        if (feed != null) feed.applyTextSize();
        if (ytFeed != null) ytFeed.applyTextSize();
    }

    @Override
    void refreshChatFilters() {
        if (liveChat != null) liveChat.applyEmoteOnly();
        if (chat != null) chat.applyEmoteOnly();
        if (feed != null) feed.applyEmoteOnly();
        if (ytFeed != null) ytFeed.applyEmoteOnly();
        if (twitchVodPage) sendTwitchEmotes();
        filterYoutubeReplay();
        if (ytChat != null) styleYtChat(ChatLayout.overVideo(store)); // badges and profile pictures in YouTube's own chat
    }

    /**
     * YouTube renders replay rows itself. Recheck current and newly inserted messages after a seek. Hidden: chatters
     * hidden in Rewind, and support with nothing said (stickers, gifts, memberships) while support isn't shown.
     */
    private void filterYoutubeReplay() {
        if (ytChat == null || !ytChatOk) return;
        ytChat.evaluateJavascript(YT_FILTER + "(" + hiddenChattersJson(Service.YOUTUBE) + "," + !store.showSupport() + ")", null);
    }

    /** A YouTube chat row that's support with nothing said: a Super Sticker, gifted memberships, or a Super Chat or membership without words. */
    static final String YT_SUPPORT_ONLY = "function supportOnly(e){var t=e.tagName.toLowerCase();"
            + "if(t.indexOf('sticker')>=0||t.indexOf('gift')>=0)return true;"
            + "if(t.indexOf('membership')<0&&t.indexOf('paid-message')<0)return false;var m=e.querySelector('#message');return !m||!m.textContent.trim();}";

    /**
     * The replay page's rows, checked as they come: hidden chatters and, while support isn't shown, support with nothing
     * said are hidden ({@code data-rw-hidden}); support with words looks like any other message ({@code data-rw-plain}).
     */
    static final String YT_FILTER = "(function(names,nosup){var w=window,d=document;"
            + "if(w.__rwHiddenObserver)w.__rwHiddenObserver.disconnect();"
            + "if(!names.length&&!nosup){d.querySelectorAll('[data-rw-hidden],[data-rw-plain]').forEach(function(e){e.removeAttribute('data-rw-hidden');e.removeAttribute('data-rw-plain')});return;}"
            + "var selector='yt-live-chat-text-message-renderer,yt-live-chat-paid-message-renderer,yt-live-chat-paid-sticker-renderer,"
            + "yt-live-chat-membership-item-renderer,ytd-sponsorships-live-chat-gift-purchase-announcement-renderer,"
            + "ytd-sponsorships-live-chat-gift-redemption-announcement-renderer';"
            + YT_SUPPORT_ONLY
            + "function check(e){var a=e.querySelector('#author-name'),u=(a?a.textContent:'').trim().replace(/^@/,'').toLowerCase();"
            + "if(names.indexOf(u)>=0||(nosup&&supportOnly(e)))e.setAttribute('data-rw-hidden','');else e.removeAttribute('data-rw-hidden');"
            + "if(nosup&&e.tagName.toLowerCase()!=='yt-live-chat-text-message-renderer'&&!supportOnly(e))e.setAttribute('data-rw-plain','');else e.removeAttribute('data-rw-plain');}"
            + "d.querySelectorAll(selector).forEach(check);"
            + "w.__rwHiddenObserver=new MutationObserver(function(ms){ms.forEach(function(m){"
            + "var e=m.target.nodeType===1?m.target:m.target.parentElement;if(e){var row=e.closest(selector);if(row)check(row);}"
            + "m.addedNodes.forEach(function(n){if(n.nodeType!==1)return;if(n.matches(selector))check(n);else n.querySelectorAll(selector).forEach(check);});});});"
            + "w.__rwHiddenObserver.observe(d.body,{childList:true,subtree:true,characterData:true});})";

    /**
     * A Super Chat or member's message while support isn't shown: drawn like any other message (photo, name, words),
     * without its coloured card, amount or membership heading.
     */
    static final String YT_PLAIN_CSS = "[data-rw-plain]{display:block!important;padding:4px 10px!important;font-size:14px!important;line-height:20px!important}"
            + "[data-rw-plain] #card,[data-rw-plain] #header,[data-rw-plain] #content{background:transparent!important;border:0!important;"
            + "box-shadow:none!important;padding:0!important;margin:0!important;min-height:0!important;width:auto!important;color:inherit!important;position:static!important}"
            + "[data-rw-plain] #card{display:block!important;position:relative!important;padding-left:40px!important;min-height:24px!important}"
            + "[data-rw-plain] #author-photo{position:absolute!important;left:0!important;top:0!important;width:24px!important;height:24px!important;margin:0!important}"
            + "[data-rw-plain] #author-photo img{width:24px!important;height:24px!important}"
            + "[data-rw-plain] #header,[data-rw-plain] #header-content,[data-rw-plain] #header-content-primary-column,[data-rw-plain] #header-content-inner-column,"
            + "[data-rw-plain] #single-line,[data-rw-plain] #author-name-chip,[data-rw-plain] #content,[data-rw-plain] #message{display:inline!important;padding:0!important;margin:0!important}"
            + "[data-rw-plain] yt-live-chat-author-chip{display:inline-flex!important;margin-right:8px!important;vertical-align:top}"
            // Names in the colours of ordinary lines: grey, members green, moderators blue.
            + "[data-rw-plain] #author-name{color:#aaa!important;font-size:14px!important;font-weight:500!important;line-height:20px!important}"
            + "[data-rw-plain] #author-name.member{color:#2ba640!important}[data-rw-plain] #author-name.moderator{color:#5e84f1!important}"
            + "[data-rw-plain] #message{color:#fff!important;font-size:14px!important;line-height:20px!important;overflow-wrap:anywhere!important}"
            + "[data-rw-plain] #purchase-amount-column,[data-rw-plain] #purchase-amount,[data-rw-plain] #purchase-amount-chip,[data-rw-plain] #header-primary-text,"
            + "[data-rw-plain] #header-subtext,[data-rw-plain] #leaderboard-badge,[data-rw-plain] #gradient-container,[data-rw-plain] #menu,"
            + "[data-rw-plain] #creator-heart-button,[data-rw-plain] #action-buttons,[data-rw-plain] #footer,[data-rw-plain] #lower-bumper,"
            + "[data-rw-plain] #input-container,[data-rw-plain] #timestamp{display:none!important}";


    /** Sends the emote words and the emote-only setting to Twitch's chat replay page. */
    private void sendTwitchEmotes() {
        if (web == null || !twitchVodPage || twitchEmoteWords == null) return;
        String js = String.format(java.util.Locale.ROOT, TWITCH_EMOTES_JS,
                new JSONObject(twitchEmoteWords).toString(), store.hideEmoteOnly() ? "true" : "false",
                store.hideBots() ? "true" : "false", LiveChat.botNamesJson(), hiddenChattersJson(Service.TWITCH), store.showSupport() ? "false" : "true",
                new org.json.JSONArray(twitchCheers == null ? java.util.Collections.emptySet() : twitchCheers).toString(),
                JSONObject.quote(Support.keep(Support.bits(1))), JSONObject.quote(Support.keep(Support.BITS_ICON + " " + I18n.t("%s Bits"))),
                JSONObject.quote(Support.PAGE_SUB), new JSONObject(Support.pageSubLabels()).toString(), JSONObject.quote(Support.PAGE_NOTICE));
        final java.util.Map<String, String> sent = twitchEmoteWords;
        web.evaluateJavascript(js, r -> {
            if ("true".equals(r)) sentEmoteWords = sent;
        });
    }
    private long startMs;

    private FrameLayout root;
    private final StreamHealth health;
    private ChatStats chatStats;
    private WebView web;
    private FrameLayout cover;
    private TextView coverText;
    private SeekBar overlay;
    /** Past streams: the hype map, clips or Most replayed, and their lists. */
    private SeekMaps maps;
    /** Even volume's gain in the page now (dB; NaN: nothing measured), read while Stream health shows. */
    private float evenDb = Float.NaN;
    private LiveBar liveBar;
    /** Polls since the page loaded: an embed that hasn't started gets a nudge. */
    private int embedPolls;
    private LiveScrub scrub;
    /** Watch time for Settings → Stats. */
    private final Stats.Ticker stats = new Stats.Ticker(new Stats.Source() {
        @Override
        public Stats.Item item() {
            return video != null ? Stats.Item.of(video) : channel != null ? Stats.Item.of(channel, "live") : null;
        }

        @Override
        public boolean playing() {
            return found && !paused && !ended && !ad && host.isActive(WebStream.this);
        }

        @Override
        public boolean streaming() {
            return found && !paused && !ended; // ads too
        }

        @Override
        public long dataWeight() {
            // The site's player picks its quality by its size on screen: a bigger tile uses more data.
            return web == null ? 1 : Math.max(1, (long) web.getWidth() * web.getHeight());
        }
    });
    private ChatPanel chat;
    /** YouTube's own chat replay page, kept in step with the video. */
    private WebView ytChat;
    /** Whether YouTube's page turned out to have a chat replay (videos that were never live streams have none). */
    private boolean ytChatOk;
    private LiveChat liveChat;
    private FrameLayout dimOverlay;
    private boolean eatDimUp;
    private boolean webLoaded;
    /** The player was taken over from the last Twitch stream: change its channel instead of loading a page. */
    private boolean warm;
    private int loadGeneration;
    private boolean waitingForSwitch;
    private long twitchStart;
    private boolean reusedPlayer, retriedPlayer;

    // The embed acknowledging setChannel does not mean it has started playing.
    private final Runnable switchDeadline = () -> {
        if (this.resumed && !this.userPaused && !livePaused) retrySwitch();
    };

    private void retrySwitch() {
        if (!waitingForSwitch || web == null || isFinishing()) return;
        waitingForSwitch = false;
        warm = false;
        retriedPlayer = true;
        openedAt = SystemClock.uptimeMillis();
        load(0); // one fresh page, which never arms another switch deadline
    }
    /** Twitch's player answered at least once (only then is it worth keeping for the next stream). */
    private boolean embedUp;
    private float speed = 1f;
    private boolean catchUp;

    // Player state from the last poll.
    private boolean found, paused = true, ended, ad;
    private int readyState;
    private long posMs, durMs;

    private boolean startApplied;
    private int seekRetries;
    private boolean positionTrusted; // false until the start seek has landed, so 0:00 is never saved over a resume point
    private long lastSave;
    private long pendingSeekMs = -1;
    /** Clicks given to a page that won't start (a "Start watching" notice), and when the last was. */
    private int gateTaps;
    private long gateTapAt;
    private static final long GATE_TAP_AFTER_MS = 12_000;
    /**
     * Plays (true) or pauses the video v on Twitch's own page, with the page's button: its player pauses again a while
     * after the video is played behind its back. At most one press in 1.5 s, as the button takes a moment to change.
     */
    static final String TWITCH_PLAY_JS = "(function(v,on){var b=document.querySelector('[data-a-target=\"player-play-pause-button\"]'),n=Date.now();"
            + "if(n-(window.__rwPress||0)<1500)return;"
            + "if(b&&b.getAttribute('data-a-player-state')===(on?'paused':'playing')){window.__rwPress=n;b.click();}"
            + "else if(v.paused===on){if(on){var p=v.play();if(p&&p.catch)p.catch(function(){});}else v.pause();}})";
    /** Twitch's own page (past streams): its notices' buttons, clicked as soon as they appear. */
    static final String GATE_JS = "(function(){var s=['content-classification-gate-overlay-start-watching-button',"
            + "'player-overlay-mature-accept','consent-banner-accept'];for(var i=0;i<s.length;i++){"
            + "var b=document.querySelector('[data-a-target=\"'+s[i]+'\"]');if(b){b.click();return 1;}}return 0;})()";
    private long openedAt;
    private int playingPolls;
    private boolean centerLongPressed;
    private boolean userPaused;
    private boolean switchingToLive;
    private int switchRequest;

    private void cancelLiveSwitch() {
        switchingToLive = false;
        switchRequest++;
    }
    private boolean reloading;
    private Video liveRec;
    private long livePlayStartMs;

    private final Runnable poll = new Runnable() {
        @Override
        public void run() {
            if (web == null || liveGone) return;
            boolean numbers = health.shown() || (!twitchVodPage && dropsDue()); // Stream health, or a look at dropped frames
            String code = twitchVodPage ? twitchVodPollJs() : sitePlayer() ? String.format(java.util.Locale.ROOT, SITE_POLL, muted,
                    numbers ? Embed.VIDEO_HEALTH : "null") : EMBED_POLL.replace("%b", Boolean.toString(numbers));
            int generation = loadGeneration;
            store.evenVolume(); // brings EvenVolume.on up to date (it can be changed from the phone page)
            web.evaluateJavascript(EvenVolume.syncJs() + code, result -> {
                if (generation == loadGeneration && resumed) onPoll(result);
            });
            if (health.shown() && EvenVolume.on) web.evaluateJavascript(EvenVolume.DB_JS, r -> evenDb = EvenVolume.parseDb(r));
            main.postDelayed(this, POLL_MS);
        }
    };

    /** Twitch past streams play on their own page when its chat replay is wanted, to show or to count. */
    private static boolean vodPage(Store store) {
        return store.chatVisible() || store.chatStatsPanel();
    }

    private boolean directPage() {
        return twitchVodPage;
    }

    /** Twitch past streams in multi-view: chat lines read off the page, shown in Rewind's own panel. */
    private ChatPanel feed;

    private boolean feedMode() {
        return twitchVodPage && feed != null && several();
    }

    /** One message the page added: name, colour, badges and pieces (text and emote pictures). */
    /**
     * When a line the past-stream page shows now was sent (epoch ms): the page writes no times, but shows each line as
     * playback reaches it, so the stream's start plus where it plays. 0 when that isn't known (no start time, before
     * the start seek has landed, or while a jump is on its way). Chat stats then skip a part watched before.
     */
    static long pageLineAt(long startedAt, long posMs, boolean posKnown) {
        return startedAt > 0 && posKnown && posMs >= 0 ? startedAt + posMs : 0;
    }

    private long pageLineAt() {
        return video == null ? 0 : pageLineAt(video.startedAt, posMs, positionTrusted && pageTimeCounts(pendingSeekMs, jumpTo));
    }

    private static ChatSource.Message pageMessage(JSONObject j, long at) {
        ChatSource.Message m = new ChatSource.Message();
        m.at = at;
        m.user = j.optString("u");
        m.color = cssColor(j.optString("c"));
        org.json.JSONArray b = j.optJSONArray("b");
        if (b != null && b.length() > 0) {
            m.badges = new java.util.ArrayList<>();
            for (int i = 0; i < b.length(); i++) {
                org.json.JSONArray x = b.optJSONArray(i);
                if (x != null && !x.optString(1).isEmpty()) m.badges.add(new Emotes.Part(x.optString(0), x.optString(1)));
                if (x != null) m.roles |= ChatStats.badgeRoles(x.optString(0));
            }
        }
        java.util.List<Emotes.Part> parts = new java.util.ArrayList<>();
        StringBuilder text = new StringBuilder();
        org.json.JSONArray p = j.optJSONArray("p");
        for (int i = 0; p != null && i < p.length(); i++) {
            org.json.JSONArray x = p.optJSONArray(i);
            if (x == null) continue;
            if ("e".equals(x.optString(0)) && !x.optString(2).isEmpty()) {
                if (text.length() > 0) parts.add(new Emotes.Part(text.toString(), null));
                text.setLength(0);
                parts.add(new Emotes.Part(x.optString(1), x.optString(2)));
            } else {
                String t = x.optString(1);
                if (parts.isEmpty() && text.length() == 0) t = t.replaceFirst("^\\s*:\\s*", ""); // the ": " after the name
                text.append(t);
            }
        }
        if (text.length() > 0) parts.add(new Emotes.Part(text.toString(), null));
        StringBuilder all = new StringBuilder();
        for (Emotes.Part x : parts) all.append(x.text);
        m.text = all.toString().trim();
        m.parts = parts;
        return m;
    }

    /** "rgb(r, g, b)" as a colour; grey when it can't be read. */
    private static int cssColor(String css) {
        java.util.regex.Matcher x = java.util.regex.Pattern.compile("(\\d{1,3})\\D+(\\d{1,3})\\D+(\\d{1,3})").matcher(css == null ? "" : css);
        if (!x.find()) return 0xFFB0B8BD;
        return 0xFF000000 | (Math.min(255, Integer.parseInt(x.group(1))) << 16) | (Math.min(255, Integer.parseInt(x.group(2))) << 8) | Math.min(255, Integer.parseInt(x.group(3)));
    }

    private String twitchVodPollJs() {
        return twitchVodPollJs(false);
    }

    /** {@code pictureOnly}: the page trimmed to its video, without reading or showing its chat. */
    private String twitchVodPollJs(boolean pictureOnly) {
        boolean on = true;
        // In multi-view Rewind shows the chat itself (read off the page), so it can sit anywhere, the chat column too.
        boolean scrape = !pictureOnly && feedMode() && (chatWanted(false) || store.chatStatsPanel());
        boolean show = !pictureOnly && chatWanted(false) && chatHere() && !scrape;
        String pos = store.chatPosition();
        int area = Math.max(0, Math.min(3, store.chatArea()));
        int wPct = box.getWidth() > 0 ? Math.round(ChatLayout.widthIn(box, store) * 100f / box.getWidth()) : Math.round(ChatLayout.WIDTH[area] * 100);
        int hPct = Math.round(ChatLayout.CORNER_HEIGHT * 100);
        boolean side = ChatLayout.isSide(pos);
        boolean clear = !side || store.chatClear();
        boolean push = side && !clear;
        String vl = push && pos.equals("left") ? wPct + "vw" : "0";
        String vw = push ? (100 - wPct) + "vw" : "100vw";
        String cl = pos.endsWith("left") ? (side ? "0" : "18px") : "auto";
        String cr = pos.endsWith("right") ? (side ? "0" : "18px") : "auto";
        String ct = side ? "0" : pos.startsWith("top") ? "18px" : "auto";
        String cb = !side && pos.startsWith("bottom") ? "18px" : "auto";
        String cw = wPct + "vw";
        String ch = side ? "100vh" : hPct + "vh";
        String co = "1";
        String crad = side ? "0" : "12px";
        String cbg = clear ? "transparent" : "#0e0e10";
        String cfs = Math.max(11, Math.min(22, store.chatSize() + 1)) + "px";
        String csh = clear ? "0 1px 3px rgba(0,0,0,0.9)" : "none";
        String args = on + "," + show + ",'" + vl + "','" + vw + "','" + cl + "','" + cr + "','" + ct + "','" + cb
                + "','" + cw + "','" + ch + "','" + co + "','" + crad + "','" + cbg + "','" + cfs + "','" + csh + "'," + store.chatBadges() + "," + scrape + "," + (health.shown() ? Embed.VIDEO_HEALTH : "null")
                + "," + (!pictureOnly && !scrape && chatStats != null && chatStats.on() && (show || (store.chatStatsPanel() && chatHere()))); // single view: the page's own chat, read only to count it
        return TWITCH_VOD_POLL_JS + "(" + args + ")";
    }
    private final Runnable hideOverlay = () -> {
        if (liveBar != null) {
            if (!paused) liveBar.setVisibility(View.GONE);
        } else if (!paused && pendingSeekMs < 0) overlay.setVisibility(View.GONE);
    };
    private final Runnable applySeek = () -> {
        if (pendingSeekMs < 0) return;
        if (video.live && pendingSeekMs > durMs - 5000) {
            // Past what the player has loaded of a stream that is still going: load a newer copy.
            long target = pendingSeekMs;
            pendingSeekMs = -1;
            reloadAt(target);
            return;
        }
        seekTo(pendingSeekMs);
        posMs = pendingSeekMs;
        pendingSeekMs = -1;
        positionTrusted = true;
        updateOverlay();
        scheduleHide();
    };

    @SuppressLint("SetJavaScriptEnabled")
    WebStream(Activity a, Host host, FrameLayout box, Store store, Channel c, Video v, long startMs, boolean atLive) {
        super(a, host, box, store);
        images = new ImageLoader();
        video = v;
        channel = v == null ? c : null;
        this.startMs = startMs;
        if (video != null) {
            durMs = video.durationMs;
            posMs = startMs;
            positionTrusted = startMs == 0;
        }

        root = new FrameLayout(a);
        root.addOnLayoutChangeListener((view, l, t, r, b, ol, ot, or, ob) -> {
            if (r - l != or - ol || b - t != ob - ot) main.post(this::placePanels); // after the web view has its new size
        });
        root.setBackgroundColor(0xFF000000);

        // Twitch live: take over the last Twitch stream's player if it's still kept (it only needs the channel changed).
        WebView kept = video == null && c.service == Service.TWITCH ? TwitchWarm.take(a) : null;
        warm = kept != null;
        WebView ready = video != null && video.service == Service.TWITCH ? TwitchReady.take(a, video) : null;
        prepared = ready != null;
        twitchVodPage = prepared || (video != null && video.service == Service.TWITCH && vodPage(store));
        web = kept != null ? kept : ready != null ? ready : TwitchWarm.make(a);
        show(web);

        if (video != null) {
            if (replayChat(video, p -> {
                chat = p;
                root.addView(p, new FrameLayout.LayoutParams(Ui.dp(a, CHAT_W), ViewGroup.LayoutParams.MATCH_PARENT, Gravity.END));
            }, this::applyChatLayout) != null) {
                // the service's own chat replay
            } else if (video.service == Service.YOUTUBE && !video.live) {
                setupYtChat();
            } else if (video.service == Service.TWITCH) {
                feed = new ChatPanel(a, null, store);
                feed.emotesFor(Service.TWITCH, video.channelId);
                feed.setVisibility(View.GONE);
                root.addView(feed, new FrameLayout.LayoutParams(Ui.dp(a, CHAT_W), ViewGroup.LayoutParams.MATCH_PARENT, Gravity.END));
            }
        } else {
            liveChat = new LiveChat(a, io, main);
            liveChat.onVisibilityChanged = this::syncLiveBarMargin;
            liveChat.wanted = () -> chatWanted(true);
            liveChat.several = this::several;
            liveChat.attach(root, web);
        }

        // Black cover while the page loads, so the full page doesn't flash before it is trimmed.
        cover = new FrameLayout(a);
        cover.setBackgroundColor(0xFF000000);
        LinearLayout cl = new LinearLayout(a);
        cl.setOrientation(LinearLayout.VERTICAL);
        cl.setGravity(Gravity.CENTER_HORIZONTAL);
        cl.addView(new ProgressBar(a), new LinearLayout.LayoutParams(Ui.dp(a, NativeStream.SPINNER_DP), Ui.dp(a, NativeStream.SPINNER_DP)));
        coverText = Ui.text(a, NativeStream.startLabel(atLive, startMs), 18, Ui.TEXT, false);
        coverText.setGravity(Gravity.CENTER);
        coverText.setPadding(0, Ui.dp(a, 14), 0, 0);
        cl.addView(coverText, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        cover.addView(cl, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        root.addView(cover, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        if (video != null) {
            overlay = new SeekBar(a, video, SEEK_HINT);
            overlay.setBookmarks(store.bookmarks(video));
            overlay.setVisibility(View.GONE);
            root.addView(overlay, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM));
            maps = new SeekMaps(a, store, video, chat == null ? null : chat.source(), new SeekMaps.Player() {
                @Override
                public long pos() {
                    return posMs;
                }

                @Override
                public void jump(long ms) {
                    seekTo(ms);
                    posMs = ms;
                    positionTrusted = true;
                    userPaused = false;
                    play();
                    updateOverlay();
                }

                @Override
                public SeekBar bar() {
                    return overlay;
                }

                @Override
                public Runnable back(String rowStart) {
                    return backTo(false, rowStart);
                }
            });
            maps.start();
        } else {
            liveBar = new LiveBar(a, images, store, this::watchFromStart, () -> host.addStream(this), this::showOverlay);
            scrub = new LiveScrub(a, root, store, io, main, () -> {
                handedOff = true;
                finish();
            });
            scrub.behind = this::behindFromPause;
            scrub.channelBar = liveBar;
            liveBar.show(channel);
            liveBar.setVisibility(View.GONE);
            root.addView(liveBar, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM));
        }

        health = new StreamHealth(root, store);
        if (liveBar != null) health.bottomBars.add(liveBar);
        if (overlay != null) health.bottomBars.add(overlay);
        health.who = this::whoLabel;
        health.chatShown = () -> chatOn() || (liveChat != null && liveChat.visible()) || (feed != null && feed.getVisibility() == View.VISIBLE);
        chatStats = new ChatStats(a, store, io, health);
        chatStats.onSwitched = () -> {
            if (video != null && video.service == Service.TWITCH && vodPage(store)) openVodPage();
            relayout();
        };
        if (liveChat != null) liveChat.stats = chatStats;
        if (video != null && (chat != null || feed != null)) {
            if (chat != null) chat.stats = chatStats;
            if (feed != null) feed.stats = chatStats;
            chatStats.reset(video.service, true);
            if (chat != null) {
                chatStats.active(true);
                chatStats.past(video, Provider.of(video.service).chat(video));
            } else chatStats.past(video, null); // Twitch's page chat: counted as it plays, saved and carried on like the others
        }
        dimOverlay = Ui.dimOverlay(a, video != null ? video.title : channel.name);
        root.addView(dimOverlay, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        box.addView(root, 0, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        applyChatLayout();
    }

    /** Puts a player's WebView on screen, behind everything else. */
    private void show(WebView w) {
        w.setBackgroundColor(0xFF000000);
        w.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageFinished(WebView view, String url) {
                main.removeCallbacks(poll);
                main.post(poll);
            }
        });
        w.setWebChromeClient(new WebChromeClient() {
            @Override
            public Bitmap getDefaultVideoPoster() {
                return Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888); // no grey play icon
            }
        });
        w.setFocusable(false);
        root.addView(w, 0, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    // ---------------- the recording, loaded ahead ----------------

    /** This player came from {@link TwitchReady} with its page loaded: the next load() leaves it be. */
    private boolean prepared;
    /** Polls left in which it's told again to play: the site's player can pause itself as the page changes place. */
    private int nudges;

    /** While a live Twitch stream is paused: its recording gets ready to carry on. */
    private final Runnable readyRecording = this::readyRecording;

    private void readyRecording() {
        if (livePaused && resumed && !carryingOn && web != null && liveRec != null && livePausedAt >= 0)
            TwitchReady.prepare(a, this, web, liveRec, carryOnAt(), twitchVodPollJs(true));
    }

    private void getReady() {
        main.removeCallbacks(readyRecording);
        if (livePaused && channel != null && channel.service == Service.TWITCH && !store.lowMemory())
            main.postDelayed(readyRecording, READY_AFTER_MS);
    }

    /** The paused live player was let go to free memory. */
    private boolean liveGone;

    /** Frees the paused live player's memory: the recording behind it, held at the same moment, shows instead. False when it's gone already. */
    boolean letLiveGo() {
        if (liveGone || !livePaused || web == null) return false;
        liveGone = true;
        web.setVisibility(View.INVISIBLE);
        web.loadUrl("about:blank");
        return true;
    }

    private void dropReady() {
        main.removeCallbacks(readyRecording);
        TwitchReady.leave(this, handedOff);
    }

    @Override
    Channel channel() {
        return channel;
    }

    @Override
    Video video() {
        return video;
    }

    @Override
    void begin() {
        resumed = true;
        stats.start();
        if (video != null) store.recordWatched(Ui.channelOf(video));
        else {
            store.recordWatched(channel);
            refreshChannel();
        }
        openedAt = SystemClock.uptimeMillis();
        if (video == null && channel.service == Service.TWITCH) {
            twitchStart = openedAt;
            reusedPlayer = warm;
        }
        if (video != null || canLoadLive()) load(startMs);
        main.removeCallbacks(poll);
        main.postDelayed(poll, POLL_MS);
    }

    @Override
    void setMuted(boolean m) {
        stats.changed();
        muted = m;
        js("m.muted=" + m + ";if(!" + m + "&&m.volume<0.05)m.volume=1;", "r.mute&&r.mute(" + m + ");");
    }

    /**
     * The panels (Stream health, Chat stats) start where the video does, below or beside its black bars, as in the
     * app's own player: the page's 16:9 video in the web view. A replay page with its chat beside the video: its top.
     */
    private void placePanels() {
        WebView w = web;
        if (w == null || chatInPage() || w.getWidth() == 0 || w.getHeight() == 0) {
            health.place(several(), 0, 0);
            return;
        }
        int[] box = fit(w.getWidth(), w.getHeight(), WEB_RATIO);
        health.place(several(), w.getLeft() + box[0], w.getTop() + box[1]);
    }

    @Override
    boolean chatInPage() {
        return twitchVodPage && video != null && feed == null;
    }

    @Override
    StreamHealth health() {
        return health;
    }

    @Override
    void relayout() {
        placePanels();
        routeChat();
        if (liveChat != null && channel != null && resumed) {
            liveChat.show(channel, chatHere());
            syncLiveBarMargin();
        }
        applyChatLayout();
    }

    @Override
    Runnable liveJump() {
        if (video != null) return video.live ? this::jumpToLive : null;
        return channel != null && channel.live && behindFromPause() > 8000 ? this::playAtLive : null;
    }

    @Override
    boolean canSeek() {
        return video != null || (channel != null && channel.live && channel.service.liveRecordings() && channel.liveStartedAt > 0);
    }

    @Override
    boolean usesArrow(int keyCode) {
        if (video == null) return (liveBar.getVisibility() == View.VISIBLE && liveBar.hasButtons())
                || (scrub != null && scrub.active() && sideways(keyCode));
        return sideways(keyCode) && (pendingSeekMs >= 0 || overlay.getVisibility() == View.VISIBLE);
    }

    @Override
    void hideOverlays() {
        main.removeCallbacks(hideOverlay);
        if (liveBar != null) liveBar.setVisibility(View.GONE);
        if (overlay != null && pendingSeekMs < 0) overlay.setVisibility(View.GONE);
    }

    /** True between begin()/resume() and pause(). */
    private boolean resumed;
    /** It has played at least once (before that, a slow start keeps its loading screen). */
    private boolean everPlayed;

    @Override
    boolean expectPlaying() {
        return resumed && everPlayed && !userPaused && !ended && !ad && pendingSeekMs < 0
                && (!reloading || SystemClock.uptimeMillis() - openedAt >= 15_000)
                && (video != null || (channel != null && channel.live));
    }

    @Override
    void recover() {
        if (web == null) return;
        if (video != null) {
            reloadAt(posMs);
            return;
        }
        found = false;
        warm = false; // stuck: a whole new page, not just another channel in the same player
        cover.setVisibility(View.VISIBLE);
        coverText.setText(I18n.t("Loading…"));
        openedAt = SystemClock.uptimeMillis();
        load(0);
    }

    /** Sends a real tap to the middle of the player (Twitch's embed sometimes waits for one before it plays). */
    private void tapCenter() {
        if (web == null || web.getWidth() < 4 || web.getHeight() < 4) return;
        float cx = web.getWidth() / 2f, cy = web.getHeight() / 2f;
        long t = SystemClock.uptimeMillis();
        android.view.MotionEvent down = android.view.MotionEvent.obtain(t, t, android.view.MotionEvent.ACTION_DOWN, cx, cy, 0);
        down.setSource(android.view.InputDevice.SOURCE_TOUCHSCREEN);
        web.dispatchTouchEvent(down);
        down.recycle();
        android.view.MotionEvent up = android.view.MotionEvent.obtain(t, t + 50, android.view.MotionEvent.ACTION_UP, cx, cy, 0);
        up.setSource(android.view.InputDevice.SOURCE_TOUCHSCREEN);
        web.dispatchTouchEvent(up);
        up.recycle();
    }

    private boolean canLoadLive() {
        if (channel == null) return false;
        if (channel.service == Service.VAUGHN) return !channel.login.isEmpty();
        return channel.service == Service.YOUTUBE || channel.service == Service.ODYSEE ? !channel.liveVideoId.isEmpty()
                : !channel.login.isEmpty() && !channel.login.matches("\\d+");
    }

    private String siteName() {
        return service().label + "'s page";
    }


    /**
     * Twitch's full VOD page (chat replay) has its own player: picks the closest quality at or below the
     * chosen height from that player's settings menu (highest for 0).
     */
    private static final String TWITCH_QUALITY_JS =
            "(function(h){var d=document,q=function(s){return d.querySelector(s);};"
                    + "var b=q('[data-a-target=\"player-settings-button\"]');if(!b)return false;b.click();"
                    + "setTimeout(function(){var it=q('[data-a-target=\"player-settings-menu-item-quality\"]');if(!it){b.click();return;}it.click();"
                    + "setTimeout(function(){var os=[].slice.call(d.querySelectorAll('input[name=\"player-settings-submenu-quality-option\"]')),best=null,bh=-1,lo=null,lh=1e9;"
                    + "os.forEach(function(o){var l=d.querySelector('label[for=\"'+o.id+'\"]'),t=(l?l.textContent:'')||'',m=t.match(/(\\d{3,4})p/),oh=m?+m[1]:0;"
                    + "if(oh&&!/auto/i.test(t)){if((!h||oh<=h)&&oh>bh){bh=oh;best=o;}if(oh<lh){lh=oh;lo=o;}}});"
                    + "if(!best)best=lo;if(best)best.click();setTimeout(function(){var bb=q('[data-a-target=\"player-settings-button\"]');"
                    + "if(q('[data-a-target=\"player-settings-menu\"]')&&bb)bb.click();},250);},350);},350);return true;})(%d)";

    /** The quality last set on Twitch's past-stream page (-1: none yet on this page): its menu is opened only to change it. */
    private int vodQuality = -1;

    @Override
    void applyQuality() {
        if (web == null) return;
        if (twitchVodPage) {
            int q = quality();
            if (q == vodQuality) return;
            int g = loadGeneration;
            web.evaluateJavascript(String.format(java.util.Locale.ROOT, TWITCH_QUALITY_JS, q), r -> {
                if (loadGeneration == g && "true".equals(r)) vodQuality = q;
            });
        } else js("", "r.quality&&r.quality(" + quality() + ");");
    }

    /** A past stream's page on Twitch, from a spot. */
    static String vodUrl(Video v, long ms) {
        long s = Math.max(0, ms / 1000);
        android.webkit.CookieManager.getInstance().setCookie("https://www.twitch.tv", "twilight.theme=1; path=/; domain=.twitch.tv");
        return "https://www.twitch.tv/videos/" + Http.enc(v.id.replaceFirst("^v", ""))
                + (s > 0 ? "?t=" + (s / 3600) + "h" + (s / 60 % 60) + "m" + (s % 60) + "s" : "");
    }

    private void load(long ms) {
        int generation = ++loadGeneration;
        main.removeCallbacks(switchDeadline);
        waitingForSwitch = false;
        embedUp = false;
        webLoaded = true;
        embedPolls = 0;
        seekRetries = 0;
        sentEmoteWords = null; // a fresh page has none
        vodQuality = -1; // a fresh page plays its own default
        if (twitchVodPage) {
            if (prepared) {
                WebView w = web;
                w.post(() -> {
                    if (web == w) TwitchReady.go(w, muted);
                });
                nudges = 15;
                main.removeCallbacks(poll);
                main.post(poll);
            } else web.loadUrl(vodUrl(video, ms));
            prepared = false;
            return;
        }
        if (sitePlayer()) {
            if (youTubePage) {
                // A live stream's page starts at live; the start seek then moves it (a start in its link
                // would put the page on another timeline from the one Rewind counts in).
                web.loadUrl(youTubePageUrl(video != null ? video.id : channel.liveVideoId, video != null && !video.live ? ms : 0));
                return;
            }
            web.loadUrl(video == null && channel.service == Service.VAUGHN ? VaughnProvider.SITE + "/" + Http.enc(VaughnProvider.clean(channel.login))
                    : OdyseeProvider.embedUrl(video != null ? video.id : channel.liveVideoId));
            return;
        }
        String html;
        int maxQ = quality();
        if (warm && video == null && channel.service == Service.TWITCH) {
            waitingForSwitch = true;
            main.postDelayed(switchDeadline, 10_000);
            String call = "r.channel(" + org.json.JSONObject.quote(J.first(channel.login, channel.name))
                    + "," + muted + "," + maxQ + ");";
            web.evaluateJavascript("(function(){var r=window.__rw;if(!r||!r.channel)return false;" + call + "return true;})()", ok -> {
                if (generation == loadGeneration && !"true".equals(ok)) retrySwitch();
            });
            return;
        }
        if (video == null) {
            html = channel.service == Service.TWITCH ? Embed.twitch(J.first(channel.login, channel.name), null, 0, muted, maxQ)
                    : Embed.youtube(channel.liveVideoId, 0, true, muted, maxQ);
        } else {
            html = video.service == Service.TWITCH ? Embed.twitch(video.channelLogin, video.id, ms, muted, maxQ)
                    : Embed.youtube(video.id, ms, video.live, muted, maxQ);
        }
        web.loadDataWithBaseURL(Embed.BASE, html, "text/html", "utf-8", null);
    }

    /** Live: fill in title, viewers etc. if the channel was opened from a short listing. */
    private void refreshChannel() {
        final Channel c = channel;
        io.execute(() -> {
            try {
                Provider provider = Provider.of(c.service);
                Channel fresh = provider instanceof TwitchProvider
                        ? ((TwitchProvider) provider).playbackChannel(c) : provider.channel(c.id);
                if (fresh.liveVideoId.isEmpty()) fresh.liveVideoId = c.liveVideoId;
                if (c.live && !fresh.live && !fresh.liveVideoId.isEmpty()) fresh.live = true;
                if (fresh.login.isEmpty()) fresh.login = c.login;
                Video rec = null;
                try {
                    rec = Provider.of(fresh.service).liveRecording(fresh);
                } catch (Exception ignored) {
                }
                final Video r = rec;
                main.post(() -> {
                    if (isFinishing()) return;
                    String oldYtId = channel == null ? "" : channel.liveVideoId;
                    String oldTwLogin = channel == null ? "" : channel.login;
                    channel = fresh;
                    if (r != null) liveRec = r;
                    boolean idResolved = fresh.service == Service.YOUTUBE || fresh.service == Service.ODYSEE
                            ? !fresh.liveVideoId.isEmpty() && (!webLoaded || !fresh.liveVideoId.equals(oldYtId))
                            : !fresh.login.isEmpty() && !fresh.login.matches("\\d+") && (!webLoaded || !fresh.login.equalsIgnoreCase(oldTwLogin));
                    if (idResolved && web != null) load(0);
                    store.recordWatched(fresh);
                    if (liveChat != null) {
                        liveChat.show(fresh, chatHere());
                        syncLiveBarMargin();
                    }
                    boolean shown = liveBar.getVisibility() == View.VISIBLE;
                    liveBar.show(fresh);
                    if (shown) liveBar.focusFirst();
                });
            } catch (Exception ignored) {
            }
        });
    }

    // ---------------- chat ----------------

    /** Its chat replay is wanted and runs here: shown in its own place, or (chats merged) in the merged chat. */
    private boolean replayRuns() {
        return ((chat != null && chat.available()) || (ytChat != null && ytChatOk) || (twitchVodPage && twitchChatFound)) && chatWanted(false) && chatHere();
    }

    /** Its chat replay shows in its own place (not merged into the chat for all streams). */
    private boolean chatOn() {
        return replayRuns() && !merging();
    }

    @android.annotation.SuppressLint("SetJavaScriptEnabled")
    private void setupYtChat() {
        ytChat = new WebView(new WebContext(a));
        ytChat.setBackgroundColor(0xFF0F0F0F);
        ytChat.getSettings().setJavaScriptEnabled(true);
        ytChat.getSettings().setDomStorageEnabled(true);
        ytChat.setWebViewClient(new WebViewClient());
        ytChat.setFocusable(false);
        ytChat.setVisibility(View.GONE);
        root.addView(ytChat, new FrameLayout.LayoutParams(Ui.dp(a, CHAT_W), ViewGroup.LayoutParams.MATCH_PARENT, Gravity.END));
        final WebView page = ytChat;
        final String id = video.id;
        io.execute(() -> {
            String url;
            try {
                url = YouTubeWeb.chatReplay(id);
            } catch (Exception e) {
                url = null;
            }
            final String u = url;
            if (u != null) main.post(() -> {
                if (ytChat != page) return;
                page.loadUrl(u);
                main.postDelayed(() -> lookForYtChat(20), 1000);
            });
        });
    }

    /** Shows the chat replay (and offers its options) once the page has one; videos that were never live have none. */
    private void lookForYtChat(int tries) {
        if (ytChat == null || ytChatOk || tries <= 0) return;
        ytChat.evaluateJavascript("(function(){return document.querySelector('yt-live-chat-item-list-renderer')?'1':'0';})()", r -> {
            if (ytChat == null) return;
            if (r != null && r.contains("1")) {
                ytChatOk = true;
                applyChatLayout();
                // Chat stats: the replay page's lines, read as they appear.
                if (chatStats != null) {
                    chatStats.reset(Service.YOUTUBE, true);
                    chatStats.active(true);
                    chatStats.past(video, null);
                }
                main.removeCallbacks(ytCount);
                main.post(ytCount);
            } else main.postDelayed(() -> lookForYtChat(tries - 1), 1000);
        });
    }

    /**
     * YouTube past streams with chats merged: the replay page's lines (read like live chat) go to the merged chat,
     * through a panel of its own that never shows.
     */
    private ChatPanel ytFeed;

    private boolean ytFeeding() {
        return ytChat != null && ytChatOk && merging() && chatWanted(false);
    }

    private void feedYtChat() {
        if (!ytFeeding()) {
            if (ytFeed != null) { // not merging (or its chat off): the hidden feed and its thread go
                ytFeed.mergeInto(null, null);
                ytFeed.release();
                root.removeView(ytFeed);
                ytFeed = null;
            }
            return;
        }
        if (ytFeed == null) {
            ytFeed = new ChatPanel(a, null, store);
            ytFeed.emotesFor(Service.YOUTUBE, video.channelId);
            ytFeed.setVisibility(View.GONE);
            root.addView(ytFeed, new FrameLayout.LayoutParams(Ui.dp(a, CHAT_W), ViewGroup.LayoutParams.MATCH_PARENT, Gravity.END));
            routeChat();
        }
        main.removeCallbacks(ytCount);
        main.post(ytCount);
    }

    /** Joining a replay page already playing: only its last few lines, as when joining live chat. */
    static final int YT_JOIN_LINES = 40;

    /**
     * The YouTube replay page's new lines, counted for Chat stats (every 2 s) and, with chats merged, shown in the
     * merged chat (every half second, so they come as they're said).
     */
    /** The merged chat has the page's latest lines (false: the next read takes only the last few, not all at once). */
    private volatile boolean ytJoined;
    private boolean ytWasFeeding;

    private final Runnable ytCount = new Runnable() {
        @Override
        public void run() {
            if (!resumed || ytChat == null || !ytChatOk || isFinishing()) return;
            final boolean feeding = ytFeeding() && ytFeed != null;
            if (feeding && !ytWasFeeding) ytJoined = false; // merging (or its chat) just turned on: join where it is
            ytWasFeeding = feeding;
            final ChatStats cs = chatStats != null && chatStats.on() ? chatStats : null;
            if (!feeding && cs == null) {
                main.postDelayed(this, 2000);
                return;
            }
            main.postDelayed(this, feeding ? 500 : 2000);
            final ChatPanel to = feeding ? ytFeed : null;
            ytChat.evaluateJavascript(LiveChat.YT_READ, r -> {
                if (isFinishing() || !resumed || r == null || r.equals("null")) return;
                io.execute(() -> {
                    try {
                        JSONObject o = new JSONObject(String.valueOf(new org.json.JSONTokener(r).nextValue()));
                        org.json.JSONArray arr = o.optJSONArray("o");
                        java.util.List<ChatSource.Message> lines = new java.util.ArrayList<>();
                        for (int i = 0; arr != null && i < arr.length(); i++) {
                            JSONObject m = arr.optJSONObject(i);
                            if (m == null) continue;
                            if (cs != null) cs.youTube(m);
                            if (to == null) continue;
                            ChatSource.Message line = LiveChat.youTubeMessage(m);
                            if (line != null) lines.add(line);
                        }
                        if (to == null || lines.isEmpty()) return;
                        if (!ytJoined && lines.size() > YT_JOIN_LINES) lines = new java.util.ArrayList<>(lines.subList(lines.size() - YT_JOIN_LINES, lines.size()));
                        ytJoined = true;
                        final java.util.List<ChatSource.Message> said = lines;
                        main.post(() -> to.push(said));
                    } catch (Exception ignored) {
                    }
                });
            });
        }
    };

    /** Fits YouTube's chat page to the panel: no cut-off lines, no menus a remote can't use, see-through over the video. */
    private void styleYtChat(boolean clear) {
        if (ytChat == null) return;
        ytChat.setBackgroundColor(clear ? 0x00000000 : 0xFF0F0F0F);
        String css = "[data-rw-hidden]{display:none!important}" + YT_PLAIN_CSS + "html,body,yt-live-chat-app,yt-live-chat-renderer{min-width:0!important;width:100%!important}"
                + "yt-live-chat-header-renderer,yt-live-chat-ticker-renderer,#ticker,#action-panel,#input-panel,#panel-pages,#reaction-control-panel-overlay{display:none!important}"
                + "yt-live-chat-text-message-renderer{padding:4px 10px!important}"
                + "#message,#author-name,yt-live-chat-text-message-renderer{overflow-wrap:anywhere!important}"
                + (store.chatBadges() ? "" : "#chat-badges,#chip-badges{display:none!important}")
                + (store.chatAvatars() ? "" : "#author-photo{display:none!important}[data-rw-plain] #card{padding-left:0!important}")
                + (clear ? "html,body,yt-live-chat-app,yt-live-chat-renderer,yt-live-chat-item-list-renderer,#chat-messages,#contents,#item-list,#item-scroller,#items"
                + ",yt-live-chat-text-message-renderer{background:transparent!important}"
                + "yt-live-chat-text-message-renderer,[data-rw-plain]{text-shadow:0 1px 3px #000!important}#message{color:#fff!important}" : "");
        ytChat.evaluateJavascript("(function(){var s=document.getElementById('__rw');if(!s){s=document.createElement('style');s.id='__rw';"
                + "document.documentElement.appendChild(s);}s.textContent=" + JSONObject.quote(css) + ";})()", null);
        filterYoutubeReplay();
    }

    /** Whether this past stream has chat to show. Twitch's player without chat can't tell, so there it's offered. */
    private boolean replayChatThere() {
        return (chat != null && chat.available()) || (ytChat != null && ytChatOk)
                || (video != null && video.service == Service.TWITCH && (!twitchVodPage || twitchHadChat));
    }

    private void syncLiveBarMargin() {
        if (liveBar == null) return;
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) liveBar.getLayoutParams();
        int[] bm = ChatLayout.barMargins(box, store, liveChat != null && liveChat.visible());
        lp.leftMargin = bm[0];
        lp.rightMargin = bm[1];
        liveBar.setLayoutParams(lp);
    }

    private void applyChatLayout() {
        if (twitchVodPage) {
            if (web != null) web.evaluateJavascript(twitchVodPollJs(), null);
            if (feed != null) {
                boolean on = feedMode() && chatOn();
                feed.setVisibility(on ? View.VISIBLE : View.GONE);
                boolean clear = ChatLayout.overVideo(store);
                feed.setClear(clear);
                ChatLayout.place(feed, web, on, clear, store);
            }
            if (overlay != null) {
                FrameLayout.LayoutParams olp = (FrameLayout.LayoutParams) overlay.getLayoutParams();
                int[] bm = ChatLayout.barMargins(box, store, chatOn());
                olp.leftMargin = bm[0];
                olp.rightMargin = bm[1];
                overlay.setLayoutParams(olp);
            }
            return;
        }
        if (ytChat != null) feedYtChat();
        View cv = chat != null ? chat : ytChat;
        if (cv == null) return;
        boolean on = chatOn();
        cv.setVisibility(on ? View.VISIBLE : View.GONE);
        boolean clear = ChatLayout.overVideo(store);
        if (chat != null) chat.setClear(clear);
        else styleYtChat(clear);
        ChatLayout.place(cv, web, on, clear, store);
        if (overlay != null) {
            FrameLayout.LayoutParams olp = (FrameLayout.LayoutParams) overlay.getLayoutParams();
            // The title and bar stay clear of the chat, also when the chat sits over the video.
            int[] bm = ChatLayout.barMargins(box, store, on);
            olp.leftMargin = bm[0];
            olp.rightMargin = bm[1];
            overlay.setLayoutParams(olp);
        }
    }

    // ---------------- overlay ----------------

    private void updateOverlay() {
        if (overlay == null) return;
        String state = ad ? "AD" : caughtUp() ? "CAUGHT UP WITH LIVE"
                : video.live && pendingSeekMs < 0 && !paused ? "LIVE · " + Ui.clock(liveEdgeMs() - posMs) + " behind"
                : ended ? "FINISHED"
                : pendingSeekMs >= 0 ? (pendingSeekMs > posMs ? "▶▶ " : "◀◀ ") + Ui.clock(Math.abs(pendingSeekMs - posMs))
                : paused && found && readyState > 0 ? (!userPaused && readyState < 3 ? "LOADING…" : "PAUSED") : ""; // after a seek the page waits for the video, not you
        long total = video.live ? Math.max(durMs, liveEdgeMs()) : durMs;
        overlay.update(posMs, pendingSeekMs, total, state,
                video.live ? I18n.f("%s so far", Ui.clock(liveEdgeMs())) : durMs > 0 ? Ui.clock(durMs) : "");
    }

    @Override
    void showOverlay() {
        if (liveBar != null) {
            boolean wasHidden = liveBar.getVisibility() != View.VISIBLE;
            liveBar.setVisibility(View.VISIBLE);
            if (wasHidden) liveBar.focusFirst();
            main.removeCallbacks(hideOverlay);
            main.postDelayed(hideOverlay, LIVE_OVERLAY_MS);
            return;
        }
        overlay.hint(seekHint());
        overlay.setVisibility(View.VISIBLE);
        updateOverlay();
        scheduleHide();
    }

    private void scheduleHide() {
        main.removeCallbacks(hideOverlay);
        main.postDelayed(hideOverlay, OVERLAY_MS);
    }

    private View bottomBar() {
        return liveBar != null ? liveBar : overlay;
    }

    // ---------------- polling & saving ----------------

    private void onPoll(String result) {
        if (isFinishing() || result == null || "null".equals(result)) return;
        JSONObject o;
        try {
            Object v = new JSONTokener(result).nextValue(); // a JSON string holding our JSON
            o = new JSONObject(String.valueOf(v));
        } catch (Exception e) {
            return;
        }
        if (o.optBoolean("noembed") && !youTubePage) {
            youTubePage = true;
            load(video != null ? (positionTrusted ? posMs : startMs) : 0);
            return;
        }
        double d = o.optDouble("d", 0);
        double t = o.optDouble("t", 0);
        // The same Twitch channel does not always emit ONLINE again. Give the paused
        // player the same playback gesture as a cold embed, without waiting five polls.
        if (waitingForSwitch && o.optBoolean("resume") && !userPaused && !livePaused) {
            if (++embedPolls == 1 || embedPolls == 5) tapCenter();
        }
        if (twitchStart != 0 && o.optBoolean("played")) {
            Diagnostics.twitchPlayed(SystemClock.uptimeMillis() - twitchStart, reusedPlayer, retriedPlayer);
            twitchStart = 0;
        }
        if (o.optBoolean("f")) embedUp = true;
        boolean isStream;
        if (video == null) isStream = o.optBoolean("f");
        // Twitch's full VOD page can play short pre-roll ads before the stream; only the stream itself counts.
        else if (twitchVodPage) isStream = o.optBoolean("f") && d > 0 && (video.durationMs <= 180_000 || d * 1000 >= 65_000);
        else isStream = o.optBoolean("f") && d > 0;
        if (twitchVodPage) {
            boolean chFound = o.optBoolean("ch", false);
            if (chFound) {
                if (!emotesRequested) {
                    emotesRequested = true;
                    final Video v = video;
                    io.execute(() -> {
                        java.util.Map<String, String> w = Emotes.words(Service.TWITCH, v.channelId);
                        java.util.Set<String> ch = Emotes.cheerNames(v.channelId);
                        main.post(() -> {
                            if (video != v) return;
                            twitchCheers = ch;
                            twitchEmoteWords = w;
                        });
                    });
                }
                if (twitchEmoteWords != null && twitchEmoteWords != sentEmoteWords) sendTwitchEmotes();
                else if (sentEmoteWords != null) web.evaluateJavascript("window.__rwFix&&window.__rwFix()", null);
            }
            // The page has a (blank) chat box even for streams without chat: it counts once a message has been in it.
            org.json.JSONArray lines = o.optJSONArray("ms");
            final long lineAt = pageLineAt();
            if (feed != null && feedMode() && lines != null && lines.length() > 0) {
                java.util.List<ChatSource.Message> got = new java.util.ArrayList<>();
                for (int i = 0; i < lines.length(); i++) {
                    JSONObject j = lines.optJSONObject(i);
                    if (j != null && !j.optString("u").isEmpty()) got.add(pageMessage(j, lineAt));
                }
                feed.push(got);
                chatStats.active(true);
            } else if (!feedMode()) {
                // The page shows its own chat replay: its lines are only counted, for Chat stats.
                if (lines != null && lines.length() > 0 && chatStats.on()) {
                    for (int i = 0; i < lines.length(); i++) {
                        JSONObject j = lines.optJSONObject(i);
                        if (j == null || j.optString("u").isEmpty()) continue;
                        ChatSource.Message m = pageMessage(j, lineAt);
                        chatStats.message(m.user, m.roles, m.at);
                        chatStats.emotes(m.parts);
                        Support.countPage(chatStats, m.user, m.text, m.parts, twitchCheers);
                    }
                    chatStats.active(true);
                }
            }
            boolean there = chFound && (twitchChatFound || o.optBoolean("cm"));
            if (there) twitchHadChat = true;
            if (there != twitchChatFound) {
                twitchChatFound = there;
                applyChatLayout();
            }
        }
        found = isStream;
        ad = o.optBoolean("ad") || (directPage() && o.optBoolean("f") && d > 0 && !isStream);
        readyState = isStream ? o.optInt("r") : 0;
        boolean wasEnded = ended;
        ended = isStream && o.optBoolean("e");
        if (ended && !wasEnded && video != null && !video.live && leads()) {
            if (SleepTimer.onVideoEnded(a)) return;
            if (store.autoNext()) Next.offer(this, video, store, io, main);
        }
        boolean wasPaused = paused;
        if (isStream) paused = o.optBoolean("p", true);
        stats.changed();
        if (health.shown()) {
            StreamHealth.State state = ended ? StreamHealth.State.ENDED
                    : !found || ad ? StreamHealth.State.LOADING
                    : userPaused || (paused && readyState >= 3) ? StreamHealth.State.PAUSED
                    : readyState < 3 ? StreamHealth.State.BUFFERING : StreamHealth.State.PLAYING;
            health.evenVolume = !EvenVolume.on ? null : EvenVolume.webSupported() ? EvenVolume.label(evenDb) : "—"; // off: no row
            health.web(state, found && !ad ? o.optJSONObject("health") : null, video == null);
        }
        JSONObject numbers = found && !ad ? o.optJSONObject("health") : null;
        if (numbers != null && numbers.has("skippedFrames") && !twitchVodPage) // that page is looked at only with Stream health
            noteDrops(numbers.optLong("skippedFrames", -1), !paused && readyState >= 2 && speed == 1f,
                    StreamHealth.height(numbers.optString("videoResolution", "")));
        if (isStream && found && !paused && !ad && readyState >= 2) {
            if (waitingForSwitch) {
                waitingForSwitch = false;
                main.removeCallbacks(switchDeadline);
            }
            everPlayed = true;
            noteProgress(Math.round(t * 1000));
        } else if (!expectPlaying() || (found && !isStream)) resetProgress(); // an ad break on Twitch's page isn't a stall
        if (nudges > 0) {
            nudges--;
            if (found && !userPaused && !ad) js(TWITCH_PLAY_JS + "(m,true);", "");
        }
        // An embed that hasn't started by itself (muted beside other streams, or waiting for a tap): nudge it.
        if (!waitingForSwitch && !directPage() && embedPolls < 35 && !userPaused) {
            embedPolls++;
            if (found && !paused && readyState >= 2) embedPolls = 35;
            else {
                boolean yt = service() == Service.YOUTUBE;
                if (found && paused) {
                    js("", "r.mute&&r.mute(" + muted + ");r.play();");
                    if (yt ? (embedPolls == 8 || embedPolls == 15) : (embedPolls == 2 || embedPolls == 4 || embedPolls == 7 || embedPolls == 11 || embedPolls == 16)) tapCenter();
                } else if (!yt && !found && (embedPolls == 5 || embedPolls == 9 || embedPolls == 14)) tapCenter();
            }
        }

        // YouTube's pages don't say when a stream started (to Rewind); its player, playing at live, is that far in.
        // (Its reported length can run ahead of live, so the live position is what seeking lines up with.)
        if (video == null && found && !ad && t > 60 && channel != null && channel.live && channel.service == Service.YOUTUBE
                && channel.liveStartedAt <= 0 && !o.optBoolean("p", true) && o.optInt("r") >= 3) {
            channel.liveStartedAt = System.currentTimeMillis() - (long) (t * 1000);
        }
        if (video != null && found && !ad && d > 0) {
            durMs = (long) (d * 1000);
            if (maps != null) maps.duration(durMs);
            long now = (long) (t * 1000);
            if (!startApplied && readyState >= 1) {
                startApplied = true;
                reloading = false;
                // A fresh copy of a live recording ends within a minute or so of live. If it falls well
                // short, the stream is over and this is now an ordinary past stream (except 24/7 YouTube DVR).
                boolean yt247 = video.service == Service.YOUTUBE && durMs > 11 * 3600_000L;
                if (video.live && !yt247 && video.startedAt > 0 && liveEdgeMs() - durMs > 5 * 60_000) video.live = false;
                if (directPage()) web.evaluateJavascript("(function(){var m=window.__ktv&&window.__ktv.main;if(m){m.muted=" + muted + ";if(m.volume<0.05)m.volume=1;" + TWITCH_PLAY_JS + "(m,true);}})()", null);
                if (speed != 1f) setSpeed(speed);
                if (twitchVodPage || quality() > 0) applyQuality();
                if (video.live && durMs > 0 && startMs > durMs - 10_000) {
                    startMs = Math.max(0, durMs - 10_000);
                }
                if (startMs > 0 && Math.abs(now - startMs) > 5000) {
                    seekTo(startMs);
                }
            }
            if (!positionTrusted && startApplied) {
                // Only once it plays there: a page still loading can move itself on (YouTube's own page jumps to live).
                if (startTrusted(now, startMs, readyState)) positionTrusted = true;
                else if (readyState >= 2 && startMs > 0 && seekRetries < 5) {
                    seekRetries++;
                    seekTo(startMs);
                } else if (seekRetries >= 5 && now >= Store.MIN_RESUME_MS) {
                    positionTrusted = true; // the spot didn't take: carry on (and save) from where it is
                    if (video.live) Ui.notice(a, I18n.t("This stream can't be rewound that far, so it plays from where it can."));
                }
            }
            if (pageTimeCounts(pendingSeekMs, jumpTo)) posMs = now;
            if (jumpTo >= 0) {
                long waited = SystemClock.uptimeMillis() - jumpAt;
                if ((Math.abs(now - jumpTo) < 5000 && (paused || !o.optBoolean("p", true)) && readyState >= 3) || waited > 20_000) jumpLanded();
                else if (jumpPillDue(waited)) {
                    if (jumpPill == null) jumpPill = new ProgressPill(a, root);
                    jumpPill.begin("jump", I18n.f("Jumping to %s…", Ui.clock(jumpTo)));
                }
            }
            if (positionTrusted && SystemClock.uptimeMillis() - lastSave > SAVE_EVERY_MS) save();
            if (chat != null && positionTrusted && (replayRuns() || statsCount())) chat.update(video.startedAt + posMs);
            if (ytChat != null && positionTrusted) ytChat.evaluateJavascript("window.postMessage({'yt-player-video-progress':" + (posMs / 1000.0)
                    + ",'yt-player-video-id':" + org.json.JSONObject.quote(video.id) + "},'*')", null);
            if (catchUp && video.live) checkCatchUp();
        }

        boolean playing = found && !paused && readyState >= 2;
        playingPolls = playing ? playingPolls + 1 : 0;

        if (found && readyState >= 2 && cover.getVisibility() == View.VISIBLE) {
            cover.setVisibility(View.GONE);
            showOverlay();
        }
        if (!waitingForSwitch && !playing && cover.getVisibility() == View.VISIBLE) passGate();
        if (video == null) {
            // The bar's timer leaves it up while paused; a slow autoplay starts later, so time it again from then.
            if (wasPaused && !paused && liveBar != null && liveBar.getVisibility() == View.VISIBLE) {
                main.removeCallbacks(hideOverlay);
                main.postDelayed(hideOverlay, LIVE_OVERLAY_MS);
            }
            if (found && !ad) {
                if (d > 0) durMs = (long) (d * 1000);
                if (t > 0) posMs = (long) (t * 1000);
                if (playing && livePlayStartMs == 0) livePlayStartMs = SystemClock.uptimeMillis();
                if (liveRec != null && livePlayStartMs > 0 && SystemClock.uptimeMillis() - lastSave > SAVE_EVERY_MS) saveLive();
            }
            return;
        }

        // A stream that is still live: the player holds the recording up to when it was opened.
        // At the end of that, load a newer copy and carry on, until caught up with live.
        if (video.live && found && startApplied && !reloading && !userPaused && pendingSeekMs < 0
                && posMs >= durMs - 3000 && (ended || paused || readyState < 3)) {
            if (liveEdgeMs() - posMs > CAUGHT_UP_MS) reloadAt(posMs);
            else if (!switchingToLive) {
                // Caught up: carry on with the live stream itself.
                switchingToLive = true;
                int request = ++switchRequest;
                save();
                Ui.notice(a, I18n.t("Caught up with live. Switching to the live stream…"));
                main.postDelayed(() -> {
                    if (request != switchRequest) return;
                    switchingToLive = false;
                    if (resumed && !userPaused && pendingSeekMs < 0 && video != null && video.live
                            && posMs >= durMs - 3000 && liveEdgeMs() - posMs <= CAUGHT_UP_MS) jumpToLive();
                }, 2500);
            }
        }
        if (ended && !wasEnded && !video.live) {
            save();
            showOverlay();
        }
        if (paused != wasPaused && cover.getVisibility() != View.VISIBLE) {
            if (paused) {
                overlay.setVisibility(View.VISIBLE);
                main.removeCallbacks(hideOverlay);
            } else {
                scheduleHide();
            }
        }
        if (overlay.getVisibility() == View.VISIBLE) updateOverlay();
    }

    private void save() {
        if (video == null) {
            saveLive();
            return;
        }
        if (!positionTrusted || durMs <= 0) return;
        lastSave = SystemClock.uptimeMillis();
        video.durationMs = durMs;
        store.save(video, ended && !video.live ? durMs : posMs, durMs);
    }

    /** Saves where you left off in a live stream so Continue watching resumes from that spot. */

    private void saveLive() {
        if (handedOff || !leads()) return;
        if (video != null || liveRec == null || livePlayStartMs == 0) return;
        if (SystemClock.uptimeMillis() - livePlayStartMs < 5_000) return;
        long dur, pos;
        if (liveRec.service == Service.YOUTUBE && posMs > 0 && durMs > 0) {
            pos = posMs;
            dur = Math.max(posMs, durMs);
        } else if (liveRec.startedAt > 0) {
            dur = Math.max(0, System.currentTimeMillis() - liveRec.startedAt);
            pos = livePaused && livePausedAt >= 0 ? livePausedAt : Math.max(0, dur - 15_000L - liveLagMs);
        } else {
            return;
        }
        if (dur <= 0 || pos < Store.MIN_RESUME_MS) return;
        lastSave = SystemClock.uptimeMillis();
        liveRec.durationMs = dur;
        if (channel != null) {
            if (!channel.liveTitle.isEmpty()) liveRec.title = channel.liveTitle;
            if (!channel.liveThumb.isEmpty() && liveRec.thumb.isEmpty()) liveRec.thumb = channel.liveThumb;
        }
        store.save(liveRec, pos, dur);
    }

    // ---------------- commands ----------------

    /** Twitch's lightweight embed has no speed control; Twitch's full VOD page (chat replay) does. */
    private boolean speedable() {
        return video != null && (video.service != Service.TWITCH || twitchVodPage);
    }

    private void setSpeed(float s) {
        speed = s;
        js("m.playbackRate=" + s + ";", "r.rate&&r.rate(" + s + ");");
    }

    private void js(String kickBody, String embedCall) {
        if (web == null) return;
        if (directPage()) web.evaluateJavascript("(function(){var m=window.__ktv&&window.__ktv.main;if(!m)return;" + kickBody + "})()", null);
        else web.evaluateJavascript("(function(){var r=window.__rw;if(!r)return;" + embedCall + "})()", null);
    }

    /** Turns YouTube's closed captions on or off right away, and remembers it (Settings → Watching). */
    private Sheet.Row captionsRow() {
        return new Sheet.Row("🔤  Closed captions", store.captions() ? "On" : "Off", () -> {
            store.setCaptions(!store.captions());
            js("", "if(r.cc)r.cc(" + store.captions() + ");");
        }, true);
    }

    private void play() {
        js("window.__rwPress=0;" + TWITCH_PLAY_JS + "(m,true);", "r.play();"); // your press always counts
    }

    private void pauseVideo() {
        js("m.pause();", "r.pause();");
    }

    /** Where a jump is going, while it loads (see JUMP_PILL_AFTER_MS). */
    private long jumpTo = -1, jumpAt;
    private ProgressPill jumpPill;

    /**
     * Where the next seek step counts from: the spot still being chosen, else a jump still loading (the page goes on
     * saying its old time until it lands, so steps pressed meanwhile were lost), else where it plays.
     */
    static long stepFrom(long pendingMs, long jumpToMs, long posMs) {
        return pendingMs >= 0 ? pendingMs : jumpToMs >= 0 ? jumpToMs : posMs;
    }

    /** Whether the page's own time is where it is: not while a spot is being chosen or a jump is still loading. */
    static boolean pageTimeCounts(long pendingMs, long jumpToMs) {
        return pendingMs < 0 && jumpToMs < 0;
    }

    private void jumpLanded() {
        jumpTo = -1;
        if (jumpPill != null) jumpPill.end("jump");
    }

    private void seekTo(long ms) {
        if (positionTrusted) { // a jump (not the start)
            jumpTo = ms;
            jumpAt = SystemClock.uptimeMillis();
        }
        cancelLiveSwitch();
        if (feed != null) feed.clearLines(); // the page starts its chat over from there
        if (ytFeed != null) { // YouTube's page too: lines from before the seek go, and it joins again where it is
            ytFeed.clearLines();
            ytJoined = false;
        }
        double s = ms / 1000.0;
        js("m.currentTime=" + s + ";" + (paused ? "" : TWITCH_PLAY_JS + "(m,true);"), "r.seek(" + s + ");");
    }

    private void jumpToLive() {
        if (isFinishing()) return;
        save();
        Channel c = Ui.channelOf(video);
        c.live = true;
        if (video.service == Service.YOUTUBE) c.liveVideoId = video.id; // the recording is the live video itself
        host.switchTo(this, c); // takes this stream's place
    }

    /** Live: options panel (Menu or hold OK). */
    private void liveOptions() {
        menuLive = true;
        if (channel == null) return;
        centerLongPressed = false;
        main.removeCallbacks(hideOverlay);
        Sheet.show(a, channel.name, all -> menuRows(all, rows -> {
            if (qualityAdjustable()) rows.add(qualityRow());
            if (channel.service == Service.YOUTUBE) rows.add(captionsRow());
            rows.add(audioOnlyRow(this::audioOnlyOn));
            if (!several() && channel.live && behindFromPause() > 8000) rows.add(new Sheet.Row("🔴  Jump to live", "The stream is still live: go to where it is now", this::playAtLive, false));
            if (channel.live && channel.service.liveRecordings()) rows.add(new Sheet.Row("⏮  Watch from the start", "The stream so far, saved as you go", this::watchFromStart, false));
            if (channel.live && channel.service.liveChat()) rows.add(chatMenu.row(true));
            boolean fol = store.isFollowed(channel);
            rows.add(new Sheet.Row(fol ? "★  Unfollow" : "☆  Follow", null, () -> {
                if (store.isFollowed(channel)) store.unfollow(channel);
                else store.follow(channel);
                liveBar.show(channel);
            }, true));
            if (channel.service.pastStreams()) rows.add(new Sheet.Row("🎞  Past streams", null, () -> ChannelActivity.open(a, channel), false));
            rows.add(phoneRow(null));
            rows.add(health.row(a, backTo(true, "📊")));
            if (!several()) rows.add(new Sheet.Row("🌙  Sleep timer", SleepTimer.label(), () -> Ui.choiceSheet(a, "Sleep timer", SleepTimer.choices(), SleepTimer.choiceIndex(), SleepTimer::set, backTo(true, "🌙")), false));
        }));
    }

    /** Moves a Twitch past stream from the plain player to its page, which has the chat replay. */
    private void openVodPage() {
        if (twitchVodPage || web == null) return;
        twitchVodPage = true;
        twitchChatFound = false;
        startMs = posMs;
        startApplied = false;
        positionTrusted = false;
        found = false;
        cover.setVisibility(View.VISIBLE);
        coverText.setText(I18n.t("Loading…"));
        openedAt = SystemClock.uptimeMillis();
        load(posMs);
    }

    private void watchFromStart() {
        // The recording takes over: stop saving this live position (it would overwrite where you are in
        // the recording, which is the same stream) and close, so Back returns to where you came from.
        Ui.watchFromStart(a, channel, store, io, main, () -> {
            handedOff = true;
            finish();
        });
    }

    /** How far the live stream has got, measured from when it started. */
    private long liveEdgeMs() {
        return video.startedAt > 0 ? System.currentTimeMillis() - video.startedAt : durMs;
    }

    private boolean caughtUp() {
        return video.live && ((liveEdgeMs() - posMs <= CAUGHT_UP_MS && posMs >= durMs - 3000)
                || (liveReachedAt > 0 && posMs >= liveReachedAt - 5000));
    }

    /** Catch-up is done this close to live. */
    private static final long CATCH_UP_DONE_MS = 10_000;
    /** Where catch-up reached live (stream ms), so the menu knows you're there; 0 = not yet. */
    private long liveReachedAt;
    /** A stretch of catch-up playing: when it began (uptime) and where (stream ms). */
    private long cuWall, cuPos;
    private final java.util.ArrayDeque<Long> cuStalls = new java.util.ArrayDeque<>();

    /**
     * Keeps the faster speed until you're really at live: within a few seconds of it, or once the player
     * can't move faster than real time any more (it has run out of stream ahead, which is where live is).
     */
    private void checkCatchUp() {
        long wall = SystemClock.uptimeMillis();
        if (reloading || pendingSeekMs >= 0 || !positionTrusted || (video.service != Service.YOUTUBE && posMs >= durMs - 3000)) {
            cuWall = 0; // a newer copy of the recording takes over at its end (and switches to live when close)
            return;
        }
        if (liveEdgeMs() - posMs < CATCH_UP_DONE_MS) {
            reachedLive();
            return;
        }
        if (paused) {
            cuWall = 0;
            return;
        }
        if (readyState < 3) { // waiting for more of the stream
            cuWall = 0;
            cuStalls.addLast(wall);
            while (!cuStalls.isEmpty() && wall - cuStalls.peekFirst() > 20_000) cuStalls.removeFirst();
            if (cuStalls.size() >= 6) reachedLive(); // keeps running dry: nothing more ahead
            return;
        }
        if (cuWall == 0) {
            cuWall = wall;
            cuPos = posMs;
        } else if (wall - cuWall >= 6000) {
            double rate = (posMs - cuPos) / (double) (wall - cuWall);
            if (rate < 1 + (speed - 1) / 3) reachedLive();
            cuWall = wall;
            cuPos = posMs;
        }
    }

    private void reachedLive() {
        catchUp = false;
        cuWall = 0;
        cuStalls.clear();
        setSpeed(1f);
        liveReachedAt = posMs;
        // Where live is, in the player's own terms (YouTube's pages don't give Rewind a start time).
        if (video.startedAt <= 0) video.startedAt = System.currentTimeMillis() - posMs;
        Ui.notice(a, I18n.t("Caught up with live"));
    }

    /** Reopens the player at a position, which also fetches the latest recording of a live stream. */
    private void reloadAt(long ms) {
        if (web == null) return;
        ms = Math.max(0, Math.min(ms, video.live ? liveEdgeMs() - 30_000 : durMs - 1000));
        if (positionTrusted) store.save(video, ms, Math.max(durMs, ms));
        reloading = true;
        startMs = ms;
        posMs = ms;
        startApplied = false;
        positionTrusted = false;
        pendingSeekMs = -1;
        userPaused = false;
        found = false;
        overlay.setVisibility(View.GONE);
        cover.setVisibility(View.VISIBLE);
        coverText.setText(I18n.f("Loading the stream at %s…", Ui.clock(ms)));
        openedAt = SystemClock.uptimeMillis();
        load(ms);
    }

    private void toggleLive() {
        if (livePaused) playLive();
        else pauseLive();
    }

    private void pauseLive() {
        if (livePaused || channel == null || !channel.live || !everPlayed || cover.getVisibility() == View.VISIBLE) {
            showOverlay();
            return;
        }
        long began = channel.liveStartedAt > 0 ? channel.liveStartedAt : liveRec != null ? liveRec.startedAt : 0;
        livePausedWall = System.currentTimeMillis();
        livePausedAt = began > 0 ? Math.max(0, livePausedWall - began - 15_000 - liveLagMs) : -1;
        livePaused = true;
        pauseVideo();
        paused = true;
        userPaused = true;
        saveLive();
        liveBar.setPaused(true);
        showOverlay();
        getReady();
    }

    /** Carries on from the pause. YouTube's player does so itself; Twitch's goes to live, so its recording takes over. */
    private void playLive() {
        if (!livePaused || carryingOn) return;
        long gone = System.currentTimeMillis() - livePausedWall;
        if (channel.service == Service.TWITCH && gone > TWITCH_KEEPS_MS && livePausedAt >= 0) {
            TwitchReady.handOver(this);
            carryOnFromPause(channel, liveRec, this::playAtLive);
            return;
        }
        liveLagMs = channel.service == Service.YOUTUBE ? behindFromPause() : 0;
        endPause();
        play();
    }

    private void endPause() {
        dropReady();
        livePaused = false;
        userPaused = false;
        paused = false;
        liveBar.setPaused(false);
        showOverlay();
        if (!liveGone) return;
        liveGone = false; // back to live: its player loads again
        web.setVisibility(View.VISIBLE);
        recover();
    }

    private void playAtLive() {
        liveLagMs = 0;
        endPause();
        Ui.notice(a, I18n.t("Back to live"));
        if (channel.service == Service.YOUTUBE) recover(); // a fresh player starts at live
        else play();
    }

    private void togglePlay() {
        if (video == null) {
            toggleLive();
            return;
        }
        if (ended && video != null) {
            seekTo(0);
            play();
            ended = false;
            return;
        }
        if (paused) play();
        else pauseVideo();
        paused = !paused;
        userPaused = paused;
        stats.changed();
        if (userPaused) cancelLiveSwitch();
        if (paused) {
            save();
            overlay.setVisibility(View.VISIBLE);
            main.removeCallbacks(hideOverlay);
            updateOverlay();
        } else {
            showOverlay();
        }
    }

    private void nudge(long deltaMs) {
        if (!found || durMs <= 0) return;
        long base = stepFrom(pendingSeekMs, jumpTo, posMs);
        long max = video.live ? Math.max(durMs - 1000, liveEdgeMs() - 30_000) : durMs - 1000;
        pendingSeekMs = Math.max(0, Math.min(max, base + deltaMs));
        overlay.setVisibility(View.VISIBLE);
        main.removeCallbacks(hideOverlay);
        updateOverlay();
        main.removeCallbacks(applySeek);
        main.postDelayed(applySeek, SEEK_APPLY_MS);
    }

    /** From a sub-menu: the options menu again, on the Bookmarks row. */
    private void backToOptions() {
        backTo(false, "📑").run();
    }

    /** The options menu last opened was the live one. */
    private boolean menuLive;

    @Override
    void reopenMenu(String rowStart) {
        backTo(menuLive, rowStart).run();
    }

    /** From a sub-menu: the live or past options menu again, on the row it came from. */
    private Runnable backTo(boolean live, String rowStart) {
        return () -> {
            if (live) liveOptions();
            else showOptions();
            Sheet s = Sheet.current(a);
            if (s != null) s.focusRow(rowStart);
        };
    }

    private void showOptions() {
        menuLive = false;
        centerLongPressed = false; // the release of this press goes to the panel
        main.removeCallbacks(hideOverlay);
        Sheet.show(a, video.title.isEmpty() ? "Past stream" : video.title, all -> menuRows(all, rows -> {
            if (speedable()) rows.add(new Sheet.Row("⏩  Speed", speed == 1f ? "Normal" : speedLabel(speed), () -> Ui.choiceSheet(a, "Speed", speedNames(), speedIndex(speed), i -> {
                catchUp = false;
                setSpeed(SPEEDS[i]);
            }, backTo(false, "⏩")), false));
            if (qualityAdjustable()) rows.add(qualityRow());
            if (video.service == Service.YOUTUBE) rows.add(captionsRow());
            rows.add(audioOnlyRow(this::audioOnlyOn));
            if (!several() && video.live) rows.add(new Sheet.Row("🔴  Jump to live", "The stream is still live: go to where it is now", this::jumpToLive, false));
            if (video.live && speedable() && !caughtUp()) rows.add(new Sheet.Row("🏃  Catch up to live", catchUp ? "On · " + speedLabel(store.catchUpSpeed()) + " until you reach live" : "Plays at " + speedLabel(store.catchUpSpeed()) + " until you reach live", () -> {
                catchUp = !catchUp;
                cuWall = 0;
                cuStalls.clear();
                liveReachedAt = 0;
                setSpeed(catchUp ? store.catchUpSpeed() : 1f);
            }, true));
            rows.add(new Sheet.Row("⏮  Start from the beginning", null, () -> {
                seekTo(0);
                posMs = 0;
                positionTrusted = true;
                save();
                play(); // starts playing, as on every player
            }, false));
            if (maps != null) maps.rows(rows);
            List<Long> bms = store.bookmarks(video);
            rows.add(new Sheet.Row(bms.isEmpty() ? "📑  Bookmarks" : "📑  Bookmarks (" + bms.size() + ")", "Manage bookmarks", () -> Ui.bookmarksSheet(a, video, store, () -> posMs, ms -> {
                seekTo(ms);
                posMs = ms;
                positionTrusted = true;
                updateOverlay();
            }, () -> overlay.setBookmarks(store.bookmarks(video)), this::backToOptions), false));
            if (replayChatThere()) rows.add(chatMenu.row(false));
            rows.add(new Sheet.Row("👤  " + video.channelName, "Open the channel", () -> ChannelActivity.open(a, Ui.channelOf(video)), false));
            rows.add(phoneRow(posMs));
            rows.add(health.row(a, backTo(false, "📊")));
            if (!several()) rows.add(new Sheet.Row("🌙  Sleep timer", SleepTimer.label(), () -> Ui.choiceSheet(a, "Sleep timer", SleepTimer.choices(), SleepTimer.choiceIndex(), SleepTimer::set, backTo(false, "🌙")), false));
            rows.add(new Sheet.Row("✓  Mark as watched and close", null, () -> {
                store.markWatched(video);
                positionTrusted = false; // keep the watched mark
                finish();
            }, false));
        })).onClose(this::scheduleHide);
    }

    // ---------------- a page that waits for a click ----------------

    /**
     * Twitch shows some channels behind a "Start watching" notice. On its own page the button is clicked by name;
     * the live player sits in Twitch's frame, out of reach of scripts, so it gets a tap where that button is.
     * Twice at most, a little apart; after that the loading screen says how to move on.
     */
    private void passGate() {
        long waited = waited(openedAt, SystemClock.uptimeMillis());
        if (waited < 0) return; // not begun yet: multi-view starts its web players a little apart
        if (gateTapAt < openedAt) gateTaps = 0; // loaded again since
        if (twitchVodPage) {
            web.evaluateJavascript(GATE_JS, null);
        } else if (!ad && readyState < 2 && waited > GATE_TAP_AFTER_MS && gateTaps < 2 && SystemClock.uptimeMillis() - gateTapAt > 6000
                && (video != null ? video.service : channel.service) == Service.TWITCH) {
            gateTaps++;
            gateTapAt = SystemClock.uptimeMillis();
            tap(web.getWidth() / 2f, web.getHeight() * (gateTaps == 1 ? 0.62f : 0.5f));
        }
        if (waited > helpAfterMs(several()) && coverText != null) {
            // the site's own reason where it gave one (YouTube: "This live stream recording is not available")
            String why = video != null && video.unplayable != null && !video.unplayable.isEmpty() ? video.service.label + ": " + video.unplayable : "";
            coverText.setText(why.isEmpty() ? I18n.t("This stream isn't starting · Hold OK for options") : why + "  ·  " + I18n.t("Hold OK for options"));
        }
    }

    /**
     * When the loading screen says how to move on. Streams started together share the TV (a Fire Stick takes 30 to 50 s
     * to start four Twitch players), so in multi-view each gets longer before it's called stuck.
     */
    static long helpAfterMs(boolean several) {
        return several ? 2 * PAGE_HELP_AFTER_MS : PAGE_HELP_AFTER_MS;
    }

    /** How long it has been loading, from when it began; -1 before it has begun (nothing to wait for yet). */
    static long waited(long openedAt, long now) {
        return openedAt <= 0 ? -1 : now - openedAt;
    }

    private void tap(float x, float y) {
        long t = SystemClock.uptimeMillis();
        for (int action : new int[]{android.view.MotionEvent.ACTION_DOWN, android.view.MotionEvent.ACTION_UP}) {
            android.view.MotionEvent e = android.view.MotionEvent.obtain(t, action == android.view.MotionEvent.ACTION_DOWN ? t : t + 60, action, x, y, 0);
            e.setSource(android.view.InputDevice.SOURCE_TOUCHSCREEN);
            web.dispatchTouchEvent(e);
            e.recycle();
        }
    }

    // ---------------- keys ----------------

    private void audioOnlyOn() {
        dimOverlay.setVisibility(View.VISIBLE);
        setAudioOnly(true);
    }

    @Override
    boolean key(KeyEvent e) {
        if (dimOverlay != null && dimOverlay.getVisibility() == View.VISIBLE) {
            if (e.getAction() == KeyEvent.ACTION_DOWN) {
                dimOverlay.setVisibility(View.GONE);
                setAudioOnly(false);
                eatDimUp = true;
            }
            return true;
        }
        if (eatDimUp) {
            if (e.getAction() == KeyEvent.ACTION_UP) eatDimUp = false;
            return true;
        }
        // ◀ on a live stream rewinds through it (while the channel bar is up, ◀ moves between its buttons).
        if (video == null && scrub != null && (scrub.active() || liveBar.getVisibility() != View.VISIBLE || !liveBar.hasButtons()) && scrub.key(e, channel)) return true;
        if (video == null) return liveKey(e);
        int k = e.getKeyCode();
        boolean down = e.getAction() == KeyEvent.ACTION_DOWN;
        switch (k) {
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
                if (down) {
                    if (e.getRepeatCount() > 0 && !centerLongPressed) {
                        centerLongPressed = true;
                        showOptions();
                    }
                } else {
                    if (!centerLongPressed) {
                        if (cover.getVisibility() == View.VISIBLE) return true;
                        togglePlay();
                    }
                    centerLongPressed = false;
                }
                return true;
            case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE:
            case KeyEvent.KEYCODE_MEDIA_PLAY:
            case KeyEvent.KEYCODE_MEDIA_PAUSE:
                if (down && e.getRepeatCount() == 0) {
                    if (k == KeyEvent.KEYCODE_MEDIA_PLAY && !paused) return true;
                    if (k == KeyEvent.KEYCODE_MEDIA_PAUSE && paused) return true;
                    togglePlay();
                }
                return true;
            case KeyEvent.KEYCODE_DPAD_LEFT:
            case KeyEvent.KEYCODE_DPAD_RIGHT: {
                if (down) {
                    int rc = e.getRepeatCount();
                    long baseStep = store.seekStepSec() * 1000L;
                    long step = rc < 6 ? baseStep : rc < 20 ? Math.max(30_000, baseStep * 2) : 120_000;
                    nudge(k == KeyEvent.KEYCODE_DPAD_LEFT ? -step : step);
                }
                return true;
            }
            case KeyEvent.KEYCODE_MEDIA_REWIND:
            case KeyEvent.KEYCODE_MEDIA_FAST_FORWARD:
                if (down) nudge(k == KeyEvent.KEYCODE_MEDIA_REWIND ? -60_000 : 60_000);
                return true;
            case KeyEvent.KEYCODE_DPAD_UP:
            case KeyEvent.KEYCODE_DPAD_DOWN:
                if (down) showOverlay();
                return true;
            case KeyEvent.KEYCODE_MENU:
                if (down && e.getRepeatCount() == 0) showOptions();
                return true;
            case KeyEvent.KEYCODE_BACK:
                if (down && e.getRepeatCount() == 0) {
                    if (pendingSeekMs >= 0) {
                        main.removeCallbacks(applySeek);
                        pendingSeekMs = -1;
                        updateOverlay();
                        scheduleHide();
                    } else if (overlay.getVisibility() == View.VISIBLE && !paused) {
                        overlay.setVisibility(View.GONE);
                    } else {
                        host.back(this);
                    }
                }
                return true;
        }
        return false;
    }

    /** Live (Twitch, YouTube): keys show the channel bar; hold OK or Menu opens options; Back hides the bar, then leaves. */
    private boolean liveKey(KeyEvent e) {
        int k = e.getKeyCode();
        boolean down = e.getAction() == KeyEvent.ACTION_DOWN;
        boolean visible = liveBar.getVisibility() == View.VISIBLE;
        if (k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER) {
            if (down) {
                if (e.getRepeatCount() > 0 && !centerLongPressed) {
                    centerLongPressed = true;
                    liveOptions();
                    return true;
                }
                if (!visible || !liveBar.hasButtons()) return true;
            } else {
                if (centerLongPressed) {
                    centerLongPressed = false;
                    return true;
                }
                if (channel != null && channel.live) {
                    toggleLive();
                    return true;
                }
                if (!visible) {
                    showOverlay();
                    return true;
                }
            }
            if (visible) showOverlay();
            return false;
        }
        if (!down) return false;
        if (k == KeyEvent.KEYCODE_BACK && visible) {
            main.removeCallbacks(hideOverlay);
            liveBar.setVisibility(View.GONE);
            return true;
        }
        if (k == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE || k == KeyEvent.KEYCODE_MEDIA_PLAY || k == KeyEvent.KEYCODE_MEDIA_PAUSE) {
            if (e.getRepeatCount() == 0) {
                if (k == KeyEvent.KEYCODE_MEDIA_PLAY && !livePaused) return true;
                if (k == KeyEvent.KEYCODE_MEDIA_PAUSE && livePaused) return true;
                toggleLive();
            }
            return true;
        }
        if (k == KeyEvent.KEYCODE_MENU) {
            if (e.getRepeatCount() > 0) return true;
            liveOptions();
            return true;
        }
        if (k == KeyEvent.KEYCODE_CHANNEL_UP || k == KeyEvent.KEYCODE_CHANNEL_DOWN) {
            if (e.getRepeatCount() == 0) MultiView.zap(a, channel, k == KeyEvent.KEYCODE_CHANNEL_UP ? 1 : -1, store, main);
            return true;
        }
        if (!visible && (k == KeyEvent.KEYCODE_DPAD_UP || k == KeyEvent.KEYCODE_DPAD_DOWN
                || k == KeyEvent.KEYCODE_DPAD_LEFT || k == KeyEvent.KEYCODE_DPAD_RIGHT)) {
            showOverlay();
            return true;
        }
        if (visible) showOverlay(); // keep it up while moving between buttons
        return false;
    }


    private void jumpNow(long ms) {
        if (video != null && video.live && ms > durMs - 5000) {
            reloadAt(ms);
            return;
        }
        seekTo(ms);
        posMs = ms;
        positionTrusted = true;
        save();
        showOverlay();
    }

    @Override
    long playedMs() {
        return posMs;
    }

    // ---------------- lifecycle ----------------

    @Override
    void pause() {
        health.suspend();
        if (!resumed) return;
        resumed = false;
        cancelLiveSwitch();
        stats.stop();
        if (web == null) return;
        if (pendingSeekMs >= 0) {
            main.removeCallbacks(applySeek);
            if (video != null && video.live && pendingSeekMs > durMs - 5000) {
                if (positionTrusted) store.save(video, pendingSeekMs, Math.max(durMs, pendingSeekMs));
                pendingSeekMs = -1;
            } else {
                applySeek.run();
            }
        }
        save();
        playOnResume = video != null && !paused && !userPaused && !ended;
        pausedAt = SystemClock.uptimeMillis();
        pauseVideo();
        paused = true;
        main.removeCallbacks(poll);
        main.removeCallbacks(switchDeadline);
        main.removeCallbacks(ytCount);
        dropReady();
        web.onPause();
        if (ytChat != null) ytChat.onPause();
        if (liveChat != null) liveChat.pause(true);
    }

    @Override
    void resume() {
        if (resumed) return;
        resumed = true;
        stats.start();
        reportNow();
        if (web == null) return;
        web.onResume();
        if (waitingForSwitch) main.postDelayed(switchDeadline, 10_000);
        if (ytChat != null) {
            ytChat.onResume();
            main.removeCallbacks(ytCount);
            if (ytChatOk) main.post(ytCount);
        }
        if (liveChat != null) liveChat.pause(false);
        main.removeCallbacks(poll);
        main.postDelayed(poll, POLL_MS);
        if (video == null) {
            if (livePaused) {
                showOverlay(); // still paused, where you left it
                getReady();
                return;
            }
            play();
            paused = false;
        } else if (startApplied) {
            if (playOnResume && SystemClock.uptimeMillis() - pausedAt < RESUME_WITHIN_MS) {
                play(); // it was playing when the screen went away (a QR code, the phone page): it carries on
                paused = false;
            } else {
                overlay.setVisibility(View.VISIBLE);
                updateOverlay();
            }
            playOnResume = false;
        }
    }

    private boolean playOnResume;
    private long pausedAt;
    private static final long RESUME_WITHIN_MS = 30 * 60_000L;

    @Override
    java.util.List<ChatLines> chatPanels() {
        java.util.List<ChatLines> out = new java.util.ArrayList<>(2);
        if (liveChat != null && liveChat.panel() != null) out.add(liveChat.panel());
        if (chat != null) out.add(chat);
        if (feed != null) out.add(feed);
        if (ytFeed != null) out.add(ytFeed);
        return out;
    }

    @Override
    void release() {
        if (released) return;
        leaveMergedChat();
        pause();
        released = true;
        endWaits();
        dropReady();
        if (maps != null) maps.release();
        if (scrub != null) scrub.release();
        main.removeCallbacksAndMessages(null);
        io.shutdownNow();
        if (images != null) images.shutdown();
        main.removeCallbacks(ytCount);
        chatStats.stop();
        health.release();
        if (chat != null) chat.release();
        if (feed != null) feed.release();
        if (ytFeed != null) ytFeed.release();
        if (ytChat != null) {
            if (ytChat.getParent() instanceof ViewGroup) ((ViewGroup) ytChat.getParent()).removeView(ytChat);
            ytChat.loadUrl("about:blank");
            ytChat.destroy();
            ytChat = null;
        }
        if (liveChat != null) liveChat.release();
        if (web != null) {
            boolean kept = video == null && !liveGone && !twitchVodPage && channel != null && channel.service == Service.TWITCH && embedUp && everPlayed && !waitingForSwitch && !ended
                    && TwitchWarm.keep(web, store.lowMemory());
            if (!kept) {
                if (web.getParent() instanceof ViewGroup) ((ViewGroup) web.getParent()).removeView(web);
                web.loadUrl("about:blank");
                web.destroy();
            }
            web = null;
        }
        box.removeView(root);
    }
}
