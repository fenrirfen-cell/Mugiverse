package com.mugiverse.community.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.mugiverse.community.state.CommunityController
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

/** Pull down to read again; also reads again by itself when the app comes back on screen. */
@Composable
internal fun Refreshable(controller: CommunityController, modifier: Modifier = Modifier, onRefresh: suspend () -> Unit, content: @Composable () -> Unit) {
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(controller) { controller.woke.drop(1).collect { onRefresh() } }
    PullToRefreshBox(
        isRefreshing = busy,
        onRefresh = {
            busy = true
            scope.launch {
                try {
                    onRefresh()
                } finally {
                    busy = false
                }
            }
        },
        modifier = modifier,
    ) { Box { content() } }
}
