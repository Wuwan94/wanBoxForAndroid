// @author 雾晚
package io.nekohasekai.sagernet.widget

import android.content.Context
import android.util.AttributeSet
import android.widget.TextView
import androidx.preference.Preference
import androidx.preference.PreferenceViewHolder

/**
 * A plain Preference whose summary is never cut at the default 10 lines, so long localized
 * text and large font scales stay readable (E: subscription "last update" block).
 */
class MultilineSummaryPreference @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : Preference(context, attrs) {

    override fun onBindViewHolder(holder: PreferenceViewHolder) {
        super.onBindViewHolder(holder)
        (holder.findViewById(android.R.id.summary) as? TextView)?.apply {
            maxLines = Int.MAX_VALUE
            isSingleLine = false
            ellipsize = null
        }
    }
}
