package io.nekohasekai.sagernet

import com.google.gson.JsonParser
import io.nekohasekai.sagernet.group.editor.*
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test
import java.io.IOException

/**
 * 复审 #1：旧代次基线（preview.8 模块写出的 snapshot.json、升级前遗留的草稿日志）没有
 * configProtocol。模块侧 DecodeSnapshot 要求 configProtocol==2，否则以 module_bundle_mismatch
 * 拒绝。回滚提交、草稿恢复、读取基线三条路径都必须补齐协议；显式写了其它协议值的仍 fail-closed。
 */
class GroupLegacyBaselineProtocolTest {
    private val legacyBaseline = """{"schemaVersion":1,"profileId":7,"config":{"old":true}}"""
    private val currentBaseline = """{"schemaVersion":1,"configProtocol":2,"profileId":7,"config":{"old":true}}"""
    private val foreignBaseline = """{"schemaVersion":1,"configProtocol":3,"profileId":7,"config":{"old":true}}"""

    /** 与 rootmodule/runtime.go DecodeSnapshot 一致：configProtocol 必须等于 2。 */
    private fun moduleDecode(json: String) {
        val protocol = JsonParser.parseString(json).asJsonObject["configProtocol"]?.asInt ?: 0
        if (protocol != 2) throw IOException("module_bundle_mismatch")
    }

    private class CommitHost(val baseline: String) : CandidateHost {
        val commands = mutableListOf<Pair<String, String>>()
        var revision = "r1"
        var confirmationFailed = false
        lateinit var decode: (String) -> Unit
        override suspend fun inputVersion() = "db1"
        override suspend fun freshStatus(): CandidateStatus {
            // 新候选已生效但确认读失败：触发回滚到旧基线。
            if (revision == "r2" && !confirmationFailed) { confirmationFailed = true; throw IOException("status_unavailable") }
            return CandidateStatus(revision, "stopped", "")
        }
        override suspend fun capture(expectedRevision: String, inputVersion: String) = CandidateSnapshot(
            """{"configProtocol":2,"expectedRevision":"$expectedRevision","config":{}}""", inputVersion, expectedRevision, baseline)
        override suspend fun command(command: String, candidate: CandidateSnapshot): CandidateStatus {
            decode(candidate.json)
            commands += command to candidate.json
            val rollback = JsonParser.parseString(candidate.json).asJsonObject["config"].asJsonObject["old"]?.asBoolean == true
            if (command == "config apply") revision = if (rollback) "restored" else "r2"
            return CandidateStatus(revision, "stopped", "")
        }
    }

    private fun commitHost(baseline: String) = CommitHost(baseline).also { it.decode = ::moduleDecode }

    @Test fun rollbackToLegacyBaselineWithoutConfigProtocolSucceeds() = runTest {
        val host = commitHost(legacyBaseline)
        try { GroupCandidateCommit.apply(host); fail("unconfirmed apply reported success") }
        catch (error: IOException) { assertEquals("status_unavailable", error.message) }
        assertEquals("restored", host.revision)
        val rollback = JsonParser.parseString(host.commands.last().second).asJsonObject
        assertEquals(2, rollback["configProtocol"].asInt)
        assertEquals("r2", rollback["expectedRevision"].asString)
    }

    @Test fun rollbackToCurrentBaselineKeepsItsFieldsUnchanged() = runTest {
        val host = commitHost(currentBaseline)
        try { GroupCandidateCommit.apply(host); fail() } catch (error: IOException) { assertEquals("status_unavailable", error.message) }
        val rollback = JsonParser.parseString(host.commands.last().second).asJsonObject
        val expected = JsonParser.parseString(currentBaseline).asJsonObject.apply { addProperty("expectedRevision", "r2") }
        assertEquals(expected, rollback)
    }

    @Test fun rollbackToForeignProtocolBaselineStaysFailClosed() = runTest {
        val host = commitHost(foreignBaseline)
        try { GroupCandidateCommit.apply(host); fail() } catch (error: IOException) { assertEquals("cleanup_required", error.message) }
        // 不得把显式的其它协议改写成 2 再提交。
        assertEquals(listOf("config validate", "config apply"), host.commands.map { it.first })
        assertEquals("r2", host.revision)
    }

    private class RecoveryHost(val saved: String) : GroupRecoveryHost {
        var journal = true
        var revision = "before"
        val commands = mutableListOf<Pair<String, String>>()
        lateinit var decode: (String) -> Unit
        override fun pending() = journal
        override fun baseline() = saved
        override fun restoreLocal() {}
        override fun clearJournal() { journal = false }
        override suspend fun status() = CandidateStatus(revision, "stopped", "")
        override suspend fun command(command: String, candidate: CandidateSnapshot): CandidateStatus {
            decode(candidate.json)
            commands += command to candidate.json
            if (command == "config apply") revision = "restored"
            return CandidateStatus(revision, "stopped", "")
        }
    }

    private fun recoveryHost(saved: String) = RecoveryHost(saved).also { it.decode = ::moduleDecode }

    @Test fun recoveringPreUpgradeDraftWithoutConfigProtocolSucceeds() = runTest {
        val host = recoveryHost(legacyBaseline)
        assertEquals("restored", GroupDraftRecovery.recover(host).revision)
        assertFalse(host.journal)
        assertEquals(2, JsonParser.parseString(host.commands.last().second).asJsonObject["configProtocol"].asInt)
    }

    @Test fun recoveringCurrentDraftKeepsItsFieldsUnchanged() = runTest {
        val host = recoveryHost(currentBaseline)
        GroupDraftRecovery.recover(host)
        val expected = JsonParser.parseString(currentBaseline).asJsonObject.apply { addProperty("expectedRevision", "before") }
        assertEquals(expected, JsonParser.parseString(host.commands.last().second).asJsonObject)
    }

    @Test fun recoveringForeignProtocolDraftFailsClosedBeforeAnyCommand() = runTest {
        val host = recoveryHost(foreignBaseline)
        try { GroupDraftRecovery.recover(host); fail() } catch (error: IOException) { assertEquals("module_bundle_mismatch", error.message) }
        assertTrue(host.commands.isEmpty())
        assertTrue(host.journal)
    }

    private val rev = "a".repeat(64)

    @Test fun readingLegacyGenerationSnapshotFillsConfigProtocolForTheSavedBaseline() = runTest {
        val read = EditorBaselineReader.read(rev, { legacyBaseline.toByteArray() }, { rev })
        assertEquals(2, read["configProtocol"].asInt)
        assertEquals(rev, read["expectedRevision"].asString)
    }

    @Test fun readingForeignProtocolGenerationSnapshotFailsClosed() = runTest {
        try { EditorBaselineReader.read(rev, { foreignBaseline.toByteArray() }, { rev }); fail() }
        catch (error: IOException) { assertEquals("module_bundle_mismatch", error.message) }
    }

    @Test fun nonIntegerConfigProtocolFailsClosed() {
        for (raw in listOf("\"2\"", "2.0", "2.5", "3", "true", "{}")) {
            val json = JsonParser.parseString("""{"schemaVersion":1,"configProtocol":$raw}""").asJsonObject
            try { SnapshotProtocol.upgradeLegacy(json); fail(raw) }
            catch (error: IOException) { assertEquals("module_bundle_mismatch", error.message) }
        }
        val integral = JsonParser.parseString("""{"schemaVersion":1,"configProtocol":2}""").asJsonObject
        assertSame(integral, SnapshotProtocol.upgradeLegacy(integral))
    }
}
