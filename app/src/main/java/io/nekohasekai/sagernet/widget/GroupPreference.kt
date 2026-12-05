package io.nekohasekai.sagernet.widget

import android.content.Context
import android.util.AttributeSet
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.database.DatabaseThreads
import io.nekohasekai.sagernet.database.SagerDatabase
import moe.matsuri.nb4a.ui.SimpleMenuPreference

class GroupPreference
@JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null, defStyle: Int = R.attr.dropdownPreferenceStyle
) : SimpleMenuPreference(context, attrs, defStyle, 0) {

    init {
        // P2-12: synchronous preference API; bridged off the main thread.
        val groups = DatabaseThreads.blockingOffMain { SagerDatabase.groupDao.allGroups() }

        entries = groups.map { it.displayName() }.toTypedArray()
        entryValues = groups.map { "${it.id}" }.toTypedArray()
    }

    override fun getSummary(): CharSequence? {
        if (!value.isNullOrBlank() && value != "0") {
            val id = value.toLong()
            return DatabaseThreads.blockingOffMain { SagerDatabase.groupDao.getById(id) }?.displayName()
                ?: super.getSummary()
        }
        return super.getSummary()
    }

}