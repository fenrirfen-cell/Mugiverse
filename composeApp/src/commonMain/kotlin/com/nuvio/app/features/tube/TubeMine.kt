package com.nuvio.app.features.tube

import com.nuvio.app.voyage.nowMs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Your own YouTube: what it picks for you and what you watched, as long as you're signed in in MugiTube (owner's OK,
 * Dec 24). It opens the same page a browser would and reads the list in it. It never changes anything there, and asks
 * only when you open or scroll a page.
 */
object TubeMine {
    const val HOME = "home"
    const val HISTORY = "history"
    /** New videos of the channels you follow, and those channels: for [TubeSubs]. */
    const val SUBS = "subscriptions"
    const val CHANNELS = "channels"

    fun page(what: String): String = TubeRules.SITE + (if (what == HOME) "" else "feed/$what") + "?hl=en"

    /**
     * Runs in YouTube's page. Picks the videos, channels and headings out of what the page came with, or asks YouTube for the
     * next part the way the page itself does. Ads and Shorts are left out. The answer waits in window.__mugi.
     */
    const val SCRIPT = """(function(what,more){
var skip=/^(adSlot|inFeedAd|promoted|compactPromoted|searchPyv|bannerPromo|statementBanner|reelShelf|reelItem|shorts|gridShelf|miniplayer|engagementPanels|topbar)/i,
old={videoRenderer:1,compactVideoRenderer:1,videoWithContextRenderer:1,gridVideoRenderer:1,playlistVideoRenderer:1},
followed={channelListItemRenderer:1,channelRenderer:1,gridChannelRenderer:1,compactChannelRenderer:1},
feeds={history:'FEhistory',subscriptions:'FEsubscriptions',channels:'FEchannels'},
drop={trackingParams:1,menu:1,rendererContext:1,itemPlayback:1,inlinePlaybackEndpoint:1,richThumbnail:1,topStandaloneBadge:1,accessibilityContext:1,loggingDirectives:1,buttons:1,subscribeButton:1};
function words(t){return t?(t.simpleText||t.content||(t.runs||[]).map(function(r){return r.text}).join('')):''}
function slim(k,v){return drop[k]?undefined:v}
function say(o){window.__mugi=JSON.stringify(o,slim)}
function read(root){var rows=[],next='';
 function go(n){if(!n||typeof n!=='object')return;
  if(Array.isArray(n)){for(var i=0;i<n.length;i++)go(n[i]);return}
  if(n.itemSectionRenderer){var s=n.itemSectionRenderer,h=s.header&&(s.header.itemSectionHeaderRenderer||{}).title;if(h)rows.push({h:words(h)})}
  for(var k in n){var v=n[k];if(skip.test(k))continue;
   if(k==='lockupViewModel')rows.push({l:v});
   else if(old[k])rows.push({v:v});
   else if(followed[k]){if(what==='channels')rows.push({c:v})}
   else if(k==='continuationItemRenderer'){var c=v.continuationEndpoint||(v.button&&v.button.buttonRenderer&&v.button.buttonRenderer.command);c=c&&(c.continuationCommand||((c.commandExecutorCommand||{}).commands||[]).map(function(x){return x.continuationCommand}).filter(Boolean)[0]);if(c&&c.token)next=c.token}
   else if(k==='nextContinuationData'){if(v&&v.continuation)next=v.continuation}
   else go(v)}}
 go(root);return{rows:rows,more:next}}
function cfg(k){var c=window.ytcfg;return c?(c.get?c.get(k):(c.data_||{})[k]):undefined}
function cookie(n){var m=document.cookie.match(new RegExp('(?:^|; )'+n+'=([^;]*)'));return m?m[1]:''}
function done(o){o.signedIn=cfg('LOGGED_IN')!==false;say(o)}
function sign(name,value,at){return crypto.subtle.digest('SHA-1',new TextEncoder().encode(at+' '+value+' '+location.origin)).then(function(b){return name+' '+at+'_'+Array.prototype.map.call(new Uint8Array(b),function(x){return('0'+x.toString(16)).slice(-2)}).join('')})}
function ask(){var at=Math.floor(Date.now()/1000),body={context:cfg('INNERTUBE_CONTEXT')};
 if(!body.context){say({error:'page'});return}
 if(more)body.continuation=more;else body.browseId=feeds[what]||'FEwhat_to_watch';
 var keys=[['SAPISIDHASH',cookie('SAPISID')||cookie('__Secure-3PAPISID')],['SAPISID1PHASH',cookie('__Secure-1PAPISID')],['SAPISID3PHASH',cookie('__Secure-3PAPISID')]].filter(function(k){return k[1]});
 Promise.all(keys.map(function(k){return sign(k[0],k[1],at)})).then(function(a){
  var h={'Content-Type':'application/json','X-Origin':location.origin,'X-Goog-AuthUser':String(cfg('SESSION_INDEX')||0),'X-Youtube-Client-Name':String(cfg('INNERTUBE_CONTEXT_CLIENT_NAME')||2),'X-Youtube-Client-Version':String(cfg('INNERTUBE_CONTEXT_CLIENT_VERSION')||body.context.client.clientVersion)};
  if(a.length)h.Authorization=a.join(' ');
  if(cfg('VISITOR_DATA'))h['X-Goog-Visitor-Id']=cfg('VISITOR_DATA');
  if(cfg('DELEGATED_SESSION_ID'))h['X-Goog-PageId']=cfg('DELEGATED_SESSION_ID');
  return fetch('/youtubei/v1/browse?prettyPrint=false',{method:'POST',credentials:'include',headers:h,body:JSON.stringify(body)})
 }).then(function(r){if(!r.ok)throw r.status;return r.json()}).then(function(j){done(read(j))}).catch(function(e){say({error:String(e)})})}
try{window.__mugi=null;
 if(more){ask();return}
 var d=window.ytInitialData;if(typeof d==='string')d=JSON.parse(d);
 var there=(what!=='subscriptions'&&what!=='channels')||location.pathname.indexOf('/feed/'+what)===0;
 var a=d&&there?read(d):null;
 if(a&&a.rows.some(function(r){return what==='channels'?(r.c||(r.l&&/CHANNEL/.test(r.l.contentType))):(r.l||r.v)}))done(a);else ask();
}catch(e){say({error:String(e)})}
})"""

    // --- your history, for its page

    data class State(val rows: List<TubeMineRow> = emptyList(), val more: String? = null, val loading: Boolean = false, val failed: Boolean = false, /** Why, in a few words. */ val why: String = "", val asked: Boolean = false)

    private const val FRESH = 2 * 60_000L
    private val _history = MutableStateFlow(State())
    val history: StateFlow<State> = _history.asStateFlow()
    private val turn = Mutex()
    private var at = 0L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /** Goes on when you leave the page, so coming back finds it ready. */
    suspend fun refresh(force: Boolean = false) = scope.launch { first(force) }.join()

    private suspend fun first(force: Boolean) = turn.withLock {
        val ask = TubeBridge.mine ?: return@withLock
        val s = _history.value
        if (!force && s.asked && !s.failed && nowMs() - at in 0..FRESH) return@withLock
        load(s) { ask(HISTORY, null).let { p -> State(p.rows, p.more, asked = true) } }
        at = nowMs()
    }

    suspend fun more() = turn.withLock {
        val ask = TubeBridge.mine ?: return@withLock
        val s = _history.value
        val from = s.more ?: return@withLock
        load(s) {
            val p = ask(HISTORY, from)
            // a day that goes on has no heading of its own
            val last = s.rows.lastOrNull()?.day.orEmpty()
            val rows = (s.rows + p.rows.map { if (it.day.isEmpty()) it.copy(day = last) else it }).distinctBy { it.day + it.video.id }
            State(rows, p.more?.takeIf { rows.size > s.rows.size }, asked = true)
        }
    }

    private suspend fun load(before: State, block: suspend () -> State) {
        _history.value = before.copy(loading = true, failed = false)
        try {
            _history.value = block()
        } catch (e: CancellationException) {
            _history.value = before
            throw e
        } catch (e: Exception) {
            _history.value = before.copy(loading = false, failed = true, why = e.message.orEmpty().take(60), asked = true)
        }
    }

    /** Signed out, or someone else signed in. */
    fun forget() { _history.value = State(); at = 0L }

    /**
     * YouTube's days with what only MugiTube knows put in, on top of its day: it isn't in your YouTube history (yet).
     * Days YouTube hasn't shown yet wait until you scroll there.
     */
    fun days(s: State, watched: List<TubeWatched>, today: Long, dayOf: (Long) -> Long): List<Pair<String, List<TubeMineRow>>> {
        val there = s.rows.map { it.video.id }.toSet()
        val here = watched.filter { it.video.id !in there }.map { w -> TubeMineRow(if (w.at <= 0) EARLIER else TubeRules.dayName(dayOf(w.at), today), w.video, w.part) }.groupBy { it.day }
        val theirs = s.rows.groupBy { it.day.ifEmpty { EARLIER } }
        val names = (listOf("Today", "Yesterday") + theirs.keys + if (s.more == null) here.keys.toList() else emptyList()).distinct()
        return names.map { it to here[it].orEmpty() + theirs[it].orEmpty() }.filter { it.second.isNotEmpty() }
    }

    private const val EARLIER = "Earlier"
}
