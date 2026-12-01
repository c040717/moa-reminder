package kr.teamreminder.app

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.service.quicksettings.TileService
import android.view.View
import android.widget.RemoteViews
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull
import java.time.LocalDate
import java.time.YearMonth

/**
 * 앱 밖에서 보는 모아 (모두 모아 Pro 기능)
 *  - 잠금화면 할 일 카드: 잠금화면·알림창 맨 위에 고정. 오늘 할 일을 보고 바로 체크, + 빠른 메모
 *  - 홈 위젯: 오늘 할 일 ([ReminderWidget]) · 월 달력 ([MonthWidget]) — 리퀴드 글래스 바탕
 *  - 알림창 빠른 설정 타일 ([MemoTileService]): 어디서든 빠른 메모 창
 * 일정 사본(TaskStore)이 바뀔 때마다 [Surfaces.refresh]가 셋을 다시 그린다.
 */
object Surfaces {
    private fun prefs(ctx: Context) = ctx.getSharedPreferences("surfaces", Context.MODE_PRIVATE)

    /** 잠금화면 할 일 카드를 켤지 (기본 켬). */
    fun cardOn(ctx: Context) = prefs(ctx).getBoolean("card", true)
    fun setCardOn(ctx: Context, on: Boolean) {
        prefs(ctx).edit().putBoolean("card", on).apply()
        refresh(ctx)
    }

    /** 빠른 메모를 저장할 그룹 (앱에서 지금 보고 있는 그룹). 앱을 열 때마다 저장해 둔다. */
    fun homeTeam(ctx: Context): String? = prefs(ctx).getString("team", null)
    fun setHomeTeam(ctx: Context, teamId: String?) = prefs(ctx).edit().putString("team", teamId).apply()

    /** 오늘 할 일: 마감이 오늘이거나 이미 지난 남은 일정 (마감 임박순). */
    fun today(ctx: Context): List<Task> {
        val today = LocalDate.now()
        return TaskStore.pending(ctx).filter { Fmt.day(it.dueAt) <= today }
    }

    /** 위젯 두 개와 잠금화면 카드를 다시 그린다. */
    fun refresh(ctx: Context) {
        val app = ctx.applicationContext
        runCatching { ReminderWidget.update(app) }
        runCatching { MonthWidget.update(app) }
        runCatching { TodayCard.update(app) }
    }

    /** 체크·열기·빠른 메모 버튼에 다는 PendingIntent. */
    fun doneIntent(ctx: Context, taskId: String): PendingIntent = PendingIntent.getBroadcast(
        ctx, ("done-$taskId").hashCode(),
        Intent(ctx, TaskActionReceiver::class.java).setAction(TaskActionReceiver.ACTION_DONE).putExtra("id", taskId),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    fun openIntent(ctx: Context, tab: Int = TAB_LIST): PendingIntent = PendingIntent.getActivity(
        ctx, 4000 + tab,
        Intent(ctx, MainActivity::class.java).putExtra(Notifier.EXTRA_TAB, tab).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    fun memoIntent(ctx: Context): PendingIntent = PendingIntent.getActivity(
        ctx, 4100, Intent(ctx, QuickMemoActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    /** 오늘 지난 마감은 빨간 "지남", 오늘은 시각, 하루 종일(23:59)은 "오늘". */
    fun whenLabel(t: Task): String {
        val d = Fmt.day(t.dueAt)
        val today = LocalDate.now()
        return when {
            d < today -> "${d.monthValue}/${d.dayOfMonth} 지남"
            Fmt.time(t.dueAt) == "23:59" -> "오늘"
            else -> Fmt.time(t.dueAt)
        }
    }
}

/** 위젯·잠금화면 카드에서 체크를 누르면: 서버에 내 완료를 남기고, 폰 사본도 바로 바꾼 뒤 다시 그린다. */
class TaskActionReceiver : BroadcastReceiver() {
    companion object { const val ACTION_DONE = "kr.teamreminder.app.DONE" }

    override fun onReceive(ctx: Context, intent: Intent) {
        if (intent.action != ACTION_DONE) return
        val id = intent.getStringExtra("id") ?: return
        val app = ctx.applicationContext
        val t = TaskStore.pending(app).firstOrNull { it.id == id } ?: return Surfaces.refresh(app)
        // 화면에서 먼저 지운다 (서버 응답을 기다리지 않음)
        TaskStore.setDone(app, id, true)
        if (t.fromLms) LmsStore.setDone(app, id, true)
        Surfaces.refresh(app)
        if (t.fromLms) return
        val uid = FirebaseAuth.getInstance().currentUser?.uid ?: return
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                withTimeoutOrNull(8_000) {
                    FirebaseFirestore.getInstance().collection("teams").document(t.teamId).collection("tasks").document(id)
                        .update("doneBy.$uid", System.currentTimeMillis()).await()
                }
                WebPush.done(t, true)
            } catch (_: Exception) {
                // 실패하면 다음에 앱을 열 때 서버 값으로 돌아온다
            } finally {
                pending.finish()
            }
        }
    }
}

/** 잠금화면 할 일 카드: 알림창·잠금화면 맨 위에 고정되는 조용한 알림. */
object TodayCard {
    private const val CHANNEL = "today"
    private const val ID = 1100
    private const val MAX_ROWS = 4

    fun update(ctx: Context) {
        val nm = NotificationManagerCompat.from(ctx)
        val signedIn = FirebaseAuth.getInstance().currentUser != null
        val allowed = Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        if (!signedIn || !allowed || !Plan.isPro(ctx) || !Surfaces.cardOn(ctx)) {
            nm.cancel(ID)
            return
        }
        ctx.getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, "잠금화면 할 일 카드", NotificationManager.IMPORTANCE_LOW).apply {
                description = "잠금화면·알림창 맨 위에 오늘 할 일을 보여 줘요. 소리·진동 없음"
                setShowBadge(false)
                lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
            },
        )
        val list = Surfaces.today(ctx)
        val title = if (list.isEmpty()) "오늘 남은 할 일이 없어요" else "오늘 할 일 ${list.size}개 남았어요"

        val small = RemoteViews(ctx.packageName, R.layout.notif_today_small).apply {
            setTextViewText(R.id.n_title, title)
            setTextViewText(R.id.n_text, if (list.isEmpty()) "+ 빠른 메모로 바로 적어 보세요" else list.joinToString(" · ") { it.title })
        }
        val big = RemoteViews(ctx.packageName, R.layout.notif_today).apply {
            setTextViewText(R.id.n_title, title)
            removeAllViews(R.id.n_rows)
            for (t in list.take(MAX_ROWS)) {
                val row = RemoteViews(ctx.packageName, R.layout.notif_row)
                row.setTextViewText(R.id.nr_title, t.title)
                row.setTextViewText(R.id.nr_time, Surfaces.whenLabel(t))
                if (Fmt.day(t.dueAt) < LocalDate.now()) row.setTextColor(R.id.nr_time, ContextCompat.getColor(ctx, R.color.widget_danger))
                row.setOnClickPendingIntent(R.id.nr_check, Surfaces.doneIntent(ctx, t.id))
                addView(R.id.n_rows, row)
            }
            if (list.size > MAX_ROWS) {
                val more = RemoteViews(ctx.packageName, R.layout.notif_today_small)
                more.setTextViewText(R.id.n_title, "")
                more.setViewVisibility(R.id.n_title, View.GONE)
                more.setTextViewText(R.id.n_text, "외 ${list.size - MAX_ROWS}개 더 · 모아에서 보기")
                addView(R.id.n_rows, more)
            }
        }
        val n = NotificationCompat.Builder(ctx, CHANNEL)
            .setSmallIcon(R.drawable.ic_notify)
            .setStyle(NotificationCompat.DecoratedCustomViewStyle())
            .setCustomContentView(small)
            .setCustomBigContentView(big)
            .setContentTitle(title)
            .setContentIntent(Surfaces.openIntent(ctx))
            .addAction(0, "+ 빠른 메모", Surfaces.memoIntent(ctx))
            .addAction(0, "모아 열기", Surfaces.openIntent(ctx))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setShowWhen(false)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .build()
        try { nm.notify(ID, n) } catch (_: SecurityException) {}
    }
}

/** 홈 위젯 · 오늘 할 일 (예전 "이번 주 일정" 위젯 자리). */
class ReminderWidget : AppWidgetProvider() {
    override fun onUpdate(ctx: Context, mgr: AppWidgetManager, ids: IntArray) = update(ctx)

    companion object {
        private const val MAX_ROWS = 4

        /** 데이터가 바뀌었을 때: 위젯 두 개와 잠금화면 카드를 모두 다시 그린다. */
        fun refresh(ctx: Context) = Surfaces.refresh(ctx)

        fun update(ctx: Context) {
            val mgr = AppWidgetManager.getInstance(ctx)
            val ids = mgr.getAppWidgetIds(ComponentName(ctx, ReminderWidget::class.java))
            if (ids.isEmpty()) return
            val pro = Plan.isPro(ctx)
            val list = if (pro) Surfaces.today(ctx) else emptyList()
            val today = LocalDate.now()
            val views = RemoteViews(ctx.packageName, R.layout.widget).apply {
                setTextViewText(R.id.widget_title, if (pro) "오늘 할 일 ${list.size}" else "모아 Pro")
                setTextViewText(R.id.widget_date, "${today.monthValue}월 ${today.dayOfMonth}일 (${Fmt.weekday(today)})")
                setOnClickPendingIntent(R.id.widget_header, Surfaces.openIntent(ctx))
                setOnClickPendingIntent(R.id.widget_add, if (pro) Surfaces.memoIntent(ctx) else Surfaces.openIntent(ctx, TAB_GROUPS))
                removeAllViews(R.id.widget_rows)
                when {
                    !pro -> {
                        setViewVisibility(R.id.widget_rows, View.GONE)
                        setViewVisibility(R.id.widget_empty, View.VISIBLE)
                        setTextViewText(R.id.widget_empty, "위젯은 모아 Pro에서 쓸 수 있어요\n눌러서 알아보기 · 처음 3달 무료")
                        setOnClickPendingIntent(R.id.widget_empty, Surfaces.openIntent(ctx, TAB_GROUPS))
                    }
                    list.isEmpty() -> {
                        setViewVisibility(R.id.widget_rows, View.GONE)
                        setViewVisibility(R.id.widget_empty, View.VISIBLE)
                        setTextViewText(R.id.widget_empty, "오늘 남은 할 일이 없어요\n+ 를 눌러 바로 적어요")
                        setOnClickPendingIntent(R.id.widget_empty, Surfaces.memoIntent(ctx))
                    }
                    else -> {
                        setViewVisibility(R.id.widget_rows, View.VISIBLE)
                        setViewVisibility(R.id.widget_empty, View.GONE)
                        list.take(MAX_ROWS).forEach { t ->
                            val row = RemoteViews(ctx.packageName, R.layout.widget_row)
                            row.setTextViewText(R.id.row_title, t.title)
                            row.setTextViewText(R.id.row_time, Surfaces.whenLabel(t))
                            if (Fmt.day(t.dueAt) < today) row.setTextColor(R.id.row_time, ContextCompat.getColor(ctx, R.color.widget_danger))
                            row.setOnClickPendingIntent(R.id.row_check, Surfaces.doneIntent(ctx, t.id))
                            row.setOnClickPendingIntent(R.id.row_title, Surfaces.openIntent(ctx))
                            addView(R.id.widget_rows, row)
                        }
                    }
                }
            }
            mgr.updateAppWidget(ids, views)
        }
    }
}

/** 홈 위젯 · 월 달력: 이번 달, 오늘은 파란 동그라미, 일정이 있는 날은 점(1~3개) 또는 짧은 제목. */
class MonthWidget : AppWidgetProvider() {
    override fun onUpdate(ctx: Context, mgr: AppWidgetManager, ids: IntArray) = update(ctx)

    companion object {
        fun update(ctx: Context) {
            val mgr = AppWidgetManager.getInstance(ctx)
            val ids = mgr.getAppWidgetIds(ComponentName(ctx, MonthWidget::class.java))
            if (ids.isEmpty()) return
            mgr.updateAppWidget(ids, views(ctx))
        }

        /** 달력 칸에 들어갈 짧은 제목: [기관명]이 있으면 그것, 맨 앞 숫자·기호는 빼고 4글자. */
        fun shortTitle(title: String): String {
            val inBracket = Regex("^\\s*\\[([^\\]]+)\\]").find(title)?.groupValues?.get(1)
            val base = (inBracket ?: title).replace(Regex("^[\\d_\\-\\s.()]+"), "").ifBlank { title }
            return base.take(4)
        }

        /** 월 달력 위젯 화면. */
        fun views(ctx: Context): RemoteViews {
            val pro = Plan.isPro(ctx)
            val today = LocalDate.now()
            val month = YearMonth.from(today)
            val byDay = if (pro) TaskStore.pending(ctx).groupBy { Fmt.day(it.dueAt) } else emptyMap()
            val inMonth = byDay.filterKeys { YearMonth.from(it) == month }.values.sumOf { it.size }
            val views = RemoteViews(ctx.packageName, R.layout.widget_month).apply {
                setTextViewText(R.id.month_title, "${month.monthValue}월")
                setTextViewText(R.id.month_sub, if (pro) "이번 달 일정 $inMonth" else "모아 Pro · 처음 3달 무료")
                setOnClickPendingIntent(R.id.month_header, Surfaces.openIntent(ctx, TAB_CALENDAR))
                setOnClickPendingIntent(R.id.month_add, if (pro) Surfaces.memoIntent(ctx) else Surfaces.openIntent(ctx, TAB_GROUPS))
                setOnClickPendingIntent(R.id.month_grid, Surfaces.openIntent(ctx, TAB_CALENDAR))
                removeAllViews(R.id.month_grid)
                val first = month.atDay(1)
                val start = first.minusDays((first.dayOfWeek.value - 1).toLong()) // 월요일 시작
                val weeks = (first.dayOfWeek.value - 1 + month.lengthOfMonth() + 6) / 7
                val accent = ContextCompat.getColor(ctx, R.color.widget_on_accent)
                val text = ContextCompat.getColor(ctx, R.color.widget_text)
                val dim = ContextCompat.getColor(ctx, R.color.widget_dim)
                val red = ContextCompat.getColor(ctx, R.color.widget_danger)
                for (w in 0 until weeks) {
                    val row = RemoteViews(ctx.packageName, R.layout.widget_month_row)
                    for (i in 0 until 7) {
                        val d = start.plusDays((w * 7 + i).toLong())
                        val cell = RemoteViews(ctx.packageName, R.layout.widget_month_cell)
                        cell.setTextViewText(R.id.cell_num, "${d.dayOfMonth}")
                        val out = YearMonth.from(d) != month
                        when {
                            d == today -> { cell.setInt(R.id.cell_num, "setBackgroundResource", R.drawable.accent_circle); cell.setTextColor(R.id.cell_num, accent) }
                            out -> cell.setTextColor(R.id.cell_num, dim)
                            i == 6 -> cell.setTextColor(R.id.cell_num, red)
                            else -> cell.setTextColor(R.id.cell_num, text)
                        }
                        val tasks = if (out) emptyList() else byDay[d].orEmpty()
                        // 일정이 하나면 짧은 제목, 여럿이면 점 (최대 3개)
                        cell.setTextViewText(
                            R.id.cell_mark,
                            when (tasks.size) { 0 -> ""; 1 -> shortTitle(tasks[0].let { if (it.fromLms && it.course.isNotBlank()) it.course else it.title }); else -> "•".repeat(minOf(3, tasks.size)) },
                        )
                        row.addView(R.id.month_row, cell)
                    }
                    addView(R.id.month_grid, row)
                }
            }
            return views
        }
    }
}

/** 알림창 빠른 설정 타일 "모아 메모": 누르면 어디서든 빠른 메모 창. */
class MemoTileService : TileService() {
    override fun onStartListening() {
        super.onStartListening()
        qsTile?.apply {
            state = android.service.quicksettings.Tile.STATE_INACTIVE
            label = getString(R.string.tile_memo)
            if (Build.VERSION.SDK_INT >= 29) subtitle = "빠른 메모"
            updateTile()
        }
    }

    override fun onClick() {
        super.onClick()
        val go = {
            if (Build.VERSION.SDK_INT >= 34) startActivityAndCollapse(Surfaces.memoIntent(this))
            else @Suppress("DEPRECATION") startActivityAndCollapse(Intent(this, QuickMemoActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
        // 잠금 상태면 잠금을 푼 뒤 연다 (잠긴 폰에서 다른 사람이 적지 못하게)
        if (isLocked) unlockAndRun { go() } else go()
    }
}
