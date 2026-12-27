package kr.teamreminder.app

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * 앱 안에서 업데이트: GitHub 최신 릴리스(c040717/moa-reminder)를 보고, 새 버전이면 APK를 받아
 * 지금 앱 위에 그대로 설치한다 (지우지 않으므로 로그인·LMS 연결·설정이 그대로 남는다).
 *
 * 서명이 같아야 덮어 설치된다. 그래서 빌드마다 받을 파일이 다르다:
 *  - 공개용(릴리스 서명) → moa.apk
 *  - 팀용(디버그 서명)   → moa-team.apk
 * 릴리스를 만들 때 두 파일을 함께 올린다.
 */
object Updater {
    private const val API = "https://api.github.com/repos/c040717/moa-reminder/releases/latest"
    private const val PREFS = "updater"
    /** 앱을 열 때 다시 묻는 간격. (예전 20시간은 확인 직후 나온 새 버전을 하루 가까이 놓쳤다) */
    private const val OPEN_MS = 60L * 60 * 1000
    /** 앱이 꺼져 있을 때 다시 묻는 간격. */
    private const val BACK_MS = 3L * 60 * 60 * 1000
    const val ACTION_RESULT = "kr.teamreminder.app.UPDATE_RESULT"

    data class Release(val version: String, val notes: String, val apkUrl: String?, val size: Long)

    /** 이 빌드가 받을 파일 이름. */
    val assetName: String get() = if (BuildConfig.DEBUG) "moa-team.apk" else "moa.apk"

    var latest by mutableStateOf<Release?>(null); private set
    var checking by mutableStateOf(false); private set
    var progress by mutableStateOf(-1f); private set // 0..1 받는 중, -1 아님
    var message by mutableStateOf<String?>(null)
    /** 자동 확인에서 새 버전을 찾았을 때 한 번 띄우는 안내 (같은 버전은 다시 안 띄움). */
    var prompt by mutableStateOf<Release?>(null)

    val hasUpdate: Boolean get() = latest?.let { newer(it.version, BuildConfig.VERSION_NAME) && it.apkUrl != null } == true

    fun autoOn(ctx: Context) = prefs(ctx).getBoolean("auto", true)
    fun setAutoOn(ctx: Context, on: Boolean) = prefs(ctx).edit().putBoolean("auto", on).apply()
    fun lastChecked(ctx: Context) = prefs(ctx).getLong("last", 0L)

    /** 앱을 열 때: 자동 확인이 켜져 있고 1시간이 지났으면 조용히 확인. */
    suspend fun autoCheck(ctx: Context) {
        if (!autoOn(ctx) || checking) return
        if (System.currentTimeMillis() - lastChecked(ctx) < OPEN_MS) {
            // 방금 봤으면 저장해 둔 결과만 다시 쓴다
            if (latest == null) restore(ctx)
            maybePrompt(ctx); return
        }
        runCatching { check(ctx) }
        maybePrompt(ctx)
    }

    /** 앱이 꺼져 있을 때 ([PollWorker]): 새 버전이 나왔으면 휴대폰 알림을 보낸다 (버전마다 한 번). */
    suspend fun backgroundCheck(ctx: Context) {
        if (!autoOn(ctx) || checking) return
        if (System.currentTimeMillis() - lastChecked(ctx) < BACK_MS) {
            if (latest == null) restore(ctx)
        } else check(ctx)
        val r = latest ?: return
        val p = prefs(ctx)
        // 앱 안에서 이미 안내한 버전이면 또 알리지 않는다
        if (!hasUpdate || p.getString("notified", null) == r.version || p.getString("prompted", null) == r.version) return
        if (Notifier.showUpdate(ctx, r.version)) p.edit().putString("notified", r.version).apply()
    }

    private fun maybePrompt(ctx: Context) {
        val r = latest ?: return
        if (!hasUpdate) return
        if (prefs(ctx).getString("prompted", null) == r.version) return
        prefs(ctx).edit().putString("prompted", r.version).apply()
        prompt = r
    }

    /** GitHub에 최신 버전을 묻는다. */
    suspend fun check(ctx: Context): Release = withContext(Dispatchers.IO) {
        checking = true
        try {
            val conn = URL(API).openConnection() as HttpURLConnection
            try {
                conn.connectTimeout = 15_000
                conn.readTimeout = 20_000
                conn.setRequestProperty("Accept", "application/vnd.github+json")
                conn.setRequestProperty("User-Agent", "moa-app")
                if (conn.responseCode !in 200..299) throw UserError("새 버전을 확인하지 못했어요 (${conn.responseCode}). 잠시 뒤 다시 해 주세요.")
                val j = JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
                val version = j.optString("tag_name").removePrefix("v").trim()
                val assets = j.optJSONArray("assets")
                var url: String? = null
                var size = 0L
                if (assets != null) for (i in 0 until assets.length()) {
                    val a = assets.optJSONObject(i) ?: continue
                    if (a.optString("name") == assetName) {
                        url = a.optString("browser_download_url").ifBlank { null }
                        size = a.optLong("size")
                    }
                }
                val r = Release(version, j.optString("body").trim(), url, size)
                latest = r
                // 새 버전인데 설치 파일이 아직 안 올라왔으면 곧 다시 확인한다
                val ready = r.apkUrl != null || !newer(r.version, BuildConfig.VERSION_NAME)
                prefs(ctx).edit()
                    .putLong("last", if (ready) System.currentTimeMillis() else 0L)
                    .putString("version", r.version).putString("notes", r.notes)
                    .putString("url", r.apkUrl).putLong("size", r.size)
                    .apply()
                r
            } finally {
                conn.disconnect()
            }
        } finally {
            checking = false
        }
    }

    private fun restore(ctx: Context) {
        val p = prefs(ctx)
        val v = p.getString("version", null) ?: return
        latest = Release(v, p.getString("notes", "").orEmpty(), p.getString("url", null), p.getLong("size", 0L))
    }

    /** 다른 곳에서 온 앱 설치를 허락받았는지 (처음 한 번만 휴대폰 설정에서 켜면 됨). */
    fun canInstall(ctx: Context) = ctx.packageManager.canRequestPackageInstalls()

    fun openInstallPermission(ctx: Context) {
        ctx.startActivity(
            Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${ctx.packageName}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }

    /** APK를 받아 지금 앱 위에 설치한다. 확인 창은 안드로이드가 띄운다. */
    suspend fun install(ctx: Context) {
        val r = latest ?: throw UserError("먼저 새 버전을 확인해 주세요.")
        val url = r.apkUrl ?: throw UserError("이 빌드용 설치 파일이 아직 없어요.")
        val file = withContext(Dispatchers.IO) { download(ctx, url, r.size) }
        withContext(Dispatchers.IO) { verify(ctx, file) }
        withContext(Dispatchers.IO) { commit(ctx, file) }
    }

    private fun download(ctx: Context, url: String, expected: Long): File {
        val dir = File(ctx.cacheDir, "update").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }
        val out = File(dir, assetName)
        progress = 0f
        try {
            var conn = URL(url).openConnection() as HttpURLConnection
            // GitHub 다운로드는 다른 주소로 한 번 넘겨준다
            var hops = 0
            while (conn.responseCode in 300..399 && hops++ < 5) {
                val next = conn.getHeaderField("Location") ?: break
                conn.disconnect()
                conn = URL(next).openConnection() as HttpURLConnection
            }
            try {
                conn.connectTimeout = 15_000
                conn.readTimeout = 30_000
                if (conn.responseCode !in 200..299) throw UserError("설치 파일을 받지 못했어요 (${conn.responseCode}).")
                val total = conn.contentLengthLong.takeIf { it > 0 } ?: expected
                conn.inputStream.use { input ->
                    out.outputStream().use { output ->
                        val buf = ByteArray(64 * 1024)
                        var done = 0L
                        while (true) {
                            val n = input.read(buf)
                            if (n < 0) break
                            output.write(buf, 0, n)
                            done += n
                            if (total > 0) progress = (done.toFloat() / total).coerceIn(0f, 1f)
                        }
                    }
                }
            } finally {
                conn.disconnect()
            }
            return out
        } catch (e: UserError) {
            throw e
        } catch (e: Exception) {
            throw UserError("설치 파일을 받다가 끊겼어요. 인터넷 연결을 확인해 주세요.")
        } finally {
            progress = -1f
        }
    }

    /** 받은 파일이 정말 모아의 더 새 버전인지 확인 (다른 앱이거나 옛 버전이면 설치하지 않음). */
    private fun verify(ctx: Context, file: File) {
        val info = ctx.packageManager.getPackageArchiveInfo(file.path, 0)
            ?: throw UserError("받은 파일이 올바르지 않아요. 다시 시도해 주세요.")
        if (info.packageName != ctx.packageName) throw UserError("받은 파일이 모아 앱이 아니에요.")
        val mine = ctx.packageManager.getPackageInfo(ctx.packageName, 0)
        if (info.longVersionCode <= mine.longVersionCode) throw UserError("이미 최신 버전이에요.")
    }

    private fun commit(ctx: Context, file: File) {
        val installer = ctx.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(ctx.packageName)
            setSize(file.length())
            if (Build.VERSION.SDK_INT >= 31) setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
        }
        val id = installer.createSession(params)
        installer.openSession(id).use { session ->
            file.inputStream().use { input ->
                session.openWrite("moa.apk", 0, file.length()).use { output ->
                    input.copyTo(output)
                    session.fsync(output)
                }
            }
            val intent = Intent(ctx, UpdateResultReceiver::class.java).setAction(ACTION_RESULT)
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
            val pi = PendingIntent.getBroadcast(ctx, id, intent, flags)
            session.commit(pi.intentSender)
        }
    }

    private fun prefs(ctx: Context) = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** "2.14" > "2.13", "2.9" < "2.10" */
    fun newer(a: String, b: String): Boolean {
        val x = a.split('.').map { it.toIntOrNull() ?: 0 }
        val y = b.split('.').map { it.toIntOrNull() ?: 0 }
        for (i in 0 until maxOf(x.size, y.size)) {
            val d = x.getOrElse(i) { 0 } - y.getOrElse(i) { 0 }
            if (d != 0) return d > 0
        }
        return false
    }
}

/** 설치 결과: 사용자 확인이 필요하면 안드로이드 확인 창을 띄우고, 실패하면 알려 준다. */
class UpdateResultReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                @Suppress("DEPRECATION")
                val confirm = if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                else intent.getParcelableExtra(Intent.EXTRA_INTENT)
                confirm?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)?.let { runCatching { ctx.startActivity(it) } }
            }
            PackageInstaller.STATUS_SUCCESS -> Unit // 설치되면 앱이 새 버전으로 다시 열린다
            PackageInstaller.STATUS_FAILURE_ABORTED -> Updater.message = "업데이트를 취소했어요."
            PackageInstaller.STATUS_FAILURE_CONFLICT, PackageInstaller.STATUS_FAILURE_INCOMPATIBLE ->
                Updater.message = "이 휴대폰의 모아와 서명이 달라 덮어 설치할 수 없어요. 앱 받기 페이지에서 다시 받아 주세요."
            else -> Updater.message = "업데이트하지 못했어요: " +
                (intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE) ?: "알 수 없는 오류")
        }
    }
}
