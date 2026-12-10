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
        long s = startMs / 1000;
        StringBuilder o = new StringBuilder("{width:'100%',height:'100%',parent:['localhost'],autoplay:true,muted:" + muted);
        if (video != null) {
            o.append(",video:").append(JSONObject.quote("v" + video.replaceFirst("^v", "")));
            o.append(",time:'").append(s / 3600).append('h').append(s / 60 % 60).append('m').append(s % 60).append("s'");
        } else {
            o.append(",channel:").append(JSONObject.quote(channelLogin));
        }
        o.append('}');
        return HEAD + "<script src=\"https://player.twitch.tv/js/embed/v1.js\"></script><script>"
                + "var P=null,ready=false,ended=false,M=" + muted + ",Q=0;"
                + "function setQ(){try{if(!Q){P.setQuality('auto');return;}var qs=P.getQualities()||[],best=null,bh=0;"
                + "for(var i=0;i<qs.length;i++){var g=qs[i].group||qs[i].name||'',m=/(\\d+)p/.exec(g);if(!m)continue;var h=+m[1];"
                + "if(h<=Q&&h>bh){bh=h;best=qs[i].group||qs[i].name;}}if(best)P.setQuality(best);}catch(e){}}"
                + "function start(){P=new Twitch.Player('p'," + o + ");"
                + "P.addEventListener(Twitch.Player.READY,function(){ready=true;try{P.setMuted(M);if(!M)P.setVolume(1);P.play();}catch(e){}});"
                + "P.addEventListener(Twitch.Player.ENDED,function(){ended=true;});"
                + "P.addEventListener(Twitch.Player.PLAYING,function(){ended=false;if(Q)setTimeout(setQ,1500);});}"
                + "window.__rw={state:function(){if(!ready)return{f:false};var d=P.getDuration()||0;"
                + "return{f:true,t:P.getCurrentTime()||0,d:isFinite(d)?d:0,p:P.isPaused(),e:ended||(P.getEnded&&P.getEnded()),ad:false,r:4};},"
                + "seek:function(s){P.seek(s);},play:function(){P.play();},pause:function(){P.pause();},"
                + "mute:function(b){M=b;if(ready){P.setMuted(b);if(!b)P.setVolume(1);}},"
                + "quality:function(h){Q=h;if(ready)setQ();}};"
                + "if(window.Twitch)start();else window.addEventListener('load',start);"
                + "</script></body></html>";
    }

    /** A YouTube video (also a live one) from startMs. */
    static String youtube(String videoId, long startMs, boolean live, boolean muted) {
        String vars = "{autoplay:1,controls:0,rel:0,playsinline:1,iv_load_policy:3,disablekb:1,fs:0,modestbranding:1,origin:'https://localhost'"
                + (startMs > 0 ? ",start:" + (startMs / 1000) : "") + "}";
        return HEAD + "<script>"
                + "var P=null,ready=false,M=" + muted + ";"
                + "function snd(){if(M)P.mute();else{P.unMute();P.setVolume(100);}}"
                + "function onYouTubeIframeAPIReady(){P=new YT.Player('p',{width:'100%',height:'100%',videoId:" + JSONObject.quote(videoId)
                + ",playerVars:" + vars + ",events:{onReady:function(){ready=true;snd();P.playVideo();}}});}"
                + "window.__rw={state:function(){if(!ready||!P.getPlayerState)return{f:false};var s=P.getPlayerState();"
                + "return{f:true,t:P.getCurrentTime()||0,d:P.getDuration()||0,p:s!==1&&s!==3,e:s===0,ad:false,r:s===1?4:(s===3?2:(s===-1||s===5?1:3))};},"
                + "seek:function(s){P.seekTo(s,true);},play:function(){P.playVideo();},pause:function(){P.pauseVideo();},"
                + "mute:function(b){M=b;if(ready)snd();},"
                + "rate:function(x){if(ready&&P.setPlaybackRate)P.setPlaybackRate(x);},"
                + "quality:function(h){if(ready&&P.setPlaybackQuality)P.setPlaybackQuality(h>=1080?'hd1080':h>=720?'hd720':h>=540?'large':h>=360?'medium':h?'small':'default');}};"
                + "</script><script src=\"https://www.youtube.com/iframe_api\"></script></body></html>";
    }
}
