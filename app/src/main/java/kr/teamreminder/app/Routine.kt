package kr.teamreminder.app

import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.MetadataChanges
import kotlinx.coroutines.tasks.await
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.temporal.ChronoUnit

/** 반복 주기. key는 저장할 때 쓰는 값 (웹 routine.js와 같음). */
enum class Repeat(val key: String, val label: String) {
    DAY("day", "매일"), WEEK("week", "매주"), WEEK2("week2", "격주"), MONTH("month", "매달");

    val weekly get() = this == WEEK || this == WEEK2
}

/**
 * 고정 일정: 알바·수업처럼 정해진 시간에 반복하는 일정. 마감이 아니라서 완료 체크와 마감 알림이 없다.
 * 날짜 계산은 웹 routine.js와 같은 규칙이다. 한쪽을 고치면 다른 쪽도 고칠 것.
 * 끝나는 시간이 시작보다 이르면 다음 날 끝나는 일정이고, 시작한 날에만 보인다.
 */
data class Routine(
    val id: String = "",
    val title: String = "",
    val place: String = "",
    val memo: String = "",
    val repeat: Repeat = Repeat.WEEK,
    /** 요일: 0(일)~6(토). 매주·격주에만 쓴다. */
    val days: Set<Int> = emptySet(),
    val from: LocalDate = LocalDate.now(),
    val until: LocalDate? = null,
    val start: LocalTime = LocalTime.of(9, 0),
    val end: LocalTime = LocalTime.of(18, 0),
    /** 이 날만 쉬기로 한 날짜. */
    val skips: Set<LocalDate> = emptySet(),
    /** 참이면 친구에게 보이지 않는다 (나만 보기). */
    val friendHide: Boolean = false,
) {
    val overnight: Boolean get() = end < start

    fun occurs(d: LocalDate): Boolean {
        if (d < from || (until != null && d > until) || d in skips) return false
        return when (repeat) {
            Repeat.DAY -> true
            // 31일처럼 없는 날이 있는 달은 그 달 마지막 날
            Repeat.MONTH -> d.dayOfMonth == minOf(from.dayOfMonth, d.lengthOfMonth())
            Repeat.WEEK -> dow(d) in days
            Repeat.WEEK2 -> dow(d) in days && ChronoUnit.WEEKS.between(monday(from), monday(d)) % 2 == 0L
        }
    }

    fun startAt(d: LocalDate): LocalDateTime = d.atTime(start)
    fun endAt(d: LocalDate): LocalDateTime = d.plusDays(if (overnight) 1 else 0).atTime(end)

    /** "매주 월·수", "격주 주말", "매달 15일" */
    fun repeatLabel(): String = when (repeat) {
        Repeat.DAY -> "매일"
        Repeat.MONTH -> "매달 ${from.dayOfMonth}일"
        else -> repeat.label + " " + when (days) {
            (0..6).toSet() -> "모든 요일"
            (1..5).toSet() -> "평일"
            setOf(0, 6) -> "주말"
            else -> ORDER.filter { it in days }.joinToString("·") { NAMES[it] }
        }
    }

    /** 저장하기 전 확인. 문제가 있으면 사용자에게 보여 줄 말. */
    fun error(): String? = when {
        title.isBlank() -> "제목을 적어 주세요."
        repeat.weekly && days.isEmpty() -> "반복할 요일을 골라 주세요."
        start == end -> "시작 시간과 끝나는 시간이 같아요."
        until != null && until < from -> "끝나는 날이 시작하는 날보다 빨라요."
        else -> null
    }

    /** 친구에게 보이는 칸만 (메모는 뺀다). */
    fun toPublic(): Map<String, Any?> = mapOf(
        "title" to title, "place" to place, "repeat" to repeat.key, "days" to if (repeat.weekly) days.sorted() else emptyList<Int>(),
        "from" to from.toString(), "until" to until?.toString().orEmpty(),
        "start" to Fmt.hm(start), "end" to Fmt.hm(end), "skips" to skips.sorted().map { it.toString() },
    )

    companion object {
        /** 화면에 보이는 요일 순서 (월요일부터). */
        val ORDER = listOf(1, 2, 3, 4, 5, 6, 0)
        val NAMES = listOf("일", "월", "화", "수", "목", "금", "토")
        fun dow(d: LocalDate): Int = d.dayOfWeek.value % 7
        private fun monday(d: LocalDate) = d.minusDays((d.dayOfWeek.value - 1).toLong())

        private fun date(v: Any?): LocalDate? = runCatching { LocalDate.parse(v as String) }.getOrNull()
        private fun time(v: Any?): LocalTime? = runCatching { LocalTime.parse(v as String) }.getOrNull()

        /** 저장소나 친구에게서 온 값을 확인한다. 형식이 틀리면 null. */
        fun from(m: Map<*, *>, id: String = ""): Routine? {
            return Routine(
                id = id,
                title = (m["title"] as? String)?.take(80)?.ifBlank { null } ?: return null,
                place = (m["place"] as? String).orEmpty().take(80),
                memo = (m["memo"] as? String).orEmpty().take(1000),
                repeat = Repeat.entries.firstOrNull { it.key == m["repeat"] } ?: return null,
                days = (m["days"] as? List<*>).orEmpty().mapNotNull { (it as? Number)?.toInt()?.takeIf { d -> d in 0..6 } }.toSet(),
                from = date(m["from"]) ?: return null,
                until = date(m["until"]),
                start = time(m["start"]) ?: return null,
                end = time(m["end"]) ?: return null,
                skips = (m["skips"] as? List<*>).orEmpty().mapNotNull { date(it) }.toSet(),
                friendHide = m["friendHide"] == true,
            )
        }

        fun on(list: List<Routine>, d: LocalDate): List<Routine> = list.filter { it.occurs(d) }.sortedWith(compareBy({ it.start }, { it.end }))
    }
}

/** 고정 일정 저장소: users/{uid}/routines. 나만 읽고 쓴다. */
object Routines {
    private fun col(uid: String) = FirebaseFirestore.getInstance().collection("users").document(uid).collection("routines")

    /** live는 서버에서 확인한 목록인지 (폰에 남아 있던 사본이면 false). */
    fun listen(uid: String, onChange: (list: List<Routine>, live: Boolean) -> Unit, onError: (Exception) -> Unit): ListenerRegistration =
        col(uid).addSnapshotListener(MetadataChanges.INCLUDE) { s, e ->
            if (e != null) onError(e)
            else if (s != null) onChange(s.documents.mapNotNull { Routine.from(it.data.orEmpty(), it.id) }, !s.metadata.isFromCache)
        }

    fun save(uid: String, r: Routine, onError: (Exception) -> Unit) {
        val ref = if (r.id.isEmpty()) col(uid).document() else col(uid).document(r.id)
        ref.set(r.toPublic() + mapOf("memo" to r.memo, "friendHide" to r.friendHide)).addOnFailureListener(onError)
    }

    fun delete(uid: String, id: String, onError: (Exception) -> Unit) {
        col(uid).document(id).delete().addOnFailureListener(onError)
    }

    suspend fun deleteAll(uid: String) {
        for (d in col(uid).get().await().documents) d.reference.delete().await()
    }
}
