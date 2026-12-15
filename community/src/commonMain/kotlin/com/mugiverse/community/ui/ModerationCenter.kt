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
import com.mugiverse.community.model.HoldInfo
import com.mugiverse.community.model.Inbox
import com.mugiverse.community.model.Infrastructure
import com.mugiverse.community.model.InviteCreated
import com.mugiverse.community.model.InviteInfo
import com.mugiverse.community.model.NotifyPrefs
import com.mugiverse.community.model.StaffMember
import com.mugiverse.community.state.CommunityController
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

private sealed interface ModPage {
    data object Overview : ModPage
    data class Report(val id: String) : ModPage
    data object Members : ModPage
    data class Member(val publicId: String) : ModPage
    data object Appeals : ModPage
    data object Filters : ModPage
    data object Audit : ModPage
    data object Inbox : ModPage
    data object HateSpeech : ModPage
    data object Invites : ModPage
    data object Infrastructure : ModPage
    data object Settings : ModPage
    data object Features : ModPage
}

/**
 * Owner/moderator tools. Opening needs a passkey confirmation that the server verifies; the
 * server re-checks role and confirmation on every request, and the most sensitive actions ask for
 * the passkey again. Nothing here relies on the app alone.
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
                try {
                    block()
                } catch (e: CommunityException) {
                    // Sensitive actions need a passkey from the last few minutes: ask once, then retry.
                    if (e.code != "fresh_auth" || !controller.stepUp()) throw e
                    block()
                }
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
                Text("Confirm with your passkey to continue. The server checks it; a screen-lock prompt alone never opens these tools.", color = CommunityGlass.TextMuted)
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
            ModPage.Inbox -> InboxPage(controller, act = ::act)
            ModPage.HateSpeech -> HateSpeechPage(controller, owner, onOpen = { page = it }, act = ::act)
            ModPage.Invites -> InvitesPage(controller, act = ::act)
            ModPage.Infrastructure -> InfrastructurePage(controller, act = ::act)
            ModPage.Settings -> SettingsPage(controller, owner, act = ::act)
            ModPage.Features -> FeaturesPage(controller, act = ::act)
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
    var inbox by remember { mutableStateOf<Inbox?>(null) }
    LaunchedEffect(Unit) {
        act {
            overview = controller.call { it.overview() }
            queue = controller.call { it.reports() }
            inbox = controller.call { it.inbox() }
        }
    }
    // Live: new reports, appeals and alerts refresh this page (the ping itself carries no content).
    LaunchedEffect(Unit) {
        controller.staffUpdates().collect {
            runCatching {
                inbox = controller.call { it.inbox() }
                queue = controller.call { it.reports() }
            }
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
                Tile("Alerts", (inbox?.unread ?: 0).toString(), danger = (inbox?.unread ?: 0) > 0)
            }
            if (o.emergency) Notice("Emergency lockdown is ON. Members can't use Community.", warning = true)
        }
        SectionTitle("Report queue (${queue.size})")
        if (queue.isEmpty()) Notice("Nothing to review right now.")
        queue.take(20).forEach { r ->
            NavRow(
                (if (r.urgent) "URGENT · " else "") + (CATEGORY_LABELS[r.category] ?: r.category.replace('_', ' ')),
                listOfNotNull(r.target?.handle?.let { "@$it" }, r.roomId).joinToString(" · "),
                danger = r.urgent,
            ) { onOpen(ModPage.Report(r.id)) }
        }
        SectionTitle("Tools")
        NavRow("Alerts", "Urgent reports, appeals and security notices (${inbox?.unread ?: 0} new)") { onOpen(ModPage.Inbox) }
        if (owner) NavRow("Feature switches", "Pause sign-ups, messages, groups, Story Rooms, Watch Party or Reading Together (no app update)") { onOpen(ModPage.Features) }
        NavRow("Hate speech & discrimination", "Member reports and the blocked-words list") { onOpen(ModPage.HateSpeech) }
        NavRow("Manage members", "Find members, see enforcement history, take action") { onOpen(ModPage.Members) }
        NavRow("Appeals", "Review and decide member appeals") { onOpen(ModPage.Appeals) }
        NavRow("Content filters", "Blocked and review words for each area") { onOpen(ModPage.Filters) }
        NavRow("Enforcement history", "Audit trail of every moderation action") { onOpen(ModPage.Audit) }
        NavRow("Invites", "Invite adult testers (closed testing)") { onOpen(ModPage.Invites) }
        NavRow("Hashtags and settings", if (owner) "Approved hashtags, staff, age assurance, legal holds" else "Approved hashtags") { onOpen(ModPage.Settings) }
        if (owner) {
            NavRow("Free infrastructure", "Daily usage, storage, connections and remaining free capacity") { onOpen(ModPage.Infrastructure) }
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
        // Only what the reporter chose to send (opening this report is recorded in the audit log).
        Column(Modifier.fillMaxWidth().smokedGlass().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(if (d.evidence.size > 1) "Messages the reporter sent (${d.evidence.size})" else "Reported message", color = CommunityGlass.TextMuted, fontSize = 13.sp)
            if (d.evidence.isEmpty()) {
                Text(d.excerpt ?: "(no message text)", color = CommunityGlass.Text)
            } else {
                val names = d.evidenceAuthors.associateBy { it.id }
                d.evidence.forEach { e ->
                    Text(
                        "${if (e.reported) "▶ " else ""}@${names[e.author]?.handle ?: "member"}: ${e.text ?: e.removed?.let { "(removed)" } ?: e.sticker?.let { "(sticker)" } ?: "(shared title)"}",
                        color = if (e.reported) CommunityGlass.Text else CommunityGlass.TextMuted,
                    )
                }
            }
            when (d.evidenceIntact) {
                false -> Text("Warning: this evidence was changed after the report was filed.", color = CommunityGlass.Danger, fontSize = 13.sp)
                true -> Text("Evidence seal checked.", color = CommunityGlass.TextMuted, fontSize = 12.sp)
                null -> Unit
            }
        }
        Column(Modifier.fillMaxWidth().smokedGlass().padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Context", color = CommunityGlass.TextMuted, fontSize = 13.sp)
            Text("Reason: ${CATEGORY_LABELS[d.category] ?: d.category.replace('_', ' ')}", color = CommunityGlass.Text)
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
    var enrollment by remember { mutableStateOf<String?>(null) }
    var holding by remember { mutableStateOf(false) }
    var escalatedNote by remember { mutableStateOf(false) }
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
        if (escalatedNote) Notice("Sent to the owner for review.")
        m.invite?.let {
            Text(
                "Joined with an invite also used by ${it.othersJoined} other${if (it.othersJoined == 1) "" else "s"}" +
                    if (it.othersRestricted > 0) " (${it.othersRestricted} restricted)" else "",
                color = if (it.othersRestricted > 0) CommunityGlass.Warning else CommunityGlass.TextMuted, fontSize = 13.sp,
            )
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
        listOf("warn" to "Warn", "mute" to "Mute 24h", "suspend" to "Suspend 7 days", "ban" to "Ban", "lift" to "Lift restriction / unban").chunked(2).forEach { pair ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                pair.forEach { (key, label) -> GlassButton(label, Modifier.weight(1f), danger = key == "ban" || key == "suspend") { pending = key } }
            }
        }
        if (owner && m.role != "owner") {
            GlassButton(if (m.role == "moderator") "Remove moderator role" else "Make moderator", Modifier.fillMaxWidth()) {
                act {
                    val result = controller.call { it.setRole(publicId, if (m.role == "moderator") "member" else "moderator") }
                    enrollment = result.enrollmentCode
                    member = controller.call { it.member(publicId) }
                }
            }
            if (m.role == "moderator") {
                TextButton(onClick = { act { enrollment = controller.call { it.resetModeratorPasskeys(publicId) }.enrollmentCode } }) {
                    Text("Reset their passkeys (lost phone)", color = CommunityGlass.TextMuted)
                }
            }
            TextButton(onClick = { holding = true }) { Text("Legal hold (preserve records)", color = CommunityGlass.TextMuted) }
        }
    }
    enrollment?.let { code ->
        AlertDialog(
            onDismissRequest = {},
            containerColor = CommunityGlass.Background,
            title = { Text("Enrollment code", color = CommunityGlass.Text) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Give this to the moderator privately. It works once, for 24 hours, so they can set up their passkey. It isn't shown again.", color = CommunityGlass.TextMuted)
                    Text(code, color = CommunityGlass.Text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                }
            },
            confirmButton = { TextButton(onClick = { enrollment = null }) { Text("Done", color = CommunityGlass.IceBlue) } },
        )
    }
    if (holding) {
        var holdReason by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { holding = false },
            containerColor = CommunityGlass.Background,
            title = { Text("Legal hold for @${m.handle}", color = CommunityGlass.Text) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Keeps this member's records past normal deletion for 1 year. Use only when the law requires it.", color = CommunityGlass.TextMuted)
                    OutlinedTextField(value = holdReason, onValueChange = { holdReason = it.take(200) }, label = { Text("Legal reason") }, colors = glassFieldColors())
                }
            },
            confirmButton = {
                TextButton(enabled = holdReason.isNotBlank(), onClick = {
                    holding = false
                    act { controller.call { it.placeHold(publicId, holdReason.trim(), 365) } }
                }) { Text("Place hold", color = CommunityGlass.IceBlue) }
            },
            dismissButton = { TextButton(onClick = { holding = false }) { Text("Cancel", color = CommunityGlass.TextMuted) } },
        )
    }
    pending?.let { action ->
        AlertDialog(
            onDismissRequest = { pending = null },
            containerColor = CommunityGlass.Background,
            title = { Text("Confirm: ${action.replaceFirstChar { it.uppercase() }} @${m.handle}", color = CommunityGlass.Text) },
            confirmButton = {
                TextButton(onClick = {
                    pending = null
                    act {
                        val result = controller.call { it.actOnMember(publicId, action, reason.ifBlank { "Community rules" }, confirm = true) }
                        member = result
                        escalatedNote = result.escalated
                    }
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

// ---------------------------------------------------------------- alerts

@Composable
private fun InboxPage(controller: CommunityController, act: (suspend () -> Unit) -> Unit) {
    var inbox by remember { mutableStateOf<Inbox?>(null) }
    LaunchedEffect(Unit) { act { inbox = controller.call { it.inbox() } } }
    LaunchedEffect(Unit) { controller.staffUpdates().collect { runCatching { inbox = controller.call { it.inbox() } } } }
    val box = inbox ?: return
    Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
        Text("Alerts never include reported text or usernames. Ordinary reports and appeals are grouped.", color = CommunityGlass.TextMuted, fontSize = 13.sp, modifier = Modifier.padding(16.dp))
        if (box.items.isEmpty()) Notice("No alerts.")
        box.items.forEach { item ->
            Column(Modifier.padding(horizontal = 16.dp, vertical = 4.dp).fillMaxWidth().smokedGlass().padding(12.dp)) {
                Text(
                    item.title + if (item.count > 1) " (${item.count})" else "",
                    color = if (item.kind == "urgent" || item.kind == "security") CommunityGlass.Danger else CommunityGlass.Text,
                    fontWeight = if (item.read) FontWeight.Normal else FontWeight.SemiBold,
                )
                Text(item.kind.replaceFirstChar { it.uppercase() }, color = CommunityGlass.TextMuted, fontSize = 12.sp)
            }
        }
        GlassButton("Mark all as read", Modifier.padding(16.dp).fillMaxWidth()) {
            act {
                controller.call { it.markInboxRead() }
                inbox = controller.call { it.inbox() }
            }
        }
        SectionTitle("Notify me about")
        val prefs = box.prefs
        fun toggle(next: NotifyPrefs) = act { inbox = box.copy(prefs = controller.call { it.setNotifyPrefs(next) }) }
        PrefRow("Urgent reports", prefs.urgent) { toggle(prefs.copy(urgent = it)) }
        PrefRow("New reports (grouped)", prefs.reports) { toggle(prefs.copy(reports = it)) }
        PrefRow("Appeals (grouped)", prefs.appeals) { toggle(prefs.copy(appeals = it)) }
        PrefRow("Escalations to the owner", prefs.escalations) { toggle(prefs.copy(escalations = it)) }
        PrefRow("Security alerts (always on)", true, enabled = false) {}
    }
}

@Composable
private fun PrefRow(label: String, on: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = CommunityGlass.Text, modifier = Modifier.weight(1f))
        Switch(checked = on, onCheckedChange = onChange, enabled = enabled, colors = SwitchDefaults.colors(checkedTrackColor = CommunityGlass.IceBlue))
    }
}

// ---------------------------------------------------------------- hate speech & discrimination

@Composable
private fun HateSpeechPage(controller: CommunityController, owner: Boolean, onOpen: (ModPage) -> Unit, act: (suspend () -> Unit) -> Unit) {
    var flags by remember { mutableStateOf<List<ReportSummary>>(emptyList()) }
    var terms by remember { mutableStateOf("") }
    var allow by remember { mutableStateOf("") }
    var builtIn by remember { mutableStateOf(0) }
    var sample by remember { mutableStateOf("") }
    var sampleResult by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) {
        act {
            flags = controller.call { it.reports() }.filter { it.category == "hate" } // member reports only
            if (owner) {
                val current = controller.call { it.hateTerms() }
                builtIn = current["builtIn"]?.jsonPrimitive?.content?.toIntOrNull() ?: 0
                terms = current["custom"]?.jsonArray?.joinToString("\n") { t ->
                    val o = t.jsonObject
                    listOf(o["term"]?.jsonPrimitive?.content ?: "", o["tier"]?.jsonPrimitive?.content ?: "censor", o["lang"]?.jsonPrimitive?.content ?: "en").joinToString(" | ")
                } ?: ""
                allow = current["allow"]?.jsonArray?.joinToString("\n") { it.jsonPrimitive.content } ?: ""
            }
        }
    }
    Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
        Notice("Messages with clear slurs are blocked on the server before delivery; only the sender is told, and can edit. Blocked messages aren't reported, stored or shown to staff, and never add a strike. Usernames, chat names and hashtags are covered too. Members can't turn this off. Ambiguous words are allowed; members can report anything that gets through.")
        SectionTitle("Member reports: hate & discrimination (${flags.size})")
        if (flags.isEmpty()) Notice("No reports right now.")
        flags.take(50).forEach { r ->
            NavRow(
                if (r.status == "open") "Hate speech & discrimination" else r.status,
                listOfNotNull(r.target?.handle?.let { "@$it" }, r.roomId).joinToString(" · "),
                danger = r.urgent,
            ) { onOpen(ModPage.Report(r.id)) }
        }
        SectionTitle("Test a phrase")
        Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(value = sample, onValueChange = { sample = it.take(500) }, label = { Text("Phrase to check") }, colors = glassFieldColors(), modifier = Modifier.fillMaxWidth())
            GlassButton("Check", Modifier.fillMaxWidth(), enabled = sample.isNotBlank()) {
                act {
                    val r = controller.call { it.testHate(sample) }
                    val blocked = (r["censoredCount"]?.jsonPrimitive?.content?.toIntOrNull() ?: 0) > 0
                    sampleResult = if (blocked) "Would be blocked (the sender is asked to edit)." else "Would be delivered."
                }
            }
            sampleResult?.let { Text(it, color = CommunityGlass.Text, fontSize = 13.sp) }
        }
        if (owner) {
            SectionTitle("Prohibited words")
            Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "$builtIn built-in English and Spanish terms are always on (kept on the server as hashes). Add your own below, one per line: " +
                        "word | censor (blocked) or review (allowed, often innocent) | language code (en, es, …). Changes apply immediately, without an app update.",
                    color = CommunityGlass.TextMuted, fontSize = 13.sp,
                )
                OutlinedTextField(value = terms, onValueChange = { terms = it }, label = { Text("Your terms") }, minLines = 5, colors = glassFieldColors(), modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = allow, onValueChange = { allow = it }, label = { Text("Never flag (innocent look-alike words)") }, minLines = 3, colors = glassFieldColors(), modifier = Modifier.fillMaxWidth())
                GlassButton("Save words", Modifier.fillMaxWidth()) {
                    act {
                        val custom = terms.lines().map(String::trim).filter(String::isNotEmpty).map { line ->
                            val parts = line.split("|").map(String::trim)
                            JsonObject(mapOf(
                                "term" to JsonPrimitive(parts[0]),
                                "tier" to JsonPrimitive(if (parts.getOrNull(1) == "review") "review" else "censor"),
                                "lang" to JsonPrimitive(parts.getOrNull(2)?.lowercase()?.takeIf { it.isNotEmpty() } ?: "en"),
                            ))
                        }
                        controller.call { it.setHateTerms(JsonArray(custom), allow.lines().map(String::trim).filter(String::isNotEmpty)) }
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------- invites

@Composable
private fun InvitesPage(controller: CommunityController, act: (suspend () -> Unit) -> Unit) {
    var invites by remember { mutableStateOf<List<InviteInfo>>(emptyList()) }
    var created by remember { mutableStateOf<InviteCreated?>(null) }
    var confirmAdult by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { act { invites = controller.call { it.invites() } } }
    Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Closed testing: invite adults you know, in approved US locations only. Public sign-up stays off until it's reviewed.", color = CommunityGlass.TextMuted, fontSize = 13.sp)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Switch(checked = confirmAdult, onCheckedChange = { confirmAdult = it }, colors = SwitchDefaults.colors(checkedTrackColor = CommunityGlass.IceBlue))
            Text("  This person is an adult tester in an approved location", color = CommunityGlass.Text, fontSize = 14.sp)
        }
        GlassButton("Create a single-use invite (7 days)", Modifier.fillMaxWidth(), enabled = confirmAdult) {
            act {
                created = controller.call { it.createInvite(uses = 1, days = 7) }
                invites = controller.call { it.invites() }
                confirmAdult = false
            }
        }
        created?.let { Notice("Invite code (shown once): ${it.code}") }
        invites.forEach { i ->
            Row(Modifier.fillMaxWidth().smokedGlass().padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("By ${i.by} · ${i.joined} joined · ${i.usesLeft} left", color = CommunityGlass.Text, fontSize = 14.sp)
                    if (i.revoked) Text("Revoked", color = CommunityGlass.Warning, fontSize = 12.sp)
                }
                if (!i.revoked && i.usesLeft > 0) {
                    TextButton(onClick = { act { controller.call { it.revokeInvite(i.id) }; invites = controller.call { it.invites() } } }) { Text("Revoke", color = CommunityGlass.Danger) }
                }
            }
        }
    }
}

// ---------------------------------------------------------------- free infrastructure (owner)

/** Owner only: each social feature can be paused on the server at once (a fresh passkey is asked for). */
@Composable
private fun FeaturesPage(controller: CommunityController, act: (suspend () -> Unit) -> Unit) {
    val config by remember { mutableStateOf(controller.currentConfig()) }
    var features by remember { mutableStateOf(config?.features ?: com.mugiverse.community.model.FeatureSwitches()) }
    var memberInvites by remember { mutableStateOf(config?.memberInvites ?: 0) }
    val rows = listOf(
        "all" to "All Friends features", "registration" to "New sign-ups and invitations", "messages" to "Friends and direct messages",
        "groups" to "Group chats", "storyRooms" to "Story Rooms", "watchParty" to "Watch Party", "readingTogether" to "Reading Together",
    )
    Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
        Notice("Switching something off pauses it for everyone right away, on the server. Cinema and Library aren't affected.")
        rows.forEach { (key, label) ->
            val on = when (key) {
                "all" -> features.all; "registration" -> features.registration; "messages" -> features.messages; "groups" -> features.groups
                "storyRooms" -> features.storyRooms; "watchParty" -> features.watchParty; else -> features.readingTogether
            }
            Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(label, color = CommunityGlass.Text, modifier = Modifier.weight(1f))
                Switch(on, { value -> act { features = controller.call { it.setFeatures(mapOf(key to value)) } } }, colors = SwitchDefaults.colors(checkedTrackColor = CommunityGlass.IceBlue))
            }
        }
        SectionTitle("Member invitations")
        Notice("Owner-only by default. Allow each member a few invitations per 30 days (one person each).")
        Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(0, 1, 2, 3, 5).forEach { n -> GlassPill(if (n == 0) "Owner only" else "$n", memberInvites == n) { act { memberInvites = controller.call { it.setMemberInvites(n) } } } }
        }
    }
}

@Composable
private fun InfrastructurePage(controller: CommunityController, act: (suspend () -> Unit) -> Unit) {
    var info by remember { mutableStateOf<Infrastructure?>(null) }
    LaunchedEffect(Unit) { act { info = controller.call { it.infrastructure() } } }
    val i = info ?: return
    Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            when (i.load.level) {
                "rest" -> "Resting: posting is paused until ${i.resetsAt} to stay free."
                "conserve" -> "Conserving: new rooms and exports are paused."
                else -> "Normal: within the free plan."
            },
            color = if (i.load.level == "normal") CommunityGlass.IceBlue else CommunityGlass.Warning, fontWeight = FontWeight.SemiBold,
        )
        i.metrics.forEach { m ->
            Column(Modifier.fillMaxWidth().smokedGlass().padding(12.dp)) {
                Text(m.label, color = CommunityGlass.TextMuted, fontSize = 13.sp)
                val used = if (m.name == "storage_bytes") "${(m.used / 1_048_576.0 * 10).roundToInt() / 10.0} MB of ${m.limit / 1_073_741_824} GB" else "${m.used} of ${m.limit}"
                Text("$used (${m.percent}%)", color = if (m.percent >= 80) CommunityGlass.Warning else CommunityGlass.Text, fontWeight = FontWeight.SemiBold)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Tile("Live now", i.liveConnections.toString())
            Tile("Errors today", i.errorsToday.toString(), danger = i.errorsToday > 0)
        }
        Text("Day ${i.day} (resets ${i.resetsAt}).", color = CommunityGlass.TextMuted, fontSize = 13.sp)
        i.notes.forEach { Text("• $it", color = CommunityGlass.TextMuted, fontSize = 13.sp) }
        SectionTitle("Capacity mode")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GlassPill("Automatic", i.override == null) { act { controller.call { it.setCapacity(null) }; info = controller.call { it.infrastructure() } } }
            GlassPill("Conserve", i.override == "conserve") { act { controller.call { it.setCapacity("conserve") }; info = controller.call { it.infrastructure() } } }
            GlassPill("Rest", i.override == "rest") { act { controller.call { it.setCapacity("rest") }; info = controller.call { it.infrastructure() } } }
        }
    }
}

// ---------------------------------------------------------------- hashtags, staff, age assurance, holds

@Composable
private fun SettingsPage(controller: CommunityController, owner: Boolean, act: (suspend () -> Unit) -> Unit) {
    var tags by remember { mutableStateOf<Map<String, List<String>>>(emptyMap()) }
    var kind by remember { mutableStateOf("story") }
    var editing by remember { mutableStateOf("") }
    var staff by remember { mutableStateOf<List<StaffMember>>(emptyList()) }
    var holds by remember { mutableStateOf<List<HoldInfo>>(emptyList()) }
    LaunchedEffect(Unit) {
        act {
            tags = controller.call { it.tags() }
            editing = tags[kind].orEmpty().joinToString(", ")
            if (owner) {
                staff = controller.call { it.staff() }
                holds = controller.call { it.holds() }
            }
        }
    }
    Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SectionTitle("Approved hashtags")
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            tags.keys.forEach { k -> GlassPill(k.replaceFirstChar { it.uppercase() }, k == kind) { kind = k; editing = tags[k].orEmpty().joinToString(", ") } }
        }
        OutlinedTextField(value = editing, onValueChange = { editing = it }, label = { Text("Tags (comma-separated)") }, colors = glassFieldColors(), modifier = Modifier.fillMaxWidth())
        GlassButton("Save hashtags", Modifier.fillMaxWidth()) {
            act { tags = controller.call { it.setTags(kind, editing.split(",").map { t -> t.trim().lowercase() }.filter(String::isNotEmpty)) } }
        }
        if (owner) {
            SectionTitle("Staff")
            staff.forEach { m ->
                Text("${m.alias ?: "?"} · @${m.handle} · ${m.role} · ${m.passkeys} passkey${if (m.passkeys == 1) "" else "s"}", color = CommunityGlass.Text, fontSize = 14.sp)
            }
            Text("Moderators see staff names only, never usernames. Appoint or remove moderators from their member page.", color = CommunityGlass.TextMuted, fontSize = 13.sp)
            SectionTitle("Age assurance")
            Text("Today: the neutral age question for everyone, plus a separate 18+ confirmation, a 7-day-old account and no restrictions for Mature. \"Stronger\" closes that area until a stronger check exists.", color = CommunityGlass.TextMuted, fontSize = 13.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GlassPill("Mature: declaration", false) { act { controller.call { it.setAgeAssurance("declaration", "declaration") } } }
                GlassPill("Mature: stronger", false) { act { controller.call { it.setAgeAssurance("declaration", "stronger") } } }
            }
            SectionTitle("Legal holds")
            if (holds.isEmpty()) Text("None.", color = CommunityGlass.TextMuted)
            holds.forEach { h ->
                Row(Modifier.fillMaxWidth().smokedGlass().padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(h.reason, color = CommunityGlass.Text, modifier = Modifier.weight(1f), fontSize = 14.sp)
                    TextButton(onClick = { act { controller.call { it.releaseHold(h.id) }; holds = controller.call { it.holds() } } }) { Text("Release", color = CommunityGlass.IceBlue) }
                }
            }
        }
    }
}
