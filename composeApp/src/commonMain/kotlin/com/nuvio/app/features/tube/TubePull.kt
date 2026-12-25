package com.nuvio.app.features.tube

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import com.nuvio.app.core.ui.NuvioToastController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** One refresh at a time. What was on the screen stays there until something newer is in. */
internal class TubeRefresh(private val scope: CoroutineScope) {
    var busy by mutableStateOf(false)
        private set

    /** [ask] says whether YouTube answered. */
    fun go(ask: suspend () -> Boolean) {
        if (busy) return
        busy = true
        scope.launch {
            try {
                val ok = withTimeoutOrNull(30_000) { ask() } == true
                // an answer that comes at once would only make the circle jump
                delay(300)
                if (!ok) NuvioToastController.show("Couldn't refresh. Check your internet and try again.")
            } finally {
                busy = false
            }
        }
    }
}

@Composable
internal fun rememberTubeRefresh(): TubeRefresh {
    val scope = rememberCoroutineScope()
    return remember { TubeRefresh(scope) }
}

/** Pull down from the top to refresh (owner, Dec 25), as in Shorts. The circle comes out under [top]. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TubePull(refresh: TubeRefresh, top: Dp, onRefresh: () -> Unit, content: @Composable BoxScope.() -> Unit) {
    val pull = rememberPullToRefreshState()
    PullToRefreshBox(
        isRefreshing = refresh.busy, onRefresh = onRefresh, state = pull, modifier = Modifier.fillMaxSize(),
        indicator = {
            Box(Modifier.align(Alignment.TopCenter).padding(top = top)) {
                PullToRefreshDefaults.Indicator(state = pull, isRefreshing = refresh.busy, containerColor = TubeColors.Panel, color = TubeColors.Orange)
            }
        },
        content = content,
    )
}
