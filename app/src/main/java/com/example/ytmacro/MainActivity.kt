package com.example.ytmacro

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.MotionEvent
import android.view.PixelCopy
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import java.util.concurrent.Executors
import kotlin.math.abs

class MainActivity : AppCompatActivity() {

    companion object {
        private const val YOUTUBE_HOME_URL = "https://m.youtube.com"
    }

    private lateinit var status: TextView
    private lateinit var repeatInput: EditText
    private lateinit var nameInput: EditText
    private lateinit var linksInput: EditText
    private lateinit var spinner: Spinner

    private lateinit var rootFrame: FrameLayout
    private lateinit var controlsScroll: ScrollView
    private lateinit var youtubeContainer: LinearLayout
    private lateinit var youtubeWebView: WebView
    private lateinit var fullscreenContainer: FrameLayout
    private lateinit var adBlockBtn: Button
    private lateinit var adBlockBarBtn: Button
    private lateinit var queueBadge: TextView
    private var inAppShotBtn: TextView? = null

    private val ioExecutor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())
    private var pendingLegacySave: Bitmap? = null
    private var pendingLegacyCallback: ((Boolean) -> Unit)? = null
    private var isActivityResumed = false

    private val storagePermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        val bmp = pendingLegacySave
        val cb = pendingLegacyCallback
        pendingLegacySave = null
        pendingLegacyCallback = null
        if (bmp != null) {
            if (granted) {
                if (cb != null) {
                    ioExecutor.execute {
                        val savedName = ScreenshotSaver.save(this, bmp)
                        bmp.recycle()
                        mainHandler.post {
                            if (savedName != null) {
                                Toast.makeText(
                                    this,
                                    "تم التقاط وحفظ الصورة في المعرض: $savedName ✅",
                                    Toast.LENGTH_LONG
                                ).show()
                                cb(true)
                            } else {
                                cb(false)
                            }
                        }
                    }
                } else {
                    saveBitmapToGallery(bmp)
                }
            } else {
                bmp.recycle()
                Toast.makeText(this, "يلزم منح إذن التخزين لحفظ الصورة", Toast.LENGTH_LONG).show()
                cb?.invoke(false)
            }
        }
    }

    private var youtubeLoaded = false
    private var adBlockEnabled = true
    private var linkQueue: List<String> = emptyList()
    private var linkQueueIndex = 0
    private var customView: View? = null
    private var customViewCallback: WebChromeClient.CustomViewCallback? = null

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun button(text: String, onClick: () -> Unit): Button {
        val b = Button(this)
        b.text = text
        b.setOnClickListener { onClick() }
        val lp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )
        lp.topMargin = dp(10)
        b.layoutParams = lp
        return b
    }

    private fun navButton(text: String, onClick: () -> Unit): Button {
        val b = Button(this)
        b.text = text
        b.textSize = 12f
        b.setTextColor(Color.WHITE)
        b.setBackgroundColor(Color.parseColor("#27272A"))
        b.setPadding(dp(10), dp(6), dp(10), dp(6))
        b.setOnClickListener { onClick() }
        val lp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )
        lp.marginEnd = dp(6)
        b.layoutParams = lp
        return b
    }

    private fun label(text: String): TextView {
        val t = TextView(this)
        t.text = text
        t.setPadding(0, dp(16), 0, 0)
        return t
    }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        rootFrame = FrameLayout(this)
        rootFrame.layoutParams = ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        )

        // 1) لوحة التحكم الرئيسية
        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.layoutDirection = View.LAYOUT_DIRECTION_RTL
        root.setPadding(dp(20), dp(20), dp(20), dp(20))

        val title = TextView(this)
        title.text = "YT Macro"
        title.textSize = 26f
        root.addView(title)

        status = TextView(this)
        status.textSize = 15f
        status.setPadding(0, dp(10), 0, dp(10))
        root.addView(status)

        adBlockEnabled = getSharedPreferences("ytmacro_prefs", MODE_PRIVATE)
            .getBoolean("ad_block_enabled", true)

        root.addView(button("فتح يوتيوب داخل التطبيق (وتسجيل الدخول بحساب جوجل)") { openYoutube() })
        adBlockBtn = button("") { toggleAdBlock() }
        root.addView(adBlockBtn)
        root.addView(button("1) تفعيل خدمة إمكانية الوصول") {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        })
        root.addView(button("إظهار / إخفاء زر لقطة الشاشة العائم 📷") {
            toggleFloatingShot()
        })

        root.addView(label("روابط مقاطع يوتيوب (رابط في كل سطر — 1 أو 2 أو 3...):"))
        linksInput = EditText(this)
        linksInput.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
        linksInput.minLines = 3
        linksInput.maxLines = 6
        linksInput.gravity = Gravity.TOP or Gravity.START
        linksInput.hint = "https://www.youtube.com/watch?v=...\nhttps://youtu.be/..."
        linksInput.setText(
            getSharedPreferences("ytmacro_prefs", MODE_PRIVATE).getString("video_links", "") ?: ""
        )
        root.addView(linksInput)

        root.addView(label("اسم التسجيل الجديد:"))
        nameInput = EditText(this)
        nameInput.inputType = InputType.TYPE_CLASS_TEXT
        nameInput.hint = "مثال: تسجيل 1"
        root.addView(nameInput)
        root.addView(button("2) بدء التسجيل") { startRecording() })

        root.addView(label("التسجيلات المحفوظة:"))
        spinner = Spinner(this)
        root.addView(spinner)

        root.addView(label("عدد مرات التكرار:"))
        repeatInput = EditText(this)
        repeatInput.inputType = InputType.TYPE_CLASS_NUMBER
        repeatInput.setText("1")
        root.addView(repeatInput)

        root.addView(button("3) تشغيل التسجيل المحدد") { play() })
        root.addView(button("حذف التسجيل المحدد") {
            val n = selectedName()
            if (n != null) {
                MacroStore.delete(this, n)
                refresh()
            }
        })

        val help = TextView(this)
        help.text = "\nالطريقة: فعّل الخدمة ← اكتب اسمًا وابدأ التسجيل ← سيفتح يوتيوب داخل التطبيق ← " +
            "نفّذ نقراتك ← اضغط الزر الأحمر «إيقاف وحفظ» ← اختر التسجيل وحدد التكرار واضغط تشغيل."
        root.addView(help)

        controlsScroll = ScrollView(this)
        controlsScroll.addView(root)
        rootFrame.addView(
            controlsScroll,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )

        // 2) حاوية يوتيوب المدمجة داخل التطبيق
        youtubeContainer = LinearLayout(this)
        youtubeContainer.orientation = LinearLayout.VERTICAL
        youtubeContainer.layoutDirection = View.LAYOUT_DIRECTION_RTL
        youtubeContainer.visibility = View.GONE
        youtubeContainer.setBackgroundColor(Color.parseColor("#0F0F0F"))

        val topBar = LinearLayout(this)
        topBar.orientation = LinearLayout.HORIZONTAL
        topBar.gravity = Gravity.CENTER_VERTICAL
        topBar.setBackgroundColor(Color.parseColor("#18181B"))
        topBar.setPadding(dp(10), dp(8), dp(10), dp(8))

        val barTitle = TextView(this)
        barTitle.text = "YouTube"
        barTitle.textSize = 15f
        barTitle.setTextColor(Color.WHITE)
        val titleLp = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        barTitle.layoutParams = titleLp

        queueBadge = TextView(this)
        queueBadge.textSize = 11f
        queueBadge.setTextColor(Color.parseColor("#93C5FD"))
        queueBadge.setPadding(dp(6), 0, dp(6), 0)
        queueBadge.visibility = View.GONE

        adBlockBarBtn = navButton("") { toggleAdBlock() }
        topBar.addView(navButton("⚙ لوحة التحكم") { showControls() })
        topBar.addView(navButton("◀ رجوع") {
            if (youtubeWebView.canGoBack()) youtubeWebView.goBack() else showControls()
        })
        topBar.addView(navButton("⌂ الرئيسية") { youtubeWebView.loadUrl(YOUTUBE_HOME_URL) })
        topBar.addView(navButton("↻ تحديث") { youtubeWebView.reload() })
        topBar.addView(adBlockBarBtn)
        topBar.addView(queueBadge)
        topBar.addView(barTitle)
        updateAdBlockLabels()

        youtubeContainer.addView(
            topBar,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        )

        youtubeWebView = WebView(this)
        setupYoutubeWebView(youtubeWebView)
        youtubeContainer.addView(
            youtubeWebView,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        )

        rootFrame.addView(
            youtubeContainer,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )

        // 3) حاوية وضع ملء الشاشة للفيديو
        fullscreenContainer = FrameLayout(this)
        fullscreenContainer.visibility = View.GONE
        fullscreenContainer.setBackgroundColor(Color.BLACK)
        rootFrame.addView(
            fullscreenContainer,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )

        setContentView(rootFrame)
        setupInAppFloatingShotButton()

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (customView != null) {
                    exitFullscreen()
                    return
                }
                if (youtubeContainer.visibility == View.VISIBLE) {
                    if (youtubeWebView.canGoBack()) {
                        youtubeWebView.goBack()
                    } else {
                        showControls()
                    }
                    return
                }
                isEnabled = false
                onBackPressedDispatcher.onBackPressed()
            }
        })
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun setupYoutubeWebView(wv: WebView) {
        val s = wv.settings
        s.javaScriptEnabled = true
        s.domStorageEnabled = true
        s.databaseEnabled = true
        s.mediaPlaybackRequiresUserGesture = false
        s.useWideViewPort = true
        s.loadWithOverviewMode = true
        s.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
        // إزالة علامة "; wv" لتوافق صفحة تسجيل دخول جوجل ويوتيوب داخل التطبيق
        s.userAgentString = s.userAgentString.replace("; wv", "")

        val cm = CookieManager.getInstance()
        cm.setAcceptCookie(true)
        cm.setAcceptThirdPartyCookies(wv, true)

        wv.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(
                view: WebView?,
                request: WebResourceRequest?
            ): WebResourceResponse? {
                if (adBlockEnabled && request != null) {
                    val url = request.url.toString().lowercase()
                    val host = request.url.host?.lowercase() ?: ""
                    if (YoutubeAdBlocker.isBlockedRequest(url, host)) {
                        return YoutubeAdBlocker.emptyResponse()
                    }
                }
                return super.shouldInterceptRequest(view, request)
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                if (adBlockEnabled && (url?.contains("youtube.com") == true || url?.contains("youtu.be") == true)) {
                    view?.evaluateJavascript(YoutubeAdBlocker.INJECTION_SCRIPT, null)
                }
            }

            override fun doUpdateVisitedHistory(view: WebView?, url: String?, isReload: Boolean) {
                super.doUpdateVisitedHistory(view, url, isReload)
                if (adBlockEnabled && (url?.contains("youtube.com") == true || url?.contains("youtu.be") == true)) {
                    view?.evaluateJavascript(YoutubeAdBlocker.INJECTION_SCRIPT, null)
                }
            }

            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                val url = request?.url?.toString() ?: return false
                val scheme = request.url.scheme?.lowercase() ?: ""

                // إبقاء جميع روابط http/https داخل WebView التطبيق وعدم التحويل لتطبيق يوتيوب الخارجي
                if (scheme == "http" || scheme == "https") {
                    return false
                }

                // اعتراض روابط intent:// التي يحاول يوتيوب استخدامها لفتح التطبيق الخارجي
                if (scheme == "intent") {
                    val fallback = try {
                        Intent.parseUri(url, Intent.URI_INTENT_SCHEME).getStringExtra("browser_fallback_url")
                    } catch (e: Exception) {
                        null
                    }
                    if (!fallback.isNullOrBlank() && (fallback.startsWith("http://") || fallback.startsWith("https://"))) {
                        view?.loadUrl(fallback)
                    } else if (url.contains("youtube.com") || url.contains("youtu.be")) {
                        view?.loadUrl(YOUTUBE_HOME_URL)
                    }
                    return true
                }

                // اعتراض روابط vnd.youtube:// أو youtube:// وإبقاؤها داخل التطبيق
                if (scheme == "vnd.youtube" || scheme == "youtube") {
                    val path = request.url.schemeSpecificPart?.trimStart('/') ?: ""
                    val target = if (path.isNotEmpty() && !path.contains("/")) {
                        "$YOUTUBE_HOME_URL/watch?v=$path"
                    } else {
                        YOUTUBE_HOME_URL
                    }
                    view?.loadUrl(target)
                    return true
                }

                return true
            }
        }

        wv.webChromeClient = object : WebChromeClient() {
            override fun onShowCustomView(view: View?, callback: CustomViewCallback?) {
                if (view == null || customView != null) {
                    callback?.onCustomViewHidden()
                    return
                }
                customView = view
                customViewCallback = callback
                fullscreenContainer.addView(
                    view,
                    FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.MATCH_PARENT,
                        FrameLayout.LayoutParams.MATCH_PARENT
                    )
                )
                fullscreenContainer.visibility = View.VISIBLE
            }

            override fun onHideCustomView() {
                exitFullscreen()
            }
        }
    }

    private fun toggleAdBlock() {
        adBlockEnabled = !adBlockEnabled
        getSharedPreferences("ytmacro_prefs", MODE_PRIVATE)
            .edit()
            .putBoolean("ad_block_enabled", adBlockEnabled)
            .apply()
        updateAdBlockLabels()
        if (youtubeLoaded) {
            youtubeWebView.reload()
        }
        Toast.makeText(
            this,
            if (adBlockEnabled) "تم تفعيل منع إعلانات يوتيوب 🛡️✅" else "تم إيقاف منع إعلانات يوتيوب",
            Toast.LENGTH_SHORT
        ).show()
    }

    private fun updateAdBlockLabels() {
        if (::adBlockBtn.isInitialized) {
            adBlockBtn.text = if (adBlockEnabled) {
                "🛡️ منع إعلانات يوتيوب: مفعّل ✅"
            } else {
                "🛡️ منع إعلانات يوتيوب: متوقف ❌"
            }
        }
        if (::adBlockBarBtn.isInitialized) {
            adBlockBarBtn.text = if (adBlockEnabled) "🛡️ بدون إعلانات" else "🛡️ الإعلانات"
            adBlockBarBtn.setBackgroundColor(
                Color.parseColor(if (adBlockEnabled) "#166534" else "#27272A")
            )
        }
    }

    private fun exitFullscreen() {
        customView?.let { fullscreenContainer.removeView(it) }
        customView = null
        customViewCallback?.onCustomViewHidden()
        customViewCallback = null
        fullscreenContainer.visibility = View.GONE
    }

    private fun showControls() {
        youtubeContainer.visibility = View.GONE
        controlsScroll.visibility = View.VISIBLE
        refresh()
    }

    @SuppressLint("ClickableViewAccessibility")
    @Suppress("RtlHardcoded")
    private fun setupInAppFloatingShotButton() {
        val btn = TextView(this).apply {
            text = "📷"
            textSize = 22f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setPadding(dp(14), dp(10), dp(14), dp(10))
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#DD1565C0"))
                setStroke(dp(2), Color.WHITE)
            }
            elevation = dp(8).toFloat()
            visibility = View.GONE
        }

        val lp = FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.WRAP_CONTENT,
            FrameLayout.LayoutParams.WRAP_CONTENT,
            Gravity.TOP or Gravity.LEFT
        ).apply {
            leftMargin = dp(16)
            topMargin = dp(180)
        }

        var dx = 0f
        var dy = 0f
        var ox = 0
        var oy = 0
        var moved = false

        btn.setOnTouchListener { v, e ->
            val params = v.layoutParams as FrameLayout.LayoutParams
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    dx = e.rawX
                    dy = e.rawY
                    ox = params.leftMargin
                    oy = params.topMargin
                    moved = false
                }
                MotionEvent.ACTION_MOVE -> {
                    val mx = (e.rawX - dx).toInt()
                    val my = (e.rawY - dy).toInt()
                    if (abs(mx) > 10 || abs(my) > 10) moved = true
                    if (moved) {
                        val maxX = (rootFrame.width - v.width).coerceAtLeast(0)
                        val maxY = (rootFrame.height - v.height).coerceAtLeast(0)
                        params.leftMargin = (ox + mx).coerceIn(0, maxX)
                        params.topMargin = (oy + my).coerceIn(0, maxY)
                        v.layoutParams = params
                    }
                }
                MotionEvent.ACTION_UP -> {
                    if (!moved) captureInAppScreenshot()
                }
            }
            true
        }

        inAppShotBtn = btn
        rootFrame.addView(btn, lp)
    }

    private fun toggleFloatingShot() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED
        ) {
            storagePermissionLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        }
        val service = MacroService.instance
        if (service != null) {
            wireServiceCallbacks(service)
            inAppShotBtn?.visibility = View.GONE
            service.toggleShot()
            return
        }
        val btn = inAppShotBtn ?: return
        val show = btn.visibility != View.VISIBLE
        btn.visibility = if (show) View.VISIBLE else View.GONE
        if (show) {
            btn.bringToFront()
            Toast.makeText(this, "تم إظهار زر التقاط الشاشة العائم — اسحبه لأي مكان واضغط لالتقاط وحفظ الصورة", Toast.LENGTH_SHORT).show()
        }
    }

    private fun captureInAppScreenshot() {
        val btn = inAppShotBtn
        if (rootFrame.width <= 0 || rootFrame.height <= 0) {
            Toast.makeText(this, "تعذّر التقاط الشاشة الآن", Toast.LENGTH_SHORT).show()
            return
        }

        btn?.visibility = View.INVISIBLE
        mainHandler.postDelayed({
            captureWindowBitmap { bmp ->
                btn?.visibility = View.VISIBLE
                if (bmp != null) {
                    handleCapturedBitmap(bmp)
                } else {
                    Toast.makeText(this, "تعذّر التقاط الشاشة الآن", Toast.LENGTH_SHORT).show()
                }
            }
        }, 120)
    }

    private fun captureWindowBitmap(onResult: (Bitmap?) -> Unit) {
        val w = rootFrame.width
        val h = rootFrame.height
        if (w <= 0 || h <= 0) {
            onResult(null)
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            try {
                PixelCopy.request(window, bmp, PixelCopy.OnPixelCopyFinishedListener { result ->
                    if (result == PixelCopy.SUCCESS) {
                        onResult(bmp)
                    } else {
                        bmp.recycle()
                        onResult(captureCanvasBitmap())
                    }
                }, mainHandler)
            } catch (_: Exception) {
                bmp.recycle()
                onResult(captureCanvasBitmap())
            }
        } else {
            onResult(captureCanvasBitmap())
        }
    }

    private fun captureCanvasBitmap(): Bitmap? {
        val w = rootFrame.width
        val h = rootFrame.height
        if (w <= 0 || h <= 0) return null
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        rootFrame.draw(canvas)
        return bmp
    }

    private fun handleCapturedBitmap(bmp: Bitmap) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED
        ) {
            pendingLegacySave?.recycle()
            pendingLegacySave = bmp
            pendingLegacyCallback = null
            storagePermissionLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
            return
        }
        saveBitmapToGallery(bmp)
    }

    private fun saveBitmapToGallery(bmp: Bitmap, onDone: (() -> Unit)? = null) {
        ioExecutor.execute {
            val savedName = ScreenshotSaver.save(this, bmp)
            bmp.recycle()
            mainHandler.post {
                if (savedName != null) {
                    val nextUrl = advanceLinkQueueAfterShot()
                    if (nextUrl != null) {
                        Toast.makeText(
                            this,
                            "تم حفظ اللقطة والانتقال للرابط ${linkQueueIndex + 1} من ${linkQueue.size} ⏭️",
                            Toast.LENGTH_SHORT
                        ).show()
                    } else {
                        Toast.makeText(this, "تم التقاط وحفظ الصورة في المعرض: $savedName ✅", Toast.LENGTH_LONG).show()
                    }
                } else {
                    Toast.makeText(this, "تعذّر حفظ الصورة في المعرض", Toast.LENGTH_SHORT).show()
                }
                onDone?.invoke()
            }
        }
    }

    private fun parseAndSaveLinks(): List<String> {
        val raw = if (::linksInput.isInitialized) linksInput.text.toString() else ""
        getSharedPreferences("ytmacro_prefs", MODE_PRIVATE)
            .edit()
            .putString("video_links", raw)
            .apply()

        return raw.lines()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .map { normalizeYoutubeUrl(it) }
    }

    private fun normalizeYoutubeUrl(raw: String): String {
        val trimmed = raw.trim()
        if (Regex("^[a-zA-Z0-9_-]{11}$").matches(trimmed)) {
            return "$YOUTUBE_HOME_URL/watch?v=$trimmed"
        }
        val withScheme = if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
            trimmed
        } else {
            "https://$trimmed"
        }
        return withScheme
            .replace("https://www.youtube.com", YOUTUBE_HOME_URL)
            .replace("http://www.youtube.com", YOUTUBE_HOME_URL)
            .replace("http://m.youtube.com", YOUTUBE_HOME_URL)
    }

    private fun updateQueueBadge() {
        if (!::queueBadge.isInitialized) return
        if (linkQueue.isNotEmpty() && linkQueueIndex in linkQueue.indices) {
            queueBadge.text = "مقطع ${linkQueueIndex + 1}/${linkQueue.size}"
            queueBadge.visibility = View.VISIBLE
        } else {
            queueBadge.visibility = View.GONE
        }
    }

    private fun advanceLinkQueueAfterShot(): String? {
        if (linkQueue.isEmpty()) return null
        val next = linkQueueIndex + 1
        return if (next < linkQueue.size) {
            linkQueueIndex = next
            val nextUrl = linkQueue[next]
            openYoutube(nextUrl)
            nextUrl
        } else {
            null
        }
    }

    private fun wireServiceCallbacks(s: MacroService) {
        s.onOpenUrl = { url ->
            mainHandler.post { openYoutube(url) }
        }
        s.onShotCaptured = {
            val nextUrl = advanceLinkQueueAfterShot()
            if (nextUrl != null) {
                Toast.makeText(
                    this,
                    "الانتقال للرابط ${linkQueueIndex + 1} من ${linkQueue.size} ⏭️",
                    Toast.LENGTH_SHORT
                ).show()
            } else if (linkQueue.isNotEmpty()) {
                Toast.makeText(this, "تم التقاط آخر رابط في القائمة ✅", Toast.LENGTH_SHORT).show()
            }
            nextUrl
        }
        s.onFallbackInAppShot = { onDone ->
            mainHandler.post {
                if (!isActivityResumed || isFinishing || isDestroyed) {
                    onDone(false)
                } else {
                    captureWindowBitmap { bmp ->
                        if (bmp == null) {
                            onDone(false)
                        } else if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q &&
                            ContextCompat.checkSelfPermission(
                                this,
                                Manifest.permission.WRITE_EXTERNAL_STORAGE
                            ) != PackageManager.PERMISSION_GRANTED
                        ) {
                            pendingLegacySave?.recycle()
                            pendingLegacySave = bmp
                            pendingLegacyCallback = onDone
                            storagePermissionLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                        } else {
                            ioExecutor.execute {
                                val savedName = ScreenshotSaver.save(this, bmp)
                                bmp.recycle()
                                mainHandler.post {
                                    if (savedName != null) {
                                        Toast.makeText(
                                            this,
                                            "تم التقاط وحفظ الصورة في المعرض: $savedName ✅",
                                            Toast.LENGTH_LONG
                                        ).show()
                                        onDone(true)
                                    } else {
                                        onDone(false)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        isActivityResumed = true
        youtubeWebView.onResume()
        val s = MacroService.instance
        if (s != null) {
            wireServiceCallbacks(s)
            inAppShotBtn?.visibility = View.GONE
        }
        refresh()
    }

    override fun onPause() {
        isActivityResumed = false
        youtubeWebView.onPause()
        super.onPause()
    }

    override fun onDestroy() {
        pendingLegacySave?.recycle()
        pendingLegacySave = null
        pendingLegacyCallback = null
        youtubeWebView.destroy()
        super.onDestroy()
    }

    private fun selectedName(): String? {
        val n = spinner.selectedItem as? String
        if (n == null) Toast.makeText(this, "لا يوجد تسجيل محفوظ", Toast.LENGTH_SHORT).show()
        return n
    }

    private fun refresh() {
        val on = MacroService.instance != null
        val names = MacroStore.names(this)
        status.text = (if (on) "الخدمة: مفعّلة ✅" else "الخدمة: غير مفعّلة ❌") +
            "\nعدد التسجيلات: ${names.size}"
        val labels = names.map { it }
        val ad = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, labels)
        spinner.adapter = ad
    }

    /** فتح يوتيوب داخل التطبيق نفسه (WebView) دون التحويل لتطبيق يوتيوب الخارجي. */
    private fun openYoutube(targetUrl: String? = null) {
        if (targetUrl == null) {
            val links = parseAndSaveLinks()
            if (links.isNotEmpty()) {
                linkQueue = links
                linkQueueIndex = 0
                updateQueueBadge()
                controlsScroll.visibility = View.GONE
                youtubeContainer.visibility = View.VISIBLE
                youtubeLoaded = true
                youtubeWebView.loadUrl(links[0])
                return
            }
        }
        controlsScroll.visibility = View.GONE
        youtubeContainer.visibility = View.VISIBLE
        updateQueueBadge()
        if (!targetUrl.isNullOrBlank()) {
            youtubeLoaded = true
            youtubeWebView.loadUrl(targetUrl)
        } else if (!youtubeLoaded) {
            youtubeLoaded = true
            youtubeWebView.loadUrl(YOUTUBE_HOME_URL)
        }
    }

    private fun needService(): MacroService? {
        val s = MacroService.instance
        if (s == null) {
            Toast.makeText(this, "فعّل خدمة YT Macro من إمكانية الوصول أولاً", Toast.LENGTH_LONG).show()
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }
        return s
    }

    private fun startRecording() {
        val s = needService() ?: return
        var name = nameInput.text.toString().trim()
        if (name.isEmpty()) name = "تسجيل ${MacroStore.names(this).size + 1}"

        linkQueue = parseAndSaveLinks()
        linkQueueIndex = 0
        wireServiceCallbacks(s)

        if (!s.shotShown) {
            inAppShotBtn?.visibility = View.GONE
            s.toggleShot()
        }

        s.startRecord(name)
        if (linkQueue.isNotEmpty()) {
            val firstUrl = linkQueue[0]
            s.recordOpenUrl(firstUrl)
            openYoutube(firstUrl)
            Toast.makeText(
                this,
                "بدأ التسجيل على الرابط 1 من ${linkQueue.size} — اضغط 📷 بعد الانتهاء للانتقال للتالي",
                Toast.LENGTH_LONG
            ).show()
        } else {
            openYoutube(YOUTUBE_HOME_URL)
        }
    }

    private fun play() {
        val s = needService() ?: return
        val name = selectedName() ?: return
        val n = repeatInput.text.toString().toIntOrNull() ?: 1
        wireServiceCallbacks(s)
        val strokes = MacroStore.load(this, name)
        val firstOpenUrl = strokes.firstOrNull { it.type == "open_url" && it.url.isNotBlank() }?.url
        val delayMs = if (youtubeLoaded && firstOpenUrl == null) 800L else 1800L
        openYoutube(firstOpenUrl ?: YOUTUBE_HOME_URL)
        Handler(Looper.getMainLooper()).postDelayed({ s.startPlay(name, n) }, delayMs)
    }
}
