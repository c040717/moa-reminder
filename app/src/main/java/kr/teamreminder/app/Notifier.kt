package kr.teamreminder.app

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import com.google.firebase.auth.FirebaseAuth
import java.util.concurrent.TimeUnit

/**
 * 알림. 네 가지를 보낸다.
 *  - 마감 하루 전·1시간 전 알림 (폰에서 예약)
 *  - 새 일정 알림
 *  - 새 채팅 알림
 *  - 앱 새 버전 알림
 * 무료 요금제에서는 서버가 푸시를 보낼 수 없어서, 앱이 살아 있을 때는 실시간으로,
 * 꺼져 있을 때는 15분마다 서버를 확인해 알린다 ([PollWorker]).
 */
object Notifier {
    /** 알림을 눌렀을 때 열 탭을 담는 인텐트 키. */
    const val EXTRA_TAB = "tab"

    private const val CH_TASKS = "tasks"
    private const val CH_CHAT = "chat"
    private const val CH_ACTS = "acts"
    private const val ID_ACTS = 1003
    private const val CH_UPDATE = "update"
    private const val ID_UPDATE = 1004
    private const val TAG_DUE = "due"
    private const val WORK_POLL = "poll"
    private const val ID_NEW_TASK = 1001
    private const val ID_CHAT = 1002
    private const val HOUR_MS = 3_600_000L

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("notify", Context.MODE_PRIVATE)

    // ───── 로그인 정보: 앱이 꺼진 상태에서 서버를 확인할 때 쓴다 ─────

    /** shown: 일정을 반영할 그룹, all: 채팅 알림을 받을 그룹(내가 속한 전부), owned: 내가 리더인 그룹. */
    class Saved(val uid: String, val shown: Set<String>, val all: Set<String>, val owned: Set<String>)

    fun saveSession(ctx: Context, uid: String, shown: List<String>, all: List<String>, owned: List<String>) {
        prefs(ctx).edit().putString("uid", uid)
            .putStringSet("shown", shown.toSet()).putStringSet("all", all.toSet()).putStringSet("owned", owned.toSet())
            .apply()
        val poll = PeriodicWorkRequestBuilder<PollWorker>(15, TimeUnit.MINUTES)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        WorkManager.getInstance(ctx).enqueueUniquePeriodicWork(WORK_POLL, ExistingPeriodicWorkPolicy.KEEP, poll)
    }

    fun session(ctx: Context): Saved? {
        val p = prefs(ctx)
        val all = p.getStringSet("all", null) ?: return null
        return Saved(p.getString("uid", null) ?: return null, p.getStringSet("shown", all) ?: all, all, p.getStringSet("owned", emptySet()) ?: emptySet())
    }

    /** 로그아웃: 예약한 알림과 주기 확인을 모두 멈춘다. */
    fun clearSession(ctx: Context) {
        prefs(ctx).edit().clear().apply()
        // 앱 밖 화면(잠금화면 카드·빠른 메모)도 끈다
        Surfaces.setHomeTeam(ctx, null)
        NotificationManagerCompat.from(ctx).cancel(1100)
        WorkManager.getInstance(ctx).apply {
            cancelAllWorkByTag(TAG_DUE)
            cancelUniqueWork(WORK_POLL)
        }
        cancelAlarms(ctx, emptySet())
    }

    // ───── 새 일정 · 마감 전 알림 ─────

    /**
     * 팀 일정을 받을 때마다 부른다. 처음 보는 일정이 있으면 알리고(notify가 참일 때),
     * 남은 일정의 마감 전 알림을 다시 예약한다.
     */
    fun onTasks(ctx: Context, tasks: List<Task>, myUid: String, notify: Boolean) {
        val active = tasks.filter { it.isActive }
        val known = prefs(ctx).getStringSet("knownTasks", null)
        // known이 없으면 첫 실행이라 전부 새것으로 보이므로 알리지 않는다.
        // 내가 등록한 일정은 알리지 않고, 남이 올린 팀 공지만 알린다
        if (known != null && notify) {
            val fresh = active.filter { it.id !in known && it.shared && it.createdBy != myUid }
            if (fresh.isNotEmpty()) {
                show(
                    ctx, CH_TASKS, ID_NEW_TASK, TAB_LIST,
                    if (fresh.size == 1) "새 팀 공지가 올라왔어요" else "새 팀 공지 ${fresh.size}건이 올라왔어요",
                    fresh.joinToString(", ") { it.title },
                )
            }
        }
        prefs(ctx).edit().putStringSet("knownTasks", tasks.map { it.id }.toSet()).apply()
        scheduleDue(ctx, active)
    }

    /**
     * 마감 전 알림 예약. 정확한 시각에 울리도록 알람(AlarmManager)을 쓴다.
     * (예전에는 WorkManager였는데, 폰이 절전 상태면 한참 늦게 울려서 "1시간 뒤 마감"이 마감 뒤에 오곤 했다)
     */
    private fun scheduleDue(ctx: Context, active: List<Task>) {
        WorkManager.getInstance(ctx).cancelAllWorkByTag(TAG_DUE) // 예전 방식으로 예약된 것 정리
        val am = ctx.getSystemService(AlarmManager::class.java)
        val exact = Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()
        val now = System.currentTimeMillis()
        val keep = mutableSetOf<String>()
        for (t in active) {
            if (!t.hasDue) continue // 마감이 없으면 알릴 시각도 없다
            // 대외활동은 지원서 준비할 시간이 필요해서 3일 전에도 알린다
            val times = buildList {
                if (t.category == Category.ACTIVITY && Plan.isPro(ctx)) add("3day" to 72 * HOUR_MS) // Pro 기능
                add("day" to 24 * HOUR_MS)
                add("hour" to HOUR_MS)
            }
            for ((kind, before) in times) {
                val at = t.dueAt - before
                if (at <= now) continue
                val key = "${t.id}|$kind"
                keep += key
                val pi = alarmIntent(ctx, key, PendingIntent.FLAG_UPDATE_CURRENT) ?: continue
                if (exact) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
                else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
            }
        }
        cancelAlarms(ctx, keep)
        prefs(ctx).edit().putStringSet("alarms", keep).apply()
    }

    /** 예약해 둔 알람 중 keep에 없는 것을 지운다 (완료·삭제된 일정). */
    private fun cancelAlarms(ctx: Context, keep: Set<String>) {
        val am = ctx.getSystemService(AlarmManager::class.java)
        for (key in prefs(ctx).getStringSet("alarms", emptySet()).orEmpty() - keep) {
            alarmIntent(ctx, key, PendingIntent.FLAG_NO_CREATE)?.let { am.cancel(it); it.cancel() }
        }
        if (keep.isEmpty()) prefs(ctx).edit().remove("alarms").apply()
    }

    private fun alarmIntent(ctx: Context, key: String, flag: Int): PendingIntent? = PendingIntent.getBroadcast(
        ctx, key.hashCode(),
        Intent(ctx, DueAlarmReceiver::class.java).setData(Uri.parse("moa://due/" + Uri.encode(key))).putExtra("key", key),
        flag or PendingIntent.FLAG_IMMUTABLE,
    )

    /**
     * 예약한 시각이 됐을 때. 그 사이 완료했거나 지워진 일정, 이미 지난 일정은 알리지 않는다.
     * 문구는 실제로 남은 시간으로 쓴다 (늦게 울려도 "1시간 뒤"라고 거짓말하지 않게).
     */
    fun fireDue(ctx: Context, id: String, kind: String) {
        val t = TaskStore.pending(ctx).firstOrNull { it.id == id } ?: return
        if (!t.hasDue) return
        val left = t.dueAt - System.currentTimeMillis()
        if (left <= 0) return
        val verb = if (t.category == Category.MEETING) "시작" else "마감"
        show(
            ctx, CH_TASKS, "$id-$kind".hashCode(), TAB_LIST,
            "${leftText(left)} ${verb}이에요",
            "${t.title} · ${Fmt.date(t.dueAt)}",
        )
    }

    /** 남은 시간을 말로: 50분 뒤, 1시간 뒤, 5시간 뒤, 내일, 3일 뒤. */
    fun leftText(ms: Long): String {
        val min = ((ms + 59_999) / 60_000).toInt()
        val hours = Math.round(ms / HOUR_MS.toDouble()).toInt()
        return when {
            min < 55 -> "${min}분 뒤"
            hours < 20 -> "${hours}시간 뒤"
            hours < 36 -> "내일"
            else -> "${Math.round(ms / (24.0 * HOUR_MS))}일 뒤"
        }
    }

    // ───── 새 채팅 알림 ─────

    /**
     * 한 그룹의 최근 메시지를 받을 때마다 부른다. 마지막으로 확인한 뒤에 온 남의 메시지가 있으면 알린다.
     * 그룹마다 따로 기억하고, 알림 제목 앞에 그룹 이름을 붙인다.
     */
    fun onMessages(ctx: Context, teamId: String, teamName: String, messages: List<ChatMessage>, myUid: String, notify: Boolean) {
        val latest = messages.maxOfOrNull { it.sentAt } ?: return
        val p = prefs(ctx)
        val key = "lastChat_$teamId"
        val seen = p.getLong(key, -1)
        if (seen >= 0 && notify) {
            val blocked = Blocks.of(ctx, myUid)
            val fresh = messages.filter { it.sentAt > seen && it.uid != myUid && !it.deleted && it.uid !in blocked }
            val last = fresh.lastOrNull()
            val prefix = if (teamName.isNotBlank()) "[$teamName] " else ""
            if (last != null) {
                val id = ID_CHAT + (teamId.hashCode() and 0xFFF)
                if (fresh.size == 1) show(ctx, CH_CHAT, id, TAB_CHAT, prefix + last.who.ifBlank { "새 메시지" }, last.preview)
                else show(ctx, CH_CHAT, id, TAB_CHAT, prefix + "새 메시지 ${fresh.size}개", "${last.who}: ${last.preview}")
            }
        }
        if (latest > seen) p.edit().putLong(key, latest).apply()
    }

    // ───── 관심 분야 새 공고 알림 ─────

    /** 대외활동 관심 분야. 고를 때마다, 앱을 열 때마다 저장해 둔다 (앱이 꺼져 있어도 확인하려고). */
    fun saveInterests(ctx: Context, fields: List<String>) {
        prefs(ctx).edit().putStringSet("interests", fields.toSet()).apply()
    }

    /**
     * 하루 한 번(오전 9시 이후 첫 확인 때): 오늘 새로 올라온 공고 중 내 관심 분야에 맞는 게 있으면 알린다.
     * 공고는 매일 아침 7시에 모이고 8시에 한 번 더 확인되므로 9시 이후에 본다.
     * 관심 분야를 고르지 않은 사람에게는 보내지 않는다.
     */
    suspend fun checkNewActs(ctx: Context) {
        if (!Plan.isPro(ctx)) return // Pro 기능
        val p = prefs(ctx)
        val saved = p.getStringSet("interests", null).orEmpty()
        val mine = Acts.fieldsOf(saved)
        val filter = ActFilter.load(ctx).orLegacy(saved)
        if (mine.isEmpty() && !filter.onlyIntern) return
        val now = java.time.ZonedDateTime.now(java.time.ZoneId.of("Asia/Seoul"))
        if (now.hour < 9) return
        val today = now.toLocalDate()
        if (p.getString("actsDay", null) == today.toString()) return
        val todays = Acts.load(ctx).filter { it.addedAt == today }
        if (todays.isEmpty() && now.hour < 11) return // 오늘 수집이 늦을 수 있어 11시까지는 다시 확인한다
        val fresh = todays.filter { filter.inFields(it, mine) }
        p.edit().putString("actsDay", today.toString()).apply()
        if (fresh.isEmpty()) return
        show(
            ctx, CH_ACTS, ID_ACTS, TAB_ACTS,
            "관심 분야 새 공고 ${fresh.size}건",
            if (fresh.size == 1) fresh[0].title else "${fresh[0].title} 외 ${fresh.size - 1}건",
        )
    }

    // ───── 앱 새 버전 알림 ─────

    /** 새 버전 알림. 누르면 앱이 열리면서 업데이트 창이 뜬다. 알림이 꺼져 있으면 false. */
    fun showUpdate(ctx: Context, version: String): Boolean =
        show(ctx, CH_UPDATE, ID_UPDATE, TAB_GROUPS, "모아 새 버전($version)이 나왔어요", "눌러서 앱 안에서 바로 업데이트하세요. 로그인과 설정은 그대로 남아요.")

    /** 앱을 열면 새 버전 알림은 지운다 (이미 업데이트했는데 옛 알림이 남지 않게). */
    fun clearUpdate(ctx: Context) = NotificationManagerCompat.from(ctx).cancel(ID_UPDATE)

    // ───── 알림 표시 ─────

    /** 알림을 보냈으면 true, 알림 권한이 없으면 false. */
    private fun show(ctx: Context, channel: String, id: Int, tab: Int, title: String, text: String): Boolean {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return false
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CH_TASKS, "일정 알림", NotificationManager.IMPORTANCE_HIGH))
        nm.createNotificationChannel(NotificationChannel(CH_CHAT, "채팅 알림", NotificationManager.IMPORTANCE_HIGH))
        nm.createNotificationChannel(NotificationChannel(CH_ACTS, "새 대외활동 알림", NotificationManager.IMPORTANCE_DEFAULT))
        nm.createNotificationChannel(NotificationChannel(CH_UPDATE, "앱 업데이트 알림", NotificationManager.IMPORTANCE_DEFAULT))
        val open = PendingIntent.getActivity(
            ctx, tab,
            Intent(ctx, MainActivity::class.java).putExtra(EXTRA_TAB, tab).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val n = NotificationCompat.Builder(ctx, channel)
            .setSmallIcon(R.drawable.ic_notify)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        NotificationManagerCompat.from(ctx).notify(id, n)
        return true
    }
}

/** 마감 전 알람이 울렸을 때. */
class DueAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        val key = intent.getStringExtra("key") ?: return
        Notifier.fireDue(ctx, key.substringBefore('|'), key.substringAfter('|', "hour"))
    }
}

/** 예전 버전이 예약해 둔 마감 알림 (업데이트 직후 한 번 남아 있을 수 있음). */
class DueWorker(ctx: Context, params: WorkerParameters) : Worker(ctx, params) {
    override fun doWork(): Result {
        val id = inputData.getString("id") ?: return Result.success()
        Notifier.fireDue(applicationContext, id, inputData.getString("kind") ?: "hour")
        return Result.success()
    }
}

/** 앱이 꺼져 있어도 15분마다 서버를 확인해 새 일정·새 채팅을 알리고 위젯을 갱신한다. */
class PollWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val ctx = applicationContext
        val s = Notifier.session(ctx) ?: return Result.success()
        if (FirebaseAuth.getInstance().currentUser?.uid != s.uid) return Result.success()
        // 관심 분야 새 공고 (하루 한 번). 일정·채팅 확인과 따로: 한쪽이 실패해도 다른 쪽은 돈다
        runCatching { Notifier.checkNewActs(ctx) }
        runCatching { Updater.backgroundCheck(ctx) }
        return try {
            val team = TeamTasks.visible(TeamTasks.fetchAll(s.shown.toList(), s.uid), s.uid, { it in s.owned }, System.currentTimeMillis())
            // 내 LMS 과제(이 폰에만 있음)도 함께 넣어야 위젯·마감 알림에서 빠지지 않는다
            val tasks = team + LmsStore.all(ctx)
            Notifier.onTasks(ctx, tasks, s.uid, notify = true)
            TaskStore.replaceAll(ctx, tasks)
            ReminderWidget.refresh(ctx)
            for (teamId in s.all) {
                val name = Session.team(teamId)?.name.orEmpty()
                Notifier.onMessages(ctx, teamId, name, TeamChat.fetchRecent(teamId), s.uid, notify = true)
            }
            Result.success()
        } catch (e: Exception) {
            Result.retry()
        }
    }
}
