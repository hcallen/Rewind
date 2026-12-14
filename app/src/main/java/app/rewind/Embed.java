package app.rewind;

import org.json.JSONObject;

/**
 * Small pages that hold Twitch's and YouTube's official embedded players, served from
 * https://localhost/. Each defines window.__rw with state(), seek(s), play(), pause().
 */
final class Embed {
    static final String BASE = "https://localhost/";

    private static final String HEAD = "<!DOCTYPE html><html><head><meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">"
            + "<style>html,body{margin:0;height:100%;background:#000;overflow:hidden}#p,#p iframe{position:fixed;left:0;top:0;width:100vw;height:100vh;border:0}</style>"
            + "</head><body><div id=\"p\"></div>";

    /** A Twitch video (id digits) from startMs, or a channel live when video is null. */
    static String twitch(String channelLogin, String video, long startMs, boolean muted) {
        return twitch(channelLogin, video, startMs, muted, 0);
    }

    static String twitch(String channelLogin, String video, long startMs, boolean muted, int maxQuality) {
        long s = startMs / 1000;
        StringBuilder o = new StringBuilder("{width:'100%',height:'100%',parent:['localhost'],autoplay:true,controls:false,muted:" + muted);
        if (video != null) {
            o.append(",video:").append(JSONObject.quote("v" + video.replaceFirst("^v", "")));
            o.append(",time:'").append(s / 3600).append('h').append(s / 60 % 60).append('m').append(s % 60).append("s'");
        } else {
            o.append(",channel:").append(JSONObject.quote(channelLogin));
        }
        o.append('}');
        return HEAD + "<script src=\"https://player.twitch.tv/js/embed/v1.js\"></script><script>"
                + "var P=null,ready=false,ended=false,switching=false,reopening=false,played=false,target=" + JSONObject.quote(channelLogin) + ",M=" + muted + ",Q=" + Math.max(0, maxQuality) + ",wantPlay=true,t0=Date.now();"
                + "function applyMute(){try{if(!P)return;P.setMuted(M);P.setVolume(M?0:1);}catch(e){}}"
                // Source is usually group "chunked", with the resolution only in its display name.
                + "var lastPick='',pickAt=0;"
                + "function setQ(){try{if(!P||!ready||switching)return;"
                + "var qs=P.getQualities()||[],best='',bh=0,low='',lh=Infinity,source='';"
                + "qs.forEach(function(q){var g=q.group||q.name||'';if(!g||/^(auto|audio_only)$/i.test(g))return;"
                + "if(g==='chunked')source=g;var m=/(\\d{2,4})p/i.exec(g+' '+(q.name||''));if(!m)return;var h=+m[1];"
                + "if(h<lh){lh=h;low=g;}if((!Q||h<=Q)&&h>bh){bh=h;best=g;}});"
                + "var pick=(!Q&&source)||best||low||source;if(!pick||P.getQuality()===pick)return;"
                + "var now=Date.now();if(lastPick===pick&&now-pickAt<5000)return;"
                + "lastPick=pick;pickAt=now;P.setQuality(pick);}catch(e){}}"
                + "function start(){P=new Twitch.Player('p'," + o + ");"
                + "P.addEventListener(Twitch.Player.READY,function(){if(switching)return;ready=true;applyMute();setQ();if(wantPlay)try{P.play();}catch(e){}});"
                + "P.addEventListener(Twitch.Player.ONLINE,function(){applyMute();setQ();if(wantPlay)try{P.play();}catch(e){}});"
                + "P.addEventListener(Twitch.Player.ENDED,function(){ended=true;});"
                + "P.addEventListener(Twitch.Player.PLAYING,function(){if(switching&&P.getChannel){var ch=P.getChannel();if(typeof ch==='string'&&ch&&ch.toLowerCase()!==target.toLowerCase())return;}"
                + "switching=false;ready=true;ended=false;if(!wantPlay){P.pause();return;}played=true;applyMute();setTimeout(applyMute,600);setQ();setTimeout(setQ,1200);});"
                + "setInterval(function(){try{if(!ready)return;"
                + "if(M&&(!P.getMuted()||P.getVolume()>0))applyMute();"
                + "setQ();"
                + "if(wantPlay&&!ended&&P.isPaused()&&Date.now()-t0<45000){applyMute();P.play();}}catch(e){}},1800);}"
                + "window.__rw={state:function(health){"
                // play() can be ignored while a retained WebView is being reattached.
                + "if(!ready)return{f:false,resume:reopening&&wantPlay&&switching};var d=P.getDuration()||0;"
                + "var h=null;if(health)try{h=P.getPlaybackStats();}catch(e){}"
                + "return{health:h,f:true,played:played,t:P.getCurrentTime()||0,d:isFinite(d)?d:0,p:P.isPaused(),e:ended||(P.getEnded&&P.getEnded()),ad:false,r:4};},"
                + "seek:function(s){if(ready)P.seek(s);},play:function(){wantPlay=true;if(ready||switching){applyMute();P.play();}},pause:function(){wantPlay=false;if(ready||switching)P.pause();},"
                + "mute:function(b){M=b;if(ready)applyMute();},"
                // Another channel in this player (it was kept from the last stream): "not ready" until it plays.
                + "channel:function(c,b,h){M=b;Q=h;lastPick='';reopening=target===c&&!ended;target=c;played=false;switching=true;ready=false;ended=false;wantPlay=true;t0=Date.now();"
                + "if(reopening){applyMute();P.play();}else P.setChannel(c);},"
                + "quality:function(h){lastPick='';Q=h;if(ready)setQ();}};"
                + "if(window.Twitch)start();else window.addEventListener('load',start);"
                + "</script></body></html>";
    }

    /** A YouTube video (also a live one) from startMs. */
    /** The Closed captions setting (Settings → Watching). */
    private static boolean captionsOn() {
        try {
            return Provider.app.getSharedPreferences("settings", android.content.Context.MODE_PRIVATE).getBoolean("captions", false);
        } catch (Exception e) {
            return false;
        }
    }

    static String youtube(String videoId, long startMs, boolean live, boolean muted) {
        return youtube(videoId, startMs, live, muted, 0);
    }

    static String youtube(String videoId, long startMs, boolean live, boolean muted, int maxQuality) {
        boolean cc = captionsOn();
        String vars = "{autoplay:1,controls:0,rel:0,playsinline:1,iv_load_policy:3,cc_load_policy:" + (cc ? "1,cc_lang_pref:"
                + JSONObject.quote(java.util.Locale.getDefault().getLanguage()) : "0") + ",disablekb:1,fs:0,modestbranding:1,origin:'https://localhost'"
                + (startMs > 0 ? ",start:" + (startMs / 1000) : "") + "}";
        return HEAD + "<script>"
                + "var P=null,ready=false,CC=" + cc + ",M=" + muted + ",Q=" + Math.max(0, maxQuality) + ";"
                + "function snd(){try{if(M){P.mute();P.setVolume(0);}else{P.unMute();P.setVolume(100);}}catch(e){}}"
                // Captions follow the setting: YouTube would otherwise turn them on from the video's or the TV's own settings.
                + "function nocc(){try{if(CC){P.loadModule('captions');}else{P.unloadModule('captions');P.unloadModule('cc');}}catch(e){}}"
                + "function setQ(h){if(ready&&P.setPlaybackQuality)P.setPlaybackQuality(h>=1080?'hd1080':h>=720?'hd720':h>=480?'large':h>=360?'medium':h?'small':'default');}"
                + "function onYouTubeIframeAPIReady(){P=new YT.Player('p',{width:'100%',height:'100%',videoId:" + JSONObject.quote(videoId)
                + ",playerVars:" + vars + ",events:{onReady:function(){ready=true;snd();nocc();if(Q)setQ(Q);P.playVideo();},"
                + "onStateChange:function(e){if(e.data===1||e.data===3)snd();if(e.data===1)nocc();}}});"
                + "setInterval(function(){try{if(ready&&M&&P.isMuted&&!P.isMuted())snd();}catch(e){}},1000);}"
                + "window.__rw={state:function(health){if(!ready||!P.getPlayerState)return{f:false};var s=P.getPlayerState();"
                + "var h=null;if(health)try{h={speed:P.getPlaybackRate()};}catch(e){}"
                + "return{health:h,f:true,t:P.getCurrentTime()||0,d:P.getDuration()||0,p:s!==1&&s!==3,e:s===0,ad:false,r:s===1?4:(s===3?2:(s===-1||s===5?1:3))};},"
                + "seek:function(s){if(ready)P.seekTo(s,true);},play:function(){if(ready){snd();P.playVideo();}},pause:function(){if(ready)P.pauseVideo();},"
                + "mute:function(b){M=b;if(ready)snd();},"
                + "rate:function(x){if(ready&&P.setPlaybackRate)P.setPlaybackRate(x);},"
                + "quality:function(h){Q=h;setQ(h);},cc:function(b){CC=b;if(ready)nocc();}};"
                + "</script><script src=\"https://www.youtube.com/iframe_api\"></script></body></html>";
    }
}
