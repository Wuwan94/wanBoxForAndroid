package io.nekohasekai.sagernet.ui

import android.content.Intent
import android.os.Bundle
import android.view.View
import androidx.core.view.isVisible
import androidx.lifecycle.lifecycleScope
import io.nekohasekai.sagernet.core.CoreRuntime
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.databinding.LayoutNetworkBinding
import io.nekohasekai.sagernet.ktx.app
import io.nekohasekai.sagernet.utils.LandingIpManager
import com.google.common.net.InetAddresses
import moe.matsuri.nb4a.utils.SendLog
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.InetAddress
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class NetworkFragment : NamedFragment(R.layout.layout_network) {

    override fun name0() = app.getString(R.string.tools_network)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val binding = LayoutNetworkBinding.bind(view)

        // @author 雾晚：STUN 探测依赖内嵌核心；瘦管理器（仅 Root 模块）里直接隐藏入口。
        binding.stunCard.isVisible = CoreRuntime.available
        // remove(D2): 瘦构建不绑定 STUN 入口
        if (CoreRuntime.available) binding.stunTest.setOnClickListener {
            startActivity(Intent(requireContext(), StunActivity::class.java))
        }

        binding.dnsLeakTest.setOnClickListener {
            binding.dnsLeakResult.visibility = View.VISIBLE
            binding.dnsLeakResult.text = getString(R.string.testing_dns)
            binding.dnsLeakTest.isEnabled = false

            viewLifecycleOwner.lifecycleScope.launch(Dispatchers.IO) {
                val sb = StringBuilder()
                try {
                    // 1. Check DNS resolution for Fake-IP
                    val testHost = "www.google.com"
                    val resolvedIps = try {
                        InetAddress.getAllByName(testHost).mapNotNull { it.hostAddress }.distinct()
                    } catch (e: Exception) {
                        emptyList()
                    }

                    val fakeIp = resolvedIps.firstOrNull { it.startsWith("198.18.") || it.startsWith("198.19.") }
                    if (fakeIp != null) {
                        sb.append(getString(R.string.dns_diag_fakeip_active, fakeIp))
                    } else if (resolvedIps.isEmpty()) {
                        sb.append(getString(R.string.dns_diag_resolve_failed))
                    } else {
                        sb.append(getString(R.string.dns_diag_resolved_ips, resolvedIps.joinToString()))
                    }

                    // 2. Check egress IP & resolver via public API
                    val client = OkHttpClient.Builder()
                        .connectTimeout(5, TimeUnit.SECONDS)
                        .readTimeout(5, TimeUnit.SECONDS)
                        .callTimeout(5, TimeUnit.SECONDS)
                        .build()

                    val req = Request.Builder().url("https://1.1.1.1/cdn-cgi/trace").build()
                    val trace = try {
                        client.newCall(req).execute().use { response ->
                            if (response.isSuccessful) response.body?.string() else null
                        }
                    } catch (_: Exception) {
                        null
                    }

                    if (!trace.isNullOrBlank()) {
                        val lines = trace.lines().associate {
                            val parts = it.split("=")
                            if (parts.size == 2) parts[0] to parts[1] else "" to ""
                        }
                        val ip = lines["ip"]
                        val loc = lines["loc"]
                        val unknown = getString(R.string.dns_diag_unknown)
                        sb.append(getString(R.string.dns_diag_egress_ip, ip ?: unknown, loc ?: unknown))
                        sb.append(getString(R.string.dns_trace_not_leak_proof))
                    } else {
                        sb.append(getString(R.string.dns_trace_unreachable))
                    }
                } catch (e: Exception) {
                    sb.append(getString(R.string.dns_diag_completed_error, e.message))
                }

                withContext(Dispatchers.Main.immediate) {
                    binding.dnsLeakResult.text = sb.toString().trim()
                    binding.dnsLeakTest.isEnabled = true
                }
            }
        }

        val modes = listOf("trace", "rulesets", "dns-a", "dns-aaaa", "dns-cname", "dns-mx", "dns-ns", "dns-txt", "dns-soa")
        val labels = listOf(getString(R.string.toolbox_trace_title), getString(R.string.toolbox_ruleset_lookup)) +
            modes.drop(2).map { getString(R.string.toolbox_dns_type, it.substringAfter('-').uppercase(java.util.Locale.ROOT)) }
        binding.toolboxTraceMode.adapter = android.widget.ArrayAdapter(requireContext(),
            android.R.layout.simple_spinner_dropdown_item, labels)
        binding.toolboxTraceStart.setOnClickListener {
            val target = binding.toolboxTraceTarget.text.toString().trim()
            if (target.isBlank() || target.any { it.isWhitespace() || it in "/?#@[]%" }) {
                binding.toolboxTraceTarget.error = getString(R.string.toolbox_trace_target)
                binding.toolboxTraceTarget.requestFocus()
                return@setOnClickListener
            }
            val mode = modes.getOrNull(binding.toolboxTraceMode.selectedItemPosition) ?: "trace"
            val rawPort = if (mode.startsWith("dns-")) "53" else binding.toolboxTracePort.text.toString()
            val port = if (rawPort.isEmpty()) 443 else rawPort.toIntOrNull()
            if (port == null || port !in 1..65535) {
                binding.toolboxTracePort.error = getString(R.string.toolbox_trace_port_invalid)
                binding.toolboxTracePort.requestFocus()
                return@setOnClickListener
            }
            val network = if (binding.toolboxTraceUdp.isChecked) "udp" else "tcp"
            binding.toolboxTraceStart.isEnabled = false
            binding.toolboxTraceResult.isVisible = true
            binding.toolboxTraceResult.setText(R.string.toolbox_trace_loading)
            viewLifecycleOwner.lifecycleScope.launch {
                try {
                    val raw = io.nekohasekai.sagernet.bg.RootModuleClient.routeTrace(target, network, port, mode)
                    binding.toolboxTraceResult.text = renderRuleTrace(raw)
                } finally {
                    binding.toolboxTraceStart.isEnabled = true
                }
            }
        }

        @Suppress("UNCHECKED_CAST")
        binding.toolboxSpeedProvider.adapter = android.widget.ArrayAdapter(requireContext(),
            android.R.layout.simple_spinner_dropdown_item,
            resources.getStringArray(R.array.toolbox_speed_providers))
        binding.toolboxSpeedProto.adapter = android.widget.ArrayAdapter(requireContext(),
            android.R.layout.simple_spinner_dropdown_item,
            resources.getStringArray(R.array.toolbox_speed_protos))
        binding.toolboxSpeedThreads.adapter = android.widget.ArrayAdapter(requireContext(),
            android.R.layout.simple_spinner_dropdown_item,
            resources.getStringArray(R.array.toolbox_speed_thread_counts))
        renderSpeedHistory(binding)

        binding.toolboxSpeedStart.setOnClickListener {
            val provider = listOf("cloudflare", "apple", "ookla")
                .getOrElse(binding.toolboxSpeedProvider.selectedItemPosition) { "cloudflare" }
            val proto = listOf("auto", "h1", "h2", "h3")
                .getOrElse(binding.toolboxSpeedProto.selectedItemPosition) { "auto" }
            val threads = listOf(1, 4, 8)
                .getOrElse(binding.toolboxSpeedThreads.selectedItemPosition) { 4 }
            val city = binding.toolboxSpeedCity.text.toString().trim()
                .filter { !it.isISOControl() && it !in "&?#%/@\\" }.take(60)
            val uploadOnly = binding.toolboxSpeedUpload.isChecked
            com.google.android.material.dialog.MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.toolbox_speed_title)
                .setItems(resources.getStringArray(R.array.toolbox_speed_outbounds)) { _, selection ->
                    val direct = selection >= 1
                    val params = org.json.JSONObject().apply {
                        put("provider", provider)
                        put("proto", proto)
                        put("direct", direct)
                        put("upload", uploadOnly)
                        if (city.isNotEmpty()) put("city", city)
                    }
                    binding.toolboxSpeedStart.isEnabled = false
                    binding.toolboxSpeedResult.isVisible = true
                    binding.toolboxSpeedResult.setText(R.string.toolbox_trace_loading)
                    binding.toolboxSpeedGauge.setReading(null, "Mbps",
                        androidx.core.content.ContextCompat.getColor(requireContext(),
                            if (uploadOnly) R.color.speed_upload else R.color.speed_accent),
                        indeterminate = true)
                    notifySpeedRunning()
                    viewLifecycleOwner.lifecycleScope.launch {
                        try {
                            val raw = io.nekohasekai.sagernet.bg.RootModuleClient.routeTrace(
                                params.toString(), "tcp", threads, "speed-tool")
                            binding.toolboxSpeedResult.text = renderRootSpeed(raw, binding)
                        } finally {
                            binding.toolboxSpeedStart.isEnabled = true
                        }
                    }
                }
                .show()
        }

        binding.toolboxIpLookup.setOnClickListener {
            val input = binding.toolboxIpInput.text.toString().trim()
            if (!InetAddresses.isInetAddress(input) || '%' in input) {
                binding.toolboxIpInput.error = getString(R.string.toolbox_ip_literal)
                binding.toolboxIpInput.requestFocus()
                return@setOnClickListener
            }
            binding.toolboxIpInput.error = null
            binding.toolboxIpInput.isEnabled = false
            binding.toolboxIpLookup.isEnabled = false
            binding.toolboxIpResult.isVisible = true
            binding.toolboxIpResult.setText(R.string.toolbox_ip_loading)
            viewLifecycleOwner.lifecycleScope.launch {
                try {
                    val result = withContext(Dispatchers.IO) { LandingIpManager.lookupIpGeo(input) }
                    binding.toolboxIpResult.text = when {
                        result == null -> getString(R.string.toolbox_ip_unavailable)
                        result.isPrivate -> getString(R.string.toolbox_ip_private, result.ip)
                        else -> listOf(result.ip, result.location, result.asn, result.org,
                            getString(R.string.toolbox_ip_source, result.source))
                            .filter(String::isNotBlank).joinToString("\n")
                    }
                } finally {
                    binding.toolboxIpInput.isEnabled = true
                    binding.toolboxIpLookup.isEnabled = true
                }
            }
        }

        binding.exportCrashLog.setOnClickListener {
            SendLog.sendLog(requireContext(), "OWN_Diagnostics")
        }
    }

    private fun renderRootSpeed(raw: String?, binding: LayoutNetworkBinding? = null): String = try {
        requireNotNull(raw)
        val result = com.google.gson.JsonParser.parseString(raw).asJsonObject
        val outcome = result.get("outcome").asString
        require(outcome == "speed" || outcome == "speed-upload" ||
            outcome == "speed-tool" || outcome == "speed-tool-upload")
        val downMbps = (result.get("downloadBps")?.asLong ?: result.get("bitsPerSecond").asLong) / 1_000_000.0
        val upMbps = result.get("uploadBps")?.asLong?.let { it / 1_000_000.0 } ?: 0.0
        val latency = result.get("latencyMs")?.asLong?.takeIf { it > 0 }?.let { "$it ms" } ?: "—"
        val loaded = result.get("loadedLatencyMs")?.asLong?.takeIf { it > 0 }?.let { "$it ms" } ?: "—"
        val rpm = result.get("rpm")?.asInt ?: 0
        val provider = result.get("provider")?.asString?.takeIf(String::isNotEmpty)
            ?: result.get("target")?.asString.orEmpty()
        val server = result.get("server")?.asString?.takeIf(String::isNotEmpty) ?: provider
        val city = result.get("city")?.asString.orEmpty()
        val colo = result.get("colo")?.asString.orEmpty()
        val country = result.get("country")?.asString.orEmpty()
        val serverLabel = listOf(server, city, colo, country).filter(String::isNotBlank).joinToString(" · ")
        val text = if (outcome.startsWith("speed-tool")) {
            getString(R.string.toolbox_speed_detail, provider, serverLabel.ifEmpty { provider },
                result.get("protocol")?.asString.orEmpty(), downMbps, upMbps, rpm, latency, loaded,
                result.get("outbound")?.asString.orEmpty())
        } else {
            getString(R.string.toolbox_speed_result, downMbps, result.get("protocol").asString,
                result.get("bytes").asLong, latency, result.get("outbound")?.asString.orEmpty(), loaded,
                getString(if (outcome == "speed-upload") R.string.toolbox_speed_upload else R.string.toolbox_speed_download))
        }
        if (binding != null) {
            val accent = androidx.core.content.ContextCompat.getColor(requireContext(),
                if (outcome.contains("upload")) R.color.speed_upload else R.color.speed_accent)
            binding.toolboxSpeedGauge.setReading(if (outcome.contains("upload")) upMbps else downMbps,
                "Mbps", accent)
            val samples = result.getAsJsonArray("samples")?.mapNotNull { runCatching { it.asDouble }.getOrNull() }
                ?: emptyList()
            if (samples.size >= 2) binding.toolboxSpeedChart.setSamples(samples, accent)
            saveSpeedHistory(provider, downMbps, upMbps, rpm)
            renderSpeedHistory(binding)
            notifySpeedDone(downMbps, upMbps, rpm)
        }
        text
    } catch (_: RuntimeException) {
        binding?.toolboxSpeedGauge?.setReading(null, "Mbps",
            androidx.core.content.ContextCompat.getColor(requireContext(), R.color.speed_accent))
        getString(R.string.toolbox_speed_unavailable)
    }

    private fun speedHistoryPrefs() =
        requireContext().getSharedPreferences("toolbox_speed_history", android.content.Context.MODE_PRIVATE)

    private fun saveSpeedHistory(provider: String, downMbps: Double, upMbps: Double, rpm: Int) {
        try {
            val time = java.text.SimpleDateFormat("MM-dd HH:mm", java.util.Locale.getDefault())
                .format(java.util.Date())
            val entry = org.json.JSONObject().apply {
                put("time", time); put("provider", provider)
                put("down", downMbps); put("up", upMbps); put("rpm", rpm)
            }
            val existing = runCatching {
                org.json.JSONArray(speedHistoryPrefs().getString("entries", "[]"))
            }.getOrDefault(org.json.JSONArray())
            val merged = org.json.JSONArray().put(entry)
            for (i in 0 until minOf(existing.length(), 9)) merged.put(existing.getJSONObject(i))
            speedHistoryPrefs().edit().putString("entries", merged.toString()).apply()
        } catch (_: RuntimeException) {
        }
    }

    private fun renderSpeedHistory(binding: LayoutNetworkBinding) {
        try {
            val entries = org.json.JSONArray(speedHistoryPrefs().getString("entries", "[]"))
            if (entries.length() == 0) {
                binding.toolboxSpeedHistory.isVisible = false
                return
            }
            binding.toolboxSpeedHistory.isVisible = true
            binding.toolboxSpeedHistory.text = buildString {
                appendLine(getString(R.string.toolbox_speed_history_title))
                for (i in 0 until entries.length()) {
                    val e = entries.getJSONObject(i)
                    appendLine(getString(R.string.toolbox_speed_history_entry,
                        "${e.optString("time")} ${e.optString("provider")}",
                        e.optDouble("down"), e.optDouble("up"), e.optInt("rpm")))
                }
            }.trimEnd()
        } catch (_: RuntimeException) {
            binding.toolboxSpeedHistory.isVisible = false
        }
    }

    private fun speedNotificationManager(): android.app.NotificationManager? =
        requireContext().getSystemService(android.app.NotificationManager::class.java)

    private fun speedNotificationAllowed(): Boolean {
        if (android.os.Build.VERSION.SDK_INT >= 33 &&
            androidx.core.content.ContextCompat.checkSelfPermission(requireContext(),
                android.Manifest.permission.POST_NOTIFICATIONS) !=
            android.content.pm.PackageManager.PERMISSION_GRANTED) return false
        val mgr = speedNotificationManager() ?: return false
        mgr.createNotificationChannel(android.app.NotificationChannel("toolbox_speed",
            getString(R.string.toolbox_speed_notif_channel), android.app.NotificationManager.IMPORTANCE_LOW))
        return true
    }

    private fun notifySpeedRunning() {
        if (!speedNotificationAllowed()) return
        val notification = androidx.core.app.NotificationCompat.Builder(requireContext(), "toolbox_speed")
            .setSmallIcon(R.drawable.ic_throne_tile)
            .setContentTitle(getString(R.string.toolbox_speed_notif_running))
            .setOngoing(true).build()
        try {
            androidx.core.app.NotificationManagerCompat.from(requireContext()).notify(9101, notification)
        } catch (_: SecurityException) {
        }
    }

    private fun notifySpeedDone(downMbps: Double, upMbps: Double, rpm: Int) {
        if (!speedNotificationAllowed()) return
        val notification = androidx.core.app.NotificationCompat.Builder(requireContext(), "toolbox_speed")
            .setSmallIcon(R.drawable.ic_throne_tile)
            .setContentTitle(getString(R.string.toolbox_speed_title))
            .setContentText(getString(R.string.toolbox_speed_notif_done, downMbps, upMbps, rpm))
            .setStyle(androidx.core.app.NotificationCompat.BigTextStyle()
                .bigText(getString(R.string.toolbox_speed_notif_done, downMbps, upMbps, rpm)))
            .setAutoCancel(true).build()
        try {
            androidx.core.app.NotificationManagerCompat.from(requireContext()).notify(9101, notification)
        } catch (_: SecurityException) {
        }
    }

    private fun renderRuleTrace(raw: String?): String = try {
        requireNotNull(raw)
        val result = com.google.gson.JsonParser.parseString(raw).asJsonObject
        val steps = result.getAsJsonArray("steps")
        require(steps.size() <= 512)
        buildString {
            appendLine(result.get("target").asString)
            when (val outcome = result.get("outcome").asString) {
                "rulesets" -> appendLine(getString(R.string.toolbox_trace_ruleset_count, result.get("total").asInt))
                "needs_context", "truncated" -> appendLine(getString(R.string.toolbox_trace_inconclusive))
                else -> appendLine(getString(R.string.toolbox_trace_outcome, outcome,
                    result.get("outbound")?.asString.orEmpty().ifEmpty { "—" }))
            }
            result.getAsJsonArray("records")?.forEach { appendLine(it.asString) }
            steps.forEach { step ->
                val row = step.asJsonObject
                appendLine(getString(R.string.toolbox_trace_step, row.get("index").asInt,
                    row.get("action").asString,
                    getString(if (row.get("matched").asBoolean) R.string.toolbox_trace_match else R.string.toolbox_trace_miss)))
                row.get("condition")?.asString?.takeIf(String::isNotEmpty)?.let { appendLine("  $it") }
            }
        }.trimEnd()
    } catch (_: RuntimeException) {
        getString(R.string.toolbox_trace_unavailable)
    }

}
