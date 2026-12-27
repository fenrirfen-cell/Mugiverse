package com.nuvio.app.features.shorts

/**
 * Speed and skipping for the videos in Shorts (owner, Dec 23). The players belong to the sites, so [script] runs in every
 * part of the page, finds the video, and talks with the app in short words. It says when you tapped the video, when you
 * hold its left or right side (2x), and what the player allows; the app answers with "rate:1.5" or "skip:10", "full:1" (fill the screen as soon as it plays, owner Dec 24), "full:2" (fill it now, you tapped the button), "toggle:0" (play or pause) "scan:1" (race forward until "scan:0") or "seek:63.5" (go to that second). In full screen
 * it also puts Back 10, Play, Forward 10 and Speed into the site's own row of buttons (owner-approved mockup, Dec 24),
 * with a button for the site's own list of episodes (mockup, Dec 25), and
 * says whether it could ("bar:2"). Nothing else about the page is passed on.
 */
object ShortsSpeed {
    val speeds = listOf(1f, 1.25f, 1.5f, 2f, 3f)
    const val HOLD = 2f
    const val SKIP = 10

    fun label(speed: Float): String = (if (speed % 1f == 0f) speed.toInt().toString() else speed.toString()) + "×"

    sealed interface Said {
        /** A video started here: it wants to know the speed you picked. */
        data object Hello : Said
        /** You tapped the video. A player can refuse either one. */
        data class Tapped(val speed: Boolean, val skip: Boolean) : Said
        /** The player turned out to refuse something. */
        data class Allows(val speed: Boolean, val skip: Boolean) : Said
        data class Holding(val on: Boolean) : Said
        data class Playing(val on: Boolean) : Said
        /** The video is on screen, or scrolled away or closed. */
        data class Here(val on: Boolean) : Said
        /** The video fills the screen, or no longer. */
        data class Full(val on: Boolean) : Said
        /** You tapped the button to leave full screen, in the site's own row. */
        data object Small : Said
        /** Where the video is, and how long it is, in seconds. */
        data class Time(val at: Int, val of: Int) : Said
        /** Who shows the buttons: 0 = we do, and the site has no line to slide on; 1 = we do, it has one; 2 = ours are in the site's own row. */
        data class Bar(val kind: Int) : Said
        /** You picked a speed in the page. */
        data class Picked(val speed: Float) : Said
        /** How far the race forward or back has come, in seconds. */
        data class Moved(val seconds: Int) : Said
    }

    /** What the page said; anything unexpected is ignored (a site can talk here too). */
    fun read(text: String?): Said? = when (text) {
        "hi" -> Said.Hello
        "hold:1" -> Said.Holding(true)
        "hold:0" -> Said.Holding(false)
        "play:1" -> Said.Playing(true)
        "play:0" -> Said.Playing(false)
        "full:1" -> Said.Full(true)
        "full:0" -> Said.Full(false)
        "small:1" -> Said.Small
        "here:1" -> Said.Here(true)
        "here:0" -> Said.Here(false)
        "bar:0" -> Said.Bar(0)
        "bar:1" -> Said.Bar(1)
        "bar:2" -> Said.Bar(2)
        else -> if (text?.startsWith("time:") == true) time(text) else if (text?.startsWith("pick:") == true) text.drop(5).toFloatOrNull()?.takeIf { it in speeds }?.let(Said::Picked) else if (text?.startsWith("moved:") == true) text.drop(6).takeIf { it.length <= 6 }?.toIntOrNull()?.let(Said::Moved) else text?.takeIf { it.length == 6 || it.length == 7 }?.let { t ->
            val word = t.substringBefore(':')
            val may = t.substringAfter(':', "")
            if (may.length != 2 || may.any { it != '0' && it != '1' }) return@let null
            when (word) {
                "tap" -> Said.Tapped(may[0] == '1', may[1] == '1')
                "caps" -> Said.Allows(may[0] == '1', may[1] == '1')
                else -> null
            }
        }
    }

    private fun time(text: String): Said? {
        val parts = text.drop(5).split('/')
        if (text.length > 20 || parts.size != 2) return null
        val of = parts[1].toIntOrNull()?.takeIf { it > 0 } ?: return null
        val at = parts[0].toIntOrNull()?.takeIf { it >= 0 } ?: return null
        return Said.Time(minOf(at, of), of)
    }

    /** 43 = "0:43", 3725 = "1:02:05". */
    fun clock(seconds: Int): String {
        val s = seconds.coerceAtLeast(0)
        fun two(n: Int) = n.toString().padStart(2, '0')
        return if (s >= 3600) "${s / 3600}:${two(s / 60 % 60)}:${two(s % 60)}" else "${s / 60}:${two(s % 60)}"
    }

    /** [door] = the name under which the app listens in the page. */
    fun script(door: String): String = SCRIPT.replace("@DOOR@", door.filter { it.isLetterOrDigit() }).replace("@SPEEDS@", speeds.joinToString(",") { if (it % 1f == 0f) it.toInt().toString() else it.toString() })

    private const val SCRIPT = """(function(){
var KEY=Symbol.for('mugi.speed');if(window[KEY])return;window[KEY]=1;
var door=window['@DOOR@'];if(!door)return;
var want=1,held=false,back=1,rateOk=true,seekOk=true,cur=null,tries=0,greeted=false,asks=0;
function say(m){try{door.postMessage(m)}catch(x){}}
function box(v){return v.getBoundingClientRect()}
// the real player: not a live stream, not a small preview
// the site took the video away, or keeps its page hidden behind the new one
function away(){return !cur||!cur.isConnected||!box(cur).width}
function real(v){if(!v||!v.isConnected||!(v.duration>0)||v.duration===Infinity)return false;var r=box(v);return r.width>=innerWidth*.35&&r.height>=120&&r.bottom>0&&r.top<innerHeight}
function deep(root,out){[].slice.call(root.querySelectorAll('*')).forEach(function(e){if(e.tagName==='VIDEO')out.push(e);if(e.shadowRoot)deep(e.shadowRoot,out)});return out}
function find(x,y){var l=[].slice.call(document.querySelectorAll('video'));if(!l.length)l=deep(document,[]);
 l=l.filter(function(v){if(!real(v))return false;if(x===undefined)return true;var r=box(v);return x>=r.left&&x<=r.right&&y>=r.top&&y<=r.bottom});
 l.sort(function(a,b){if(a.paused!==b.paused)return a.paused?1:-1;var p=box(a),q=box(b);return q.width*q.height-p.width*p.height});return l[0]||null}
function can(v){return (rateOk?'1':'0')+(seekOk&&v&&v.seekable&&v.seekable.length>0?'1':'0')}
function pace(v,to){if(!v||!rateOk)return;try{v.defaultPlaybackRate=to;v.playbackRate=to}catch(x){}
 setTimeout(function(){if(v!==cur||to!==(held?2:want)||!rateOk)return;
  if(Math.abs(v.playbackRate-to)<.01){tries=0;return}
  // the site put it back: try again a few times, then leave it alone
  if(++tries<4)pace(v,to);else{rateOk=false;if(held){held=false;say('hold:0')}say('caps:'+can(v))}},300)}
function fresh(v){if(v===cur)return;cur=v;rateOk=true;seekOk=true;tries=0}
function started(e){var v=e.target;if(!v||v.tagName!=='VIDEO'||!real(v))return;
 if(e.type==='loadedmetadata'){cur=null}
 fresh(v);if(!greeted){greeted=true;say('hi')}state(v);
 if(held||want!==1)pace(v,held?2:want)}
['loadedmetadata','play','playing'].forEach(function(n){document.addEventListener(n,started,true)});
['pause','ended'].forEach(function(n){document.addEventListener(n,function(e){if(e.target===cur)state(cur)},true)});
// full screen: the smallest box around the video that still holds its own buttons is laid over the whole page. Only
// styles change, and all of them go back. It starts when the video plays and ends when the video is gone.
var full=false,big=false,asked=false,kept=[],node=null,over=0,Z='1999999999';
function up(e){return e.parentElement||(e.getRootNode&&e.getRootNode().host)||null}
function put(e,p){for(var k in p){var o=e.style.getPropertyValue(k),i=e.style.getPropertyPriority(k);e.style.setProperty(k,p[k],'important');var n=e.style.getPropertyValue(k);if(n)kept.push([e,k,o,i,n])}}
function undo(){for(var i=kept.length-1;i>=0;i--){var k=kept[i],s=k[0].style;
 // what the page changed meanwhile stays the page's
 if(s.getPropertyValue(k[1])===k[4]&&s.getPropertyPriority(k[1])==='important'){if(k[2])s.setProperty(k[1],k[2],k[3]);else s.removeProperty(k[1])}}kept=[];node=null}
function lay(v){undo();node=v;var r=box(v);
 // it fills the page already
 if(r.width>=innerWidth*(asked?.98:.9)&&r.height>=innerHeight*(asked?.98:.7))return;
 var all=[v],c=v,p;
 while((p=up(c))&&p!==document.body&&p!==document.documentElement&&all.length<9){var q=box(p);if(q.width>r.width*1.15||q.height>r.height*1.15||q.width<r.width*.9||q.height<r.height*.9)break;c=p;all.push(p)}
 for(p=up(c);p;p=up(p)){var s=getComputedStyle(p),f={};['transform','filter','perspective','backdrop-filter','clip-path','contain','translate','scale','rotate'].forEach(function(k){var x=s.getPropertyValue(k);if(x&&x!=='none')f[k]='none'});
  if(s.willChange&&s.willChange!=='auto')f['will-change']='auto';if(s.containerType&&s.containerType!=='normal')f['container-type']='normal';if(s.zIndex!=='auto')f['z-index']=Z;put(p,f)}
 all.forEach(function(e){put(e,{width:'100%',height:'100%','max-width':'none','max-height':'none','min-width':'0px','min-height':'0px',margin:'0px',padding:'0px','border-width':'0px','border-radius':'0px','aspect-ratio':'auto','box-sizing':'border-box',transform:'none',translate:'none',position:e===c?'fixed':'absolute',left:'0px',top:'0px',right:'0px',bottom:'0px'})});
 put(c,{'z-index':Z,'background-color':'rgb(0, 0, 0)'});if(v.tagName==='VIDEO')put(v,{'object-fit':'contain'})}
// while it fills the screen a dark sheet lies between the player and the page: when the site takes its player away for the
// next episode, you wait on black instead of seeing the site jump by (owner, Dec 27)
var dark=null,noDark=false;
function cover(on){if(noDark)return;if(!on){if(dark)dark.remove();dark=null;return}if(dark&&dark.isConnected)return;var N='http://www.w3.org/2000/svg',g=document.createElementNS(N,'svg'),c=document.createElementNS(N,'circle');
 dark=document.createElement('div');dark.setAttribute('data-mugidark','');dark.style.cssText='all:initial;position:fixed!important;left:0;top:0;right:0;bottom:0;z-index:1999999998!important;background:#000!important;display:flex!important;align-items:center;justify-content:center';
 g.setAttribute('viewBox','0 0 24 24');g.style.cssText='width:40px;height:40px;fill:none;stroke:#fff;stroke-width:2.4;stroke-linecap:round;opacity:0';c.setAttribute('cx','12');c.setAttribute('cy','12');c.setAttribute('r','9');c.setAttribute('stroke-dasharray','38 60');g.appendChild(c);dark.appendChild(g);
 (document.documentElement||document.body).appendChild(dark);try{g.animate([{transform:'rotate(0deg)'},{transform:'rotate(360deg)'}],{duration:900,iterations:Infinity})}catch(x){}g.style.opacity='.85'}
// on a page that is built in layers it could end up over the video: then it goes away for good
function peek(){if(!dark||!node||!node.isConnected)return;var r=box(node);if(r.width<innerWidth*.5||r.height<innerHeight*.4)return;if(dark.contains(document.elementFromPoint(r.left+r.width/2,r.top+r.height/2))){dark.remove();dark=null;noDark=true}}
function intact(){return node&&node.isConnected&&kept.every(function(k){return k[0].isConnected&&k[0].style.getPropertyValue(k[1])===k[4]})}
function tellUp(on){if(window.parent!==window)try{window.parent.postMessage('@DOOR@:'+on,'*')}catch(x){}}
function grow(v){if(!full||!v)return;cover(1);if(!big||node!==v||!intact())lay(v);if(!big){big=true;say('full:1');mine()}peek();tellUp(1)}
function shrink(){over=0;asked=false;cover(0);if(!document.fullscreenElement)drop();undo();if(big){big=false;say('full:0');tellUp(0)}}
// the video is in a frame of the page: then the frame has to grow too
addEventListener('message',function(e){if(e.data!=='@DOOR@:1'&&e.data!=='@DOOR@:0')return;e.stopImmediatePropagation();
 var f=[].slice.call(document.querySelectorAll('iframe')).filter(function(x){return x.contentWindow===e.source})[0];if(!f)return;
 if(e.data==='@DOOR@:1'){var b=box(f);if(node!==f||!intact()){if(b.width<innerWidth*.35||b.height<120)return;lay(f)}tellUp(1)}else if(node===f){undo();tellUp(0)}},true);
addEventListener('pagehide',shrink);
// the site moved or restyled its player: lay it out again right away
setInterval(function(){if(node&&node.isConnected&&!document.hidden&&!intact())lay(node)},250);
var here=null,told=null,clock='';
function time(v){if(!v||!(v.duration>0)||v.duration===Infinity)return;var m=Math.floor(v.currentTime)+'/'+Math.floor(v.duration);if(m!==clock){clock=m;say('time:'+m)}}
['timeupdate','seeked','durationchange'].forEach(function(n){document.addEventListener(n,function(e){if(e.target===cur)time(cur)},true)});
function state(v){if(!here){here=true;say('here:1')}var p=v.paused||v.ended?'0':'1';if(p!==told){told=p;say('play:'+p)}time(v);if(v===cur&&!v.paused&&!v.ended)grow(v)}
setInterval(function(){if(document.hidden||!cur)return;var h=real(cur);if(h!==here){here=h;say('here:'+(h?1:0))}if(h)state(cur);
 if(big){if(h&&!cur.ended){over=0;grow(cur)}else if(++over>(away()?7:2))shrink()}},1000);
// racing forward or back: about 12 seconds for every second you hold, one jump at a time so the player keeps up
var scan=0,from=0,goal=0,quiet=false,last=0;
function ends(v){return [v.seekable.start(0),v.seekable.end(v.seekable.length-1)-.3]}
function race(d){var v=real(cur)?cur:find();
 if(scan){clearInterval(scan);scan=0;if(v){try{v.currentTime=goal}catch(x){}v.muted=quiet}}
 if(!d||!v||!v.seekable||!v.seekable.length)return;
 fresh(v);from=goal=v.currentTime;quiet=v.muted;v.muted=true;last=Date.now();
 scan=setInterval(function(){if(!v.isConnected){clearInterval(scan);scan=0;return}var t=Date.now(),e=ends(v);goal=Math.max(e[0],Math.min(e[1],goal+d*12*(t-last)/1000));last=t;say('moved:'+Math.round(goal-from));if(!v.seeking)try{v.currentTime=goal}catch(x){}},120)}
door.onmessage=function(e){var m=String(e.data).split(':'),n=parseFloat(m[1]);if(!isFinite(n))return;
 if(m[0]==='rate'){var was=want;want=Math.min(4,Math.max(.25,n));var v=real(cur)?cur:find();if(v){fresh(v);if(!held&&(want!==1||was!==1))pace(v,want)}}
 if(m[0]==='scan'){race(n);return}
 if(m[0]==='full'){full=n>0;
  // the app lost sight of the video between two episodes: tell it again
  if(full&&big)say('full:1');if(!full){shrink();return}var y=real(cur)?cur:find();if(!y)return;
  // the button works on a paused video too
  if(n>1){fresh(y);asked=true;undo();grow(y)}else if(!y.paused){fresh(y);grow(y)}return}
 if(m[0]==='time'){clock='';told2=-1;mine();time(real(cur)?cur:find());return}
 if(m[0]==='seek'){var k=real(cur)?cur:find();if(!k||!k.seekable||!k.seekable.length)return;fresh(k);var g0=++asks;var b0=k.currentTime,t0=Math.max(k.seekable.start(0),Math.min(k.seekable.end(k.seekable.length-1)-.3,n));
  try{k.currentTime=t0}catch(x){}
  if(Math.abs(t0-b0)>4)setTimeout(function(){if(g0===asks&&k===cur&&!k.seeking&&Math.abs(k.currentTime-b0)<2){seekOk=false;say('caps:'+can(k))}},900);return}
 if(m[0]==='toggle'){var g=real(cur)?cur:find();if(!g)return;fresh(g);if(g.paused||g.ended){var q=g.play();if(q&&q.catch)q.catch(function(){told=null;state(g)})}else g.pause();return}
 if(m[0]==='skip'){var w=real(cur)?cur:find();if(!w||!w.seekable||!w.seekable.length)return;fresh(w);
  var from=w.currentTime,to=Math.max(w.seekable.start(0),Math.min(w.seekable.end(w.seekable.length-1)-.3,from+n));if(Math.abs(to-from)<.2)return;
  var g1=++asks;try{w.currentTime=to}catch(x){}
  if(Math.abs(to-from)>4)setTimeout(function(){if(g1===asks&&w===cur&&!w.seeking&&Math.abs(w.currentTime-from)<2){seekOk=false;say('caps:'+can(w))}},900)}};
// full screen, and the site has a row of buttons under its line: then ours go in that row instead of a second bar (owner,
// Dec 24). The site's own buttons stay in the page, only out of sight; nothing of the site is moved or removed.
var row=null,line=null,whole=null,panel=null,parts=null,open=false,gone=false,told2=-1,styled=false,PACES=[@SPEEDS@],watch=null;
var NEXT='M6 18l8.5-6L6 6v12zM16 6v12h2V6h-2z',BACK='M11 18V6l-8.5 6 8.5 6zm.5-6l8.5 6V6l-8.5 6z',FORTH='M4 18l8.5-6L4 6v12zm9-12v12l8.5-6L13 6z',PLAY='M8 5v14l11-7z',PAUSE='M6 19h4V5H6v14zm8-14v14h4V5h-4z',SMALL='M5 16h3v3h2v-5H5v2zm3-8H5v2h5V5H8v3zm6 11h2v-3h3v-2h-5v5zm2-11V5h-2v5h5V8h-3z';
function name(b){return(b.getAttribute('aria-label')||b.getAttribute('title')||'').trim()}
function buttons(r){return[].slice.call(r.querySelectorAll('button,[role=button]')).filter(function(b){return!panel||!panel.contains(b)})}
function lineOf(v){var r=box(v);return[].slice.call(document.querySelectorAll('[role=slider],input[type=range],[role=progressbar],progress')).filter(function(e){var q=box(e);return q.width>=r.width*.4&&q.top>r.top+r.height*.5&&q.bottom<r.bottom+90})[0]||null}
function rowOf(v,l){var r=box(v),p=buttons(document).filter(function(b){var q=box(b);return/^(play|pause)\b/i.test(name(b))&&q.width>0&&q.width<r.width*.25&&q.top>r.top+r.height*.6&&q.bottom<r.bottom+90})[0];
 for(var w=p&&p.parentElement,n=0;w&&n<5&&!w.contains(v)&&!w.contains(l)&&box(w).height<110;w=w.parentElement,n++)if(box(w).width>=r.width*.5&&buttons(w).some(function(b){return/full ?screen|setting|mute|volume/i.test(name(b))}))return w;return null}
function style(){if(styled)return;var s=new CSSStyleSheet();s.replaceSync('[data-mugirow]{min-height:54px!important;overflow:visible!important}[data-mugirow]>*:not([data-mugibox]),[data-mugirow]>*:not([data-mugibox]) *{visibility:hidden!important;pointer-events:none!important}[data-mugiaway]{opacity:0!important;pointer-events:none!important;transition:opacity .25s!important}[data-mugiaway] *{pointer-events:none!important}[data-mugistay]{opacity:1!important;visibility:visible!important;pointer-events:auto!important}'+
 '[data-mugibox]{all:initial;position:absolute!important;left:0;right:0;top:0;bottom:0;color:#fff;font:700 17px Roboto,sans-serif;pointer-events:none;user-select:none;-webkit-user-select:none;direction:ltr}[data-mugibox] button{all:unset;box-sizing:border-box;position:absolute;top:50%;margin-top:-26px;width:52px;height:52px;display:flex;align-items:center;justify-content:center;pointer-events:auto;cursor:pointer;color:#fff;-webkit-tap-highlight-color:transparent;touch-action:manipulation}[data-mugibox] button:active{opacity:.6}[data-mugibox] svg{width:31px;height:31px;fill:#fff;pointer-events:none}[data-mugibox] span{position:absolute;left:4px;top:50%;transform:translateY(-50%);font:400 14px Roboto,sans-serif;opacity:.9}[data-mugibox] [hidden]{display:none}'+
 '[data-mugibox] section{position:absolute;right:0;bottom:calc(100% + 22px);width:min(326px,100%);box-sizing:border-box;padding:8px;border-radius:16px;background:rgba(0,0,0,.92);pointer-events:auto}[data-mugibox] section div{display:flex;gap:6px}[data-mugibox] section div+div{margin-top:8px;padding-top:8px;border-top:1px solid rgba(255,255,255,.14)}[data-mugibox] section button{position:static;margin:0;flex:1 1 0;width:auto;height:48px;border-radius:10px;background:rgba(255,255,255,.09);font:600 15px Roboto,sans-serif}[data-mugibox] section button.on{background:#fff;color:#000}'+
 '[data-mugibox] button[data-ep]{left:0;width:auto;min-width:52px;padding:0 4px;white-space:nowrap}[data-mugibox] button[data-ep]:not([hidden])+span{top:auto;bottom:calc(100% + 14px);transform:none;text-shadow:0 1px 3px #000,0 0 2px #000}[data-mugibox] button[data-out]{top:auto;bottom:calc(100% + 12px);margin:0;right:0;width:48px;height:48px;filter:drop-shadow(0 1px 3px #000)}[data-mugibox] section.eps{left:0;right:auto;width:min(440px,100%);padding:0 10px 10px;background:#0b0b0c;overflow-y:auto;overscroll-behavior:contain;touch-action:pan-y}[data-mugibox] section.eps h6{all:unset;display:block;position:sticky;top:0;z-index:1;padding:12px 4px 10px;background:#0b0b0c;font:700 19px Roboto,sans-serif}[data-mugibox] section.eps h6 i{font:500 16px Roboto,sans-serif;color:#aaa;margin-left:8px}[data-mugibox] section.eps div{display:grid;grid-template-columns:repeat(auto-fill,minmax(52px,1fr));gap:6px}[data-mugibox] section.eps button{font-size:17px;touch-action:pan-y}');
 document.adoptedStyleSheets=[].slice.call(document.adoptedStyleSheets||[]).concat([s]);styled=true}
// the site's own list of episodes, by number: "Episode 7", or a link with just the number. Only one list, not other shows
var eps=null,epsAt=0,wish=0,wasV=null,wasSrc='';
function epOf(e){var t=(e.getAttribute('title')||e.getAttribute('aria-label')||e.textContent||'').trim(),m;if(t.length>24)return 0;m=t.match(/^(?:episode|ep|e)\W{0,2}0*(\d{1,4})$/i);if(!m&&/ep/i.test(e.getAttribute('href')||''))m=t.match(/^0*(\d{1,4})$/);return m?+m[1]:0}
// a site can keep the page of the show before this one, hidden: its longer list won, and Next went to that show (owner, Dec 27)
function hiddenIn(m){return function h(e){if(!e||e===document.documentElement)return false;if(m.has(e))return m.get(e);var x=getComputedStyle(e).display==='none'||h(e.parentElement);m.set(e,x);return x}}
function epList(){var off=hiddenIn(new Map()),all=[].slice.call(document.querySelectorAll('li,a,button,[role=listitem],[role=button],summary')).filter(function(e){return(!panel||!panel.contains(e))&&epOf(e)&&!off(e)}),best=null,most=1;
 function inside(p){return all.filter(function(e){return p.contains(e)})}
 function many(l){var o={},n=0;l.forEach(function(e){var k=epOf(e);if(!o[k]){o[k]=e;n++}});return{of:o,n:n}}
 var seen=[];all.forEach(function(e){for(var p=e.parentElement,i=0;p&&i<2;p=p.parentElement,i++)if(seen.indexOf(p)<0&&p!==document.body&&!p.querySelector('video')){seen.push(p);var n=many(inside(p)).n;if(n>most){most=n;best=p}}});
 if(!best)return null;
 for(var i=0;i<3;i++){var u=best.parentElement;if(!u||u===document.body||u.querySelector('video'))break;if(many(inside(u)).n>most){most=many(inside(u)).n}best=u}
 var f=many(inside(best));return{of:f.of,box:best,list:Object.keys(f.of).map(Number).sort(function(a,b){return a-b})}}
function episodes(now){if(now||Date.now()-epsAt>2000){epsAt=Date.now();try{eps=epList()}catch(x){eps=null}}return eps}
function epNow(){var x=/(?:episode|ep)[-_\/=]?0*(\d{1,4})(?!\d)/i,m=decodeURIComponent(location.pathname+location.search+location.hash).match(x)||document.title.match(/\b(?:episode|ep)\W{0,2}0*(\d{1,4})\b/i);return m?+m[1]:0}
// after you picked one it plays by itself, also where the site waits for a tap
function going(){wasV=cur;wasSrc=cur?cur.currentSrc:'';wish=Date.now()+20000}
function begin(){if(!wish)return;if(Date.now()>wish){wish=0;return}var v=find();if(!v||(v===wasV&&v.currentSrc===wasSrc))return;if(v.paused){if(v.readyState<2)return;wish=0;fresh(v);var q=v.play();if(q&&q.catch)q.catch(function(){})}else wish=0}
function pickEp(n){var l=episodes(true),e=l&&l.of[n];open=false;menu();if(!e||n===epNow())return;going();
 // where the words are: whatever listens around them hears it
 var t=e.querySelector('a[href],button');if(!t){t=e;while(t.children.length){var c=[].slice.call(t.children).filter(function(k){return k.textContent.trim()})[0];if(!c)break;t=c}}t.click()}
// the next one: from the list, else the site's own button for it
function nextBtn(){return row&&buttons(row).filter(function(q){return/\bnext/i.test(name(q))&&!q.disabled&&q.getAttribute('aria-disabled')!=='true'})[0]||null}
function hasNext(){var l=episodes(),n=l?epNow():0;return !!(n&&l.of[n+1])||!!nextBtn()}
function goNext(){var l=episodes(true),n=l?epNow():0;if(n&&l.of[n+1]){pickEp(n+1);return}var s=nextBtn();if(s){open=false;menu();going();s.click()}}
function icon(d){var N='http://www.w3.org/2000/svg',g=document.createElementNS(N,'svg'),p=document.createElementNS(N,'path');g.setAttribute('viewBox','0 0 24 24');p.setAttribute('d',d);g.appendChild(p);return g}
// a touch on ours is never one on the site's player
function shut(e){['pointerdown','pointerup','mousedown','mouseup','touchstart','touchmove','touchend','click','dblclick'].forEach(function(n){e.addEventListener(n,function(x){x.stopPropagation()})})}
function press(into,say2,x,f){var b=document.createElement('button');b.type='button';b.setAttribute('aria-label',say2);if(typeof x==='string')b.textContent=x;else b.appendChild(x);b.addEventListener('click',function(e){if(e.isTrusted!==false)f(e)});shut(b);into.appendChild(b);return b}
function pace2(n){return n+'\u00d7'}
function jump(d){door.onmessage({data:'skip:'+d})}
// tap: 10 seconds; hold: it races until you let go
function racer(b,d){var t=0,did=false;function end(){clearTimeout(t);t=0;if(scan&&did)race(0)}
 b.addEventListener('pointerdown',function(){did=false;clearTimeout(t);t=setTimeout(function(){did=true;race(d)},450)});['pointerup','pointercancel','pointerleave'].forEach(function(n){b.addEventListener(n,end)});
 b.addEventListener('contextmenu',function(e){e.preventDefault()});b.addEventListener('click',function(){if(!did)jump(d*10);did=false})}
function build(){panel=document.createElement('div');panel.setAttribute('data-mugibox','');parts={};
 parts.ep=press(panel,'Episodes','',function(){open=open==='eps'?false:'eps';menu()});parts.ep.setAttribute('data-ep','');parts.ep.hidden=true;
 var t=document.createElement('span');parts.time=t;panel.appendChild(t);
 parts.back=press(panel,'Back 10 seconds',icon(BACK),function(){});parts.back.style.left='calc(50% - 114px)';racer(parts.back,-1);
 parts.play=press(panel,'Play',icon(PLAY),function(){door.onmessage({data:'toggle:0'})});parts.play.style.left='calc(50% - 26px)';parts.play.firstChild.style.cssText='width:38px;height:38px';
 parts.forth=press(panel,'Forward 10 seconds',icon(FORTH),function(){});parts.forth.style.left='calc(50% + 62px)';racer(parts.forth,1);
 parts.next=press(panel,'Next episode',icon(NEXT),goNext);parts.next.hidden=true;
 // the site's own way out is under ours, so here is one (owner, Dec 25)
 parts.out=press(panel,'Leave full screen',icon(SMALL),function(){if(document.fullscreenElement)document.exitFullscreen();say('small:1')});parts.out.setAttribute('data-out','');parts.out.firstChild.style.cssText='width:34px;height:34px';
 parts.speed=press(panel,'Speed','',function(){open=open==='speed'?false:'speed';menu()});parts.speed.style.right='0px'}
// the color of the site's own line, so the picked speed belongs with it
function tint(){var c=null;if(line)[line].concat([].slice.call(line.querySelectorAll('*'))).some(function(e){var m=(getComputedStyle(e).backgroundColor.match(/[\d.]+/g)||[]).map(Number);if(m.length<3||m[3]===0)return false;if(Math.max(m[0],m[1],m[2])-Math.min(m[0],m[1],m[2])<70)return false;c='rgb('+m[0]+','+m[1]+','+m[2]+')';return true});return c}
function menu(){if(!panel)return;var m=panel.querySelector('section');if(m)m.remove();if(whole)whole[open?'setAttribute':'removeAttribute']('data-mugistay','');parts.time.hidden=open==='eps';parts.out.hidden=!!open;if(!open)return;
 if(open==='eps'){epMenu();return}
 m=document.createElement('section');m.setAttribute('role','menu');shut(m);var a=document.createElement('div'),b=document.createElement('div'),c=tint();
 PACES.forEach(function(s){var x=press(a,'Speed '+s,pace2(s),function(){open=false;menu();say('pick:'+s)});if(s===want){x.className='on';if(c)x.style.cssText='background:'+c+';color:#fff'}});m.appendChild(a);
 [['Previous episode',/\bprev/i],['Next episode',/\bnext/i]].forEach(function(n){var s=buttons(row).filter(function(q){return n[1].test(name(q))&&!q.disabled&&q.getAttribute('aria-disabled')!=='true'})[0];if(s)press(b,n[0],n[0],function(){open=false;menu();going();s.click()})});
 if(b.firstChild)m.appendChild(b);panel.appendChild(m)}
function epMenu(){var l=episodes(true);if(!l){open=false;menu();return}
 // a site that keeps the later ones folded: unfold them, once
 var more=[].slice.call(l.box.querySelectorAll('summary,button')).filter(function(b){return/\b(all|more)\b.*\bepisodes?\b/i.test(b.textContent)&&b.textContent.length<40})[0];
 if(more&&!l.box.hasAttribute('data-mugiopen')){l.box.setAttribute('data-mugiopen','');var d=more.closest('details'),n=more.textContent.match(/\d+/);if(!(d&&d.open)&&(!n||+n[0]>l.list.length)){more.click();setTimeout(function(){if(open==='eps')menu()},350)}}
 var m=document.createElement('section'),h=document.createElement('h6'),i=document.createElement('i'),g=document.createElement('div'),at=epNow(),c=tint(),on=null;m.className='eps';m.setAttribute('role','menu');shut(m);
 h.textContent='Episodes';i.textContent=String(l.list.length);h.appendChild(i);m.appendChild(h);m.appendChild(g);
 l.list.forEach(function(n){var x=press(g,'Episode '+n,String(n),function(){pickEp(n)});if(n===at){on=x;x.className='on';if(c)x.style.cssText='background:'+c+';color:#fff'}});
 m.style.maxHeight=Math.max(150,Math.min(340,box(row).top-34))+'px';panel.appendChild(m);if(on)m.scrollTop=Math.max(0,on.offsetTop-m.clientHeight/2)}
// five in a row also on a small phone: closer together, never on top of each other
function place(){var w=box(row).width,b=w<440?44:52,n=Math.min(144,w/2-52-b/2),f=Math.min(88,n-b),on=!parts.next.hidden;if(!on)f=Math.min(88,w/2-60-b/2);
 [[parts.back,-f],[parts.play,0],[parts.forth,f],[parts.next,n]].forEach(function(p){var l='calc(50% + '+Math.round(p[1]-b/2)+'px)';if(p[0].style.left!==l){p[0].style.left=l;p[0].style.width=b+'px'}})}
function fill(){if(!panel||!cur)return;function put2(e,k,x){if(e[k]!==x)e[k]=x}var s=Math.floor(cur.currentTime||0),m=Math.floor(s/60),h=Math.floor(m/60),z=function(n){return(n<10?'0':'')+n},off=cur.paused||cur.ended;
 var l=episodes(),e2=l?epNow():0,w2=e2?'EP '+e2:'EP';put2(parts.ep,'hidden',!l);put2(parts.ep,'textContent',w2);parts.ep.style.fontSize=w2.length>5?'15px':'';
 put2(parts.time,'textContent',(h?h+':'+z(m%60):m)+':'+z(s%60));put2(parts.speed,'textContent',pace2(want));put2(parts.speed,'hidden',!rateOk);put2(parts.back,'hidden',!seekOk);put2(parts.forth,'hidden',!seekOk);put2(parts.next,'hidden',!hasNext());place();
 var p=parts.play.firstChild.firstChild,d=off?PLAY:PAUSE;if(p.getAttribute('d')!==d){p.setAttribute('d',d);parts.play.setAttribute('aria-label',off?'Play':'Pause')}}
// away right after you press play, until you touch the screen or it stops; also when the site draws its row anew
function leave(on){gone=on;if(whole&&panel){if(on){open=false;menu();whole.setAttribute('data-mugiaway','')}else whole.removeAttribute('data-mugiaway')}}
function drop(){if(watch){watch.disconnect();watch=null}if(whole){whole.removeAttribute('data-mugiaway');whole.removeAttribute('data-mugistay')}if(row){row.removeAttribute('data-mugirow');if(row.getAttribute('data-mugipos')){row.style.removeProperty('position');row.removeAttribute('data-mugipos')}}if(panel)panel.remove();row=line=whole=panel=null;open=false}
function mine(){var v=cur&&cur.isConnected&&real(cur)?cur:null,fe=document.fullscreenElement,on=v&&(big||(fe&&fe!==v)),n=0;
 if(row&&(!on||!row.isConnected||!row.offsetWidth||!line.isConnected||(fe&&!fe.contains(row))))drop();
 if(v){var l=line||lineOf(v);n=l||v.controls?1:0;
  if(on&&!row&&l){var w=rowOf(v,l);if(w&&(!fe||fe.contains(w))&&document.adoptedStyleSheets){try{style();row=w;line=l;whole=l;while(whole.parentElement&&!whole.contains(row))whole=whole.parentElement;if(whole.contains(v))whole=row;
    if(getComputedStyle(row).position==='static'){row.style.setProperty('position','relative','important');row.setAttribute('data-mugipos','1')}
    build();watch=new MutationObserver(function(){if(row&&panel&&panel.parentElement!==row)mine()});watch.observe(row,{childList:true})}catch(x){drop()}}}
  if(row){if(panel.parentElement!==row)row.appendChild(panel);if(!row.hasAttribute('data-mugirow'))row.setAttribute('data-mugirow','');if(gone&&!whole.hasAttribute('data-mugiaway'))leave(true);n=2;fill()}
  if(n!==told2){told2=n;say('bar:'+n)}}}
setInterval(function(){if(document.hidden)return;begin();if(cur||row)mine()},250);
['timeupdate','seeked','ratechange','pause'].forEach(function(n){document.addEventListener(n,function(e){if(e.target===cur&&panel){if(n==='pause')leave(false);fill()}},true)});
document.addEventListener('play',function(e){if(e.target===cur){leave(true);mine();fill();setTimeout(mine,0);setTimeout(mine,80)}},true);
document.addEventListener('fullscreenchange',function(){mine()});
addEventListener('touchstart',function(e){asks++;wish=0;leave(false);if(open&&panel&&!panel.contains(e.target)){open=false;menu()}},{capture:true,passive:true});
var tap=null,timer=0;
function release(){clearTimeout(timer);if(!held)return false;held=false;pace(cur,want!==1?want:back);say('hold:0');return true}
// a small button or link of the site itself: that's not a tap on the video
function control(t,r){if(panel&&t&&panel.contains(t)&&t!==panel)return true;var c=t&&t.closest&&t.closest('button,a,input,select,textarea,[role=button],[role=slider],[role=menu]');if(!c)return false;var b=c.getBoundingClientRect();return b.width*b.height<r.width*r.height*.4}
document.addEventListener('touchstart',function(e){release();tap=null;if(e.touches.length!==1)return;
 var p=e.touches[0],v=find(p.clientX,p.clientY);if(!v)return;var r=box(v),t=(e.composedPath&&e.composedPath()[0])||e.target;if(control(t,r))return;
 fresh(v);if(!greeted){greeted=true;say('hi')}state(v);tap={x:p.clientX,y:p.clientY,at:Date.now(),v:v};
 if(rateOk&&!v.paused&&(p.clientX>r.left+r.width*.65||p.clientX<r.left+r.width*.35)&&p.clientY<r.top+r.height*.82)timer=setTimeout(function(){if(!tap||tap.v!==cur||cur.paused)return;back=cur.playbackRate;held=true;tries=0;say('hold:1');pace(cur,2)},450)
},{capture:true,passive:true});
document.addEventListener('touchmove',function(e){var p=e.touches[0];if(tap&&p&&Math.abs(p.clientX-tap.x)+Math.abs(p.clientY-tap.y)>14){tap=null;if(!held)clearTimeout(timer)}},{capture:true,passive:true});
document.addEventListener('touchend',function(e){var t=tap;tap=null;if(release()){if(e.cancelable)e.preventDefault();e.stopImmediatePropagation();return}
 if(t&&Date.now()-t.at<350)say('tap:'+can(t.v))},{capture:true,passive:false});
document.addEventListener('touchcancel',function(){tap=null;release()},true);
document.addEventListener('contextmenu',function(e){if(held)e.preventDefault()},true);
addEventListener('pagehide',function(){release();race(0)});
})()"""
}
