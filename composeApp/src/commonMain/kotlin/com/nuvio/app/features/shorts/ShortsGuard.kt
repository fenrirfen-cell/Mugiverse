package com.nuvio.app.features.shorts

import kotlin.concurrent.Volatile

/**
 * Stops fake boxes that a page draws inside itself ("VPN recommended, click to download", "your phone has a virus").
 * Two layers: the pop-up ad companies that serve them are never loaded ([isPopupAdHost]), and [script] hides what still
 * gets in. A site's own video ads, sign-in, cookie and "are you human" boxes are left alone.
 */
object ShortsGuard {
    private val networks = setOf(
        "popads.net", "popcash.net", "popmyads.com", "propellerads.com", "propu.sh", "onclickads.net", "onclkds.com", "monetag.com", "alwingulla.com",
        "adsterra.com", "adsterratools.com", "highperformanceformat.com", "hilltopads.net", "hilltopads.com", "clickadu.com", "clickadilla.com", "adcash.com",
        "exoclick.com", "exosrv.com", "exdynsrv.com", "realsrv.com", "magsrv.com", "trafficjunky.net", "trafficstars.com", "tsyndicate.com", "juicyads.com",
        "evadav.com", "galaksion.com", "richads.com", "ad-maven.com",
    )
    /** These companies change address all the time but keep the same kind of name ("profitableratecpm", "highcpmgate"). */
    private val rotating = Regex("^(?=.*cpm)(?=.*(gate|rate|format|network|profitable|effective|creative|revenue))[a-z]+$")

    /** The big list (pop-up ads and scam sites), once the app has loaded it. */
    @Volatile var list: DomainList? = null

    fun isPopupAdHost(host: String?): Boolean {
        val base = ShortsRules.baseDomain(host ?: return false)
        return base in networks || rotating.matches(base.substringBefore('.')) || list?.covers(host) == true
    }

    /** "Block all ads": the big ad list, once loaded. */
    @Volatile var ads: DomainList? = null

    private val bigAds = setOf(
        "doubleclick.net", "googlesyndication.com", "googleadservices.com", "amazon-adsystem.com", "adnxs.com", "taboola.com", "outbrain.com",
        "criteo.com", "criteo.net", "pubmatic.com", "rubiconproject.com", "openx.net", "mgid.com", "revcontent.com", "smartadserver.com", "teads.tv",
    )

    /** Any ad company, banners and most video ads included. Only used while "Block all ads" is on. */
    fun isAdHost(host: String?): Boolean {
        val h = host?.lowercase() ?: return false
        return h == "imasdk.googleapis.com" || ShortsRules.baseDomain(h) in bigAds || ads?.covers(h) == true
    }

    /** EasyList's hiding rules, once loaded. Used while "Block all ads" is on. */
    @Volatile var hiding: HidingRules? = null

    /** Takes away the empty frames that blocked ads leave behind. */
    const val TIDY = "(function(){if(document.getElementById('mugi-tidy')||!document.documentElement)return;var s=document.createElement('style');s.id='mugi-tidy';" +
        "s.textContent='ins.adsbygoogle,[id^=\"google_ads_\"],[id^=\"div-gpt-ad\"],iframe[src*=\"doubleclick.net\"],iframe[src*=\"googlesyndication.com\"],[id^=\"taboola-\"],.OUTBRAIN{display:none!important}';" +
        "(document.head||document.documentElement).appendChild(s)})()"

    /** Runs in the page. Says [token] on the page's console each time it hides something. Plain text: no page data leaves the page. */
    fun script(token: String): String = SCRIPT.replace("@TOKEN@", token.filter { it.isLetterOrDigit() })

    private const val SCRIPT = """(function(){
var KEY=Symbol.for('mugi.guard');if(window[KEY])return;window[KEY]=1;
if(window!==window.top&&/(^|\.)(google|gstatic|recaptcha|hcaptcha|cloudflare|facebook|apple|paypal)\.[a-z.]+$/.test(location.hostname))return;
function begin(){
var say=console.log.bind(console),MAX=2000000000;
var bait=/\bvpn\b|anti-?virus|virus(es)?\b|malware|\bcleaner\b|your (phone|device|battery|browser|system) (is|has|may|might|needs)|update (your )?(video )?(player|browser|chrome|android)|(click|tap|press)( here)? (to download|to install|allow|continue to)|allow notifications|you('| ha)ve (won|been (selected|chosen))|congratulations/i;
var act=/download|install|continue|allow|update|claim|scan|clean|protect|\bok\b|get it/i;
var keep=/captcha|challenge|turnstile|consent|cookie|sign.?in|log.?in|paywall|checkout/i;
var roots=new WeakMap(),watched=new WeakSet();
function text(e){var t=(e.innerText||e.textContent||''),sr=roots.get(e)||e.shadowRoot;if(sr)t+=' '+(sr.textContent||'');
 var f=e.tagName==='IFRAME'?[e]:e.querySelectorAll('iframe');for(var i=0;i<f.length&&i<4;i++){try{var b=f[i].contentDocument&&f[i].contentDocument.body;if(b)t+=' '+(b.innerText||b.textContent||'')}catch(x){}}
 return t.replace(/\s+/g,' ').trim()}
function own(e){try{return e.src&&/^https?:/.test(e.src)&&new URL(e.src).hostname.split('.').slice(-2).join('.')===location.hostname.split('.').slice(-2).join('.')}catch(x){return false}}
function spared(e){if(e.querySelector('video,input[type=password],input[type=email]')||e.tagName==='VIDEO')return true;
 var f=e.tagName==='IFRAME'?[e]:[].slice.call(e.querySelectorAll('iframe'));
 return keep.test(e.id+' '+(typeof e.className==='string'?e.className:''))||f.some(function(x){return keep.test((x.src||'')+' '+(x.title||''))||x.allowFullscreen||/fullscreen/.test(x.allow||'')})}
function hide(e){e.style.setProperty('display','none','important');e.setAttribute('aria-hidden','true')}
function floats(e){var s=getComputedStyle(e);return s.display!=='none'&&s.visibility!=='hidden'&&(s.position==='fixed'||s.position==='absolute')?s:null}
function bad(e){var s=floats(e);if(!s||spared(e))return false;var r=e.getBoundingClientRect(),t=text(e),z=parseInt(s.zIndex)||0;
 if(t.length>0&&t.length<=400&&bait.test(t)&&act.test(t)&&!keep.test(t))return true;
 // ad frames sit on top of everything with the highest number there is, and don't come from the site itself
 if(z>=MAX&&(e.parentNode===document.body||e.parentNode===document.documentElement)){
  var f=e.tagName==='IFRAME'?e:e.querySelector('iframe');return !!(f&&!own(f)&&r.width>40&&r.height>40)}
 return false}
function top(e){var best=e;for(var p=e.parentElement;p&&p!==document.body&&p!==document.documentElement;p=p.parentElement){if(spared(p)||text(p).length>400||p.querySelector('main,nav'))break;best=p}return best}
function scan(fresh){var seen=new Set(),hit=0,W=innerWidth,H=innerHeight;
 function add(e){for(var n=0;e&&n<12&&e!==document.body&&e!==document.documentElement;n++){seen.add(e);e=e.parentElement||(e.getRootNode&&e.getRootNode().host)}}
 if(fresh)fresh.forEach(add);else [[.5,.5],[.5,.35],[.5,.65],[.12,.08],[.88,.08],[.5,.06],[.12,.9],[.88,.9],[.5,.92],[.95,.8]].forEach(function(p){try{add(document.elementFromPoint(W*p[0],H*p[1]))}catch(x){}});
 if(!fresh)[document.documentElement,document.body].forEach(function(r){if(r)for(var c=r.lastElementChild,n=0;c&&n<40;c=c.previousElementSibling,n++)if(c!==document.body&&c.tagName!=='HEAD')seen.add(c)});
 seen.forEach(function(e){if(e.isConnected&&bad(e)){hide(top(e));hit++}});
 if(hit){
  // the dark sheet behind the box, and the page it froze
  [].slice.call(document.body?document.body.children:[]).forEach(function(e){var s=floats(e);if(!s||s.position!=='fixed'||spared(e)||e.children.length||text(e))return;var r=e.getBoundingClientRect();if(r.width>=W*.9&&r.height>=H*.9)hide(e)});
  [document.documentElement,document.body].forEach(function(e){if(e&&e.style.overflow==='hidden')e.style.overflow=''});
  say('@TOKEN@')}
 return hit}
var due=0;function soon(){if(!due)due=setTimeout(function(){due=0;try{scan()}catch(x){}},120)}
// what was just added or changed is looked at before the screen is drawn, so a fake box never flashes up
function now(list){try{scan(list)}catch(x){}}
function outer(n){var r=n.getRootNode?n.getRootNode():n,w=r.defaultView;if(n.nodeType!==1)n=n.parentElement||(r.host||(w&&w!==window&&w.frameElement));
 while(n&&n.ownerDocument!==document){w=n.ownerDocument.defaultView;n=w&&w.frameElement}return n}
function inside(f){try{var d=f.contentDocument;if(d&&d.documentElement&&!watched.has(d)){watched.add(d);eye.observe(d,OPT)}}catch(x){}}
var OPT={childList:true,subtree:true,attributes:true,attributeFilter:['style','class','hidden']};
var eye=new MutationObserver(function(ms){var set=new Set();
 for(var i=0;i<ms.length&&set.size<60;i++){var m=ms[i],t=outer(m.target);if(t)set.add(t);
  for(var j=0;j<m.addedNodes.length&&j<20;j++){var n=m.addedNodes[j];if(n.nodeType!==1)continue;if(n.ownerDocument===document)set.add(n);
   if(n.tagName==='IFRAME')inside(n);var q=n.querySelectorAll('*');for(var k=0;k<q.length&&k<60;k++){if(q[k].tagName==='IFRAME')inside(q[k]);if(n.ownerDocument===document)set.add(q[k])}}}
 now(Array.from(set));soon()});
eye.observe(document.documentElement,OPT);
// boxes built in a closed part of the page
var attach=Element.prototype.attachShadow;
if(attach)Element.prototype.attachShadow=function(o){var r=attach.call(this,o);try{roots.set(this,r);eye.observe(r,OPT)}catch(x){}return r};
document.addEventListener('load',function(e){var f=e.target;if(f&&f.tagName==='IFRAME'){inside(f);now([f])}},true);
[].slice.call(document.querySelectorAll('iframe')).forEach(inside);
setInterval(function(){if(!document.hidden)soon()},1500);now();
}
// started before the page itself: wait for its first part
if(document.documentElement)begin();else new MutationObserver(function(_,o){if(document.documentElement){o.disconnect();begin()}}).observe(document,{childList:true});
})()"""
}
