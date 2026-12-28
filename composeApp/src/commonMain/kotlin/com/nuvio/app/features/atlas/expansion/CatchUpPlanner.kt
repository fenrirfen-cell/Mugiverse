package com.nuvio.app.features.atlas.expansion

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.nuvio.app.features.anidrama.AniDramaTime
import com.nuvio.app.features.atlas.AtlasRepository
import com.nuvio.app.features.atlas.atlasDuration

private val WEEKDAYS = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")
private val WEEKDAY_LETTERS = listOf("M", "T", "W", "T", "F", "S", "S")

internal fun prettyDate(iso: String?): String {
    if (iso == null) return "—"
    val p = iso.split('-')
    val months = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")
    val wd = AniDramaTime.weekdayOfIso(iso)?.let { WEEKDAYS[it] + ", " } ?: ""
    return if (p.size == 3) "$wd${months.getOrElse((p[1].toIntOrNull() ?: 1) - 1) { "" }} ${p[2].toIntOrNull() ?: p[2]}" else iso
}

/**
 * Catch-Up Planner (extends Atlas's "time left" line): your daily minutes, days, order, recaps and an
 * optional deadline → a day-by-day plan that adds up. Recomputed from your real progress each time it
 * opens; it never marks anything watched. Optional reminders use the existing release notifications.
 */
@Composable
internal fun CatchUpPlanner(franchiseKey: String, onBack: () -> Unit, onOpen: ((com.nuvio.app.features.home.MetaPreview) -> Unit)? = null) {
    val state by AtlasRepository.state.collectAsState()
    val store by AtlasXStore.data.collectAsState()
    LaunchedEffect(Unit) {
        if (state.franchises.none { it.key == franchiseKey }) runCatching { AtlasRepository.load() }
    }
    val f = state.franchises.firstOrNull { it.key == franchiseKey }
    val s = store.plans[franchiseKey] ?: AtlasXStore.PlanSettings()
    fun set(change: (AtlasXStore.PlanSettings) -> AtlasXStore.PlanSettings) {
        AtlasXStore.update { d -> d.copy(plans = d.plans + (franchiseKey to change(d.plans[franchiseKey] ?: AtlasXStore.PlanSettings()))) }
        if (s.reminders) AtlasAlerts.publish()
    }
    XPage("Catch-Up Planner", onBack, subtitle = f?.title) {
        if (f == null) {
            if (state.loading) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = X.Accent) }
            else Note("This franchise isn't in Atlas right now. Open Atlas and refresh, then try again.", Modifier.padding(top = 16.dp))
            return@XPage
        }
        val today = AniDramaTime.todayIso()
        val items = remember(f, s.view, s.recaps) { planItems(f, s) }
        val plan = remember(items, s, today) { buildPlan(items, s, today) }
        val next = f.nextRelease()
        var showAll by remember { mutableStateOf(false) }
        // Atlas reference layout: goal card, day strip, the picked day's plan, Up next; every setting under "Adjust plan"
        var adjust by remember { mutableStateOf(false) }
        var editGoal by remember { mutableStateOf(false) }
        var pickedDay by remember(plan) { mutableStateOf(plan.days.firstOrNull()?.iso) }
        Column(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.weight(1f), state = AtlasKept.list("planner:$franchiseKey").also { com.nuvio.app.mugi.ReturnToTop(it) }, contentPadding = PaddingValues(bottom = 16.dp)) {
            item(key = "goal") {
                Glass(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp), padding = 14.dp, frosted = true) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(52.dp).clip(RoundedCornerShape(50)).border(2.dp, X.Accent, RoundedCornerShape(50)), contentAlignment = Alignment.Center) {
                            Text("◎", color = X.Accent, fontSize = 24.sp)
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text("Your goal", color = X.Muted, fontSize = 13.sp)
                            Text(
                                "${atlasDuration(s.minutesPerDay)} / day", color = X.Text, fontSize = 26.sp, fontWeight = FontWeight.Bold,
                                modifier = Modifier.semantics { contentDescription = "${s.minutesPerDay} minutes a day" },
                            )
                        }
                        GhostButton(if (editGoal) "Done" else "✎ Edit") { editGoal = !editGoal }
                    }
                    if (editGoal) Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Stepper("−", "Less time per day", s.minutesPerDay > 15) { set { it.copy(minutesPerDay = (it.minutesPerDay - 15).coerceAtLeast(15)) } }
                        Text("15-minute steps", color = X.Muted, fontSize = 12.sp, modifier = Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                        Stepper("+", "More time per day", s.minutesPerDay < 600) { set { it.copy(minutesPerDay = (it.minutesPerDay + 15).coerceAtMost(600)) } }
                    }
                    Text(
                        when {
                            items.isEmpty() -> "You're caught up on this part of the story."
                            // never promise a date the unknown lengths could break
                            plan.unknown.isNotEmpty() -> "Some lengths aren't known, so there's no catch-up date — the plan covers what is."
                            plan.finishIso != null -> "Catch up by ${prettyDate(plan.finishIso)} at a steady, comfortable pace."
                            else -> "Plan at your own pace."
                        },
                        color = X.Muted, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp),
                    )
                }
            }
            // day strip: the next plan days (skipped days already left out by the plan)
            if (plan.days.isNotEmpty()) item(key = "strip") {
                androidx.compose.foundation.lazy.LazyRow(
                    Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp).xGlass(radius = 18.dp).padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    items(plan.days.take(14), key = { "s-" + it.iso }) { d ->
                        val on = d.iso == pickedDay
                        Column(
                            Modifier.width(58.dp).defaultMinSize(minHeight = 52.dp)
                                .then(if (on) Modifier.xGlass(XGlass.Selected, 14.dp) else Modifier.clip(RoundedCornerShape(14.dp)))
                                .clickable(role = Role.Tab, onClickLabel = prettyDate(d.iso)) { pickedDay = d.iso }.padding(vertical = 6.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(WEEKDAYS[d.weekday].take(3).uppercase(), color = if (on) X.OnAccent else X.Text, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            Text(prettyDate(d.iso).substringAfter(", "), color = if (on) X.OnAccent else X.Muted, fontSize = 11.sp, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                        }
                    }
                }
            }
            val day = plan.days.firstOrNull { it.iso == pickedDay }
            if (day != null) {
                item(key = "day-title") {
                    SectionTitle("Plan · ${prettyDate(day.iso)}") {
                        Text(if (day.minutes > 0) atlasDuration(day.minutes) else "—", color = X.Accent, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
                items(day.slots, key = { "slot-" + day.iso + it.key }) { slot ->
                    val entry = f.entries.firstOrNull { it.key == slot.key }
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp).xGlass(radius = 16.dp)
                            .then(if (entry != null && onOpen != null) Modifier.clickable(role = Role.Button, onClickLabel = "Open ${entry.title}") { openEntry(entry, onOpen) } else Modifier)
                            .padding(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        XArt(entry?.poster ?: f.poster, Modifier.size(width = 92.dp, height = 58.dp), radius = 10.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(slot.text, color = X.Text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            // unknown length stays unknown
                            Text(slot.minutes?.let { atlasDuration(it) } ?: "Length unknown", color = X.Muted, fontSize = 12.sp)
                            if (slot.longer) Text("Longer session (you allowed it)", color = X.Warn, fontSize = 11.sp)
                        }
                        if (entry != null && onOpen != null) Text("›", color = X.Text, fontSize = 22.sp, modifier = Modifier.padding(horizontal = 6.dp))
                    }
                }
                item(key = "skip-day") {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 2.dp)) {
                        Spacer(Modifier.weight(1f))
                        GhostButton("Skip this day · moves it to the next day") { set { p -> p.copy(skipDates = p.skipDates + day.iso) } }
                    }
                }
            }
            val upNext = plan.days.filter { it.iso != pickedDay }.take(3)
            if (upNext.isNotEmpty()) {
                item(key = "up-next") { SectionTitle("≋  Up next") }
                items(upNext, key = { "u-" + it.iso }) { d -> DayRow(d, s.minutesPerDay, onPick = { pickedDay = d.iso }) { set { p -> p.copy(skipDates = p.skipDates + d.iso) } } }
            }
            if (adjust) item(key = "head") {
                Glass(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(width = 64.dp, height = 92.dp).clip(RoundedCornerShape(10.dp)).background(X.Glass)) {
                            val poster = next?.poster ?: f.poster
                            if (poster != null) AsyncImage(model = poster, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            when {
                                next != null -> {
                                    Tag("Upcoming release")
                                    Text(next.title, color = X.Text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    Text("${f.kind} · ${prettyDate(next.date)} (${next.source.label})", color = X.Muted, fontSize = 12.sp)
                                }
                                f.announcedPartial().isNotEmpty() -> {
                                    val a = f.announcedPartial().first()
                                    Tag("Announced", X.Muted)
                                    Text(a.title, color = X.Text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    Text("${a.dateText} · no exact date yet, so it can't be a deadline", color = X.Muted, fontSize = 12.sp)
                                }
                                else -> {
                                    Text(f.title, color = X.Text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    Text("Nothing upcoming with a date · plan at your own pace", color = X.Muted, fontSize = 12.sp)
                                }
                            }
                        }
                    }
                }
            }
            if (adjust) item(key = "tiles") {
                Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Glass(Modifier.weight(1f)) {
                        Text("Free time / day", color = X.Muted, fontSize = 12.sp)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Stepper("−", "Less time per day", s.minutesPerDay > 15) { set { it.copy(minutesPerDay = (it.minutesPerDay - 15).coerceAtLeast(15)) } }
                            Text(
                                atlasDuration(s.minutesPerDay), color = X.Text, fontSize = 22.sp, fontWeight = FontWeight.Bold,
                                modifier = Modifier.weight(1f).semantics { contentDescription = "${s.minutesPerDay} minutes a day" },
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                            )
                            Stepper("+", "More time per day", s.minutesPerDay < 600) { set { it.copy(minutesPerDay = (it.minutesPerDay + 15).coerceAtMost(600)) } }
                        }
                    }
                    Glass(Modifier.weight(1f)) {
                        Text("Time remaining", color = X.Muted, fontSize = 12.sp)
                        Text(if (plan.totalKnownMinutes > 0) "~" + atlasDuration(plan.totalKnownMinutes) else "Unknown", color = X.Text, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                        Text(
                            buildList {
                                val eps = items.filter { !it.movie }.sumOf { it.units ?: 0 }
                                val movies = items.count { it.movie }
                                if (eps > 0) add("$eps ep")
                                if (movies > 0) add("$movies ${if (movies == 1) "movie" else "movies"}")
                                if (plan.unknown.isNotEmpty()) add("+${plan.unknown.size} without a length")
                            }.joinToString(" · ").ifBlank { "Nothing left" },
                            color = X.Muted, fontSize = 11.sp,
                        )
                    }
                }
            }
            if (adjust) item(key = "days") {
                SectionTitle("Days you can watch")
                ChipRow {
                    WEEKDAY_LETTERS.forEachIndexed { i, l ->
                        XChip(l, i in s.days, role = Role.Checkbox, modifier = Modifier.semantics { contentDescription = WEEKDAYS[i] }) {
                            set { p -> p.copy(days = if (i in p.days) (p.days - i).ifEmpty { p.days } else p.days + i) }
                        }
                    }
                }
            }
            if (adjust) item(key = "order") {
                SectionTitle("What to include")
                ChipRow {
                    XChip("Main story", s.view == 0) { set { it.copy(view = 0) } }
                    XChip("Complete story", s.view == 1) { set { it.copy(view = 1) } }
                    XChip(if (s.recaps) "✓ Recaps" else "Recaps", s.recaps, role = Role.Switch) { set { it.copy(recaps = !it.recaps) } }
                }
            }
            if (adjust) item(key = "deadline") {
                SectionTitle("Finish by")
                ChipRow {
                    XChip("No deadline", s.deadline == null) { set { it.copy(deadline = null) } }
                    if (next?.date != null) {
                        val before = AniDramaTime.addDays(next.date, -1)
                        XChip("Before ${next.title.take(18)}", s.deadline == before) { set { it.copy(deadline = before) } }
                    }
                    listOf(14 to "2 weeks", 30 to "1 month", 90 to "3 months").forEach { (d, l) ->
                        val iso = AniDramaTime.addDays(today, d)
                        XChip(l, s.deadline == iso) { set { it.copy(deadline = iso) } }
                    }
                }
            }
            if (adjust) item(key = "long") {
                ToggleRow("Allow longer sessions", "For movies or episodes longer than your daily time", s.allowLonger) { set { p -> p.copy(allowLonger = !p.allowLonger) } }
                ToggleRow("Split long items", "Watch part of it and resume on your next plan day", s.splitLong) { set { p -> p.copy(splitLong = !p.splitLong) } }
                ToggleRow("Remind me on plan days", "Uses your release notification setting and permission · next 14 days", s.reminders) {
                    set { p -> p.copy(reminders = !p.reminders) }
                    AtlasAlerts.publish()
                }
            }
            item(key = "summary") {
                Glass(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) {
                    val viewingDays = plan.days.count { it.minutes > 0 }
                    Text(
                        when {
                            items.isEmpty() -> "You're caught up on this part of the story."
                            plan.blockedBy != null -> "The plan stops before ${plan.blockedBy} (${atlasDuration(plan.blockedMinutes ?: 0)}): it's longer than ${atlasDuration(s.minutesPerDay)}. Allow longer sessions, split long items or raise your daily time."
                            plan.capped -> "This would take more than two years at ${atlasDuration(s.minutesPerDay)} a day."
                            plan.unknown.isNotEmpty() && plan.scheduledMinutes == 0 -> "Only entries without a length are left."
                            plan.unknown.isNotEmpty() && plan.finishIso != null -> "Known lengths end ${prettyDate(plan.finishIso)} · plus ${plan.unknown.size} without a length"
                            plan.finishIso != null -> "Finishes ${prettyDate(plan.finishIso)} · $viewingDays viewing ${if (viewingDays == 1) "day" else "days"}"
                            else -> "Only entries without a length are left."
                        },
                        color = X.Text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                    )
                    when (plan.fitsDeadline) {
                        true -> Text("✓ Done by ${prettyDate(plan.deadline)}", color = X.Good, fontSize = 13.sp)
                        false -> Text(
                            "Won't be done by ${prettyDate(plan.deadline)}" + (plan.neededPerDay?.let { " · ${atlasDuration(it)} a day would make it" } ?: ""),
                            color = X.Warn, fontSize = 13.sp,
                        )
                        null -> {}
                    }
                    Text(
                        "Scheduled ${atlasDuration(plan.scheduledMinutes)} of ${atlasDuration(plan.totalKnownMinutes)} known" +
                            (if (plan.unknown.isNotEmpty()) " · not counted (no length): " + plan.unknown.joinToString(", ") else ""),
                        color = X.Muted, fontSize = 12.sp,
                    )
                }
            }
            if (adjust && plan.days.isNotEmpty()) item(key = "plan-title") { SectionTitle("Whole plan · no pressure") }
            val shown = if (!adjust) emptyList() else if (showAll) plan.days else plan.days.take(14)
            items(shown, key = { "d-" + it.iso }) { d -> DayRow(d, s.minutesPerDay) { set { p -> p.copy(skipDates = p.skipDates + d.iso) } } }
            if (adjust && plan.days.size > 14 && !showAll) item(key = "more") {
                GhostButton("Show all ${plan.days.size} days", Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) { showAll = true }
            }
            val skipped = s.skipDates.filter { it >= today }.sorted()
            if (skipped.isNotEmpty()) item(key = "skipped") {
                Note("Skipped: " + skipped.joinToString(", ") { prettyDate(it) })
                GhostButton("Bring skipped days back", Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) { set { it.copy(skipDates = emptySet()) } }
            }
            item(key = "foot") {
                Note(
                    "Lengths come from TMDB (runtime, typical episode length) and AniList (minutes per episode); entries without a length " +
                        "aren't counted. Built from your watch history each time; a plan is a suggestion and never marks anything watched.",
                    Modifier.padding(top = 8.dp),
                )
            }
        }
        XBigAction(if (adjust) "Done adjusting" else "⚙  Adjust plan") { adjust = !adjust }
        }
    }
}

@Composable
private fun Stepper(label: String, description: String, enabled: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.size(48.dp).clip(RoundedCornerShape(50)).border(1.dp, X.Border, RoundedCornerShape(50))
            .clickable(enabled = enabled, role = Role.Button, onClickLabel = description, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) { Text(label, color = if (enabled) X.Text else X.Muted, fontSize = 20.sp) }
}

@Composable
internal fun ToggleRow(title: String, subtitle: String, on: Boolean, onToggle: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().defaultMinSize(minHeight = 56.dp).clickable(role = Role.Switch, onClick = onToggle).padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, color = X.Text, fontSize = 14.sp)
            Text(subtitle, color = X.Muted, fontSize = 12.sp)
        }
        Switch(
            checked = on, onCheckedChange = { onToggle() },
            colors = SwitchDefaults.colors(checkedThumbColor = X.OnAccent, checkedTrackColor = X.Accent, uncheckedTrackColor = X.Border),
        )
    }
}

@Composable
private fun DayRow(d: PlanDay, budget: Int, onPick: (() -> Unit)? = null, onSkip: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 3.dp).xGlass(radius = 14.dp)
            .then(if (onPick != null) Modifier.clickable(role = Role.Button, onClickLabel = "Show ${prettyDate(d.iso)}", onClick = onPick) else Modifier)
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.width(64.dp)) {
            Text(
                WEEKDAYS[d.weekday], color = X.OnAccent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.clip(RoundedCornerShape(50)).background(X.Accent).padding(horizontal = 8.dp, vertical = 2.dp),
            )
            Text(prettyDate(d.iso).substringAfter(", "), color = X.Muted, fontSize = 11.sp)
        }
        Column(Modifier.weight(1f)) {
            d.slots.forEach { slot ->
                Text(slot.text, color = X.Text, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            if (d.minutes > budget) Text("Longer session (you allowed it)", color = X.Warn, fontSize = 11.sp)
        }
        Text(if (d.minutes > 0) "~" + atlasDuration(d.minutes) else "—", color = X.Muted, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 6.dp))
        Text(
            "Skip", color = X.Accent, fontSize = 12.sp,
            modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button, onClickLabel = "Skip ${prettyDate(d.iso)}", onClick = onSkip).padding(10.dp),
        )
    }
}

/** Opens a planned title's details page (same route as the Atlas cards: public catalog ids only). */
private fun openEntry(e: com.nuvio.app.features.atlas.AtlasEntry, onOpen: (com.nuvio.app.features.home.MetaPreview) -> Unit) {
    val preview = if (e.aniListId != null) com.nuvio.app.features.anidrama.atlasAniListPreview(e.aniListId, e.malId, e.openType == "movie", e.title, e.poster)
    else com.nuvio.app.features.home.MetaPreview(id = e.openId, type = e.openType, name = e.title, poster = e.poster)
    // hide (not close) the planner and Atlas: Back from the details page returns here
    com.nuvio.app.features.atlas.AtlasNav.putAwayForDetails()
    onOpen(preview)
}
