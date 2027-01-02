package kr.teamreminder.app

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.MotionDurationScale
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/** 보고 있는 탭을 하단 탭 바에서 한 번 더 누른 신호. 그 화면이 받아서 맨 위로 올라간다. */
val TabTaps = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

/** 천천히 출발해서 부드럽게 멈춘다. */
private val Glide = CubicBezierEasing(0.4f, 0f, 0.2f, 1f)

/** 화면 몇 장 거리까지 실제로 훑어 보일지. 더 멀면 가장 빠르게 지나는 순간에 가운데를 건너뛴다. */
private const val MAX_PAGES = 6f

/** 가까우면 짧게, 멀어도 0.7초 안에. */
private fun glideMs(pages: Float) = 350 + (350 * (pages / MAX_PAGES).coerceIn(0f, 1f)).toInt()

/** 탭을 한 번 더 누르면 맨 위로 올라가는 긴 목록 상태. */
@Composable
fun rememberTabListState(): LazyListState {
    val state = rememberLazyListState()
    val sizes = remember { HashMap<Int, Int>() } // 지나온 칸들의 높이: 맨 위까지 남은 거리를 잰다
    LaunchedEffect(state) {
        launch { snapshotFlow { state.layoutInfo.visibleItemsInfo }.collect { v -> v.forEach { sizes[it.index] = it.size } } }
        TabTaps.collectLatest { state.glideToTop(sizes) }
    }
    return state
}

/** 탭을 한 번 더 누르면 맨 위로 올라가는 짧은 화면 상태. */
@Composable
fun rememberTabScrollState(): ScrollState {
    val state = rememberScrollState()
    LaunchedEffect(state) {
        TabTaps.collectLatest { state.animateScrollTo(0, tween(glideMs(state.value / state.viewportSize.coerceAtLeast(1).toFloat()), easing = Glide)) }
    }
    return state
}

/** 맨 위까지 한 번에 미끄러지듯. 도중에 손으로 스크롤하면 바로 멈춘다. */
private suspend fun LazyListState.glideToTop(sizes: Map<Int, Int>) {
    if (!canScrollBackward) return
    // 휴대폰에서 애니메이션을 꺼 둔 사람은 바로 맨 위로
    if (currentCoroutineContext()[MotionDurationScale]?.scaleFactor == 0f) return scrollToItem(0)
    val gap = layoutInfo.mainAxisItemSpacing
    val average = layoutInfo.visibleItemsInfo.map { it.size }.average().let { if (it.isNaN()) 0 else it.toInt() }
    fun height(i: Int) = (sizes[i] ?: average) + gap
    fun left(): Float = firstVisibleItemScrollOffset + (0 until firstVisibleItemIndex).sumOf { height(it) }.toFloat()

    val page = layoutInfo.viewportSize.height.coerceAtLeast(1).toFloat()
    val total = left()
    val far = total > page * MAX_PAGES
    val distance = if (far) page * MAX_PAGES else total
    val ms = glideMs(distance / page)
    var start = -1L
    var done = 0f // 지금까지 온 비율
    suspend fun run(until: Float, step: (Float) -> Float) = scroll {
        while (done < until) {
            val t = withFrameNanos { it }
            if (start < 0) start = t
            val now = Glide.transform(((t - start) / 1_000_000f / ms).coerceIn(0f, 1f))
            scrollBy(-step(now))
            done = now
        }
    }
    if (far) {
        run(0.5f) { distance * (it - done) }
        // 가장 빠르게 지나는 순간에, 남은 거리만큼만 떨어진 자리로 옮긴다
        var i = 0
        var sum = 0f
        while (i < firstVisibleItemIndex && sum + height(i) < distance * (1 - done)) sum += height(i++)
        scrollToItem(i, (distance * (1 - done) - sum).toInt().coerceAtLeast(0))
    }
    // 남은 거리를 매번 다시 재서, 높이를 어림한 칸이 있어도 튀지 않고 꼭 맨 위에서 멈춘다
    run(1f) { left() * (1 - (1 - it) / (1 - done)) }
    scrollToItem(0)
}
