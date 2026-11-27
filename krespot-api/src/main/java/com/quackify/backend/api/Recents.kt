package com.quackify.backend.api

import android.content.Context
import com.quackify.backend.core.auth.EncoreAuth
import com.quackify.backend.core.log.Logs
import com.quackify.backend.core.net.Pathfinder
import com.quackify.backend.model.RecentItem
import com.quackify.backend.model.RecentItemKind
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar

private val log = Logs.of(Logs.Module.HISTORY)

object Recents {

    private const val LIMIT = 100
    private const val OP = "recents"

    suspend fun recents(context: Context): List<RecentItem>? {
        val token = EncoreAuth.token(context)
        if (token.isBlank()) {
            log.w("recents: no access token")
            return null
        }
        val variables = JSONObject()
            .put("uris", JSONArray().put("spotify:list:recents:page"))
            .put("offset", 0)
            .put("limit", LIMIT)
            .toString()
        val data = Pathfinder.queryPost(context, token, OP, variables) ?: return null
        val rows = data.optJSONObject("data")
            ?.optJSONArray("lists")
            ?.optJSONObject(0)
            ?.optJSONObject("items")
            ?.optJSONArray("items")
            ?: return emptyList()
        val seen = HashSet<String>()
        val out = ArrayList<RecentItem>(rows.length())
        for (i in 0 until rows.length()) {
            val parsed = parseRow(rows.optJSONObject(i)) ?: continue
            if (seen.add(parsed.uri)) out += parsed
        }
        log.i("recents rows=${rows.length()} parsed=${out.size}")
        return out
    }

    private fun parseRow(node: JSONObject?): RecentItem? {
        if (node == null) return null
        val entity = node.optJSONObject("entity") ?: return null
        val data = entity.optJSONObject("data") ?: return null
        val uri = entity.optString("_uri").ifBlank { data.optString("uri") }
        if (!uri.startsWith("spotify:")) return null
        val identity = data.optJSONObject("identityTrait") ?: return null
        val title = identity.optString("name")
        if (title.isBlank()) return null
        val kind = kindOf(data.optJSONObject("entityTypeTrait")?.optString("type"), uri) ?: return null
        val contributors = contributorPairs(identity.optJSONObject("contributors"))
        val imageUrl = largestImage(
            data.optJSONObject("visualIdentityTrait")
                ?.optJSONObject("squareCoverImage")
                ?.optJSONObject("image")
                ?.optJSONObject("data")
                ?.optJSONArray("sources")
        )
        val consumption = data.optJSONObject("consumptionExperienceTrait")
        return RecentItem(
            uri = uri,
            kind = kind,
            title = title,
            subtitle = when (kind) {
                RecentItemKind.ARTIST -> ""
                else -> contributors.joinToString(", ") { it.first }
            },
            imageUrl = imageUrl,
            addedAtMs = addedAtMs(node.optJSONObject("addedAt")),
            explicit = consumption?.optJSONArray("contentRatings")
                ?.toString()
                ?.contains("CONTENT_RATING_EXPLICIT") == true,
            durationMs = consumption?.optJSONObject("duration")?.optLong("seconds", 0L) ?: 0L,
            albumUri = data.optJSONObject("identityTrait")
                ?.optJSONObject("contentHierarchyParent")
                ?.optString("uri").orEmpty(),
            artistUris = contributors.mapNotNull { it.second },
        )
    }

    private fun kindOf(type: String?, uri: String): RecentItemKind? = when {
        type == "ENTITY_TYPE_TRACK" || uri.startsWith("spotify:track:") -> RecentItemKind.TRACK
        type == "ENTITY_TYPE_ARTIST" || uri.startsWith("spotify:artist:") -> RecentItemKind.ARTIST
        type == "ENTITY_TYPE_PLAYLIST" || uri.startsWith("spotify:playlist:") ||
            uri.startsWith("spotify:collection:") -> RecentItemKind.PLAYLIST
        else -> null
    }

    private fun contributorPairs(contributors: JSONObject?): List<Pair<String, String>> {
        val items = contributors?.optJSONArray("items") ?: return emptyList()
        val out = ArrayList<Pair<String, String>>(items.length())
        for (i in 0 until items.length()) {
            val item = items.optJSONObject(i) ?: continue
            val name = item.optString("name")
            if (name.isBlank()) continue
            out += name to item.optString("uri")
        }
        return out
    }

    private fun largestImage(sources: JSONArray?): String {
        if (sources == null) return ""
        var best = ""
        var bestWidth = -1
        for (i in 0 until sources.length()) {
            val source = sources.optJSONObject(i) ?: continue
            val url = source.optString("url")
            if (url.isBlank()) continue
            val width = source.optInt("maxWidth", 0)
            if (width > bestWidth) {
                bestWidth = width
                best = url
            }
        }
        return best
    }

    private fun addedAtMs(addedAt: JSONObject?): Long {
        if (addedAt == null) return 0L
        val year = addedAt.optInt("year", 0)
        val month = addedAt.optInt("month", 0)
        val day = addedAt.optInt("day", 0)
        if (year <= 0 || month <= 0 || day <= 0) return 0L
        val calendar = Calendar.getInstance()
        calendar.set(year, month - 1, day, 0, 0, 0)
        calendar.set(Calendar.MILLISECOND, 0)
        return calendar.timeInMillis
    }
}
