// @author 雾晚
package io.nekohasekai.sagernet.ui

import android.Manifest
import android.content.Intent
import android.content.pm.ShortcutManager
import android.graphics.ImageDecoder
import android.graphics.BitmapFactory
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.*
import io.nekohasekai.sagernet.utils.ImageBudget
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.getSystemService
import androidx.core.net.toUri
import com.google.zxing.Result
import com.king.zxing.CameraScan
import com.king.zxing.DefaultCameraScan
import com.king.zxing.analyze.QRCodeAnalyzer
import com.king.zxing.util.CodeUtils
import com.king.zxing.util.LogUtils
import com.king.zxing.util.PermissionUtils
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.database.DataStore
import io.nekohasekai.sagernet.database.ProfileManager
import io.nekohasekai.sagernet.database.SagerDatabase
import io.nekohasekai.sagernet.databinding.LayoutScannerBinding
import io.nekohasekai.sagernet.group.ImportFailure
import io.nekohasekai.sagernet.group.MultiImageImportReport
import io.nekohasekai.sagernet.group.RawUpdater
import io.nekohasekai.sagernet.ktx.deduplicateProxies
import io.nekohasekai.sagernet.ktx.*
import java.util.concurrent.atomic.AtomicInteger


class ScannerActivity : ThemedActivity(),
    CameraScan.OnScanResultCallback {

    private fun runOnDefaultDispatcher(block: suspend CoroutineScope.() -> Unit): Job =
        lifecycleScope.launch(Dispatchers.IO, block = block)

    lateinit var binding: LayoutScannerBinding
    lateinit var cameraScan: CameraScan

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (Build.VERSION.SDK_INT >= 25) getSystemService<ShortcutManager>()!!.reportShortcutUsed("scan")
        // E2：旋转屏幕重建后恢复「已扫过一次」与已导入数量，避免同一张码被重复导入、
        // 也避免 onDestroy 的提示把计数报成 0。进行中的导入随旧实例的 scope 一起取消，
        // 门闩在新实例上重新是空闲的——这是可接受的：重建后用户会重新对准或重选。
        if (savedInstanceState != null) {
            importGate.restoreScanned(savedInstanceState.getBoolean(STATE_SCANNED, false))
            importedN.set(savedInstanceState.getInt(STATE_IMPORTED, 0))
        }
        binding = LayoutScannerBinding.inflate(layoutInflater)
        setContentView(binding.root)

        // 二维码库
        initCameraScan()
        startCamera()
        binding.ivFlashlight.setOnClickListener { toggleTorchState() }
        binding.ivPhotoLibrary.setOnClickListener {
            // Single-flight: never open a second picker while one is open or an
            // import (image batch or single scan) is still running.
            if (!importGate.tryOpenPicker()) return@setOnClickListener
            if (!startFilesForResult(importCodeFile, "image/*")) importGate.onPickerLaunchFailed()
        }
    }

    val importCodeFile = registerForActivityResult(ActivityResultContracts.GetMultipleContents()) { uris ->
        // E2：选择器返回时必须区分「没选」「已有导入在跑」「单扫已完成」，
        // 修复前一律静默返回 null，用户选了图却什么都没发生。
        val outcome = importGate.onPickerResultDetailed(uris.size) {
            // Batch state is local to this run; nothing on the Activity is shared
            // between batches, so overlapping batches cannot corrupt each other.
            val batch = MultiImageImportReport()
            try {
                for (uri in uris) {
                    val source = batch.nextImageSource()
                    try {
                        val bitmap = io.nekohasekai.sagernet.utils.BoundedImageDecoder.decode(contentResolver, uri)
                        val result = try {
                            ensureActive()
                            CodeUtils.parseCodeResult(bitmap)
                        } finally {
                            bitmap.recycle()
                        }
                        if (result == null || result.text.isNullOrBlank()) {
                            throw IllegalArgumentException("QR code not found")
                        }
                        importResult(result, batch, source)
                    } catch (e: kotlinx.coroutines.CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Logs.w(e)
                        batch.addImageFailure(source, e.readableMessage)
                    }
                }
                val successCount = saveMultiImportResults(batch)
                onMainDispatcher {
                    if (isFinishing || isDestroyed) return@onMainDispatcher
                    if (!ImportReportDialog.showIfFailed(
                            this@ScannerActivity,
                            successCount,
                            batch.failures,
                        ) { finish() }
                    ) {
                        finish()
                    }
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                Logs.w(e)
                onMainDispatcher {
                    if (isFinishing || isDestroyed) return@onMainDispatcher
                    Toast.makeText(app, e.readableMessage, Toast.LENGTH_LONG).show()
                }
            }
        }
        // E2：按原因提示用户，不再一律静默丢弃。
        when (outcome) {
            ScanImportGate.PickerOutcome.SINGLE_SCAN_ALREADY_DONE ->
                Toast.makeText(app, R.string.scan_import_already_done, Toast.LENGTH_LONG).show()
            ScanImportGate.PickerOutcome.IMPORT_RUNNING ->
                Logs.w("ScannerActivity: picker result ignored, an import is already running")
            ScanImportGate.PickerOutcome.NOTHING_PICKED, ScanImportGate.PickerOutcome.STARTED -> Unit
        }
    }

    var importedN = AtomicInteger(0)

    /** Single-flight latch shared by the image picker, batch import and scans. */
    private val importGate = ScanImportGate { block -> runOnDefaultDispatcher(block) }

    private suspend fun saveMultiImportResults(batch: MultiImageImportReport): Int {
        if (batch.pendingProxies.isEmpty()) return 0

        val currentGroupId = DataStore.selectedGroupForImport()
        val targetGroup = SagerDatabase.groupDao.getById(currentGroupId)
        val currentGroup = DataStore.currentGroup()
        val shouldDeduplicate = (targetGroup?.subscription?.deduplication == true) ||
            (currentGroup.subscription?.deduplication == true)
        val results = if (shouldDeduplicate) {
            batch.pendingProxies.deduplicateProxies()
        } else {
            batch.pendingProxies.toList()
        }
        var created = 0
        if (results.isNotEmpty()) {
            if (DataStore.selectedGroup != currentGroupId) {
                DataStore.selectedGroup = currentGroupId
            }
            for (profile in results) {
                ProfileManager.createProfile(currentGroupId, profile)
                created++
                importedN.addAndGet(1)
            }
        }
        batch.clearPending()
        return created
    }

    /**
     * 接收扫码结果回调
     * @param result 扫码结果
     * @return 返回true表示拦截，将不自动执行后续逻辑，为false表示不拦截，默认不拦截
     */
    override fun onScanResultCallback(result: Result?): Boolean {
        // Single-flight gate shared with the image picker: while any import is
        // running, scans are ignored so they cannot start a competing import
        // or finish the Activity early.
        //
        // E2：multi=true 的扫码路径已删除——生产无人调用，且它在 importResult 里
        // 只把结果累进 MultiImageImportReport 后 return，从不保存节点。
        // 保留它等于留一条「扫了不入库」的静默失败路径。
        importGate.onScanResult {
            importResult(result)
        }
        return true
    }

    private suspend fun importResult(
        result: Result?,
        batch: MultiImageImportReport? = null,
        multiSource: String? = null,
    ) {
        var reportDialogShown = false
        val multi = batch != null
        val source = if (multi) multiSource ?: batch!!.nextImageSource() else null
        try {
            val text = result?.text ?: throw Exception("QR code not found")
            val report = RawUpdater.parseRawReport(text).withFallbackFailureIfInputBlank(
                text,
                "QR",
                getString(R.string.import_report_qr_no_share_links),
            )
            val rawResults = report.proxies
            if (multi) {
                batch!!.addParsed(source!!, report)
                return
            }
            val currentGroupId = DataStore.selectedGroupForImport()
            val targetGroup = SagerDatabase.groupDao.getById(currentGroupId)
            val currentGroup = DataStore.currentGroup()
            val shouldDeduplicate = (targetGroup?.subscription?.deduplication == true) ||
                (currentGroup.subscription?.deduplication == true)
            val results = if (shouldDeduplicate) rawResults.deduplicateProxies() else rawResults
            var addedCount = 0
            if (results.isNotEmpty()) {
                if (DataStore.selectedGroup != currentGroupId) {
                    DataStore.selectedGroup = currentGroupId
                }
                for (profile in results) {
                    ProfileManager.createProfile(currentGroupId, profile)
                    addedCount++
                    importedN.addAndGet(1)
                }
            }
            onMainDispatcher {
                if (report.failures.isNotEmpty()) {
                    reportDialogShown = ImportReportDialog.showIfFailed(
                        this@ScannerActivity,
                        addedCount,
                        report.failures,
                    ) {
                        finish()
                    }
                } else if (results.isEmpty()) {
                    Toast.makeText(app, R.string.action_import_err, Toast.LENGTH_SHORT).show()
                }
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: SubscriptionFoundException) {
            if (multi) {
                // Inside a batch a subscription link must not hijack the flow;
                // record it as this image's failure and keep the batch going.
                batch!!.addImageFailure(source!!, ImportFailure.reasonOf(e))
                return
            }
            onMainDispatcher {
                if (isFinishing || isDestroyed) return@onMainDispatcher
                startActivity(Intent(this@ScannerActivity, MainActivity::class.java).apply {
                    action = Intent.ACTION_VIEW
                    data = e.link.toUri()
                })
            }
        } catch (e: Throwable) {
            Logs.w(e)
            if (multi) {
                // Parse errors may quote the scanned text; keep only the error type in the report.
                batch!!.addImageFailure(source!!, ImportFailure.reasonOf(e))
            } else {
                onMainDispatcher {
                    var text = getString(R.string.action_import_err)
                    text += "\n" + e.readableMessage
                    Toast.makeText(app, text, Toast.LENGTH_SHORT).show()
                }
            }
        }
        if (!multi && !reportDialogShown) onMainDispatcher { finish() }
    }

    /**
     * 初始化CameraScan
     */
    fun initCameraScan() {
        cameraScan = DefaultCameraScan(this, binding.previewView)
        cameraScan.setAnalyzer(QRCodeAnalyzer())
        cameraScan.setOnScanResultCallback(this)
        cameraScan.setNeedAutoZoom(true)
    }

    /**
     * 启动相机预览
     */
    fun startCamera() {
        if (PermissionUtils.checkPermission(this, Manifest.permission.CAMERA)) {
            cameraScan.startCamera()
        } else {
            LogUtils.d("checkPermissionResult != PERMISSION_GRANTED")
            PermissionUtils.requestPermission(
                this, Manifest.permission.CAMERA, CAMERA_PERMISSION_REQUEST_CODE
            )
        }
    }

    /**
     * 释放相机
     */
    private fun releaseCamera() {
        cameraScan.release()
    }

    /**
     * 切换闪光灯状态（开启/关闭）
     */
    protected fun toggleTorchState() {
        val isTorch = cameraScan.isTorchEnabled
        cameraScan.enableTorch(!isTorch)
        binding.ivFlashlight.isSelected = !isTorch
    }

    val CAMERA_PERMISSION_REQUEST_CODE = 0X86

    override fun onRequestPermissionsResult(
        requestCode: Int, permissions: Array<String>, grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == CAMERA_PERMISSION_REQUEST_CODE) {
            requestCameraPermissionResult(permissions, grantResults)
        }
    }

    /**
     * 请求Camera权限回调结果
     * @param permissions
     * @param grantResults
     */
    fun requestCameraPermissionResult(permissions: Array<String>, grantResults: IntArray) {
        if (PermissionUtils.requestPermissionsResult(
                Manifest.permission.CAMERA, permissions, grantResults
            )
        ) {
            startCamera()
        } else {
            finish()
        }
    }

    override fun onDestroy() {
        releaseCamera()
        super.onDestroy()
        if (importedN.get() > 0) {
            var text = getString(R.string.action_import_msg)
            text += "\n" + importedN.get() + " profile(s)"
            Toast.makeText(app, text, Toast.LENGTH_LONG).show()
        }
    }

    // E2：旋转屏幕时把「已扫过一次」与已导入数量存进 SavedState，
    // 重建后恢复，避免重复导入与计数归零。不得靠改 configChanges 绕过。
    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(STATE_SCANNED, importGate.hasScanned)
        outState.putInt(STATE_IMPORTED, importedN.get())
    }

    companion object {
        private const val STATE_SCANNED = "scan_import_gate_scanned"
        private const val STATE_IMPORTED = "scan_imported_count"
    }
}
