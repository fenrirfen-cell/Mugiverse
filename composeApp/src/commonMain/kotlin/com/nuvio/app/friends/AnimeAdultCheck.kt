package com.nuvio.app.friends

import com.nuvio.app.features.addons.httpGetText
import com.nuvio.app.features.addons.httpPostJson
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

/**
 * Watch Together: the adult classification of an anime tracker id, so anime can be synced (owner plan, Dec 21).
 * AniList ("anilist", "mal" via idMal) answers isAdult; Kitsu answers nsfw. Null = couldn't check (stays unverified).
 * The same lookup lives in MugiVerse TV (MugiWatchTogether.animeAdult) so both apps decide alike.
 */
internal object AnimeAdultCheck {
    private val json = Json { ignoreUnknownKeys = true }
    private val cache = HashMap<String, Boolean>()

    suspend fun isAdult(source: String, id: String): Boolean? {
        val key = "$source:$id"
        cache[key]?.let { return it }
        val n = id.toIntOrNull() ?: return null
        val result = runCatching {
            when (source) {
                "anilist", "mal" -> {
                    val query = if (source == "anilist") "query(\$id:Int){Media(id:\$id){isAdult}}"
                    else "query(\$id:Int){Media(idMal:\$id,type:ANIME){isAdult}}"
                    val body = buildJsonObject { put("query", query); putJsonObject("variables") { put("id", n) } }.toString()
                    val media = json.parseToJsonElement(httpPostJson("https://graphql.anilist.co", body)).jsonObject["data"]
                        ?.jsonObject?.get("Media")
                    if (media == null || media is JsonNull) null else media.jsonObject["isAdult"]?.jsonPrimitive?.booleanOrNull
                }
                "kitsu" -> json.parseToJsonElement(httpGetText("https://kitsu.io/api/edge/anime/$n")).jsonObject["data"]
                    ?.jsonObject?.get("attributes")?.jsonObject?.get("nsfw")?.jsonPrimitive?.booleanOrNull
                else -> null
            }
        }.getOrNull()
        if (result != null) cache[key] = result
        return result
    }
}
