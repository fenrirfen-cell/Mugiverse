package com.mugiverse.community.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mugiverse.community.api.CommunityException
import com.mugiverse.community.model.AppealItem
import com.mugiverse.community.model.AuditEntry
import com.mugiverse.community.model.Decision
import com.mugiverse.community.model.FilterTerms
import com.mugiverse.community.model.Me
import com.mugiverse.community.model.MemberDetail
import com.mugiverse.community.model.MemberSummary
import com.mugiverse.community.model.ModOverview
import com.mugiverse.community.model.ReportDetail
import com.mugiverse.community.model.ReportSummary
import com.mugiverse.community.state.CommunityController
import kotlinx.coroutines.launch

private sealed interface ModPage {
    data object Overview : ModPage
    data class Report(val id: String) : ModPage
    data object Members : ModPage
    data class Member(val publicId: String) : ModPage
    data object Appeals : ModPage
    data object Filters : ModPage
    data object Audit : ModPage
}

/**
 * Owner/moderator tools. Opening needs a fresh confirmation (screen lock or strong biometric) and
 * the server re-checks role and confirmation on every request; nothing here relies on the app alone.
 */
@Composable
internal fun ModerationCenter(controller: CommunityController, me: Me, back: () -> Unit) {
    var confirmed by remember { mutableStateOf(false) }
    var page by remember { mutableStateOf<ModPage>(ModPage.Overview) }
    var message by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val owner = me.role == "owner"

    fun goBack() {
        page = when (page) {
            is ModPage.Report -> ModPage.Overview
            is ModPage.Member -> ModPage.Members
            ModPage.Overview -> {
                back()
                ModPage.Overview
            }
            else -> ModPage.Overview
        }
    }
    fun act(block: suspend () -> Unit) {
        scope.launch {
            try {
                block()
                message = null
            } catch (e: CommunityException) {
                if (e.code == "step_up") confirmed = false
                message = e.message
            }
        }
    }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { goBack() }) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = CommunityGlass.Text) }
            Column(Modifier.weight(1f)) {
                Text("Community Moderation Center", color = CommunityGlass.Text, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                Text(if (owner) "Owner access" else "Moderator access", color = CommunityGlass.TextMuted, fontSize = 13.sp)
            }
        }
        message?.let { Notice(it, warning = true) }
        if (!confirmed) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Confirm it's you to continue. Your phone will ask for your screen lock or fingerprint.", color = CommunityGlass.TextMuted)
                GlassButton("Confirm", Modifier.fillMaxWidth()) {
                    act { confirmed = controller.stepUp().also { if (!it) message = "Not confirmed." } }
                }
            }
            return@Column
        }
        when (val p = page) {
            ModPage.Overview -> Overview(controller, owner, onOpen = { page = it }, act = ::act)
            is ModPage.Report -> ReportReview(controller, p.id, act = ::act, done = { page = ModPage.Overview })
            ModPage.Members -> Members(controller, onOpen = { page = ModPage.Member(it) }, act = ::act)
            is ModPage.Member -> MemberEnforcement(controller, p.publicId, owner, act = ::act)
            ModPage.Appeals -> Appeals(controller, act = ::act)
            ModPage.Filters -> Filters(controller, act = ::act)
            ModPage.Audit -> Audit(controller, owner, act = ::act)
        }
    }
}

@Composable
private fun Tile(label: String, value: String, danger: Boolean = false, modifier: Modifier = Modifier) {
    Column(modifier.widthIn(min = 80.dp).smokedGlass().padding(12.dp)) {
        Text(label, color = CommunityGlass.TextMuted, fontSize = 13.sp)
        Text(value, color = if (danger) CommunityGlass.Danger else CommunityGlass.Text, fontSize = 26.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun NavRow(title: String, subtitle: String, danger: Boolean = false, onClick: () -> Unit) {
    Column(
        Modifier.padding(horizontal = 16.dp, vertical = 4.dp).fillMaxWidth().heightIn(min = 56.dp).smokedGlass().clickable(role = Role.Button, onClick = onClick).padding(14.dp),
    ) {
        Text(title, color = if (danger) CommunityGlass.Danger else CommunityGlass.Text, fontWeight = FontWeight.SemiBold)
        Text(subtitle, color = CommunityGlass.TextMuted, fontSize = 13.sp)
    }
}

@Composable
private fun Overview(controller: CommunityController, owner: Boolean, onOpen: (ModPage) -> Unit, act: (suspend () -> Unit) -> Unit) {
    var overview by remember { mutableStateOf<ModOverview?>(null) }
    var queue by remember { mutableStateOf<List<ReportSummary>>(emptyList()) }
    var confirmEmergency by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        act {
            overview = controller.call { it.overview() }
            queue = controller.call { it.reports() }
        }
    }
    Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
        val o = overview
        if (o == null) {
            Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = CommunityGlass.IceBlue) }
        } else {
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Tile("Pending reports", o.pendingReports.toString())
                Tile("Urgent", o.urgentReports.toString(), danger = o.urgentReports > 0)
                Tile("Active members", o.activeMembers.toString())
                Tile("Suspended", o.suspended.toString(), danger = o.suspended > 0)
                Tile("Appeals", o.openAppeals.toString())
            }
            if (o.emergency) Notice("Emergency lockdown is ON. Members can't use Community.", warning = true)
        }
        SectionTitle("Report queue (${queue.size})")
        if (queue.isEmpty()) Notice("Nothing to review right now.")
        queue.take(20).forEach { r ->
            NavRow(
                (if (r.urgent) "URGENT · " else "") + r.category.replace('_', ' ').replaceFirstChar { it.uppercase() },
                listOfNotNull(r.target?.handle?.let { "@$it" }, r.roomId).joinToString(" · "),
                danger = r.urgent,
            ) { onOpen(ModPage.Report(r.id)) }
        }
        SectionTitle("Tools")
        NavRow("Manage members", "Find members, see enforcement history, take action") { onOpen(ModPage.Members) }
        NavRow("Appeals", "Review and decide member appeals") { onOpen(ModPage.Appeals) }
        NavRow("Content filters", "Blocked and review words for each area") { onOpen(ModPage.Filters) }
        NavRow("Enforcement history", "Audit trail of every moderation action") { onOpen(ModPage.Audit) }
        if (owner) {
            NavRow("Emergency lockdown", if (o?.emergency == true) "Turn Community back on" else "Pause Community for everyone (owner only)", danger = true) {
                confirmEmergency = true
            }
        }
    }
    if (confirmEmergency) {
        val on = overview?.emergency != true
        AlertDialog(
            onDismissRequest = { confirmEmergency = false },
            containerColor = CommunityGlass.Background,
            title = { Text(if (on) "Pause Community?" else "Turn Community back on?", color = CommunityGlass.Text) },
            text = {
                Text(
                    if (on) "Everyone else is signed out and no one can post until you turn it back on. The rest of MugiVerse keeps working."
                    else "Members will be able to sign in and post again.",
                    color = CommunityGlass.TextMuted,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmEmergency = false
                    act {
                        controller.call { it.emergency(on) }
                        overview = controller.call { it.overview() }
                    }
                }) { Text("Confirm", color = CommunityGlass.Danger) }
            },
            dismissButton = { TextButton(onClick = { confirmEmergency = false }) { Text("Cancel", color = CommunityGlass.TextMuted) } },
        )
    }
}

@Composable
private fun ReportReview(controller: CommunityController, id: String, act: (suspend () -> Unit) -> Unit, done: () -> Unit) {
    var detail by remember { mutableStateOf<ReportDetail?>(null) }
    var pending by remember { mutableStateOf<String?>(null) }
    var serious by remember { mutableStateOf(false) }
    var reason by remember { mutableStateOf("") }
    LaunchedEffect(id) { act { detail = controller.call { it.report(id) } } }
    val d = detail ?: return
    Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text((if (d.urgent) "Urgent · " else "") + "Report ${d.id.take(6)}", color = if (d.urgent) CommunityGlass.Danger else CommunityGlass.Text, fontWeight = FontWeight.Bold)
        d.target?.let { Row(verticalAlignment = Alignment.CenterVertically) { PresetAvatar(it.avatar, 36.dp); Text("  @${it.handle}", color = CommunityGlass.Text) } }
        Column(Modifier.fillMaxWidth().smokedGlass().padding(12.dp)) {
            Text("Reported message", color = CommunityGlass.TextMuted, fontSize = 13.sp)
            Text(d.excerpt ?: "(no message text)", color = CommunityGlass.Text)
        }
        Column(Modifier.fillMaxWidth().smokedGlass().padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Context", color = CommunityGlass.TextMuted, fontSize = 13.sp)
            Text("Reason: ${d.category.replace('_', ' ')}", color = CommunityGlass.Text)
            d.note?.let { Text("Reporter's note: $it", color = CommunityGlass.Text) }
            Text("Active strikes: ${d.targetActiveStrikes} · Other reports: ${d.targetOtherReports}", color = CommunityGlass.Text)
            d.suggestion?.let { Text("Policy ladder suggests: ${it.action.replace('_', ' ')} (strike ${it.strikes})", color = CommunityGlass.IceBlue) }
        }
        OutlinedTextField(value = reason, onValueChange = { reason = it.take(300) }, label = { Text("Reason shown to the member") }, colors = glassFieldColors(), modifier = Modifier.fillMaxWidth())
        Row(verticalAlignment = Alignment.CenterVertically) {
            Switch(checked = serious, onCheckedChange = { serious = it }, colors = SwitchDefaults.colors(checkedTrackColor = CommunityGlass.Danger))
            Text("  Serious violation (kept separately, doesn't expire)", color = CommunityGlass.Text, fontSize = 14.sp)
        }
        Text("Actions need your confirmation and follow the enforcement ladder.", color = CommunityGlass.TextMuted, fontSize = 13.sp)
        listOf(
            "dismiss" to "Dismiss report", "remove" to "Remove message", "warn" to "Warn", "mute" to "Mute 24h",
            "suspend" to "Suspend 7 days", "protective" to "Protective suspension", "ban" to "Ban",
        ).chunked(2).forEach { pair ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                pair.forEach { (key, label) ->
                    GlassButton(label, Modifier.weight(1f), danger = key in setOf("suspend", "protective", "ban")) { pending = key }
                }
            }
        }
    }
    pending?.let { action ->
        AlertDialog(
            onDismissRequest = { pending = null },
            containerColor = CommunityGlass.Background,
            title = { Text("Confirm: ${action.replaceFirstChar { it.uppercase() }}", color = CommunityGlass.Text) },
            text = { Text(if (action == "ban") "A ban is permanent until reversed on appeal." else "The member is told the reason and can appeal.", color = CommunityGlass.TextMuted) },
            confirmButton = {
                TextButton(onClick = {
                    pending = null
                    act {
                        controller.call {
                            it.decide(id, Decision(decision = action, reason = reason.ifBlank { null }, severity = if (serious) "serious" else "ordinary", confirm = true))
                        }
                        done()
                    }
                }) { Text("Confirm", color = CommunityGlass.IceBlue) }
            },
            dismissButton = { TextButton(onClick = { pending = null }) { Text("Cancel", color = CommunityGlass.TextMuted) } },
        )
    }
}

@Composable
private fun Members(controller: CommunityController, onOpen: (String) -> Unit, act: (suspend () -> Unit) -> Unit) {
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<MemberSummary>>(emptyList()) }
    LaunchedEffect(query) { if (query.length >= 2) act { results = controller.call { it.members(query) } } }
    Column(Modifier.verticalScroll(rememberScrollState())) {
        OutlinedTextField(
            value = query,
            onValueChange = { query = it.take(30) },
            label = { Text("Search by username") },
            singleLine = true,
            colors = glassFieldColors(),
            modifier = Modifier.padding(16.dp).fillMaxWidth(),
        )
        results.forEach { m ->
            Row(
                Modifier.padding(horizontal = 16.dp, vertical = 4.dp).fillMaxWidth().smokedGlass().clickable { onOpen(m.id) }.padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PresetAvatar(m.avatar, 36.dp)
                Text("  @${m.handle}", color = CommunityGlass.Text, modifier = Modifier.weight(1f))
                Text(m.status, color = if (m.status == "active") CommunityGlass.TextMuted else CommunityGlass.Warning, fontSize = 13.sp)
            }
        }
    }
}

@Composable
private fun MemberEnforcement(controller: CommunityController, publicId: String, owner: Boolean, act: (suspend () -> Unit) -> Unit) {
    var member by remember { mutableStateOf<MemberDetail?>(null) }
    var pending by remember { mutableStateOf<String?>(null) }
    var reason by remember { mutableStateOf("") }
    LaunchedEffect(publicId) { act { member = controller.call { it.member(publicId) } } }
    val m = member ?: return
    Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            PresetAvatar(m.avatar, 56.dp)
            Column(Modifier.padding(start = 12.dp).weight(1f)) {
                Text("@${m.handle}", color = CommunityGlass.Text, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Text("${m.role.replaceFirstChar { it.uppercase() }} · ${m.status}", color = CommunityGlass.TextMuted)
            }
            Text("Strikes: ${m.activeStrikes}", color = if (m.activeStrikes > 0) CommunityGlass.Warning else CommunityGlass.TextMuted)
        }
        Text("Policy ladder: Warning → 24h mute → 7-day suspension → ban after review. Next: ${m.suggestion.action.replace('_', ' ')}.", color = CommunityGlass.IceBlue, fontSize = 13.sp)
        Text("Enforcement history", color = CommunityGlass.Text, fontWeight = FontWeight.SemiBold)
        if (m.history.isEmpty()) Text("No actions.", color = CommunityGlass.TextMuted)
        m.history.forEach { h ->
            Column(Modifier.fillMaxWidth().smokedGlass().padding(10.dp)) {
                Text(h.kind.replaceFirstChar { it.uppercase() } + if (h.reversed) " (reversed)" else "", color = CommunityGlass.Text, fontWeight = FontWeight.SemiBold)
                Text(h.reason, color = CommunityGlass.TextMuted, fontSize = 13.sp)
            }
        }
        OutlinedTextField(value = reason, onValueChange = { reason = it.take(300) }, label = { Text("Reason") }, colors = glassFieldColors(), modifier = Modifier.fillMaxWidth())
        listOf("warn" to "Warn", "mute" to "Mute 24h", "suspend" to "Suspend 7 days", "ban" to "Ban", "lift" to "Lift restriction").chunked(2).forEach { pair ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                pair.forEach { (key, label) -> GlassButton(label, Modifier.weight(1f), danger = key == "ban" || key == "suspend") { pending = key } }
            }
        }
        if (owner && m.role != "owner") {
            GlassButton(if (m.role == "moderator") "Remove moderator role" else "Make moderator", Modifier.fillMaxWidth()) {
                act {
                    controller.call { it.setRole(publicId, if (m.role == "moderator") "member" else "moderator") }
                    member = controller.call { it.member(publicId) }
                }
            }
            if (m.role == "moderator") {
                TextButton(onClick = { act { controller.call { it.resetModeratorKey(publicId) } } }) { Text("Reset their confirmation key", color = CommunityGlass.TextMuted) }
            }
        }
    }
    pending?.let { action ->
        AlertDialog(
            onDismissRequest = { pending = null },
            containerColor = CommunityGlass.Background,
            title = { Text("Confirm: ${action.replaceFirstChar { it.uppercase() }} @${m.handle}", color = CommunityGlass.Text) },
            confirmButton = {
                TextButton(onClick = {
                    pending = null
                    act { member = controller.call { it.actOnMember(publicId, action, reason.ifBlank { "Community rules" }, confirm = true) } }
                }) { Text("Confirm", color = CommunityGlass.IceBlue) }
            },
            dismissButton = { TextButton(onClick = { pending = null }) { Text("Cancel", color = CommunityGlass.TextMuted) } },
        )
    }
}

@Composable
private fun Appeals(controller: CommunityController, act: (suspend () -> Unit) -> Unit) {
    var appeals by remember { mutableStateOf<List<AppealItem>>(emptyList()) }
    LaunchedEffect(Unit) { act { appeals = controller.call { it.appeals() } } }
    Column(Modifier.verticalScroll(rememberScrollState())) {
        if (appeals.isEmpty()) Notice("No open appeals.")
        appeals.forEach { a ->
            Column(Modifier.padding(horizontal = 16.dp, vertical = 6.dp).fillMaxWidth().smokedGlass().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("@${a.member.handle} · ${a.action.kind}", color = CommunityGlass.Text, fontWeight = FontWeight.SemiBold)
                Text("Decision: ${a.action.reason}", color = CommunityGlass.TextMuted, fontSize = 13.sp)
                Text("Appeal: ${a.text}", color = CommunityGlass.Text)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GlassButton("Keep decision", Modifier.weight(1f)) {
                        act {
                            controller.call { it.decideAppeal(a.id, reverse = false, note = null) }
                            appeals = controller.call { it.appeals() }
                        }
                    }
                    GlassButton("Reverse", Modifier.weight(1f)) {
                        act {
                            controller.call { it.decideAppeal(a.id, reverse = true, note = null) }
                            appeals = controller.call { it.appeals() }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Filters(controller: CommunityController, act: (suspend () -> Unit) -> Unit) {
    var area by remember { mutableStateOf("general") }
    var block by remember { mutableStateOf("") }
    var review by remember { mutableStateOf("") }
    LaunchedEffect(area) {
        act {
            val all = controller.call { it.filters() }
            val terms = if (area == "general") all.general else all.mature
            block = terms.block.joinToString("\n")
            review = terms.review.joinToString("\n")
        }
    }
    Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GlassPill("General", area == "general") { area = "general" }
            GlassPill("Mature", area == "mature") { area = "mature" }
        }
        Text("One word or phrase per line. Look-alike letters and spaced-out spellings are matched too. Links and contact details are always blocked.", color = CommunityGlass.TextMuted, fontSize = 13.sp)
        OutlinedTextField(value = block, onValueChange = { block = it }, label = { Text("Block (post refused)") }, minLines = 5, colors = glassFieldColors(), modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = review, onValueChange = { review = it }, label = { Text("Review (held for a moderator)") }, minLines = 5, colors = glassFieldColors(), modifier = Modifier.fillMaxWidth())
        GlassButton("Save", Modifier.fillMaxWidth()) {
            act {
                controller.call { it.setFilters(area, FilterTerms(block.lines().map(String::trim).filter(String::isNotEmpty), review.lines().map(String::trim).filter(String::isNotEmpty))) }
            }
        }
    }
}

@Composable
private fun Audit(controller: CommunityController, owner: Boolean, act: (suspend () -> Unit) -> Unit) {
    var entries by remember { mutableStateOf<List<AuditEntry>>(emptyList()) }
    var verdict by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) { act { entries = controller.call { it.audit() } } }
    Column(Modifier.verticalScroll(rememberScrollState())) {
        if (owner) {
            Column(Modifier.padding(16.dp)) {
                GlassButton("Check the audit trail hasn't been altered", Modifier.fillMaxWidth()) {
                    act { verdict = verifyAll(controller) }
                }
                verdict?.let { Text(it, color = if (it.startsWith("OK")) CommunityGlass.IceBlue else CommunityGlass.Danger, modifier = Modifier.padding(top = 8.dp)) }
            }
        }
        entries.forEach { e ->
            Column(Modifier.padding(horizontal = 16.dp, vertical = 4.dp).fillMaxWidth().smokedGlass().padding(10.dp)) {
                Text(e.action, color = CommunityGlass.Text, fontWeight = FontWeight.SemiBold)
                e.reason?.let { Text(it, color = CommunityGlass.Text, fontSize = 13.sp) }
                Text(listOfNotNull(e.target, e.detail).joinToString(" · "), color = CommunityGlass.TextMuted, fontSize = 12.sp)
            }
        }
    }
}

/** Pages through the server's verification so each request stays small. */
private suspend fun verifyAll(controller: CommunityController): String {
    var from = 1L
    repeat(200) {
        val result = controller.call { it.verifyAudit(from) }
        if (!result.ok) return "Problem found: ${result.problem ?: "unknown"}"
        if (result.done) return "OK: all ${result.through} records verified."
        from = result.through + 1
    }
    return "Stopped early; try again."
}
