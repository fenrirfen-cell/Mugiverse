package com.nuvio.app.features.shorts

/**
 * Speed and skipping for the videos in Shorts (owner, Dec 23). The players belong to the sites, so [script] runs in every
 * part of the page, finds the video, and talks with the app in short words. It says when you tapped the video, when you
 * hold its right side (2x), and what the player allows; the app answers with "rate:1.5" or "skip:10". Nothing else about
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
    }

    /** What the page said; anything unexpected is ignored (a site can talk here too). */
    fun read(text: String?): Said? = when (text) {
        "hi" -> Said.Hello
        "hold:1" -> Said.Holding(true)
        "hold:0" -> Said.Holding(false)
        else -> text?.takeIf { it.length == 6 || it.length == 7 }?.let { t ->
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
 fresh(v);if(!greeted){greeted=true;say('hi')}
 if(held||want!==1)pace(v,held?2:want)}
['loadedmetadata','play','playing'].forEach(function(n){document.addEventListener(n,started,true)});
door.onmessage=function(e){var m=String(e.data).split(':'),n=parseFloat(m[1]);if(!isFinite(n))return;
 if(m[0]==='rate'){var was=want;want=Math.min(4,Math.max(.25,n));var v=real(cur)?cur:find();if(v){fresh(v);if(!held&&(want!==1||was!==1))pace(v,want)}}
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
 fresh(v);if(!greeted){greeted=true;say('hi')}tap={x:p.clientX,y:p.clientY,at:Date.now(),v:v};
 if(rateOk&&!v.paused&&p.clientX>r.left+r.width*.6&&p.clientY<r.top+r.height*.82)timer=setTimeout(function(){if(!tap||tap.v!==cur||cur.paused)return;back=cur.playbackRate;held=true;tries=0;say('hold:1');pace(cur,2)},450)
},{capture:true,passive:true});
document.addEventListener('touchmove',function(e){var p=e.touches[0];if(tap&&p&&Math.abs(p.clientX-tap.x)+Math.abs(p.clientY-tap.y)>14){tap=null;if(!held)clearTimeout(timer)}},{capture:true,passive:true});
document.addEventListener('touchend',function(e){var t=tap;tap=null;if(release()){if(e.cancelable)e.preventDefault();e.stopImmediatePropagation();return}
 if(t&&Date.now()-t.at<350)say('tap:'+can(t.v))},{capture:true,passive:false});
document.addEventListener('touchcancel',function(){tap=null;release()},true);
document.addEventListener('contextmenu',function(e){if(held)e.preventDefault()},true);
addEventListener('pagehide',release);
})()"""
}
