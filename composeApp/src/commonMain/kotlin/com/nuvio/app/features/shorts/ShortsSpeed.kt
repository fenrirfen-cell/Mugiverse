package com.nuvio.app.features.shorts

/**
 * Speed and skipping for the videos in Shorts (owner, Dec 23). The players belong to the sites, so [script] runs in every
 * part of the page, finds the video, and talks with the app in short words. It says when you tapped the video, when you
 * hold its left or right side (2x), and what the player allows; the app answers with "rate:1.5" or "skip:10", "full:1" (fill the screen as soon as it plays, owner Dec 24), "full:2" (fill it now, you tapped the button), "toggle:0" (play or pause) "scan:1" (race forward until "scan:0") or "seek:63.5" (go to that second). Nothing else about
 * the page is passed on.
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
        /** Where the video is, and how long it is, in seconds. */
        data class Time(val at: Int, val of: Int) : Said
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
        "here:1" -> Said.Here(true)
        "here:0" -> Said.Here(false)
        else -> if (text?.startsWith("time:") == true) time(text) else if (text?.startsWith("moved:") == true) text.drop(6).takeIf { it.length <= 6 }?.toIntOrNull()?.let(Said::Moved) else text?.takeIf { it.length == 6 || it.length == 7 }?.let { t ->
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
    fun script(door: String): String = SCRIPT.replace("@DOOR@", door.filter { it.isLetterOrDigit() })

    private const val SCRIPT = """(function(){
var KEY=Symbol.for('mugi.speed');if(window[KEY])return;window[KEY]=1;
var door=window['@DOOR@'];if(!door)return;
var want=1,held=false,back=1,rateOk=true,seekOk=true,cur=null,tries=0,greeted=false;
function say(m){try{door.postMessage(m)}catch(x){}}
function box(v){return v.getBoundingClientRect()}
// the real player: not a live stream, not a small preview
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
function intact(){return node&&node.isConnected&&kept.every(function(k){return k[0].isConnected&&k[0].style.getPropertyValue(k[1])===k[4]})}
function tellUp(on){if(window.parent!==window)try{window.parent.postMessage('@DOOR@:'+on,'*')}catch(x){}}
function grow(v){if(!full||!v)return;if(!big||node!==v||!intact())lay(v);if(!big){big=true;say('full:1')}tellUp(1)}
function shrink(){over=0;asked=false;undo();if(big){big=false;say('full:0');tellUp(0)}}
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
 if(big){if(h&&!cur.ended){over=0;grow(cur)}else if(++over>2)shrink()}},1000);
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
 if(m[0]==='full'){full=n>0;if(!full){shrink();return}var y=real(cur)?cur:find();if(!y)return;
  // the button works on a paused video too
  if(n>1){fresh(y);asked=true;undo();grow(y)}else if(!y.paused){fresh(y);grow(y)}return}
 if(m[0]==='time'){clock='';time(real(cur)?cur:find());return}
 if(m[0]==='seek'){var k=real(cur)?cur:find();if(!k||!k.seekable||!k.seekable.length)return;fresh(k);var b0=k.currentTime,t0=Math.max(k.seekable.start(0),Math.min(k.seekable.end(k.seekable.length-1)-.3,n));
  try{k.currentTime=t0}catch(x){}
  if(Math.abs(t0-b0)>4)setTimeout(function(){if(k===cur&&!k.seeking&&Math.abs(k.currentTime-b0)<2){seekOk=false;say('caps:'+can(k))}},900);return}
 if(m[0]==='toggle'){var g=real(cur)?cur:find();if(!g)return;fresh(g);if(g.paused||g.ended){var q=g.play();if(q&&q.catch)q.catch(function(){told=null;state(g)})}else g.pause();return}
 if(m[0]==='skip'){var w=real(cur)?cur:find();if(!w||!w.seekable||!w.seekable.length)return;fresh(w);
  var from=w.currentTime,to=Math.max(w.seekable.start(0),Math.min(w.seekable.end(w.seekable.length-1)-.3,from+n));if(Math.abs(to-from)<.2)return;
  try{w.currentTime=to}catch(x){}
  if(Math.abs(to-from)>4)setTimeout(function(){if(w===cur&&!w.seeking&&Math.abs(w.currentTime-from)<2){seekOk=false;say('caps:'+can(w))}},900)}};
var tap=null,timer=0;
function release(){clearTimeout(timer);if(!held)return false;held=false;pace(cur,want!==1?want:back);say('hold:0');return true}
// a small button or link of the site itself: that's not a tap on the video
function control(t,r){var c=t&&t.closest&&t.closest('button,a,input,select,textarea,[role=button],[role=slider],[role=menu]');if(!c)return false;var b=c.getBoundingClientRect();return b.width*b.height<r.width*r.height*.4}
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
