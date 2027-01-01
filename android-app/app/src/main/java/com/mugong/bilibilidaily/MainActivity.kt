package com.mugong.bilibilidaily

import android.app.Activity
import android.os.Bundle
import android.text.InputType
import android.text.method.PasswordTransformationMethod
import android.view.ViewGroup
import android.widget.*
import androidx.work.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.io.BufferedReader
import java.io.InputStreamReader
import java.security.KeyStore
import java.util.Calendar
import java.util.concurrent.TimeUnit
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64

class MainActivity : Activity() {
    private lateinit var cookie: EditText
    private lateinit var log: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(32, 28, 32, 28)
        }
        val scroll = ScrollView(this)
        val body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(body)
        body.addView(TextView(this).apply {
            text = "B站每日经验助手"
            textSize = 24f
        })
        body.addView(TextView(this).apply {
            text = "目标：每日基础经验 65 点 + 大会员额外经验 10 点。\\n自动执行时间：每天本地时间 08:30（系统可能延迟）。"
            textSize = 14f
        })
        cookie = EditText(this).apply {
            hint = "粘贴浏览器复制的完整 Cookie"
            minLines = 3
            maxLines = 5
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            transformationMethod = PasswordTransformationMethod.getInstance()
        }
        CookieVault.read(this)?.let { cookie.setText(it) }
        body.addView(cookie, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        body.addView(TextView(this).apply {
            text = "Cookie 使用 Android Keystore 加密后仅保存在本机，不会上传。"
            textSize = 12f
        })
        body.addView(Button(this).apply {
            text = "保存 Cookie 并开启每日自动任务"
            setOnClickListener {
                val c = cookie.text.toString().trim()
                if (!CookieVault.valid(c)) {
                    Toast.makeText(this@MainActivity, "Cookie 缺少 SESSDATA 或 bili_jct", Toast.LENGTH_LONG).show()
                } else {
                    CookieVault.save(this@MainActivity, c)
                    Scheduler.enable(this@MainActivity)
                    Toast.makeText(this@MainActivity, "已保存并开启每日任务", Toast.LENGTH_LONG).show()
                }
            }
        })
        body.addView(Button(this).apply {
            text = "立即执行一次"
            setOnClickListener {
                val c = cookie.text.toString().trim()
                if (c.isNotBlank()) {
                    if (!CookieVault.valid(c)) {
                        Toast.makeText(this@MainActivity, "Cookie 格式不完整", Toast.LENGTH_LONG).show()
                        return@setOnClickListener
                    }
                    CookieVault.save(this@MainActivity, c)
                }
                if (CookieVault.read(this@MainActivity).isNullOrBlank()) {
                    Toast.makeText(this@MainActivity, "请先保存 Cookie", Toast.LENGTH_LONG).show()
                } else {
                    val req = OneTimeWorkRequestBuilder<BiliWorker>()
                        .setConstraints(Scheduler.constraints()).build()
                    WorkManager.getInstance(this@MainActivity)
                        .enqueueUniqueWork("bili-manual", ExistingWorkPolicy.KEEP, req)
                    Toast.makeText(this@MainActivity, "任务已加入队列", Toast.LENGTH_SHORT).show()
                }
            }
        })
        body.addView(Button(this).apply {
            text = "刷新运行日志"
            setOnClickListener { refresh() }
        })
        body.addView(Button(this).apply {
            text = "清除本机 Cookie"
            setOnClickListener {
                CookieVault.clear(this@MainActivity)
                cookie.setText("")
                Toast.makeText(this@MainActivity, "已清除", Toast.LENGTH_SHORT).show()
            }
        })
        body.addView(TextView(this).apply { text = "最近一次运行记录"; textSize = 18f })
        log = TextView(this).apply {
            textSize = 13f
            setTextIsSelectable(true)
            setPadding(12, 12, 12, 12)
            setBackgroundColor(0xfff0f2f5.toInt())
        }
        body.addView(log, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        page.addView(scroll, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(page)
        refresh()
    }

    private fun refresh() {
        if (::log.isInitialized) log.text = Logs.read(this)
    }

    override fun onResume() {
        super.onResume()
        if (::log.isInitialized) refresh()
    }
}

class BiliWorker(ctx: android.content.Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        try {
            val c = CookieVault.read(applicationContext)
                ?: throw IllegalStateException("请先打开应用保存 Cookie。")
            val report = BiliRunner(c).run()
            Logs.write(applicationContext, report.joinToString("\n"))
            Result.success()
        } catch (e: Exception) {
            val msg = (e.message ?: "未知错误").take(500)
            Logs.write(applicationContext, "执行失败：$msg")
            Result.failure()
        }
    }
}

private object Scheduler {
    fun constraints() = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

    fun enable(context: android.content.Context) {
        val now = Calendar.getInstance()
        val next = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 8)
            set(Calendar.MINUTE, 30)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            if (!after(now)) add(Calendar.DAY_OF_YEAR, 1)
        }
        val delay = (next.timeInMillis - now.timeInMillis).coerceAtLeast(0L)
        val work = PeriodicWorkRequestBuilder<BiliWorker>(24, TimeUnit.HOURS, 15, TimeUnit.MINUTES)
            .setInitialDelay(delay, TimeUnit.MILLISECONDS)
            .setConstraints(constraints())
            .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            "bili-daily", ExistingPeriodicWorkPolicy.UPDATE, work
        )
    }
}

private object CookieVault {
    private const val PREF = "cookie_vault"
    private const val FIELD = "encrypted"
    private const val ALIAS = "bili_daily_cookie_aes"

    fun valid(s: String): Boolean {
        val v = s.removePrefix("Cookie:").trim()
        return v.contains("SESSDATA=") && v.contains("bili_jct=")
    }

    fun save(context: android.content.Context, raw: String) {
        val c = raw.removePrefix("Cookie:").trim()
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val packed = cipher.iv + cipher.doFinal(c.toByteArray(Charsets.UTF_8))
        context.getSharedPreferences(PREF, 0).edit()
            .putString(FIELD, Base64.encodeToString(packed, Base64.NO_WRAP)).apply()
    }

    fun read(context: android.content.Context): String? {
        val value = context.getSharedPreferences(PREF, 0).getString(FIELD, null) ?: return null
        return try {
            val bytes = Base64.decode(value, Base64.NO_WRAP)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, bytes.copyOfRange(0, 12)))
            String(cipher.doFinal(bytes.copyOfRange(12, bytes.size)), Charsets.UTF_8)
        } catch (_: Exception) { null }
    }

    fun clear(context: android.content.Context) {
        context.getSharedPreferences(PREF, 0).edit().remove(FIELD).apply()
    }

    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(KeyGenParameterSpec.Builder(
            ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        ).setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
        return gen.generateKey()
    }
}

private object Logs {
    fun write(context: android.content.Context, text: String) {
        val stamp = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(java.util.Date())
        context.getSharedPreferences("run_logs", 0).edit().putString("last", "[$stamp]\n$text").apply()
    }
    fun read(context: android.content.Context) =
        context.getSharedPreferences("run_logs", 0).getString("last", "尚无运行记录。") ?: "尚无运行记录。"
}

private data class Video(val aid: Long, val bvid: String)

private class BiliRunner(private val cookie: String) {
    private val csrf = Regex("(?i)bili_jct=([^;]+)").find(cookie)?.groupValues?.get(1)
        ?: error("Cookie 缺少 bili_jct")
    private val log = mutableListOf<String>()

    fun run(): List<String> {
        log += "开始执行"
        val before = nav().getJSONObject("data")
        val uid = before.optLong("mid")
        val name = before.optString("uname", "B站用户")
        val exp0 = before.optJSONObject("level_info")?.optInt("current_exp") ?: 0
        log += "登录成功：" + if (name.length > 2) name.first() + "***" + name.last() else "*"

        var status = daily()
        var video: Video? = null
        if (!status.optBoolean("watch")) {
            video = pickVideo()
            val cid = get("/x/web-interface/view?aid=" + video.aid)
                .optJSONObject("data")?.optLong("cid") ?: 0L
            if (cid <= 0) error("获取视频 cid 失败")
            val hb = post("/x/click-interface/web/heartbeat", mapOf(
                "aid" to video.aid.toString(), "bvid" to video.bvid, "cid" to cid.toString(),
                "mid" to uid.toString(), "played_time" to "300", "realtime" to "300",
                "start_ts" to (System.currentTimeMillis() / 1000).toString(),
                "type" to "3", "dt" to "2", "play_type" to "0", "csrf" to csrf
            ))
            checkCode(hb, "观看进度")
            Thread.sleep(1200)
            status = daily()
            log += if (status.optBoolean("watch")) "观看任务已确认 +5" else "观看进度已提交，但 B 站未确认完成"
        } else log += "观看任务此前已完成 +5"

        if (!status.optBoolean("share")) {
            if (video == null) video = pickVideo()
            checkCode(post("/x/web-interface/share/add",
                mapOf("aid" to video.aid.toString(), "csrf" to csrf)), "分享")
            Thread.sleep(800)
            status = daily()
            log += if (status.optBoolean("share")) "分享任务已确认 +5" else "分享接口已响应，任务状态未确认"
        } else log += "分享任务此前已完成 +5"

        var coinExp = coinToday()
        var balance = before.optDouble("money", 0.0).toInt()
        val coinBudget = ((50 - coinExp + 9) / 10).coerceIn(0, 5)
        var attempts = 0
        var coinsSent = 0
        while (coinExp < 50 && balance > 0 && coinsSent < coinBudget && attempts < coinBudget * 3) {
            attempts++
            val v = pickVideo()
            if (donated(v)) continue
            val result = post("/x/web-interface/coin/add", mapOf(
                "aid" to v.aid.toString(), "multiply" to "1", "select_like" to "0",
                "cross_domain" to "true", "csrf" to csrf
            ))
            if (result.optInt("code") != 0) {
                log += "投币失败：" + apiMessage(result)
                break
            }
            balance--
            coinsSent++
            Thread.sleep(1000)
            coinExp = coinToday()
            log += "投币成功，今日投币经验 $coinExp/50"
        }
        log += "投币经验：$coinExp/50"

        status = daily()
        val isVip = before.optInt("vipType", 0) > 0 || before.optInt("vipStatus", 0) > 0
        var vipOk = false
        if (isVip && status.optBoolean("watch")) {
            val vip = post("/x/vip/experience/add", mapOf("csrf" to csrf))
            when (vip.optInt("code")) {
                0 -> {
                    vipOk = vip.optJSONObject("data")?.optBoolean("is_grant", true) ?: true
                    log += if (vipOk) "大会员经验领取成功 +10" else "大会员接口未确认发放"
                }
                69198 -> { vipOk = true; log += "大会员经验今日已领取 +10" }
                else -> log += "大会员经验领取失败：" + apiMessage(vip)
            }
        } else if (!isVip) log += "账号未识别为大会员，跳过额外经验"
        else log += "观看任务尚未完成，暂不能领取大会员经验"

        status = daily()
        coinExp = coinToday()
        val after = nav().getJSONObject("data")
        val exp1 = after.optJSONObject("level_info")?.optInt("current_exp") ?: exp0
        val base = (if (status.optBoolean("login")) 5 else 0) +
            (if (status.optBoolean("watch")) 5 else 0) +
            (if (status.optBoolean("share")) 5 else 0) + coinExp
        log += "核验结果：基础经验 $base/65；大会员经验 " + (if (vipOk) "10/10" else "0/10")
        log += "本次账号经验变化：" + (exp1 - exp0).coerceAtLeast(0)
        log += "结束"
        return log
    }

    private fun nav(): JSONObject {
        val j = get("/x/web-interface/nav")
        checkCode(j, "登录")
        if (!j.optJSONObject("data")!!.optBoolean("isLogin")) error("B站返回 isLogin=false")
        return j
    }

    private fun daily(): JSONObject {
        val j = get("/x/member/web/exp/reward")
        checkCode(j, "读取每日任务状态")
        return j.optJSONObject("data") ?: error("每日任务状态缺少 data")
    }

    private fun coinToday(): Int {
        val j = get("/x/web-interface/coin/today/exp")
        checkCode(j, "读取投币经验")
        return j.optInt("data", 0).coerceIn(0, 50)
    }

    private fun pickVideo(): Video {
        val regions = listOf(1, 3, 4, 5, 160, 22, 119)
        repeat(5) {
            val j = get("/x/web-interface/ranking/region?rid=" + regions.random() + "&day=3")
            val a = j.optJSONArray("data")
            if (j.optInt("code") == 0 && a != null && a.length() > 0) {
                val item = a.getJSONObject((0 until a.length()).random())
                val aid = item.optLong("aid")
                val bvid = item.optString("bvid")
                if (aid > 0 && bvid.isNotBlank()) return Video(aid, bvid)
            }
        }
        error("B站视频推荐接口不可用")
    }

    private fun donated(v: Video): Boolean {
        val j = get("/x/web-interface/archive/coins?aid=" + v.aid)
        return j.optInt("code") == 0 && (j.optJSONObject("data")?.optInt("multiply") ?: 0) > 0
    }

    private fun get(path: String) = request(path, "GET", emptyMap())
    private fun post(path: String, data: Map<String, String>) = request(path, "POST", data)

    private fun request(path: String, method: String, data: Map<String, String>): JSONObject {
        val c = URL("https://api.bilibili.com" + path).openConnection() as HttpURLConnection
        c.requestMethod = method
        c.connectTimeout = 15000
        c.readTimeout = 20000
        c.setRequestProperty("Cookie", cookie)
        c.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 Chrome/120 Mobile Safari/537.36")
        c.setRequestProperty("Referer", "https://www.bilibili.com/")
        c.setRequestProperty("Accept", "application/json")
        if (method == "POST") {
            c.doOutput = true
            c.setRequestProperty("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8")
        }
        try {
            if (method == "POST") c.outputStream.use { it.write(encode(data).toByteArray(Charsets.UTF_8)) }
            val code = c.responseCode
            val stream = if (code in 200..299) c.inputStream else c.errorStream
            val body = stream?.use { BufferedReader(InputStreamReader(it, Charsets.UTF_8)).readText() } ?: ""
            if (code == 412) error("B站 HTTP 412：请求被风控拦截，不等于 Cookie 错误")
            if (code !in 200..299) error("B站 HTTP $code：" + body.take(180))
            return JSONObject(body)
        } finally { c.disconnect() }
    }

    private fun encode(data: Map<String, String>) = data.entries.joinToString("&") {
        URLEncoder.encode(it.key, "UTF-8") + "=" + URLEncoder.encode(it.value, "UTF-8")
    }

    private fun checkCode(j: JSONObject, action: String) {
        if (j.optInt("code") != 0) error(action + "失败：" + apiMessage(j))
    }

    private fun apiMessage(j: JSONObject) =
        "API code=" + j.optInt("code") + "，" + j.optString("message", "无详细信息").take(100)
}
