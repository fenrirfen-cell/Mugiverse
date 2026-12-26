package com.nuvio.app.features.tube

import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable

/**
 * Notifications in MugiTube (owner-approved mockup, Dec 24). They come from the list behind the bell on YouTube, so they
 * follow the bells you set there. This part decides; the phone's side is TubeNotices (Android).
 */
object TubeAlerts {
    /** What was already told, or was there before you switched it on. */
    @Serializable
    data class Kept(
        val known: List<String> = emptyList(),
        /** The channels (followed in MugiTube only) whose old videos are known. */
        val channels: List<String> = emptyList(),
        val started: Boolean = false,
        val looked: Long = 0,
        /** The last time the list behind the bell came. */
        val good: Long = 0,
        val problem: String = "",
    ) {
        fun with(ids: List<String>): Kept = copy(known = (ids + known).distinct().take(600))
    }

    private const val DAY = 86_400_000L

    /** Only what came since the last look: never a pile of old ones when you switch it on, and nothing twice. */
    fun fresh(items: List<TubeAlert>, kept: Kept, now: Long): List<TubeAlert> =
        if (!kept.started) emptyList() else items.filter { it.video.id !in kept.known && (it.at <= 0 || now - it.at < DAY) }.distinctBy { it.video.id }

    private fun plain(text: String): String = text.lowercase().filter { it.isLetterOrDigit() }

    /** The one that a notification of the YouTube app is about: the video's name stands in it. */
    fun about(items: List<TubeAlert>, words: List<String>): TubeAlert? {
        // "Wild Camp is live: Sleeping under..." is also looked at without the part before the name
        val said = words.flatMap { listOf(it, it.substringAfter(": ")) }.map(::plain).filter { it.isNotEmpty() }
        return items.firstOrNull { a -> plain(a.video.title).let { t -> t.length >= 4 && said.any { s -> s.contains(t) || (s.length >= 12 && t.startsWith(s)) } } }
    }

    /** What stands under the video's name. */
    fun line(a: TubeAlert): String = (if (a.video.members) "\u2605 Members only \u00b7 " else "") + when {
        a.live -> if (a.video.channel.isEmpty()) "Live now" else "${a.video.channel} is live now"
        a.video.channel.isEmpty() -> "New video"
        else -> "${a.video.channel} uploaded a video"
    }

    /** The line under the switches. */
    fun status(kept: Kept, signedIn: Boolean, soon: Boolean, clock: (Long) -> String): String = listOfNotNull(
        if (soon) null else "With \"Right away\" off, MugiTube looks about every 15 minutes. Your phone may wait a little longer to save battery.",
        if (!signedIn) "Sign in to YouTube to use your bells. Until then you only hear from channels you follow in MugiTube." else null,
        if (kept.looked > 0) "Last looked at ${clock(kept.looked)}." + (if (kept.problem.isEmpty()) "" else " YouTube didn't give the list: ${kept.problem}") else null,
    ).joinToString("\n\n")

    /**
     * Runs in a YouTube page, like [TubeMine.SCRIPT]. Asks for the list behind the bell the way YouTube's own page does,
     * in up to three ways, until one has something in it. [saved] is what it needs from a full page, kept from the last
     * time, so that a tiny page is enough. The answer waits in window.__mugi.
     */
    const val SCRIPT = """(function(saved){
var drop={trackingParams:1,contextualMenu:1,menu:1,rendererContext:1,recordClickEndpoint:1,loggingDirectives:1,accessibility:1};
function slim(k,v){return drop[k]?undefined:v}
function say(o){window.__mugi=JSON.stringify(o,slim)}
function cfg(k){var c=window.ytcfg;return c?(c.get?c.get(k):(c.data_||{})[k]):undefined}
function cookie(n){var m=document.cookie.match(new RegExp('(?:^|; )'+n+'=([^;]*)'));return m?m[1]:''}
function sign(name,value,at){return crypto.subtle.digest('SHA-1',new TextEncoder().encode(at+' '+value+' '+location.origin)).then(function(b){return name+' '+at+'_'+Array.prototype.map.call(new Uint8Array(b),function(x){return('0'+x.toString(16)).slice(-2)}).join('')})}
function find(root){var out=[],seen=0;
 (function go(n){if(!n||typeof n!=='object')return;
  if(Array.isArray(n)){n.forEach(go);return}
  for(var k in n){if(/^(compact)?notification(Renderer|ViewModel|ItemViewModel)$/i.test(k)){out.push(n[k])}
   else{if(/^(multiPageMenuRenderer|sectionListRenderer|itemSectionRenderer)$/.test(k))seen=1;go(n[k])}}})(root);
 return{alerts:out,list:seen}}
try{window.__mugi=null;
 var c=window.ytcfg?(cfg('INNERTUBE_CONTEXT')||{}).client:null;
 var me=c?{client:{hl:'en',gl:c.gl,clientName:c.clientName,clientVersion:c.clientVersion,userAgent:c.userAgent,timeZone:c.timeZone,utcOffsetMinutes:c.utcOffsetMinutes},number:cfg('INNERTUBE_CONTEXT_CLIENT_NAME')||2,visitor:cfg('VISITOR_DATA'),session:cfg('SESSION_INDEX'),page:cfg('DELEGATED_SESSION_ID')}:saved;
 if(!me||!me.client){say({error:'page'});return}
 var said=[],keys=[['SAPISIDHASH',cookie('SAPISID')||cookie('__Secure-3PAPISID')],['SAPISID1PHASH',cookie('__Secure-1PAPISID')],['SAPISID3PHASH',cookie('__Secure-3PAPISID')]].filter(function(k){return k[1]});
 function ask(path,web,more){var at=Math.floor(Date.now()/1000),client=Object.assign({},me.client);
  if(web){client.clientName='WEB';delete client.userAgent}
  var body=Object.assign({context:{client:client,user:me.page?{onBehalfOfUser:me.page}:{}}},more);
  return Promise.all(keys.map(function(k){return sign(k[0],k[1],at)})).then(function(a){
   var h={'Content-Type':'application/json','X-Origin':location.origin,'X-Goog-AuthUser':String(me.session||0),'X-Youtube-Client-Name':String(web?1:me.number),'X-Youtube-Client-Version':String(client.clientVersion)};
   if(a.length)h.Authorization=a.join(' ');
   if(me.visitor)h['X-Goog-Visitor-Id']=me.visitor;
   if(me.page)h['X-Goog-PageId']=me.page;
   return fetch(path+'?prettyPrint=false',{method:'POST',credentials:'include',headers:h,body:JSON.stringify(body)})
  }).then(function(r){said.push((web?'web ':'mobile ')+r.status);if(!r.ok)return null;return r.json()})}
 var menu='/youtubei/v1/notification/get_notification_menu',box={notificationsMenuRequestType:'NOTIFICATIONS_MENU_REQUEST_TYPE_INBOX'};
 var ways=[[menu,true,box],[menu,false,box],['/youtubei/v1/browse',false,{browseId:'FEnotifications_inbox'}]],out=null,known=0;
 (function next(i){
  if(i>=ways.length){if(out)say({alerts:[],signedIn:out,me:me});else say({error:'no list ('+said.join(', ')+')'});return}
  ask(ways[i][0],ways[i][1],ways[i][2]).then(function(j){
   if(!j){next(i+1);return}
   var w=((j.responseContext||{}).mainAppWebResponseContext||{}).loggedOut||/"logged_in","value":"0"/.test(JSON.stringify(j.responseContext||{}));
   if(w===true){say({alerts:[],signedIn:'false',me:me});return}
   var f=find(j);
   if(f.alerts.length){say({alerts:f.alerts.slice(0,40),signedIn:'true',me:me});return}
   if(f.list)out='true';next(i+1)
  }).catch(function(e){said.push(String(e).slice(0,40));next(i+1)})})(0);
}catch(e){say({error:String(e)})}
})"""
}

/** The phone's side of the notifications, filled in by the Android app. */
interface TubeAlertsPhone {
    val kept: StateFlow<TubeAlerts.Kept>
    /** Starts or stops looking, after a switch or the sign-in changed. */
    fun sync()
    /** MugiVerse may show notifications at all. */
    fun allowed(): Boolean
    suspend fun ask(): Boolean
    /** True once: Android's own question is only shown by itself the first time. */
    fun firstTime(): Boolean
    fun openNotificationSettings()
    /** "Right away": MugiVerse may see that the YouTube app got one. */
    fun hears(): Boolean
    fun openHearing()
    fun openAppInfo()
    fun clock(at: Long): String
}
