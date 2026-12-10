package com.nuvio.app.features.atlas.expansion

import com.nuvio.app.features.anidrama.AniDramaTime
import com.nuvio.app.features.atlas.AtlasFranchise
import com.nuvio.app.features.atlas.AtlasRepository
import com.nuvio.app.features.atlas.AtlasStatus
import com.nuvio.app.features.atlas.AtlasStore
import com.nuvio.app.features.atlas.atlasDuration

/**
 * One list of Atlas alerts for the existing release-notification scheduler (same setting, permission
 * and quiet behaviour; no second alert system): dated releases of franchises you follow (minus the
 * ones you muted in Release Radar) and, only if you turned it on, Catch-Up Planner reminders.
 */
object AtlasAlerts {
    fun build(franchises: List<AtlasFranchise>, follows: Set<String>, x: AtlasXStore.Data, today: String): List<AtlasStore.Alert> {
        val releases = franchises.filter { it.key in follows }.flatMap { f ->
            f.entries.filter { it.status == AtlasStatus.UPCOMING && it.date != null && it.date > today && it.key !in x.radarMuted && it.key !in x.radarHidden }.map { e ->
                AtlasStore.Alert(
                    id = "atlas:${e.key}", title = f.title, body = "${e.title} is out today",
                    dateIso = e.date!!, type = e.openType, metaId = e.openId,
                )
            }
        }.distinctBy { it.id }.take(30)
        val horizon = AniDramaTime.addDays(today, 14)
        val reminders = franchises.filter { x.plans[it.key]?.reminders == true }.flatMap { f ->
            val s = x.plans.getValue(f.key)
            val plan = buildPlan(planItems(f, s), s, today, withNeeded = false)
            val byKey = f.entries.associateBy { it.key }
            plan.days.filter { it.minutes > 0 && it.iso > today && it.iso <= horizon }.mapNotNull { d ->
                val first = byKey[d.slots.firstOrNull()?.key] ?: return@mapNotNull null
                AtlasStore.Alert(
                    id = "atlasplan:${f.key}:${d.iso}", title = "Catch-up plan · ${f.title}",
                    body = d.slots.joinToString("; ") { it.text } + " (~${atlasDuration(d.minutes)})",
                    dateIso = d.iso, type = first.openType, metaId = first.openId,
                )
            }
        }.take(30)
        // anime followed in Reading Atlas with an exact future date (books: Library chapter alerts already cover them)
        val reading = x.readingFollows.values.filter { f ->
            f.isAnime && f.aniListId != null && f.dateText != null && Regex("\\d{4}-\\d{2}-\\d{2}").matches(f.dateText) && f.dateText > today &&
                "read:${f.ref}" !in x.radarMuted && "read:${f.ref}" !in x.radarHidden
        }.map { f ->
            val p = com.nuvio.app.features.anidrama.atlasAniListPreview(f.aniListId!!, f.malId, f.isMovie, f.title, f.cover)
            AtlasStore.Alert(id = "atlas:read:${f.ref}", title = "From your Library", body = "${f.title} is out today", dateIso = f.dateText!!, type = p.type, metaId = p.id)
        }.take(30)
        return releases + reminders + reading
    }

    /** Recomputes and hands the alerts to the scheduler when anything changed (cheap; local data only). */
    fun publish() {
        val franchises = AtlasRepository.state.value.franchises
        if (franchises.isEmpty() && AtlasXStore.data.value.readingFollows.isEmpty()) return
        runCatching {
            AtlasStore.ensureProfile(com.nuvio.app.features.profiles.ProfileRepository.activeProfileId)
            val alerts = build(franchises, AtlasStore.data.value.follows, AtlasXStore.data.value, AniDramaTime.todayIso())
            if (AtlasStore.setAlerts(alerts)) com.nuvio.app.features.notifications.EpisodeReleaseNotificationsRepository.refreshAsync()
        }
    }
}
