package com.nuvio.app.features.shorts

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

    fun isPopupAdHost(host: String?): Boolean {
        val base = ShortsRules.baseDomain(host ?: return false)
        return base in networks || rotating.matches(base.substringBefore('.'))
    }

    /** Runs in the page. Says [token] on the page's console each time it hides something. Plain text: no page data leaves the page. */
    fun script(token: String): String = SCRIPT.replace("@TOKEN@", token.filter { it.isLetterOrDigit() })

    private const val SCRIPT = """(function(){
var KEY=Symbol.for('mugi.guard');if(window[KEY]||!document.documentElement)return;window[KEY]=1;
var say=console.log.bind(console),MAX=2000000000;
var bait=/\bvpn\b|anti-?virus|virus(es)?\b|malware|\bcleaner\b|your (phone|device|battery|browser|system) (is|has|may|might|needs)|update (your )?(video )?(player|browser|chrome|android)|(click|tap|press)( here)? (to download|to install|allow|continue to)|allow notifications|you('| ha)ve (won|been (selected|chosen))|congratulations/i;
var act=/download|install|continue|allow|update|claim|scan|clean|protect|\bok\b|get it/i;
var keep=/captcha|challenge|turnstile|consent|cookie|sign.?in|log.?in|paywall|checkout/i;
function text(e){var t=(e.innerText||e.textContent||'');if(e.shadowRoot)t+=' '+(e.shadowRoot.textContent||'');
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
function scan(){var seen=new Set(),hit=0,W=innerWidth,H=innerHeight;
 function add(e){for(var n=0;e&&n<12&&e!==document.body&&e!==document.documentElement;n++){seen.add(e);e=e.parentElement||(e.getRootNode&&e.getRootNode().host)}}
 [[.5,.5],[.5,.35],[.5,.65],[.12,.08],[.88,.08],[.5,.06],[.12,.9],[.88,.9],[.5,.92],[.95,.8]].forEach(function(p){try{add(document.elementFromPoint(W*p[0],H*p[1]))}catch(x){}});
 [document.documentElement,document.body].forEach(function(r){if(r)for(var c=r.lastElementChild,n=0;c&&n<40;c=c.previousElementSibling,n++)if(c!==document.body&&c.tagName!=='HEAD')seen.add(c)});
 seen.forEach(function(e){if(e.isConnected&&bad(e)){hide(top(e));hit++}});
 if(hit){
  // the dark sheet behind the box, and the page it froze
  [].slice.call(document.body?document.body.children:[]).forEach(function(e){var s=floats(e);if(!s||s.position!=='fixed'||spared(e)||e.children.length||text(e))return;var r=e.getBoundingClientRect();if(r.width>=W*.9&&r.height>=H*.9)hide(e)});
  [document.documentElement,document.body].forEach(function(e){if(e&&e.style.overflow==='hidden')e.style.overflow=''});
  say('@TOKEN@')}
 return hit}
var due=0;function soon(){if(!due)due=setTimeout(function(){due=0;try{scan()}catch(x){}},120)}
new MutationObserver(soon).observe(document.documentElement,{childList:true,subtree:true});
setInterval(function(){if(!document.hidden)soon()},1500);soon();
})()"""
}
