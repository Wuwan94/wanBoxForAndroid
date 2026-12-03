// SPDX-License-Identifier: GPL-3.0-or-later
package io.nekohasekai.sagernet.bg

import org.json.JSONObject

internal data class SavedTrafficBytes(val tx: Long, val rx: Long)
internal data class SavedTrafficDay(val date: String, val bytes: SavedTrafficBytes)
internal data class SavedTrafficOverview(
    val today: SavedTrafficBytes,
    val last7Days: SavedTrafficBytes,
    val last30Days: SavedTrafficBytes,
    val lifetime: SavedTrafficBytes,
    val dates: List<SavedTrafficDay>,
) {
    companion object {
        private val dateShape = Regex("[0-9]{4}-[0-9]{2}-[0-9]{2}")

        fun parse(raw: String): SavedTrafficOverview = JSONObject(raw).run {
            fun bytes(obj: JSONObject) = SavedTrafficBytes(obj.byteCount("tx"), obj.byteCount("rx"))
            val rows = getJSONArray("dates")
            require(rows.length() <= 30)
            SavedTrafficOverview(
                bytes(getJSONObject("today")), bytes(getJSONObject("last7Days")),
                bytes(getJSONObject("last30Days")), bytes(getJSONObject("lifetime")),
                List(rows.length()) { index ->
                    val row = rows.getJSONObject(index)
                    val date = row.getString("date")
                    require(date.matches(dateShape))
                    SavedTrafficDay(date, bytes(row.getJSONObject("bytes")))
                },
            )
        }

        private fun JSONObject.byteCount(key: String): Long = when (val value = get(key)) {
            is Int -> value.toLong()
            is Long -> value
            else -> throw IllegalArgumentException("Invalid traffic counter")
        }.also { require(it >= 0) }
    }
}
