package com.mugong.deviceaudit

import android.app.Activity
import android.os.Bundle
import android.os.Build
import android.provider.Settings
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.widget.*
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.security.keystore.KeyInfo
import java.io.File
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.spec.RSAKeyGenParameterSpec
import java.util.Locale

class MainActivity : Activity() {
    private lateinit var output: TextView
    private lateinit var runButton: Button

    data class Finding(val title: String, val state: String, val detail: String)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 28, 24, 24)
        }
        val title = TextView(this).apply {
            text = "Android 环境审计"
            textSize = 25f
            typeface = Typeface.DEFAULT_BOLD
        }
        val subtitle = TextView(this).apply {
            text = "只读检测 · 不申请 Root · 不修改系统"
            textSize = 13f
            setPadding(0, 8, 0, 18)
        }
        runButton = Button(this).apply { text = "开始完整检测" }
        output = TextView(this).apply {
            textSize = 14f
            setTextIsSelectable(true)
            setPadding(0, 18, 0, 18)
        }
        val scroll = ScrollView(this).apply { addView(output) }
        root.addView(title)
        root.addView(subtitle)
        root.addView(runButton)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
        runButton.setOnClickListener { runAudit() }
        runAudit()
    }

    private fun runAudit() {
        runButton.isEnabled = false
        output.text = "正在检查设备……"
        Thread {
            val findings = mutableListOf<Finding>()
            findings += deviceInfo()
            findings += rootChecks()
            findings += bootloaderChecks()
            findings += avbAndVabChecks()
            findings += keyChecks()
            findings += traceChecks()
            val report = buildString {
                appendLine("ANDROID 环境检测报告")
                appendLine("时间：${java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(java.util.Date())}")
                appendLine("设备：${Build.MANUFACTURER} ${Build.MODEL}")
                appendLine("Android：${Build.VERSION.RELEASE} / API ${Build.VERSION.SDK_INT}")
                appendLine("安全补丁：${Build.VERSION.SECURITY_PATCH}")
                appendLine("=".repeat(34))
                findings.forEach {
                    appendLine()
                    appendLine("[${it.state}] ${it.title}")
                    appendLine(it.detail)
                }
                appendLine()
                appendLine("说明：这是普通应用权限下的本机只读检查。Root 隐藏、属性 Hook、内核级篡改可能影响结果。")
                appendLine("“未发现”不等于绝对不存在；“疑似”也不等于已确认。")
            }
            runOnUiThread {
                output.text = report
                runButton.isEnabled = true
            }
        }.start()
    }

    private fun prop(name: String): String {
        return try {
            val p = Runtime.getRuntime().exec(arrayOf("/system/bin/getprop", name))
            val value = p.inputStream.bufferedReader().use { it.readText() }.trim()
            p.waitFor()
            value
        } catch (_: Exception) { "" }
    }

    private fun deviceInfo() = listOf(
        Finding("设备与系统", "信息", "品牌：${Build.BRAND}\n型号：${Build.MODEL}\n产品：${Build.PRODUCT}\n指纹：${Build.FINGERPRINT}\n构建标签：${Build.TAGS}\nSDK：${Build.VERSION.SDK_INT}")
    )

    private fun rootChecks(): List<Finding> {
        val hits = mutableListOf<String>()
        val paths = listOf(
            "/system/bin/su", "/system/xbin/su", "/sbin/su", "/vendor/bin/su",
            "/su/bin/su", "/data/adb/magisk", "/data/adb/modules",
            "/data/adb/ksu", "/data/adb/ap", "/debug_ramdisk"
        )
        paths.filter { File(it).exists() }.forEach { hits += "路径存在：$it" }
        val pathEnv = System.getenv("PATH") ?: ""
        if (pathEnv.split(":").any { it.contains("magisk", true) || it.contains("ksu", true) }) hits += "PATH 含可疑目录：$pathEnv"
        if (Build.TAGS?.contains("test-keys", true) == true) hits += "Build.TAGS 包含 test-keys"
        val state = when {
            hits.any { it.contains("/su") || it.contains("/data/adb") } -> "发现"
            hits.isNotEmpty() -> "疑似"
            else -> "未发现"
        }
        return listOf(Finding("Root / 系统修改痕迹", state,
            if (hits.isEmpty()) "未通过当前可见路径和构建标签发现明显 Root 痕迹。隐藏机制可能使这些检查失效。"
            else hits.joinToString("\n")))
    }

    private fun bootloaderChecks(): List<Finding> {
        val locked = prop("ro.boot.flash.locked")
        val vbmeta = prop("ro.boot.vbmeta.device_state")
        val verified = prop("ro.boot.verifiedbootstate")
        val vbmetaDigest = prop("ro.boot.vbmeta.digest")
        val details = "ro.boot.flash.locked=$locked\nro.boot.vbmeta.device_state=$vbmeta\nro.boot.verifiedbootstate=$verified\nro.boot.vbmeta.digest=$vbmetaDigest"
        val state = when {
            locked == "0" || vbmeta.equals("unlocked", true) || verified.equals("orange", true) -> "已确认（属性报告解锁）"
            locked == "1" && vbmeta.equals("locked", true) && verified.equals("green", true) -> "属性报告锁定"
            locked.isBlank() && vbmeta.isBlank() && verified.isBlank() -> "无法验证"
            else -> "信息不完整"
        }
        return listOf(Finding("Bootloader / BL 状态", state,
            "$details\n注意：这些是系统启动属性，不是独立硬件证明；Root 隐藏或属性伪装可改变读数。"))
    }

    private fun avbAndVabChecks(): List<Finding> {
        val keys = listOf(
            "ro.boot.verifiedbootstate", "ro.boot.flash.locked", "ro.boot.vbmeta.device_state",
            "ro.boot.avb_version", "ro.boot.vbmeta.avb_version", "ro.boot.slot_suffix",
            "ro.boot.slot", "ro.virtual_ab.enabled", "ro.virtual_ab.retrofit",
            "ro.boot.dynamic_partitions", "ro.boot.veritymode", "ro.boot.veritymode"
        )
        val lines = keys.distinct().map { "$it=${prop(it).ifBlank { "(空)" }}" }
        val vb = prop("ro.boot.verifiedbootstate")
        val lock = prop("ro.boot.flash.locked")
        val avbState = when {
            vb.equals("green", true) && lock == "1" -> "属性显示 Verified Boot 为 Green"
            vb.equals("orange", true) || lock == "0" -> "属性显示启动链未锁定/非 Green"
            vb.isBlank() -> "无法验证"
            else -> "需进一步核验"
        }
        val vab = prop("ro.virtual_ab.enabled")
        return listOf(
            Finding("AVB / Verified Boot", avbState, lines.take(5).joinToString("\n") +
                "\n普通应用不能直接证明每个分区的签名、哈希和 dm-verity 实际验证结果。"),
            Finding("Virtual A/B / 动态分区", if (vab == "true") "已报告支持" else if (vab == "false") "属性报告不支持" else "信息不足",
                lines.drop(5).joinToString("\n") + "\n这些属性用于识别系统配置，不等同于验证 OTA 快照或分区完整性。")
        )
    }

    private fun keyChecks(): List<Finding> {
        return try {
            val alias = "device_audit_attest_probe"
            val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            try { ks.deleteEntry(alias) } catch (_: Exception) {}
            val challenge = "AndroidEnvironmentAudit".toByteArray()
            val generator = KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_RSA, "AndroidKeyStore")
            val spec = KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_SIGN or KeyProperties.PURPOSE_VERIFY)
                .setKeySize(2048)
                .setDigests(KeyProperties.DIGEST_SHA256)
                .setAttestationChallenge(challenge)
                .build()
            generator.initialize(spec)
            generator.generateKeyPair()
            val chain = ks.getCertificateChain(alias)
            val certs = chain?.size ?: 0
            val hasAttestation = chain?.any { it.toString().contains("1.3.6.1.4.1.11129.2.1.17") } == true
            val privateKey = ks.getKey(alias, null) as java.security.PrivateKey
            val factory = java.security.KeyFactory.getInstance(privateKey.algorithm, "AndroidKeyStore")
            val info = factory.getKeySpec(privateKey, KeyInfo::class.java)
            try { ks.deleteEntry(alias) } catch (_: Exception) {}
            listOf(Finding("硬件密钥 / Key Attestation 能力", if (hasAttestation) "检测到证明扩展" else "未检测到证明扩展",
                "证书链数量：$certs\n安全硬件保护：${info.isInsideSecureHardware}\n证明扩展 OID：$hasAttestation\n此测试仅验证本机是否返回证明扩展，不验证证书链是否由可信根签发，也不解析 RootOfTrust 的锁定状态。"))
        } catch (e: Exception) {
            listOf(Finding("硬件密钥 / Key Attestation 能力", "无法验证",
                "生成 Android Keystore 证明密钥失败：${e.javaClass.simpleName}: ${e.message ?: "无详细信息"}"))
        }
    }

    private fun traceChecks(): List<Finding> {
        val suspects = listOf(
            "/data/adb/modules", "/data/adb/service.d", "/data/adb/post-fs-data.d",
            "/system/framework/XposedBridge.jar", "/system/bin/.ext/.su",
            "/sbin/.magisk", "/debug_ramdisk/.magisk"
        )
        val found = suspects.filter { File(it).exists() }
        val props = listOf(
            "init.svc.zygisk", "persist.sys Magisk", "ro.dalvik.vm.native.bridge",
            "ro.build.type", "ro.debuggable", "ro.secure", "ro.adb.secure"
        ).map { it to prop(it) }.filter { it.second.isNotBlank() }
        val detail = buildString {
            appendLine(if (found.isEmpty()) "未能访问到已知模块/注入路径。" else found.joinToString("\n") { "发现路径：$it" })
            props.forEach { appendLine("${it.first}=${it.second}") }
            append("部分 /data 路径对普通应用不可见，因此“未发现”不构成排除证据。")
        }
        return listOf(Finding("可疑模块 / 注入 / 系统属性", if (found.isEmpty()) "未发现可见痕迹" else "发现可见痕迹", detail))
    }
}
