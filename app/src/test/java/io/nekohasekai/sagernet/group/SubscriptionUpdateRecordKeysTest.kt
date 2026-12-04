// @author 雾晚
package io.nekohasekai.sagernet.group

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * E：「上次更新」记录是展示用的本机状态，不是设置：不进便携备份，也不参与
 * 分组编辑器的输入版本（否则一次后台失败写入会让 Root 侧候选提交误判冲突）。
 */
class SubscriptionUpdateRecordKeysTest {

    @Test
    fun keyIsPerGroupAndRecognised() {
        assertEquals("subscriptionLastUpdate_42", SubscriptionUpdateRecordKeys.key(42L))
        assertTrue(SubscriptionUpdateRecordKeys.isRecordKey("subscriptionLastUpdate_42"))
        assertFalse(SubscriptionUpdateRecordKeys.isRecordKey("subscriptionLink"))
        assertFalse(SubscriptionUpdateRecordKeys.isRecordKey("subscriptionLastUpdated"))
    }

    @Test
    fun groupIdOfParsesRecordKeysOnly() {
        assertEquals(42L, SubscriptionUpdateRecordKeys.groupIdOf("subscriptionLastUpdate_42"))
        assertEquals(0L, SubscriptionUpdateRecordKeys.groupIdOf("subscriptionLastUpdate_0"))
        // 临时组可能留下负数 id 的键，孤儿清理也要能识别并删掉。
        assertEquals(-3L, SubscriptionUpdateRecordKeys.groupIdOf("subscriptionLastUpdate_-3"))
        assertNull(SubscriptionUpdateRecordKeys.groupIdOf("subscriptionLink"))
        assertNull(SubscriptionUpdateRecordKeys.groupIdOf("subscriptionLastUpdate_"))
        assertNull(SubscriptionUpdateRecordKeys.groupIdOf("subscriptionLastUpdate_x"))
    }

    @Test
    fun backupExportAndEditorInputVersionSkipRecordKeys() {
        val backup = File("src/main/java/io/nekohasekai/sagernet/utils/BackupHelper.kt").readText()
        assertTrue(backup.contains("SubscriptionUpdateRecordKeys.isRecordKey"))
        val editor = File("src/main/java/io/nekohasekai/sagernet/group/editor/GroupEditorService.kt").readText()
        assertTrue(editor.contains("SubscriptionUpdateRecordKeys.isRecordKey"))
    }
}
