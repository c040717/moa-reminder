package kr.teamreminder.app

import android.app.Activity
import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.viewinterop.AndroidView
import com.google.android.gms.ads.AdError
import com.google.android.gms.ads.AdListener
import com.google.android.gms.ads.AdLoader
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.AdSize
import com.google.android.gms.ads.AdView
import com.google.android.gms.ads.FullScreenContentCallback
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.MobileAds
import com.google.android.gms.ads.interstitial.InterstitialAd
import com.google.android.gms.ads.interstitial.InterstitialAdLoadCallback
import com.google.android.gms.ads.nativead.MediaView
import com.google.android.gms.ads.nativead.NativeAd
import com.google.android.gms.ads.nativead.NativeAdOptions
import com.google.android.gms.ads.nativead.NativeAdView
import kotlinx.coroutines.launch

/**
 * 광고 (구글 AdMob). 세 군데만 쓴다:
 *  1) 대외활동 피드 속 공고형(네이티브) 광고 — 카드 몇 개마다 하나
 *  2) 대외활동 "일정에 추가" 뒤 전면(동영상) 광고 — 추가가 끝난 뒤에, 너무 자주 나오지 않게
 *  3) 내 정보 맨 아래 작은 배너
 * 광고 제거 요금제를 쓰는 사람(plans/{uid}.adFree)에게는 아무것도 안 보인다.
 * plans 문서는 앱이 쓸 수 없고(접근 규칙), 결제 확인 서버만 쓴다.
 *
 * 광고 ID는 local.properties(admob.*)에서 온다. 비어 있으면 구글 공식 테스트 광고가 나온다(수익 없음).
 */
object Ads {
    private const val TEST_BANNER = "ca-app-pub-3940256099942544/9214589741"
    private const val TEST_INTERSTITIAL = "ca-app-pub-3940256099942544/8691691433" // 동영상 전면
    private const val TEST_NATIVE = "ca-app-pub-3940256099942544/2247696110"

    /** 테스트 기기 (광고 SDK 로그의 "setTestDeviceIds(...)"에 나오는 값). 개발자 갤럭시. */
    private val TEST_DEVICES = listOf("A21584B43B2875B1630B688C9CCB9F41")

    private val bannerId get() = BuildConfig.ADMOB_BANNER.ifBlank { TEST_BANNER }
    private val interstitialId get() = BuildConfig.ADMOB_INTERSTITIAL.ifBlank { TEST_INTERSTITIAL }
    private val nativeId get() = BuildConfig.ADMOB_NATIVE.ifBlank { TEST_NATIVE }
    private const val TEST_REWARDED = "ca-app-pub-3940256099942544/5224354917"
    private val rewardedId get() = BuildConfig.ADMOB_REWARDED.ifBlank { TEST_REWARDED }

    /** 피드에서 처음 광고가 나오는 위치(0부터)와 그 뒤 간격. */
    const val FEED_FIRST = 3
    const val FEED_EVERY = 8

    /** 전면 광고 사이 최소 간격. 공고 여러 개를 연달아 추가할 때 매번 나오지 않게. */
    private const val INTERSTITIAL_GAP_MS = 60_000L

    /** 광고 제거 요금제(Plus·Pro) 이용 중. */
    val adFree: Boolean get() = Plan.adFree

    /**
     * 이 폰이 광고를 막고 있는지 (AdGuard 같은 광고 차단 DNS: 광고 서버 주소가 0.0.0.0·127.0.0.1로 나옴).
     * 막혀 있으면 광고 자리에 모아 요금제 안내를 대신 보여 준다. (차단을 우회하지는 않는다)
     */
    var blocked by mutableStateOf(false)
        private set

    /** 광고 자리에 요금제 안내를 띄울 때. */
    val showHouse: Boolean get() = blocked && !adFree

    private var started = false
    private val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Main)

    fun init(context: Context) {
        if (started) return
        started = true
        // 개발자 폰은 실제 광고 빌드에서도 테스트 광고만 받는다 (실수로 눌러도 계정 정지 위험 없음)
        MobileAds.setRequestConfiguration(
            com.google.android.gms.ads.RequestConfiguration.Builder().setTestDeviceIds(TEST_DEVICES).build()
        )
        MobileAds.initialize(context.applicationContext) {}
        // 동영상 광고는 소리 없이 시작한다 (다른 앱의 음악·녹음을 끊지 않게). 사용자가 광고 안에서 켤 수는 있다
        MobileAds.setAppMuted(true)
        scope.launch { blocked = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { checkBlocked() } }
    }

    private fun checkBlocked(): Boolean = try {
        val addrs = java.net.InetAddress.getAllByName("googleads.g.doubleclick.net")
        addrs.isNotEmpty() && addrs.all { it.isLoopbackAddress || it.isAnyLocalAddress }
    } catch (e: Exception) {
        false // 인터넷이 없을 때도 여기로 온다 → 막힌 걸로 보지 않음
    }

    // ── 1) 피드 속 공고형 광고 ──

    /** 미리 받아 둔 네이티브 광고 (최대 3개를 돌려 쓴다). */
    val natives = mutableStateListOf<NativeAd>()
    private var nativesAt = 0L

    fun loadNatives(context: Context) {
        if (adFree) return
        val age = System.currentTimeMillis() - nativesAt
        if (natives.isNotEmpty() && age < 30 * 60_000L) return // 30분 동안은 받은 걸 그대로
        if (natives.isEmpty() && age < 60_000L) return          // 실패했으면 1분 뒤에 다시
        nativesAt = System.currentTimeMillis()
        val fresh = mutableListOf<NativeAd>()
        lateinit var loader: AdLoader
        fun done() {
            if (loader.isLoading || fresh.isEmpty()) return
            natives.forEach { it.destroy() }
            natives.clear()
            natives.addAll(fresh)
        }
        loader = AdLoader.Builder(context.applicationContext, nativeId)
            .forNativeAd { ad -> if (adFree) ad.destroy() else { fresh += ad; done() } }
            .withAdListener(object : AdListener() {
                override fun onAdFailedToLoad(error: LoadAdError) = done()
            })
            .withNativeAdOptions(NativeAdOptions.Builder().setAdChoicesPlacement(NativeAdOptions.ADCHOICES_TOP_RIGHT).build())
            .build()
        loader.loadAds(AdRequest.Builder().build(), 3)
    }

    /** 피드의 n번째 광고 자리에 넣을 광고. 없으면 null(그 자리는 비운다). */
    fun nativeFor(slot: Int): NativeAd? = if (adFree || natives.isEmpty()) null else natives[slot % natives.size]

    // ── 2) 일정에 추가 뒤 전면 광고 ──

    private var interstitial: InterstitialAd? = null
    private var interstitialLoading = false
    private var lastShown = 0L

    fun preloadInterstitial(context: Context) {
        if (adFree || interstitial != null || interstitialLoading) return
        interstitialLoading = true
        InterstitialAd.load(context.applicationContext, interstitialId, AdRequest.Builder().build(),
            object : InterstitialAdLoadCallback() {
                override fun onAdLoaded(ad: InterstitialAd) { interstitial = ad; interstitialLoading = false }
                override fun onAdFailedToLoad(error: LoadAdError) { interstitialLoading = false }
            })
    }

    /**
     * 일정 추가가 끝난 뒤 부른다. 방금 봤으면 그냥 넘어간다(추가는 이미 됨).
     * 광고가 막힌 폰이면 광고 대신 onHouse(모아 Pro 소개)를 부른다.
     */
    fun showAfterAdd(activity: Activity, onHouse: () -> Unit) {
        if (adFree) return
        val now = System.currentTimeMillis()
        if (now - lastShown < INTERSTITIAL_GAP_MS) return
        val ad = interstitial
        if (ad == null) {
            if (blocked) { lastShown = now; onHouse() } else preloadInterstitial(activity)
            return
        }
        interstitial = null
        lastShown = now
        ad.fullScreenContentCallback = object : FullScreenContentCallback() {
            override fun onAdDismissedFullScreenContent() = preloadInterstitial(activity)
            override fun onAdFailedToShowFullScreenContent(error: AdError) = preloadInterstitial(activity)
        }
        ad.show(activity)
    }

    // ── 2') "일정에 추가" 보상형 광고 (약 15초, 끝까지 보면 추가) ──
    // 보상형은 사용자가 고른 경우에만 보여 줄 수 있다(AdMob 정책) → 앱이 먼저 "광고 보고 추가?"를 묻는다.

    private var rewarded: com.google.android.gms.ads.rewarded.RewardedAd? = null
    private var rewardedLoading = false
    val rewardedReady: Boolean get() = rewarded != null

    fun preloadRewarded(context: Context) {
        if (adFree || blocked || rewarded != null || rewardedLoading) return
        rewardedLoading = true
        com.google.android.gms.ads.rewarded.RewardedAd.load(context.applicationContext, rewardedId, AdRequest.Builder().build(),
            object : com.google.android.gms.ads.rewarded.RewardedAdLoadCallback() {
                override fun onAdLoaded(ad: com.google.android.gms.ads.rewarded.RewardedAd) { rewarded = ad; rewardedLoading = false }
                override fun onAdFailedToLoad(error: LoadAdError) { rewardedLoading = false }
            })
    }

    /** 보상형 광고를 보여 준다. 끝까지 봤으면 onDone(true). 광고가 안 열리면 사용자 탓이 아니므로 true. */
    fun showRewarded(activity: Activity, onDone: (Boolean) -> Unit) {
        val ad = rewarded ?: return onDone(true)
        rewarded = null
        var earned = false
        ad.fullScreenContentCallback = object : FullScreenContentCallback() {
            override fun onAdDismissedFullScreenContent() { preloadRewarded(activity); onDone(earned) }
            override fun onAdFailedToShowFullScreenContent(error: AdError) { preloadRewarded(activity); onDone(true) }
        }
        ad.show(activity) { earned = true }
    }

    // ── 3) 배너 ──

    @Composable
    fun Banner(modifier: Modifier = Modifier) {
        if (adFree || blocked) return // 막힌 폰은 화면 쪽에서 요금제 안내를 대신 보여 준다
        val width = LocalConfiguration.current.screenWidthDp - 48 // 화면 좌우 여백 24씩
        AndroidView(
            modifier = modifier.fillMaxWidth(),
            factory = { ctx ->
                AdView(ctx).apply {
                    setAdSize(AdSize.getCurrentOrientationAnchoredAdaptiveBannerAdSize(ctx, width))
                    adUnitId = bannerId
                    loadAd(AdRequest.Builder().build())
                }
            },
            onRelease = { it.destroy() },
        )
    }

    // ── 피드 광고 카드 (안드로이드 뷰로 그린다: AdMob 네이티브 광고가 요구하는 방식) ──

    private class Holder(
        val root: NativeAdView, val advertiser: TextView, val icon: ImageView, val headline: TextView,
        val media: MediaView, val body: TextView, val cta: TextView,
    )

    @Composable
    fun NativeCard(ad: NativeAd, modifier: Modifier = Modifier) {
        AndroidView(
            modifier = modifier.fillMaxWidth(),
            factory = { ctx -> build(ctx).root },
            update = { v -> bind(v.tag as Holder, ad) },
        )
    }

    private fun build(ctx: Context): Holder {
        val d = ctx.resources.displayMetrics.density
        fun dp(v: Int) = (v * d).toInt()
        val ink = Ui.Ink.toArgb()
        val sub = Ui.Sub.toArgb()
        val accent = Ui.Accent.toArgb()
        val onAccent = Ui.OnAccent.toArgb()
        // 앱과 같은 Pretendard
        val reg = runCatching { androidx.core.content.res.ResourcesCompat.getFont(ctx, R.font.pretendard_regular) }.getOrNull()
        val bold = runCatching { androidx.core.content.res.ResourcesCompat.getFont(ctx, R.font.pretendard_bold) }.getOrNull()

        val root = NativeAdView(ctx)
        val col = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(20), dp(20), dp(20)) }

        val top = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val badge = TextView(ctx).apply {
            text = "광고"; textSize = 12f; setTextColor(sub); typeface = bold ?: Typeface.DEFAULT_BOLD
            setPadding(dp(8), dp(2), dp(8), dp(2))
            background = GradientDrawable().apply { cornerRadius = dp(8).toFloat(); setStroke(dp(1), sub) }
        }
        val advertiser = TextView(ctx).apply { textSize = 12f; setTextColor(sub); reg?.let { typeface = it }; setPadding(dp(8), 0, dp(24), 0); maxLines = 1 }
        top.addView(badge)
        top.addView(advertiser)

        val head = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(0, dp(12), 0, 0) }
        val icon = ImageView(ctx).apply { layoutParams = LinearLayout.LayoutParams(dp(36), dp(36)).apply { rightMargin = dp(12) } }
        val headline = TextView(ctx).apply { textSize = 17f; setTextColor(ink); typeface = bold ?: Typeface.DEFAULT_BOLD; maxLines = 2 }
        head.addView(icon)
        head.addView(headline, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

        val media = MediaView(ctx).apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(150)).apply { topMargin = dp(12) }
            setImageScaleType(ImageView.ScaleType.CENTER_CROP)
        }
        val body = TextView(ctx).apply { textSize = 14f; setTextColor(sub); reg?.let { typeface = it }; maxLines = 2; setPadding(0, dp(8), 0, 0) }
        val cta = TextView(ctx).apply {
            textSize = 14f; setTextColor(onAccent); typeface = bold ?: Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER; minHeight = dp(40); setPadding(dp(16), dp(8), dp(16), dp(8))
            background = GradientDrawable().apply { cornerRadius = dp(20).toFloat(); setColor(accent) }
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(12) }
        }

        col.addView(top)
        col.addView(head)
        col.addView(media)
        col.addView(body)
        col.addView(cta)
        root.addView(col)
        root.advertiserView = advertiser
        root.iconView = icon
        root.headlineView = headline
        root.mediaView = media
        root.bodyView = body
        root.callToActionView = cta
        return Holder(root, advertiser, icon, headline, media, body, cta).also { root.tag = it }
    }

    private fun bind(h: Holder, ad: NativeAd) {
        h.headline.text = ad.headline
        h.advertiser.text = ad.advertiser.orEmpty()
        h.body.text = ad.body.orEmpty()
        h.body.visibility = if (ad.body.isNullOrBlank()) View.GONE else View.VISIBLE
        h.cta.text = ad.callToAction ?: "자세히 보기"
        val drawable = ad.icon?.drawable
        h.icon.setImageDrawable(drawable)
        h.icon.visibility = if (drawable == null) View.GONE else View.VISIBLE
        h.media.mediaContent = ad.mediaContent
        h.media.visibility = if (ad.mediaContent == null) View.GONE else View.VISIBLE
        h.root.setNativeAd(ad)
    }
}
