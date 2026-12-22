package com.nuvio.app.features.shorts

/**
 * What a page gets instead of an ad, so it carries on as if the ad had been there. The ideas are uBlock Origin's and
 * Brave's (stand-in files, a pretend pop-up window); the code is our own.
 */
object ShortsStandIns {
    data class Answer(val mime: String, val text: String)

    /** For a blocked address. [accept] is the request's Accept header. */
    fun answerFor(url: String, accept: String?): Answer {
        val address = url.substringBefore('#').lowercase()
        val path = address.substringBefore('?')
        val host = ShortsRules.hostOf(url).orEmpty()
        val wants = accept.orEmpty().lowercase()
        return when {
            host == "imasdk.googleapis.com" && path.endsWith(".js") -> Answer(JS, if ("/ima3" in path) AD_PLAYER else "")
            path.endsWith("/gpt.js") || path.endsWith("/pubads_impl.js") -> Answer(JS, AD_SLOTS)
            path.endsWith("/adsbygoogle.js") -> Answer(JS, "window.adsbygoogle={loaded:true,push:function(){}};")
            // an ad list for a video player: "no ads today"
            Regex("[/._=&?-](vast|vmap|vpaid)|[?&]output=xml").containsMatchIn(address) && !path.endsWith(".js") -> Answer("application/xml", "<?xml version=\"1.0\"?><VAST version=\"3.0\"></VAST>")
            path.endsWith(".js") || path.endsWith(".mjs") -> Answer(JS, "")
            path.endsWith(".css") || wants.startsWith("text/css") -> Answer("text/css", "")
            wants.startsWith("image/") || Regex("\\.(gif|png|jpe?g|webp|svg)$").containsMatchIn(path) -> Answer("image/svg+xml", "<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"1\" height=\"1\"/>")
            "text/html" in wants -> Answer("text/html", "<!doctype html><title></title>")
            "json" in wants || path.endsWith(".json") -> Answer("application/json", "{}")
            else -> Answer(JS, "")
        }
    }

    private const val JS = "application/javascript"

    /**
     * Runs in every part of a page before its own code. A pop-up to another site "opens" (nothing does): the page gets a
     * pretend window, so it doesn't wait or complain. Says [token] with the address, for the shield.
     */
    fun popups(token: String): String = POPUPS.replace("@TOKEN@", token.filter { it.isLetterOrDigit() })

    private const val POPUPS = """(function(){
var KEY=Symbol.for('mugi.popups');if(window[KEY])return;window[KEY]=1;
var say=console.log.bind(console),real=window.open;if(!real)return;
function base(h){return h.split('.').slice(-2).join('.')}
function pretend(){var gone=false;setTimeout(function(){gone=true},2500);
 var none=function(){},place={href:'about:blank',assign:none,replace:none,reload:none,toString:function(){return 'about:blank'}};
 var paper={write:none,writeln:none,open:none,close:none,body:null,title:'',location:place,createElement:function(t){return document.createElement(t)},addEventListener:none};
 try{paper=document.implementation.createHTMLDocument('')}catch(x){}
 var w={focus:none,blur:none,close:function(){gone=true},postMessage:none,addEventListener:none,removeEventListener:none,moveTo:none,resizeTo:none,opener:null,name:'',document:paper,innerWidth:innerWidth,innerHeight:innerHeight,outerWidth:innerWidth,outerHeight:innerHeight,screenX:0,screenY:0,length:0};
 Object.defineProperty(w,'closed',{get:function(){return gone}});
 Object.defineProperty(w,'location',{get:function(){return place},set:none});
 w.window=w.self=w.top=w.parent=w;return w}
function open(u){var to='';try{to=u?new URL(String(u),location.href).href:''}catch(x){}
 try{if(to&&/^https?:/.test(to)&&base(new URL(to).hostname)===base(location.hostname))return real.apply(window,arguments)}catch(x){}
 say('@TOKEN@|'+to.slice(0,1500));return pretend()}
open.toString=function(){return 'function open() { [native code] }'};
try{Object.defineProperty(window,'open',{value:open,writable:true,configurable:true,enumerable:true})}catch(x){window.open=open}
})()"""

    /** Stands in for Google's video-ad player: tells the page its ad ran and is over, at once. */
    private const val AD_PLAYER = """(function(){
if(window.google&&window.google.ima&&window.google.ima.VERSION)return;
function none(){}
function Listens(){this.l={}}
Listens.prototype={addEventListener:function(t,f,c,o){var s=this;[].concat(t).forEach(function(k){(s.l[k]=s.l[k]||[]).push([f,o])})},
 removeEventListener:function(t,f){var s=this;[].concat(t).forEach(function(k){s.l[k]=(s.l[k]||[]).filter(function(x){return x[0]!==f})})},
 dispatchEvent:function(e){(this.l[e.type]||[]).slice().forEach(function(x){try{typeof x[0]==='function'?x[0].call(x[1]||null,e):x[0].handleEvent(e)}catch(y){setTimeout(function(){throw y})}})}};
function kind(P,m){function F(){Listens.call(this)}F.prototype=Object.create(Listens.prototype);for(var k in m)F.prototype[k]=m[k];return F}
function plain(m){function F(){}for(var k in m)F.prototype[k]=m[k];return F}
function names(a){var o={};a.split(' ').forEach(function(n){o[n]=n.replace(/_([a-z])/gi,function(_,c){return c}).toLowerCase()});return o}
var T=names('AD_BREAK_READY AD_BUFFERING AD_CAN_PLAY AD_METADATA AD_PROGRESS ALL_ADS_COMPLETED CLICK COMPLETE CONTENT_PAUSE_REQUESTED CONTENT_RESUME_REQUESTED DURATION_CHANGE FIRST_QUARTILE IMPRESSION INTERACTION LINEAR_CHANGED LOADED LOG MIDPOINT PAUSED RESUMED SKIPPABLE_STATE_CHANGED SKIPPED STARTED THIRD_QUARTILE USER_CLOSE VIDEO_CLICKED VIDEO_ICON_CLICKED VOLUME_CHANGED VOLUME_MUTED');
var Ad=plain({getAdId:function(){return ''},getAdPodInfo:function(){return {getAdPosition:function(){return 1},getTotalAds:function(){return 1},getIsBumper:function(){return false},getMaxDuration:function(){return -1},getPodIndex:function(){return 0},getTimeOffset:function(){return 0}}},getAdSystem:function(){return ''},getAdvertiserName:function(){return ''},getCompanionAds:function(){return []},getContentType:function(){return ''},getCreativeId:function(){return ''},getDescription:function(){return ''},getDuration:function(){return 0},getHeight:function(){return 0},getWidth:function(){return 0},getMediaUrl:function(){return null},getMinSuggestedDuration:function(){return 0},getSkipTimeOffset:function(){return -1},getTitle:function(){return ''},getTraffickingParameters:function(){return {}},getTraffickingParametersString:function(){return ''},getUniversalAdIds:function(){return []},getVastMediaBitrate:function(){return 0},getVastMediaHeight:function(){return 0},getVastMediaWidth:function(){return 0},getWrapperAdIds:function(){return []},getWrapperAdSystems:function(){return []},getWrapperCreativeIds:function(){return []},isLinear:function(){return true},isSkippable:function(){return true}});
function AdEvent(t){this.type=t}AdEvent.Type=T;AdEvent.prototype={getAd:function(){return new Ad()},getAdData:function(){return {}},preventDefault:none,stopPropagation:none};
function AdError(m){this.message=m||''}AdError.Type={AD_LOAD:'adLoadError',AD_PLAY:'adPlayError'};AdError.ErrorCode={};AdError.prototype={getErrorCode:function(){return 1009},getInnerError:function(){return null},getMessage:function(){return this.message},getType:function(){return 'adLoadError'},getVastErrorCode:function(){return 303},toString:function(){return 'AdError'}};
function AdErrorEvent(e){this.type='adError';this.error=e}AdErrorEvent.Type={AD_ERROR:'adError'};AdErrorEvent.prototype={getError:function(){return this.error||new AdError()},getUserRequestContext:function(){return {}}};
function LoadedEvent(m,c){this.type='adsManagerLoaded';this.m=m;this.c=c}LoadedEvent.Type={ADS_MANAGER_LOADED:'adsManagerLoaded'};LoadedEvent.prototype={getAdsManager:function(){return this.m},getUserRequestContext:function(){return this.c||{}}};
var Manager=kind(0,{init:none,start:function(){var s=this;if(s.ran)return;s.ran=1;setTimeout(function(){
  ['LOADED','CONTENT_PAUSE_REQUESTED','STARTED','IMPRESSION','FIRST_QUARTILE','MIDPOINT','THIRD_QUARTILE','COMPLETE','CONTENT_RESUME_REQUESTED','ALL_ADS_COMPLETED'].forEach(function(k){s.dispatchEvent(new AdEvent(T[k]))})},1)},
 collapse:none,configureAdsManager:none,destroy:none,discardAdBreak:none,expand:none,focus:none,getAdSkippableState:function(){return false},getCuePoints:function(){return []},getCurrentAd:function(){return new Ad()},getCurrentAdCuePoints:function(){return []},getRemainingTime:function(){return 0},getVolume:function(){return this.v===undefined?1:this.v},setVolume:function(v){this.v=v},isCustomClickTrackingUsed:function(){return false},isCustomPlaybackUsed:function(){return false},pause:none,resize:none,resume:none,skip:none,stop:none,updateAdsRenderingSettings:none});
var Settings=plain({getCompanionBackfill:none,getDisableCustomPlaybackForIOS10Plus:function(){return false},getDisabledFlashAds:function(){return true},getFeatureFlags:function(){return {}},getLocale:function(){return ''},getNumRedirects:function(){return 1},getPlayerType:function(){return ''},getPlayerVersion:function(){return ''},getPpid:function(){return ''},getVpaidMode:function(){return 0},isCookiesEnabled:function(){return true},setAutoPlayAdBreaks:none,setCompanionBackfill:none,setCookiesEnabled:none,setDisableCustomPlaybackForIOS10Plus:none,setFeatureFlags:none,setLocale:none,setNumRedirects:none,setPlayerType:none,setPlayerVersion:none,setPpid:none,setSessionId:none,setVpaidAllowed:none,setVpaidMode:none});
Settings.CompanionBackfillMode={ALWAYS:'always',ON_MASTER_AD:'on_master_ad'};Settings.VpaidMode={DISABLED:0,ENABLED:1,INSECURE:2};
var Loader=kind(0,{contentComplete:none,destroy:none,getSettings:function(){return ima.settings},getVersion:function(){return ima.VERSION},requestAds:function(r,c){var s=this;setTimeout(function(){s.dispatchEvent(new LoadedEvent(new Manager(),c))},1)}});
var Holder=plain({initialize:none,destroy:none});
var Request=plain({setAdWillAutoPlay:none,setAdWillPlayMuted:none,setContinuousPlayback:none});
var ima={VERSION:'3.700.0',settings:new Settings(),ImaSdkSettings:Settings,AdsLoader:Loader,AdsManager:Manager,AdDisplayContainer:Holder,AdsRequest:Request,AdEvent:AdEvent,AdError:AdError,AdErrorEvent:AdErrorEvent,AdsManagerLoadedEvent:LoadedEvent,Ad:Ad,AdsRenderingSettings:plain({}),CompanionAdSelectionSettings:plain({}),AdCuePoints:plain({}),AdProgressData:plain({}),UniversalAdIdInfo:plain({}),
 ViewMode:{FULLSCREEN:'fullscreen',NORMAL:'normal'},UiElements:{AD_ATTRIBUTION:'adAttribution',COUNTDOWN:'countdown'},OmidAccessMode:{},OmidVerificationVendor:{},dai:{api:{}}};
ima.CompanionAdSelectionSettings.CreativeType={ALL:'All'};ima.CompanionAdSelectionSettings.ResourceType={ALL:'All'};ima.CompanionAdSelectionSettings.SizeCriteria={IGNORE:'IgnoreSize'};
window.google=window.google||{};window.google.ima=ima;
})()"""

    /** Stands in for Google's banner slots. */
    private const val AD_SLOTS = """(function(){
var g=window.googletag=window.googletag||{},todo=(g.cmd||[]).slice(),me=function(){return this},none=function(){};
function any(extra){var o=extra||{};return new Proxy(o,{get:function(t,k){if(k in t||typeof k==='symbol'||k==='then')return t[k];return /^(get|is)/.test(k)?function(){return /s$/.test(k)?[]:null}:function(){return p}}});}
var p=any({addEventListener:me,refresh:none,enableServices:none});
g.apiReady=g.pubadsReady=true;g.pubads=function(){return p};g.companionAds=function(){return p};g.content=function(){return p};
g.defineSlot=g.defineOutOfPageSlot=function(){return any()};g.sizeMapping=function(){return any({build:function(){return []}})};
g.display=g.enableServices=g.disablePublisherConsole=g.setAdIframeTitle=none;g.destroySlots=function(){return true};g.getVersion=function(){return '1'};
g.cmd={push:function(){[].forEach.call(arguments,function(f){try{f()}catch(x){}});return 1}};todo.forEach(function(f){g.cmd.push(f)})
})()"""
}
