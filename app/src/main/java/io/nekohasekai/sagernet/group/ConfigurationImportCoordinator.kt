// @author 雾晚
// SPDX-License-Identifier: GPL-3.0-or-later
package io.nekohasekai.sagernet.group

import io.nekohasekai.sagernet.database.DataStore
import io.nekohasekai.sagernet.database.ProfileManager
import io.nekohasekai.sagernet.database.SagerDatabase
import io.nekohasekai.sagernet.fmt.AbstractBean
import io.nekohasekai.sagernet.ktx.SubscriptionFoundException
import io.nekohasekai.sagernet.ktx.deduplicateProxies
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * L5 milestone: file/ZIP import orchestration, extracted from
 * ConfigurationFragment so the flow is unit-testable and the fragment only
 * picks files and displays results.
 *
 * Behavior is preserved from the fragment's original implementation:
 * failure positions come from [ImportParseReport.merge] (a single 1-based
 * sequence of the items' original positions across ZIP entries; a skipped
 * subscription entry keeps its slot), failure sources are stamped exactly as
 * before, and a subscription link in a plain single-link file still ends
 * the import via [ImportOutcome.subscriptions]. One deliberate fix (N7): a
 * subscription link inside one ZIP entry no longer aborts the whole
 * archive — it is collected into [ImportOutcome.subscriptions] and the
 * remaining entries are still imported; the caller drives the existing
 * subscription jump from the outcome, with the same precedence as the old
 * exception path (the jump preempts the result display).
 *
 * Log privacy: nothing here logs links, URIs or exception messages.
 */
class ConfigurationImportCoordinator(
    private val parseReport: suspend (text: String, sourceName: String) -> ImportParseReport =
        { text, sourceName -> RawUpdater.parseRawReport(text, sourceName) },
    private val createProfile: suspend (groupId: Long, bean: AbstractBean) -> Unit =
        { groupId, bean -> ProfileManager.createProfile(groupId, bean) },
    private val resolveTarget: suspend () -> Target = {
        val targetId = DataStore.selectedGroupForImport()
        val targetGroup = SagerDatabase.groupDao.getById(targetId)
        val currentGroup = DataStore.currentGroup()
        Target(
            groupId = targetId,
            deduplicate = (targetGroup?.subscription?.deduplication == true) ||
                (currentGroup.subscription?.deduplication == true),
        )
    },
) {

    data class Target(val groupId: Long, val deduplicate: Boolean)

    data class ImportOutcome(
        /** Profiles actually created (after deduplication). */
        val createdCount: Int,
        val failures: List<ImportFailure>,
        /** Subscription links collected instead of being imported as nodes. */
        val subscriptions: List<String>,
        /** Group the profiles were created in; null when nothing was created. */
        val targetGroupId: Long?,
    )

    /** Imports one plain-text source (a text file's content). */
    suspend fun importText(
        text: String,
        sourceName: String?,
        noSupportedItemsReason: String,
    ): ImportOutcome {
        val report = try {
            parseReport(text, sourceName ?: "")
        } catch (e: CancellationException) {
            throw e
        } catch (e: SubscriptionFoundException) {
            return ImportOutcome(0, emptyList(), listOf(e.link), null)
        }
        val effective = report.withFallbackFailureIfInputBlank(text, "file", noSupportedItemsReason)
        // The fragment stamped every failure with the file name (or null).
        val failures = effective.failures.map { it.copy(source = sourceName) }
        if (effective.proxies.isEmpty()) {
            return ImportOutcome(0, failures, emptyList(), null)
        }
        return create(effective.proxies, failures)
    }

    /** Imports ZIP entries as (entry name, entry text) pairs in archive order. */
    suspend fun importZipEntries(
        fileName: String,
        entries: List<Pair<String, String>>,
        noSupportedItemsReason: String,
    ): ImportOutcome {
        if (entries.isEmpty()) {
            return ImportOutcome(
                createdCount = 0,
                failures = listOf(
                    ImportFailure(
                        position = 1,
                        kind = "file",
                        label = null,
                        reason = noSupportedItemsReason,
                        source = fileName,
                    )
                ),
                subscriptions = emptyList(),
                targetGroupId = null,
            )
        }
        val subscriptions = mutableListOf<String>()
        val entryReports = mutableListOf<Pair<ImportParseReport, String>>()
        for ((entryIndex, entry) in entries.withIndex()) {
            val (name, entryText) = entry
            val report = try {
                parseReport(entryText, name)
                    .withFallbackFailureIfInputBlank(entryText, "file", noSupportedItemsReason)
            } catch (e: CancellationException) {
                throw e
            } catch (e: SubscriptionFoundException) {
                // Collected instead of imported, but the entry still occupies its source
                // position: the parser only throws for a single-candidate input, so it
                // spans exactly one item and later failures keep their original numbers.
                subscriptions.add(e.link)
                ImportParseReport.skippedItems(1)
            }
            entryReports.add(report to "$fileName [${entryIndex + 1}] $name")
        }
        val merged = ImportParseReport.merge(entryReports)
        if (merged.proxies.isEmpty()) {
            // Includes an archive of subscription entries only: nothing to create or report.
            return ImportOutcome(0, merged.failures, subscriptions, null)
        }
        val outcome = create(merged.proxies, merged.failures)
        return outcome.copy(subscriptions = subscriptions)
    }

    /**
     * Resolves the import target, deduplicates when the target/current group
     * asks for it, and creates the profiles on IO. Mirrors the fragment's
     * former `import()` core: the target is always resolved, even for an
     * empty proxy list.
     */
    suspend fun create(
        proxies: List<AbstractBean>,
        failures: List<ImportFailure>,
    ): ImportOutcome {
        val target = resolveTarget()
        val finalProxies = if (target.deduplicate) proxies.deduplicateProxies() else proxies
        if (finalProxies.isNotEmpty()) {
            withContext(Dispatchers.IO) {
                for (proxy in finalProxies) {
                    createProfile(target.groupId, proxy)
                }
            }
        }
        return ImportOutcome(finalProxies.size, failures, emptyList(), target.groupId)
    }
}
