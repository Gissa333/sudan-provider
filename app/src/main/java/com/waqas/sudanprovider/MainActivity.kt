package com.waqas.sudanprovider

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.net.Uri
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Typeface
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.InputType
import android.util.Base64
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import com.waqas.sudanprovider.data.AgreementType
import com.waqas.sudanprovider.data.Catalog
import com.waqas.sudanprovider.data.GeoPoint
import com.waqas.sudanprovider.data.LocalStore
import com.waqas.sudanprovider.data.MemberLogic
import com.waqas.sudanprovider.data.MemberStatus
import com.waqas.sudanprovider.data.NotificationPermissionLogic
import com.waqas.sudanprovider.data.Order
import com.waqas.sudanprovider.data.OrderEvent
import com.waqas.sudanprovider.data.OrderEventKind
import com.waqas.sudanprovider.data.OrderEventLogic
import com.waqas.sudanprovider.data.OrderLogic
import com.waqas.sudanprovider.data.OrderStatus
import com.waqas.sudanprovider.data.OrderSection
import com.waqas.sudanprovider.data.Pricing
import com.waqas.sudanprovider.data.ProtocolActionSpec
import com.waqas.sudanprovider.data.ProtocolLogic
import com.waqas.sudanprovider.data.ProtocolStage
import com.waqas.sudanprovider.data.ProviderProtocolAction
import com.waqas.sudanprovider.data.Profile
import com.waqas.sudanprovider.data.Provider
import com.waqas.sudanprovider.data.ProviderProduct
import com.waqas.sudanprovider.data.ProviderType
import com.waqas.sudanprovider.data.ServerSettings
import com.waqas.sudanprovider.net.FirebaseClient
import com.waqas.sudanprovider.net.FirestoreJson
import com.waqas.sudanprovider.net.FirebaseException
import com.waqas.sudanprovider.ui.Design
import com.waqas.sudanprovider.ui.DrawnMapView
import com.waqas.sudanprovider.ui.IconDrawable
import com.waqas.sudanprovider.ui.IconType
import com.waqas.sudanprovider.ui.MapMarker
import com.waqas.sudanprovider.ui.MapMarkerKind
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

// © 2026 وقاص عباس جاويش التوم — جميع الحقوق محفوظة.
// المالك: وقاص عباس جاويش التوم — wjaweesh@gmail.com — +966545237041

/**
 * «خدماتنا — مقدم الخدمة»: تطبيق المطعم والبقالة والصيدلية وترحيل
 * المدارس وغيرها في منظومة خدماتنا الثلاثية. يسجل المقدم خدمته
 * وأصنافه وأسعاره ورسوم توصيله وموقعه فتظهر للعميل بالتفاصيل
 * نفسها، ويستقبل الطلبات الواردة فيقبلها ويحضّرها ويعلن جاهزيتها
 * لاستلام المندوب. الخادم خاص ومدمج داخليًا على الخادم نفسه
 * الذي يعمل عليه تطبيقا العميل والتوصيل، ولا يظهر ولا يُعدَّل
 * من الواجهة.
 */
class MainActivity : Activity() {

    private enum class Tab { ORDERS, PRODUCTS, SERVICE, ACCOUNT }

    private lateinit var local: LocalStore
    private lateinit var profile: Profile
    private lateinit var settings: ServerSettings

    /** بيانات خدمتي من الخادم؛ null قبل تسجيلها أو قبل الدخول. */
    private var myProvider: Provider? = null
    private var myProducts: List<ProviderProduct> = emptyList()
    private var incomingOrders: MutableList<Order> = mutableListOf()
    private var dataLoadAttempted: Boolean = false
    /** مرشح شاشة الطلبات داخل القسم: 0 الكل، 1 تحتاج إجراءي، 2 قيد التنفيذ، 3 منتهية. */
    private var ordersFilter: Int = 0
    /**
     * قسم الطلبات المعروض (مطاعم/بقالة/صيدلية/ترحيل مدارس)؛
     * null قبل اختيار المقدم، فيُفتح قسم نوع خدمته هو أولًا.
     */
    private var ordersSection: OrderSection? = null
    private var screenKind: String = "orders"
    /** الواجهة في المقدمة الآن؛ التحديث التلقائي يعمل عندها فقط. */
    private var activityResumed: Boolean = false
    private var activityDestroyed: Boolean = false
    /**
     * عدد تحميلات الطلبات الجارية أو المنتظرة في المنفّذ (تلقائي أو
     * يدوي أو تحميل شامل)؛ التحديث التلقائي لا يبدأ تحميلًا ثانيًا
     * ما دام العدد فوق الصفر، فلا تتكدس التحميلات عند بطء الشبكة.
     */
    private var ordersLoadInFlightCount: Int = 0
    private var pendingLocationFill: ((GeoPoint?) -> Unit)? = null
    private var locationListener: LocationListener? = null
    private var locationTimeoutRunnable: Runnable? = null

    private lateinit var content: FrameLayout
    /** تنبيه ثابت أسفل الشاشة عند تعطيل إشعارات الطلبات. */
    private lateinit var notificationBanner: LinearLayout
    private var notificationBannerShown: Boolean? = null
    /**
     * خط أساس كشف الأحداث: أول تحميل ناجح من الخادم بعد الدخول
     * لا يُشعِر بشيء، وما بعده يُقارن بالمعروض فعلًا. بصمات
     * الأحداث المشعَر بها تمنع التكرار داخل الجلسة.
     */
    private var ordersBaselineEstablished: Boolean = false
    private var ordersBaselineUid: String = ""
    private val seenOrderEventFingerprints = mutableSetOf<String>()
    private var eventDialog: AlertDialog? = null
    private var permissionDialog: AlertDialog? = null
    private var tonePlayer: MediaPlayer? = null
    private val navItems = mutableMapOf<Tab, LinearLayout>()
    private var currentTab: Tab = Tab.ORDERS
    private val stack = mutableListOf<() -> View>()
    private var memberStatus: MemberStatus = MemberStatus.UNKNOWN
    private var memberDeleted: Boolean = false
    private val executor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())

    /**
     * نبضة التحديث التلقائي للطلبات الواردة. مرجع واحد ثابت حتى
     * تُزال callbacks الخاصة به بعينها عند الإيقاف، فلا يبقى
     * Handler محتفظًا بالشاشة بعد مغادرتها أو تدميرها.
     */
    private val ordersAutoRefreshRunnable = Runnable { onOrdersAutoRefreshTick() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        local = LocalStore(this)
        profile = local.loadProfile()
        settings = local.loadSettings()
        memberStatus = settings.memberStatus
        incomingOrders = local.loadOrders()

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setBackgroundColor(Design.BG)
        }
        content = FrameLayout(this)
        root.addView(
            content,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
            )
        )
        notificationBanner = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            visibility = View.GONE
        }
        root.addView(notificationBanner)
        root.addView(bottomNav())
        setContentView(root)
        createOrderNotificationChannel()
        updateNotificationBanner()
        if (settings.isSignedIn) {
            replaceRoot(Tab.ORDERS) { ordersScreen() }
            checkMemberStatus()
            loadAll()
        } else {
            replaceRoot(Tab.ACCOUNT) { accountScreen() }
        }
        handleNotificationIntent(intent)
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleNotificationIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        activityResumed = true
        createOrderNotificationChannel()
        updateNotificationBanner()
        maybeRequestNotificationPermissionOnFirstEntry()
        // إبقاء الطلبات حية أثناء الواجهة: جلب فوري عند العودة
        // (يتخطاه الحارس إن كان تحميل جاريًا) ثم نبضة كل 3 ثوانٍ.
        startOrdersAutoRefresh(immediate = true)
    }

    override fun onPause() {
        super.onPause()
        activityResumed = false
        stopOrdersAutoRefresh()
        stopLocationUpdates()
    }

    override fun onDestroy() {
        activityDestroyed = true
        activityResumed = false
        stopOrdersAutoRefresh()
        stopLocationUpdates()
        eventDialog?.dismiss()
        eventDialog = null
        permissionDialog?.dismiss()
        permissionDialog = null
        releaseNotificationTone()
        executor.shutdownNow()
        super.onDestroy()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (stack.size > 1) {
            stack.removeAt(stack.lastIndex)
            render()
        } else if (currentTab != Tab.ORDERS) {
            replaceRoot(Tab.ORDERS) { ordersScreen() }
        } else {
            super.onBackPressed()
        }
    }

    // ---------- التنقل ----------

    private fun replaceRoot(tab: Tab, builder: () -> View) {
        currentTab = tab
        stack.clear()
        stack.add(builder)
        render()
    }

    private fun go(builder: () -> View) {
        stack.add(builder)
        render()
    }

    private fun refresh() = render()

    private fun findScrollView(view: View): ScrollView? {
        if (view is ScrollView) return view
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                findScrollView(view.getChildAt(i))?.let { return it }
            }
        }
        return null
    }

    /**
     * إعادة رسم عند تغيّر فعلي من التحديث الحي مع حفظ موضع
     * التمرير، فلا تقفز الشاشة إلى الأعلى كل نبضة.
     */
    private fun refreshPreservingScroll() {
        val scrollY = findScrollView(content)?.scrollY ?: 0
        render()
        if (scrollY > 0) {
            content.post { findScrollView(content)?.scrollTo(0, scrollY) }
        }
    }

    private fun render() {
        // التحديث التلقائي مرتبط بدورة حياة الواجهة لا بإعادة الرسم،
        // فلا توقفه إعادة بناء الشاشات.
        if (memberDeleted || MemberLogic.isFrozen(memberStatus)) {
            content.removeAllViews()
            content.addView(
                frozenScreen(),
                FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
            )
            updateNavHighlight()
            return
        }
        val builder = stack.lastOrNull() ?: return
        content.removeAllViews()
        content.addView(
            builder(),
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )
        updateNavHighlight()
    }

    private fun bottomNav(): View {
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setBackgroundColor(Design.GREEN_DEEP)
            setPadding(dp(8), dp(6), dp(8), dp(8))
        }
        val tabs = listOf(
            Tab.ORDERS to (IconType.RECEIPT to "الطلبات"),
            Tab.PRODUCTS to (IconType.BASKET to "أصنافي"),
            Tab.SERVICE to (IconType.HOME to "خدمتي"),
            Tab.ACCOUNT to (IconType.USER to "حسابي")
        )
        tabs.forEach { (tab, iconAndLabel) ->
            val (icon, label) = iconAndLabel
            val item = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(dp(4), dp(6), dp(4), dp(4))
                tag = label
            }
            val image = ImageView(this).apply {
                setImageDrawable(IconDrawable(icon, Color.WHITE, Design.GOLD))
                layoutParams = LinearLayout.LayoutParams(dp(26), dp(26))
            }
            val text = tv(label, 12f, Color.WHITE, bold = true).apply {
                gravity = Gravity.CENTER
            }
            item.addView(image)
            item.addView(text)
            Design.pressable(item)
            item.setOnClickListener {
                when (tab) {
                    Tab.ORDERS -> replaceRoot(Tab.ORDERS) { ordersScreen() }
                    Tab.PRODUCTS -> replaceRoot(Tab.PRODUCTS) { productsScreen() }
                    Tab.SERVICE -> replaceRoot(Tab.SERVICE) { serviceScreen() }
                    Tab.ACCOUNT -> replaceRoot(Tab.ACCOUNT) { accountScreen() }
                }
            }
            navItems[tab] = item
            bar.addView(
                item,
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            )
        }
        return bar
    }

    private fun updateNavHighlight() {
        navItems.forEach { (tab, item) ->
            val selected = tab == currentTab
            item.background = if (selected) {
                Design.pill(this, Design.withAlpha(Design.GOLD, 46))
            } else {
                null
            }
            item.alpha = if (selected) 1f else 0.72f
        }
    }

    // ---------- مساعدات بناء الواجهة ----------

    private fun dp(value: Int): Int = Design.dp(this, value)

    private fun tv(
        text: String,
        sizeSp: Float = 15f,
        color: Int = Design.INK,
        bold: Boolean = false
    ): TextView = TextView(this).apply {
        this.text = text
        textSize = sizeSp
        setTextColor(color)
        if (bold) setTypeface(typeface, Typeface.BOLD)
        layoutDirection = View.LAYOUT_DIRECTION_RTL
    }

    private fun btn(
        text: String,
        style: Design.BtnStyle = Design.BtnStyle.PRIMARY,
        onClick: () -> Unit
    ): Button = Button(this).apply {
        this.text = text
        textSize = 15f
        isAllCaps = false
        setTypeface(typeface, Typeface.BOLD)
        setTextColor(style.textColor)
        background = Design.glowButton(this@MainActivity, style)
        setPadding(dp(18), dp(12), dp(18), dp(12))
        Design.pressable(this)
        setOnClickListener { onClick() }
    }

    private fun iconBadge(
        type: IconType,
        bg: Int,
        fg: Int,
        sizeDp: Int = 54,
        accent: Int = Design.GOLD
    ): FrameLayout {
        val frame = FrameLayout(this).apply {
            background = Design.circle(bg)
            layoutParams = LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp))
        }
        val image = ImageView(this).apply {
            setImageDrawable(IconDrawable(type, fg, accent))
            val pad = dp(sizeDp / 4)
            setPadding(pad, pad, pad, pad)
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }
        frame.addView(image)
        return frame
    }

    private fun cardBox(fill: Int = Design.CARD): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        layoutDirection = View.LAYOUT_DIRECTION_RTL
        background = Design.card(this@MainActivity, 20, fill)
        setPadding(dp(16), dp(14), dp(16), dp(14))
        elevation = dp(2).toFloat()
    }

    private fun sectionTitle(text: String, actionLabel: String? = null, action: (() -> Unit)? = null): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(4), dp(14), dp(4), dp(8))
        }
        row.addView(
            tv(text, 18f, Design.GREEN_DEEP, bold = true),
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        if (actionLabel != null && action != null) {
            val link = tv(actionLabel, 13f, Design.GREEN, bold = true).apply {
                setPadding(dp(8), dp(6), dp(8), dp(6))
                Design.pressable(this)
                setOnClickListener { action() }
            }
            row.addView(link)
        }
        return row
    }

    private fun input(
        hint: String,
        initial: String = "",
        inputType: Int = InputType.TYPE_CLASS_TEXT,
        singleLine: Boolean = true
    ): EditText = EditText(this).apply {
        this.hint = hint
        setText(initial)
        textSize = 15f
        setTextColor(Design.INK)
        setHintTextColor(Design.MUTED)
        background = Design.inputBackground(this@MainActivity)
        setPadding(dp(14), dp(12), dp(14), dp(12))
        this.inputType = inputType
        isSingleLine = singleLine
        if (!singleLine) minLines = 2
        layoutDirection = View.LAYOUT_DIRECTION_RTL
        textAlignment = View.TEXT_ALIGNMENT_VIEW_START
    }

    private fun spinner(options: List<String>, selectedIndex: Int = 0): Spinner {
        val adapter = ArrayAdapter(this, android.R.layout.simple_spinner_item, options)
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        return Spinner(this).apply {
            this.adapter = adapter
            setSelection(selectedIndex.coerceIn(0, options.lastIndex.coerceAtLeast(0)))
            background = Design.inputBackground(this@MainActivity)
            setPadding(dp(10), dp(8), dp(10), dp(8))
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }
    }

    /** مجموعة شرائح اختيار واحدة؛ تحدّث مظهرها والسعر دون إعادة بناء الشاشة. */
    private fun chipGroup(
        options: List<String>,
        initial: Int,
        onSelect: (Int) -> Unit
    ): LinearLayout {
        var selected = initial
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }
        val chips = mutableListOf<TextView>()
        fun paint() {
            chips.forEachIndexed { index, chip ->
                val isSelected = index == selected
                chip.background = Design.pill(
                    this@MainActivity,
                    if (isSelected) Design.GREEN else Design.CARD,
                    if (isSelected) Design.GOLD else Design.LINE
                )
                chip.setTextColor(if (isSelected) Color.WHITE else Design.INK)
            }
        }
        options.forEachIndexed { index, label ->
            val chip = tv(label, 14f, Design.INK, bold = true).apply {
                gravity = Gravity.CENTER
                setPadding(dp(10), dp(10), dp(10), dp(10))
                Design.pressable(this)
                setOnClickListener {
                    selected = index
                    paint()
                    onSelect(index)
                }
            }
            chips.add(chip)
            val params = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            params.marginStart = if (index == 0) 0 else dp(8)
            row.addView(chip, params)
        }
        paint()
        return row
    }

    private fun scrollPage(contentLayout: LinearLayout): ScrollView = ScrollView(this).apply {
        isFillViewport = true
        addView(
            contentLayout,
            ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        )
    }

    private fun pageColumn(paddingDp: Int = 16): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        layoutDirection = View.LAYOUT_DIRECTION_RTL
        setPadding(dp(paddingDp), dp(12), dp(paddingDp), dp(24))
    }

    private fun spacer(heightDp: Int): View = View(this).apply {
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(heightDp)
        )
    }

    private fun fullWidth(view: View, topMarginDp: Int = 0): LinearLayout.LayoutParams =
        LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(topMarginDp) }

    private fun toast(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_LONG).show()
    }

    private fun confirm(title: String, message: String, onYes: () -> Unit) {
        AlertDialog.Builder(this)
            .setTitle(title)
            .setMessage(message)
            .setPositiveButton("نعم") { _, _ -> onYes() }
            .setNegativeButton("تراجع", null)
            .show()
    }

    private fun formatDate(millis: Long): String =
        SimpleDateFormat("yyyy/MM/dd — HH:mm", Locale.US).format(Date(millis))

    /**
     * يفك صورة إثبات Base64 JPEG بأمان: البيانات الفارغة أو التالفة
     * أو ذات الأبعاد غير الصالحة تعيد null بدل الانهيار، وتُصغَّر
     * الصورة عند الفك حتى لا تستهلك ذاكرة كبيرة. android.util.Base64
     * وBitmapFactory متاحتان من أول أندرويد، فتعملان على minSdk 24
     * (بعكس java.util.Base64 التي تحتاج API 26).
     */
    private fun decodeProofPhoto(base64: String): Bitmap? {
        val raw = base64.trim()
        // قبول بادئة data URI إن وُجدت، والنص الخام كما هو غير ذلك.
        val cleaned = raw.substringAfter("base64,", raw)
        // مستند Firestore حدّه 1MiB، فما تجاوز ضعف ذلك تالف لا صورة.
        if (cleaned.isBlank() || cleaned.length > 2_000_000) return null
        return try {
            val bytes = Base64.decode(cleaned, Base64.DEFAULT)
            if (bytes.isEmpty()) return null
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            var sampleSize = 1
            while (maxOf(bounds.outWidth, bounds.outHeight) / sampleSize > 1024) {
                sampleSize *= 2
            }
            val options = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
        } catch (e: IllegalArgumentException) {
            null
        } catch (e: OutOfMemoryError) {
            null
        } catch (e: Exception) {
            null
        }
    }

    /**
     * كتلة صورة إثبات واحدة بعنوانها ووقت التقاطها، أو null إن لم
     * تصل الصورة ولا وقتها بعد. الصورة التالفة تظهر تنبيهًا نصيًا
     * بدل كسر الشاشة، والوقت وحده يُعرض إن غابت الصورة.
     */
    private fun proofPhotoBlock(title: String, base64: String, atMillis: Long): View? {
        if (base64.isBlank() && atMillis <= 0L) return null
        val block = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setPadding(0, dp(6), 0, dp(6))
        }
        block.addView(tv(title, 15f, Design.INK, bold = true))
        if (atMillis > 0L) {
            block.addView(tv("وقت الالتقاط: ${formatDate(atMillis)}", 12f, Design.MUTED))
        }
        val bitmap = if (base64.isBlank()) null else decodeProofPhoto(base64)
        if (bitmap != null) {
            val image = ImageView(this).apply {
                setImageBitmap(bitmap)
                scaleType = ImageView.ScaleType.FIT_CENTER
                adjustViewBounds = true
                background = Design.card(this@MainActivity, 16, Design.SAND)
                // clipToOutline متاحة من API 21، فتعمل على minSdk 24.
                clipToOutline = true
                contentDescription = title
            }
            block.addView(
                image,
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(240)
                ).apply { topMargin = dp(8) }
            )
        } else if (base64.isNotBlank()) {
            block.addView(tv("تعذّرت قراءة الصورة المرفقة.", 13f, Design.RED))
        }
        return block
    }

    /** ينفّذ عمل شبكة في خيط خلفي؛ يعيد رسالة خطأ عربية أو null عند النجاح. */
    private fun runAsync(work: () -> String?, done: (String?) -> Unit) {
        executor.execute {
            val error = try {
                work()
            } catch (e: FirebaseException) {
                e.message ?: "حدث خطأ، حاول مجددًا."
            } catch (e: Exception) {
                "حدث خطأ غير متوقع، حاول مجددًا."
            }
            mainHandler.post { done(error) }
        }
    }

    private fun fieldLabel(text: String): View =
        tv(text, 13f, Design.MUTED, bold = true).apply {
            setPadding(dp(2), dp(10), dp(2), dp(4))
        }

    private fun tabHeader(title: String, subtitle: String = ""): View {
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            background = Design.headerBackground(this@MainActivity)
            setPadding(dp(18), dp(20), dp(18), dp(22))
        }
        header.addView(tv(title, 24f, Color.WHITE, bold = true))
        if (subtitle.isNotBlank()) {
            header.addView(tv(subtitle, 13f, Design.GOLD))
        }
        return header
    }

    /** بطاقة دعوة لتسجيل الدخول في التبويبات التي تتطلبه. */
    private fun signInPrompt(message: String): View {
        val card = cardBox()
        card.addView(iconBadge(IconType.USER, Design.GREEN_SOFT, Design.GREEN, 64).apply {
            layoutParams = LinearLayout.LayoutParams(dp(64), dp(64)).apply {
                gravity = Gravity.CENTER_HORIZONTAL
            }
        })
        card.addView(spacer(10))
        card.addView(tv(message, 15f, Design.MUTED).apply { gravity = Gravity.CENTER })
        val button = btn("تسجيل الدخول كمقدم خدمة") {
            replaceRoot(Tab.ACCOUNT) { accountScreen() }
        }
        card.addView(button, fullWidth(button, topMarginDp = 14))
        return card
    }

    /** يحوّل الأرقام العربية المشرقية إلى لاتينية ويزيل الفواصل. */
    private fun normalizeDigits(text: String): String =
        text.map { ch ->
            when (ch) {
                in '٠'..'٩' -> ('0' + (ch - '٠'))
                in '۰'..'۹' -> ('0' + (ch - '۰'))
                else -> ch
            }
        }.joinToString("")

    private fun parseMoney(text: String): Long? =
        normalizeDigits(text).replace(",", "").replace("،", "")
            .replace(" ", "").trim().toLongOrNull()

    private fun parseCoordinate(text: String): Double? =
        normalizeDigits(text).replace("،", ".").trim().toDoubleOrNull()

    // ---------- تحميل بياناتي من الخادم ----------

    /** يقرأ خدمتي وأصنافي وطلباتي الواردة بعد تسجيل الدخول. */
    private fun loadAll(force: Boolean = false, afterLoad: (() -> Unit)? = null) {
        if (!settings.isSignedIn) return
        if (dataLoadAttempted && !force) {
            afterLoad?.invoke()
            return
        }
        // لا تحميلات متزامنة ولا متراكمة: إن كان جلب طلبات جاريًا
        // (نبضة حية أو تحميل شامل) فهو سيحدّث البيانات نفسها.
        if (ordersLoadInFlightCount > 0) {
            afterLoad?.invoke()
            return
        }
        dataLoadAttempted = true
        ordersLoadInFlightCount++
        val uid = settings.uid
        var freshProvider: Provider? = null
        var freshProducts: List<ProviderProduct> = emptyList()
        var freshOrders: List<Order>? = null
        runAsync({
            val client = FirebaseClient(settings)
            freshProvider = client.fetchMyProvider()
            freshProducts = client.fetchMyProducts()
            freshOrders = client.fetchIncomingOrders()
            local.saveSettings(settings)
            null
        }) { error ->
            ordersLoadInFlightCount--
            var events: List<OrderEvent> = emptyList()
            if (error == null && settings.isSignedIn && settings.uid == uid) {
                myProvider = freshProvider
                myProducts = freshProducts
                freshOrders?.let { events = applyFreshOrders(it, uid).second }
                if (!activityDestroyed &&
                    screenKind in listOf("orders", "products", "service", "orderDetail")
                ) {
                    refreshPreservingScroll()
                }
                // أحداث ما بعد خط الأساس فقط؛ أول تحميل صامت.
                presentOrderEvents(events)
            }
            afterLoad?.invoke()
            // بعد أي تحميل شامل (بدء، دخول، يدوي) النبضة التالية
            // بعد 3 ثوانٍ؛ وإن لم نكن في الواجهة أو مسجلين لا تبدأ.
            startOrdersAutoRefresh(immediate = false)
        }
    }

    /**
     * يطبّق قائمة طلبات طازجة من الخادم: يكشف أحداثها المهمة
     * مقارنة بالمعروض فعلًا، ويحفظها، ويعيد (هل تغيّرت البيانات
     * فعليًا، الأحداث الواجب إشعارها). أول تطبيق ناجح بعد
     * الدخول خط أساس صامت بلا إشعارات. عند
     * [establishBaseline]=false (تحديث طلب واحد) لا يُنشأ خط
     * أساس من قائمة جزئية، ولا أحداث قبل قيام خط الأساس الكامل.
     */
    private fun applyFreshOrders(
        fresh: List<Order>,
        uid: String,
        establishBaseline: Boolean = true
    ): Pair<Boolean, List<OrderEvent>> {
        val baselineReady = ordersBaselineEstablished && ordersBaselineUid == uid
        val events = if (baselineReady) {
            OrderEventLogic.detect(
                previous = incomingOrders,
                current = fresh,
                isFirstLoad = false,
                seenFingerprints = seenOrderEventFingerprints
            )
        } else {
            emptyList()
        }
        val changed = OrderLogic.ordersFingerprint(incomingOrders) !=
            OrderLogic.ordersFingerprint(fresh)
        incomingOrders = fresh.toMutableList()
        local.saveOrders(incomingOrders)
        if (establishBaseline) {
            ordersBaselineEstablished = true
            ordersBaselineUid = uid
        }
        if (events.isNotEmpty()) {
            if (seenOrderEventFingerprints.size > 1_000) {
                seenOrderEventFingerprints.clear()
            }
            seenOrderEventFingerprints.addAll(events.map { it.fingerprint })
        }
        return changed to events
    }

    /** يصفّر خط أساس الأحداث وبصماتها عند الدخول أو الخروج. */
    private fun resetOrderEventBaseline() {
        ordersBaselineEstablished = false
        ordersBaselineUid = ""
        seenOrderEventFingerprints.clear()
    }

    // ---------- موقع خدمتي ----------

    private fun backHeader(title: String, subtitle: String = ""): View {
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            gravity = Gravity.CENTER_VERTICAL
            background = Design.headerBackground(this@MainActivity)
            setPadding(dp(14), dp(16), dp(18), dp(20))
        }
        val back = tv("›", 30f, Color.WHITE, bold = true).apply {
            gravity = Gravity.CENTER
            background = Design.circle(Design.withAlpha(Color.WHITE, 40))
            layoutParams = LinearLayout.LayoutParams(dp(44), dp(44))
            Design.pressable(this)
            setOnClickListener { onBackPressed() }
        }
        header.addView(back)
        val texts = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setPadding(dp(12), 0, 0, 0)
        }
        texts.addView(tv(title, 20f, Color.WHITE, bold = true))
        if (subtitle.isNotBlank()) {
            texts.addView(tv(subtitle, 13f, Design.GOLD))
        }
        header.addView(
            texts,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        return header
    }
    private fun requestDeviceLocation(fill: (GeoPoint?) -> Unit) {
        val granted = checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED ||
            checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
        if (granted) {
            fillDeviceLocation(fill)
        } else {
            pendingLocationFill = fill
            requestPermissions(
                arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION
                ),
                LOCATION_REQUEST_CODE
            )
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == NOTIFICATION_REQUEST_CODE) {
            updateNotificationBanner()
            if (notificationPermissionGranted()) {
                toast("تم تفعيل إشعارات الطلبات بصوت عالٍ.")
            } else {
                toast("بدون إذن الإشعارات قد يفوتك طلب جديد؛ فعّله من الإعدادات.")
            }
            return
        }
        if (requestCode != LOCATION_REQUEST_CODE) return
        val fill = pendingLocationFill
        pendingLocationFill = null
        val granted = grantResults.any { it == PackageManager.PERMISSION_GRANTED }
        if (granted && fill != null) {
            fillDeviceLocation(fill)
        } else {
            toast("بدون إذن الموقع يمكنك كتابة إحداثيات خدمتك يدويًا.")
            fill?.invoke(null)
        }
    }

    private fun fillDeviceLocation(fill: (GeoPoint?) -> Unit) {
        val manager = getSystemService(Context.LOCATION_SERVICE) as? LocationManager
        if (manager == null) {
            fill(null)
            return
        }
        try {
            val providersToTry = listOf(
                LocationManager.GPS_PROVIDER,
                LocationManager.NETWORK_PROVIDER,
                LocationManager.PASSIVE_PROVIDER
            )
            var best: Location? = null
            for (name in providersToTry) {
                val last = try {
                    manager.getLastKnownLocation(name)
                } catch (e: Exception) {
                    null
                }
                val currentBest = best
                if (last != null && (currentBest == null || last.time > currentBest.time)) {
                    best = last
                }
            }
            val fresh = best?.takeIf {
                System.currentTimeMillis() - it.time < 10 * 60_000L
            }
            if (fresh != null) {
                fill(GeoPoint(fresh.latitude, fresh.longitude))
                return
            }
            // لا موقع حديث محفوظ: ننتظر قراءة واحدة بمهلة قصيرة.
            // أي التقاط سابق لم ينتهِ يُلغى أولًا حتى لا يبقى له
            // مستمع أو مهلة معلقة في Handler.
            stopLocationUpdates()
            toast("جارٍ التقاط موقع خدمتك…")
            var answered = false
            val listener = object : LocationListener {
                override fun onLocationChanged(location: Location) {
                    if (answered) return
                    answered = true
                    stopLocationUpdates()
                    fill(GeoPoint(location.latitude, location.longitude))
                }

                @Deprecated("Deprecated in Java")
                override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit
                override fun onProviderEnabled(provider: String) = Unit
                override fun onProviderDisabled(provider: String) = Unit
            }
            locationListener = listener
            var requested = false
            for (name in providersToTry) {
                try {
                    if (manager.isProviderEnabled(name)) {
                        manager.requestLocationUpdates(name, 0L, 0f, listener, Looper.getMainLooper())
                        requested = true
                    }
                } catch (e: Exception) {
                    // مزود غير متاح؛ نجرب غيره.
                }
            }
            if (!requested) {
                locationListener = null
                fill(best?.let { GeoPoint(it.latitude, it.longitude) })
                return
            }
            val timeout = Runnable {
                locationTimeoutRunnable = null
                if (!answered) {
                    answered = true
                    stopLocationUpdates()
                    fill(best?.let { GeoPoint(it.latitude, it.longitude) })
                }
            }
            locationTimeoutRunnable = timeout
            mainHandler.postDelayed(timeout, 8_000L)
        } catch (e: SecurityException) {
            fill(null)
        } catch (e: Exception) {
            fill(null)
        }
    }

    private fun stopLocationUpdates() {
        // مهلة الالتقاط تُزال مع المستمع دائمًا (إجابة، إيقاف
        // الواجهة، تدميرها) فلا تستدعي fill بعد مغادرة الشاشة.
        locationTimeoutRunnable?.let { mainHandler.removeCallbacks(it) }
        locationTimeoutRunnable = null
        val listener = locationListener ?: return
        locationListener = null
        try {
            val manager = getSystemService(Context.LOCATION_SERVICE) as? LocationManager
            manager?.removeUpdates(listener)
        } catch (e: Exception) {
            // لا شيء يلزم عند التعذر.
        }
    }

    private companion object {
        const val LOCATION_REQUEST_CODE = 42
        const val NOTIFICATION_REQUEST_CODE = 43
        /** نبضة إبقاء الطلبات الواردة وتفاصيل المفتوح حية. */
        const val ORDERS_AUTO_REFRESH_MILLIS = 3_000L
        const val ORDER_CHANNEL_ID = "orders_loud_v1"
        const val EXTRA_OPEN_ORDER_ID = "open_order_id"
    }

    // ---------- الطلبات الواردة ----------

    /**
     * أقسام الطلبات المعروضة: الأربعة الأساسية دائمًا (مطاعم،
     * بقالة، صيدلية، ترحيل مدارس)، و«أخرى» فقط إن وُجدت طلباتها
     * أو كانت خدمة المقدم نفسه أخرى حتى لا يختفي طلب.
     */
    private fun visibleOrderSections(): List<OrderSection> {
        val sections = OrderSection.mainSections.toMutableList()
        if (myProvider?.type == ProviderType.OTHER ||
            incomingOrders.any { ProtocolLogic.sectionOf(it) == OrderSection.OTHER }
        ) {
            sections.add(OrderSection.OTHER)
        }
        return sections
    }

    /**
     * القسم المفتوح الآن: اختيار المقدم، وإلا قسم نوع خدمته هو
     * (يرى غالبًا نوع خدمته أولًا)، وإلا أول قسم فيه طلبات.
     */
    private fun currentOrderSection(): OrderSection {
        val sections = visibleOrderSections()
        ordersSection?.let { if (it in sections) return it }
        myProvider?.type?.serverValue?.let { value ->
            OrderSection.fromServer(value)?.let { if (it in sections) return it }
        }
        return sections.firstOrNull { section ->
            incomingOrders.any { ProtocolLogic.sectionOf(it) == section }
        } ?: OrderSection.RESTAURANT
    }

    private fun ordersScreen(): View {
        screenKind = "orders"
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }
        val actionCount = incomingOrders.count { ProtocolLogic.needsAction(it) }
        page.addView(
            tabHeader(
                "الطلبات الواردة",
                when {
                    !settings.isSignedIn -> "سجّل الدخول كمقدم خدمة لاستقبال طلبات عملائك"
                    myProvider == null -> "سجّل بيانات خدمتك أولًا لتصلك الطلبات"
                    actionCount > 0 -> "عندك $actionCount طلب يحتاج إجراءك الآن"
                    else -> "طلبات عملائك على ${myProvider?.name ?: "خدمتك"}"
                }
            )
        )
        val body = pageColumn()
        if (!settings.isSignedIn) {
            val prompt = signInPrompt("ادخل بحساب مقدم الخدمة لتسجل خدمتك وأصنافك وتستقبل الطلبات.")
            body.addView(prompt, fullWidth(prompt, topMarginDp = 8))
        } else {
            val refreshButton = btn("تحديث الطلبات", Design.BtnStyle.SOFT) {
                loadAll(force = true)
                toast("جارٍ تحديث طلباتك…")
            }
            body.addView(refreshButton, fullWidth(refreshButton, topMarginDp = 4))
            body.addView(spacer(10))
            // تبويبات منفصلة لكل خدمة، كل قسم بطلباته ومراحله
            // وأزراره فقط، مع عدد طلبات القسم في تبويبه.
            val sections = visibleOrderSections()
            val section = currentOrderSection()
            body.addView(
                chipGroup(
                    sections.map { item ->
                        val count = incomingOrders.count {
                            ProtocolLogic.sectionOf(it) == item
                        }
                        if (count > 0) "${item.label} ($count)" else item.label
                    },
                    sections.indexOf(section).coerceAtLeast(0)
                ) { index ->
                    ordersSection = sections[index]
                    refresh()
                }
            )
            body.addView(spacer(8))
            body.addView(
                chipGroup(
                    listOf("الكل", "تحتاج إجراءي", "قيد التنفيذ", "منتهية"),
                    ordersFilter
                ) { index ->
                    ordersFilter = index
                    refresh()
                }
            )
            val sectionOrders = ProtocolLogic.ordersInSection(incomingOrders, section)
            val filtered = sectionOrders.filter { order ->
                when (ordersFilter) {
                    1 -> ProtocolLogic.needsAction(order)
                    2 -> order.status in listOf(
                        OrderStatus.ACCEPTED, OrderStatus.PREPARING,
                        OrderStatus.READY, OrderStatus.PICKED_UP,
                        OrderStatus.ON_THE_WAY
                    ) || ProtocolLogic.isWaitingCustomer(order)
                    3 -> order.status in listOf(
                        OrderStatus.DELIVERED, OrderStatus.CANCELLED
                    ) || ProtocolLogic.effectiveStage(order) ==
                        ProtocolStage.COMPLETED
                    else -> true
                }
            }
            if (filtered.isEmpty()) {
                body.addView(spacer(28))
                body.addView(iconBadge(IconType.RECEIPT, Design.SAND, Design.GOLD_DEEP, 84).apply {
                    layoutParams = LinearLayout.LayoutParams(dp(84), dp(84)).apply {
                        gravity = Gravity.CENTER_HORIZONTAL
                    }
                })
                body.addView(spacer(12))
                body.addView(
                    tv(
                        if (myProvider == null) {
                            "لسه ما سجلت خدمتك. املأ بياناتها وأصنافك حتى تظهر للعملاء وتصلك طلباتهم."
                        } else {
                            "ما في طلبات ${section.label} هنا الآن. أول ما يطلب عميل من خدمتك يظهر طلبه في قسمه هنا."
                        },
                        15f, Design.MUTED
                    ).apply { gravity = Gravity.CENTER }
                )
                if (myProvider == null) {
                    val setupButton = btn("تسجيل بيانات خدمتي") {
                        replaceRoot(Tab.SERVICE) { serviceScreen() }
                    }
                    body.addView(setupButton, fullWidth(setupButton, topMarginDp = 16))
                }
            } else {
                filtered.forEach { order ->
                    val card = orderCard(order)
                    body.addView(card, fullWidth(card, topMarginDp = 10))
                }
            }
        }
        page.addView(scrollPage(body))
        return page
    }

    /** شريحة مرحلة بروتوكول الطلب كما يراها المقدم في قسمه. */
    private fun protocolChip(order: Order): TextView {
        val stage = ProtocolLogic.effectiveStage(order)
        val (bg, fg) = when (stage) {
            ProtocolStage.REQUESTED, ProtocolStage.AVAILABILITY_CHECK ->
                Design.GOLD_SOFT to Design.GOLD_DEEP
            ProtocolStage.AGREEMENT_OFFERED,
            ProtocolStage.SUBSTITUTION_OFFERED ->
                Design.SKY_SOFT to Design.SKY
            ProtocolStage.AGREEMENT_ACTIVE,
            ProtocolStage.PRICE_CONFIRMED,
            ProtocolStage.SUBSTITUTION_APPROVED,
            ProtocolStage.PREPARING -> Design.SKY_SOFT to Design.SKY
            ProtocolStage.TRIP_READY, ProtocolStage.READY ->
                Design.GOLD_SOFT to Design.GOLD_DEEP
            ProtocolStage.TRIP_PICKED_UP, ProtocolStage.RETURNING,
            ProtocolStage.PICKED_UP, ProtocolStage.ON_THE_WAY ->
                Design.VIOLET_SOFT to Design.VIOLET
            ProtocolStage.TRIP_DELIVERED, ProtocolStage.COMPLETED,
            ProtocolStage.DELIVERED -> Design.GREEN_SOFT to Design.GREEN
            ProtocolStage.CANCELLED -> Design.RED_SOFT to Design.RED
        }
        return tv(ProtocolLogic.stageLabel(order), 12f, fg, bold = true).apply {
            background = Design.pill(this@MainActivity, bg)
            setPadding(dp(12), dp(5), dp(12), dp(5))
            gravity = Gravity.CENTER
        }
    }

    /** سطر ملخص بطاقة الطلب بحسب قسمه: طالب ومدرسة، روشتة، بديل. */
    private fun orderCardSummary(order: Order): String =
        when (ProtocolLogic.sectionOf(order)) {
            OrderSection.SCHOOL_TRANSPORT -> listOf(
                order.studentName, order.schoolName
            ).filter { it.isNotBlank() }.joinToString(" — ")
                .ifBlank { order.itemsText.lines().firstOrNull() ?: "" }
            OrderSection.PHARMACY -> when {
                order.substituteNote.isNotBlank() ->
                    "البديل: ${order.substituteNote}"
                order.hasPrescriptionPhoto -> "روشتة مرفقة من العميل"
                else -> order.itemsText.lines().firstOrNull() ?: ""
            }
            OrderSection.GROCERY ->
                if (order.substituteNote.isNotBlank()) {
                    "الاستبدال: ${order.substituteNote}"
                } else {
                    order.itemsText.lines().firstOrNull() ?: ""
                }
            else -> order.itemsText.lines().firstOrNull() ?: ""
        }

    /** مبلغ البطاقة: سعر الاتفاق أو السعر المؤكد إن وُجدا، وإلا الإجمالي. */
    private fun orderCardAmount(order: Order): Long = when {
        ProtocolLogic.sectionOf(order) == OrderSection.SCHOOL_TRANSPORT &&
            order.agreementPrice > 0L -> order.agreementPrice
        order.confirmedPrice > 0L -> order.confirmedPrice
        else -> order.total
    }

    private fun orderCard(order: Order): View {
        val card = cardBox()
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            gravity = Gravity.CENTER_VERTICAL
        }
        row.addView(iconBadge(IconType.RECEIPT, Design.GOLD_SOFT, Design.GOLD_DEEP, 52))
        val texts = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setPadding(dp(12), 0, 0, 0)
        }
        texts.addView(
            tv(
                order.customerName.ifBlank { "عميل" } +
                    if (order.customerDistrict.isNotBlank()) {
                        " — ${order.customerDistrict}"
                    } else {
                        ""
                    },
                16f, Design.INK, bold = true
            )
        )
        texts.addView(
            tv(
                "${ProtocolLogic.sectionOf(order).label} — ${formatDate(order.createdAt)}",
                12f, Design.MUTED
            )
        )
        val summary = orderCardSummary(order)
        if (summary.isNotBlank()) {
            texts.addView(tv(summary, 12f, Design.MUTED))
        }
        if (order.hasCourier) {
            texts.addView(
                tv("المندوب: ${order.courierName}", 12f, Design.GOLD_DEEP, bold = true)
            )
        }
        if (order.driverName.isNotBlank() &&
            ProtocolLogic.sectionOf(order) == OrderSection.SCHOOL_TRANSPORT
        ) {
            texts.addView(
                tv("السائق: ${order.driverName}", 12f, Design.GOLD_DEEP, bold = true)
            )
        }
        texts.addView(
            tv(Pricing.formatSdg(orderCardAmount(order)), 14f, Design.GREEN, bold = true)
        )
        row.addView(
            texts,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        row.addView(protocolChip(order))
        card.addView(row)
        // زر مرحلة قسم الطلب وحده: عرض اتفاق، تأكيد توفر وسعر،
        // استبدال، رحلة جاهزة، أو قبول/تحضير/جاهز للمطعم.
        val primary = ProtocolLogic.primaryAction(order)
        if (primary != null) {
            val actionButton = btn(primary.label) {
                handleProtocolAction(order, primary)
            }
            card.addView(actionButton, fullWidth(actionButton, topMarginDp = 12))
        }
        Design.pressable(card)
        val serverId = order.serverId
        card.setOnClickListener { go { orderDetailScreen(serverId) } }
        return card
    }

    /**
     * يثبّت رقعة كتبها المقدم بنفسه في خط الأساس المحلي وبصمات
     * الأحداث، فلا يصله إشعار صاخب عن فعله هو عند إعادة الجلب
     * التالية، لا عن تغيّر الحالة ولا عن انتقال البروتوكول.
     */
    private fun applyOwnOrderPatch(order: Order, patch: Map<String, Any?>) {
        val stored = incomingOrders.firstOrNull { it.serverId == order.serverId }
            ?: return
        val fromStatus = stored.status
        val fromStage = ProtocolLogic.effectiveStage(stored).serverValue
        patch.forEach { (key, value) ->
            when (key) {
                "status" -> stored.status =
                    OrderStatus.fromServer(value?.toString())
                "protocolStage" -> stored.protocolStage = value?.toString() ?: ""
                "agreementType" -> stored.agreementType = value?.toString() ?: ""
                "agreementPrice" -> stored.agreementPrice =
                    (value as? Number)?.toLong() ?: 0L
                "agreementStart" -> stored.agreementStart =
                    (value as? Number)?.toLong() ?: 0L
                "agreementEnd" -> stored.agreementEnd =
                    (value as? Number)?.toLong() ?: 0L
                "pickupTime" -> stored.pickupTime = value?.toString() ?: ""
                "returnTime" -> stored.returnTime = value?.toString() ?: ""
                "confirmedPrice" -> stored.confirmedPrice =
                    (value as? Number)?.toLong() ?: 0L
                "substituteNote" -> stored.substituteNote = value?.toString() ?: ""
                "availabilityNote" -> stored.availabilityNote =
                    value?.toString() ?: ""
                "driverName" -> stored.driverName = value?.toString() ?: ""
                "acceptedAt" -> stored.acceptedAt =
                    (value as? Number)?.toLong() ?: 0L
                "preparingAt" -> stored.preparingAt =
                    (value as? Number)?.toLong() ?: 0L
                "readyAt" -> stored.readyAt = (value as? Number)?.toLong() ?: 0L
                "cancelledAt" -> stored.cancelledAt =
                    (value as? Number)?.toLong() ?: 0L
                "cancelReason" -> stored.cancelReason = value?.toString() ?: ""
                "updatedAt" -> stored.updatedAt =
                    (value as? Number)?.toLong() ?: 0L
            }
        }
        local.saveOrders(incomingOrders)
        if (fromStatus != stored.status) {
            seenOrderEventFingerprints.add(
                OrderEventLogic.fingerprint(
                    kind = OrderEventKind.STATUS_CHANGED,
                    orderId = order.serverId,
                    fromStatus = fromStatus,
                    toStatus = stored.status,
                    courierIdentity = ""
                )
            )
        }
        val toStage = ProtocolLogic.effectiveStage(stored).serverValue
        if (fromStage != toStage) {
            seenOrderEventFingerprints.add(
                OrderEventLogic.fingerprint(
                    kind = OrderEventKind.PROTOCOL_CHANGED,
                    orderId = order.serverId,
                    fromStatus = fromStatus,
                    toStatus = stored.status,
                    courierIdentity = "",
                    fromProtocolStage = fromStage,
                    toProtocolStage = toStage
                )
            )
        }
    }

    /** يكتب رقعة انتقال بروتوكول على الخادم ويحدّث الواجهة. */
    private fun executeOrderPatch(
        order: Order,
        patch: Map<String, Any?>,
        successMessage: String
    ) {
        if (!canActOrWarn()) return
        toast("جارٍ تحديث الطلب…")
        runAsync({
            FirebaseClient(settings).updateOrderProtocol(order.serverId, patch)
            local.saveSettings(settings)
            null
        }) { error ->
            if (error == null) {
                applyOwnOrderPatch(order, patch)
                toast(successMessage)
                if (screenKind in listOf("orders", "orderDetail")) {
                    refreshPreservingScroll()
                }
                loadAll(force = true)
            } else {
                toast(error)
            }
        }
    }

    /** ينفّذ زر بروتوكول قسم الطلب: نموذج إدخال أو انتقال مباشر. */
    private fun handleProtocolAction(order: Order, spec: ProtocolActionSpec) {
        val now = System.currentTimeMillis()
        when (spec.action) {
            ProviderProtocolAction.ACCEPT -> executeOrderPatch(
                order,
                FirestoreJson.providerOrderPatch(OrderStatus.ACCEPTED, now),
                "قبلت الطلب، بالتوفيق."
            )
            ProviderProtocolAction.PREPARE -> executeOrderPatch(
                order,
                if (ProtocolLogic.sectionOf(order) == OrderSection.RESTAURANT ||
                    ProtocolLogic.sectionOf(order) == OrderSection.OTHER
                ) {
                    FirestoreJson.providerOrderPatch(OrderStatus.PREPARING, now)
                } else {
                    FirestoreJson.providerPreparePatch(now)
                },
                "بدأ التحضير."
            )
            ProviderProtocolAction.READY -> executeOrderPatch(
                order,
                FirestoreJson.providerOrderPatch(OrderStatus.READY, now),
                "الطلب جاهز، بانتظار مندوب التوصيل."
            )
            ProviderProtocolAction.TRIP_READY -> executeOrderPatch(
                order,
                FirestoreJson.providerTripReadyPatch(now),
                "رحلة اليوم جاهزة، تظهر الآن للسائق/المندوب."
            )
            ProviderProtocolAction.CONFIRM_GROCERY_AVAILABLE -> confirm(
                "تأكيد توفر الأصناف",
                "كل أصناف طلب ${order.customerName.ifBlank { "العميل" }} متوفرة، وستبدأ التحضير الآن. متأكد؟"
            ) {
                executeOrderPatch(
                    order,
                    FirestoreJson.providerGroceryAvailablePatch(
                        System.currentTimeMillis()
                    ),
                    "أكّدت التوفر وبدأ التحضير."
                )
            }
            ProviderProtocolAction.OFFER_AGREEMENT -> showAgreementDialog(order)
            ProviderProtocolAction.CONFIRM_PHARMACY -> showPharmacyDialog(order)
            ProviderProtocolAction.OFFER_GROCERY_SUBSTITUTE ->
                showGrocerySubstituteDialog(order)
            ProviderProtocolAction.CANCEL -> cancelIncomingOrder(order)
        }
    }

    /**
     * نافذة نموذج إدخال: زرها الإيجابي لا يغلقها إلا إن أعاد
     * [onSubmit] قيمة true، فيبقى الإدخال عند خطأ التحقق.
     */
    private fun showFormDialog(
        title: String,
        content: LinearLayout,
        positiveLabel: String,
        onSubmit: () -> Boolean
    ) {
        val scroll = ScrollView(this).apply {
            addView(
                content,
                ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            )
        }
        val dialog = AlertDialog.Builder(this)
            .setTitle(title)
            .setView(scroll)
            .setPositiveButton(positiveLabel, null)
            .setNegativeButton("تراجع", null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                if (onSubmit()) dialog.dismiss()
            }
        }
        dialog.show()
    }

    private fun formColumn(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        layoutDirection = View.LAYOUT_DIRECTION_RTL
        setPadding(dp(20), dp(8), dp(20), dp(16))
    }

    /**
     * نموذج عرض اتفاق ترحيل المدارس: نوع الفترة وسعرها وبدايتها
     * ونهايتها ووقتا الاستلام والعودة واسم السائق، فيصير الطلب
     * بمرحلة `agreement_offered` بانتظار تأكيد العميل.
     */
    private fun showAgreementDialog(order: Order) {
        if (!canActOrWarn()) return
        val column = formColumn()
        val studentText = listOf(order.studentName, order.schoolName)
            .filter { it.isNotBlank() }.joinToString(" — ")
        if (studentText.isNotBlank()) {
            column.addView(tv(studentText, 15f, Design.INK, bold = true))
        }
        column.addView(fieldLabel("نوع الاتفاق"))
        val typeSpinner = spinner(
            AgreementType.values().map { it.label },
            AgreementType.values().indexOf(
                AgreementType.fromServer(order.agreementType)
                    ?: AgreementType.MONTHLY
            ).coerceAtLeast(0)
        )
        column.addView(typeSpinner, fullWidth(typeSpinner))
        column.addView(fieldLabel("سعر فترة الاتفاق بالجنيه"))
        val priceInput = input(
            "مثال: 150000",
            when {
                order.agreementPrice > 0L -> order.agreementPrice.toString()
                order.total > 0L -> order.total.toString()
                else -> ""
            },
            InputType.TYPE_CLASS_NUMBER
        )
        column.addView(priceInput, fullWidth(priceInput))
        val today = System.currentTimeMillis()
        column.addView(fieldLabel("تاريخ بداية الاتفاق (سنة/شهر/يوم)"))
        val startInput = input(
            "مثال: 2026/12/23",
            ProtocolLogic.formatDateInput(
                if (order.agreementStart > 0L) order.agreementStart else today
            )
        )
        column.addView(startInput, fullWidth(startInput))
        column.addView(fieldLabel("تاريخ نهاية الاتفاق (سنة/شهر/يوم)"))
        val endInput = input(
            "مثال: 2027/01/22",
            ProtocolLogic.formatDateInput(
                if (order.agreementEnd > 0L) {
                    order.agreementEnd
                } else {
                    today + 29L * 24L * 60L * 60L * 1000L
                }
            )
        )
        column.addView(endInput, fullWidth(endInput))
        column.addView(fieldLabel("وقت الاستلام (ساعة:دقيقة)"))
        val pickupInput = input("مثال: 06:30", order.pickupTime.ifBlank { "06:30" })
        column.addView(pickupInput, fullWidth(pickupInput))
        column.addView(fieldLabel("وقت العودة (ساعة:دقيقة)"))
        val returnInput = input("مثال: 14:00", order.returnTime.ifBlank { "14:00" })
        column.addView(returnInput, fullWidth(returnInput))
        column.addView(fieldLabel("اسم السائق"))
        val driverInput = input("اسم سائق الترحيل", order.driverName)
        column.addView(driverInput, fullWidth(driverInput))
        showFormDialog(
            "عرض اتفاق الترحيل",
            column,
            "عرض الاتفاق على العميل"
        ) {
            val agreementType = AgreementType.values()
                .getOrNull(typeSpinner.selectedItemPosition)
            val price = parseMoney(priceInput.text.toString())
            val start = ProtocolLogic.parseDateToMillis(
                normalizeDigits(startInput.text.toString())
            )
            val end = ProtocolLogic.parseDateToMillis(
                normalizeDigits(endInput.text.toString())
            )
            val pickup = normalizeDigits(pickupInput.text.toString()).trim()
            val returnTime = normalizeDigits(returnInput.text.toString()).trim()
            val driver = driverInput.text.toString().trim()
            val error = ProtocolLogic.validateAgreement(
                agreementType, price, start, end, pickup, returnTime, driver
            )
            if (error != null || agreementType == null || price == null ||
                start == null || end == null
            ) {
                toast(error ?: "راجع بيانات الاتفاق.")
                false
            } else {
                executeOrderPatch(
                    order,
                    FirestoreJson.providerAgreementPatch(
                        now = System.currentTimeMillis(),
                        agreementType = agreementType,
                        agreementPrice = price,
                        agreementStart = start,
                        agreementEnd = end,
                        pickupTime = ProtocolLogic.normalizeTime(pickup) ?: pickup,
                        returnTime = ProtocolLogic.normalizeTime(returnTime)
                            ?: returnTime,
                        driverName = driver
                    ),
                    "عُرض الاتفاق على العميل، بانتظار تأكيده."
                )
                true
            }
        }
    }

    /**
     * نموذج تأكيد الصيدلية: التوفر والسعر النهائي والبديل إن
     * وُجد. ببديل بانتظار موافقة العميل عليه، وبلا بديل بانتظار
     * تأكيده للسعر النهائي.
     */
    private fun showPharmacyDialog(order: Order) {
        if (!canActOrWarn()) return
        val column = formColumn()
        column.addView(
            tv(
                if (order.hasPrescriptionPhoto) {
                    "راجع صورة الروشتة في تفاصيل الطلب، ثم أكّد التوفر والسعر."
                } else {
                    "راجع الدواء المطلوب في تفاصيل الطلب، ثم أكّد التوفر والسعر."
                },
                14f, Design.MUTED
            )
        )
        column.addView(fieldLabel("السعر النهائي بالجنيه"))
        val priceInput = input(
            "مثال: 25000",
            when {
                order.confirmedPrice > 0L -> order.confirmedPrice.toString()
                order.total > 0L -> order.total.toString()
                else -> ""
            },
            InputType.TYPE_CLASS_NUMBER
        )
        column.addView(priceInput, fullWidth(priceInput))
        column.addView(fieldLabel("ملاحظة التوفر"))
        val availabilityInput = input(
            "مثال: الدواء متوفر كاملًا",
            order.availabilityNote,
            singleLine = false
        )
        column.addView(availabilityInput, fullWidth(availabilityInput))
        column.addView(fieldLabel("البديل إن وُجد (اتركه فارغًا إن توفر المطلوب)"))
        val substituteInput = input(
            "مثال: البديل المتوفر كذا بنفس المادة الفعالة",
            order.substituteNote,
            singleLine = false
        )
        column.addView(substituteInput, fullWidth(substituteInput))
        showFormDialog(
            "تأكيد التوفر والسعر النهائي",
            column,
            "إرسال التأكيد للعميل"
        ) {
            val price = parseMoney(priceInput.text.toString())
            if (price == null || price <= 0L) {
                toast("اكتب السعر النهائي بالجنيه، رقمًا أكبر من صفر.")
                false
            } else {
                val substitute = substituteInput.text.toString().trim()
                executeOrderPatch(
                    order,
                    FirestoreJson.providerPharmacyConfirmPatch(
                        now = System.currentTimeMillis(),
                        confirmedPrice = price,
                        availabilityNote =
                            availabilityInput.text.toString().trim(),
                        substituteNote = substitute
                    ),
                    if (substitute.isBlank()) {
                        "أُرسل السعر النهائي، بانتظار تأكيد العميل."
                    } else {
                        "عُرض البديل والسعر، بانتظار موافقة العميل."
                    }
                )
                true
            }
        }
    }

    /**
     * نموذج عرض استبدال صنف بقالة غير متوفر بملاحظة البديل،
     * وسعر مؤكد اختياري إن تغيّر الإجمالي، بانتظار موافقة العميل.
     */
    private fun showGrocerySubstituteDialog(order: Order) {
        if (!canActOrWarn()) return
        val column = formColumn()
        column.addView(fieldLabel("ملاحظة الاستبدال"))
        val substituteInput = input(
            "مثال: الحليب المطلوب غير متوفر، والبديل كذا",
            order.substituteNote,
            singleLine = false
        )
        column.addView(substituteInput, fullWidth(substituteInput))
        column.addView(fieldLabel("ملاحظة التوفر (اختيارية)"))
        val availabilityInput = input(
            "مثال: بقية الأصناف متوفرة",
            order.availabilityNote,
            singleLine = false
        )
        column.addView(availabilityInput, fullWidth(availabilityInput))
        column.addView(fieldLabel("السعر المؤكد الجديد إن تغيّر (اختياري)"))
        val priceInput = input(
            "اتركه فارغًا إن لم يتغير السعر",
            if (order.confirmedPrice > 0L) {
                order.confirmedPrice.toString()
            } else {
                ""
            },
            InputType.TYPE_CLASS_NUMBER
        )
        column.addView(priceInput, fullWidth(priceInput))
        showFormDialog(
            "عرض استبدال صنف غير متوفر",
            column,
            "عرض الاستبدال على العميل"
        ) {
            val substitute = substituteInput.text.toString().trim()
            val priceText = priceInput.text.toString().trim()
            val price = if (priceText.isBlank()) 0L else parseMoney(priceText)
            when {
                substitute.isBlank() -> {
                    toast("اكتب ملاحظة الاستبدال: الصنف غير المتوفر وبديله.")
                    false
                }
                price == null || price < 0L -> {
                    toast("السعر المؤكد رقم بالجنيه أكبر من صفر، أو اتركه فارغًا.")
                    false
                }
                else -> {
                    executeOrderPatch(
                        order,
                        FirestoreJson.providerGrocerySubstitutePatch(
                            now = System.currentTimeMillis(),
                            substituteNote = substitute,
                            confirmedPrice = price,
                            availabilityNote =
                                availabilityInput.text.toString().trim()
                        ),
                        "عُرض الاستبدال، بانتظار موافقة العميل."
                    )
                    true
                }
            }
        }
    }

    /**
     * إلغاء الطلب قبل الجاهزية، وللترحيل رفضه قبل الاتفاق فقط؛
     * بعد عرض الاتفاق أو تفعيله لا زر إلغاء أصلًا.
     */
    private fun cancelIncomingOrder(order: Order) {
        if (!ProtocolLogic.canCancel(order)) return
        val isSchoolRequest =
            ProtocolLogic.sectionOf(order) == OrderSection.SCHOOL_TRANSPORT
        confirm(
            if (isSchoolRequest) "رفض الطلب" else "إلغاء الطلب",
            if (isSchoolRequest) {
                "سيُرفض طلب ترحيل ${order.customerName.ifBlank { "العميل" }} ويظهر له ملغيًا. متأكد؟"
            } else {
                "سيُلغى طلب ${order.customerName.ifBlank { "العميل" }} ويظهر له ملغيًا. متأكد؟"
            }
        ) {
            executeOrderPatch(
                order,
                FirestoreJson.providerOrderPatch(
                    OrderStatus.CANCELLED,
                    System.currentTimeMillis(),
                    if (isSchoolRequest) {
                        "رفضه مقدم خدمة الترحيل"
                    } else {
                        "ألغاه مقدم الخدمة"
                    }
                ),
                if (isSchoolRequest) "رُفض الطلب." else "أُلغي الطلب."
            )
        }
    }

    // ---------- إبقاء الطلبات الواردة حية ----------

    /** التحديث التلقائي لمقدم مسجل غير مجمّد والواجهة في المقدمة. */
    private fun canAutoRefreshOrders(): Boolean =
        activityResumed && !activityDestroyed && settings.isSignedIn &&
            !memberDeleted && !MemberLogic.isFrozen(memberStatus)

    /**
     * يبدأ سلسلة النبضات أو يعيد ضبطها: يزيل أي نبضة معلقة أولًا
     * فتبقى نبضة واحدة فقط مهما تعددت مرات البدء، ثم يجلب فورًا
     * عند [immediate] ويجدول النبضة التالية بعد 3 ثوانٍ.
     */
    private fun startOrdersAutoRefresh(immediate: Boolean) {
        stopOrdersAutoRefresh()
        if (!canAutoRefreshOrders()) return
        if (immediate) pollIncomingOrders()
        mainHandler.postDelayed(ordersAutoRefreshRunnable, ORDERS_AUTO_REFRESH_MILLIS)
    }

    /** يوقف السلسلة ويزيل النبضة المعلقة حتى لا يحتفظ Handler بالشاشة. */
    private fun stopOrdersAutoRefresh() {
        mainHandler.removeCallbacks(ordersAutoRefreshRunnable)
    }

    private fun onOrdersAutoRefreshTick() {
        // فقدان الأهلية (خروج، تجميد، حذف) ينهي السلسلة؛ تعود
        // عند onResume أو تسجيل الدخول أو فك التجميد.
        if (!canAutoRefreshOrders()) return
        pollIncomingOrders()
        mainHandler.postDelayed(ordersAutoRefreshRunnable, ORDERS_AUTO_REFRESH_MILLIS)
    }

    /**
     * نبضة keep-alive واحدة كل 3 ثوانٍ: طلب شبكة واحد يجلب
     * قائمة الطلبات الواردة، فتتحدث بها شاشة الطلبات وتفاصيل
     * الطلب المفتوح معًا دون طلب ثانٍ للتفاصيل. لا تحميل فوق
     * تحميل جارٍ (نبضة بطيئة تتخطى التالية بدل التراكم)، ولا
     * إعادة رسم إلا عند تغيّر بصمة البيانات فعليًا فلا وميض.
     * عند التغير تُعاد شاشة الطلبات أو التفاصيل المفتوحة مع
     * حفظ موضع التمرير، فتُبنى أزرار المراحل من الحالة الجديدة.
     * الشاشات الأخرى (خدمتي، أصنافي، حسابي) لا تُعاد حتى لا
     * يضيع إدخالها، لكن أحداث الطلبات المهمة تُشعَر فيها أيضًا.
     */
    private fun pollIncomingOrders() {
        if (!canAutoRefreshOrders() || ordersLoadInFlightCount > 0) return
        val uid = settings.uid
        ordersLoadInFlightCount++
        var freshOrders: List<Order>? = null
        runAsync({
            freshOrders = FirebaseClient(settings).fetchIncomingOrders()
            local.saveSettings(settings)
            null
        }) { error ->
            ordersLoadInFlightCount--
            val fresh = freshOrders
            // خطأ شبكة عابر: صمت، والنبضة التالية تعيد المحاولة.
            if (error != null || fresh == null || activityDestroyed) {
                return@runAsync
            }
            // خرج المقدم أو تبدل حسابه أثناء الجلب: لا تُطبق بياناته.
            if (!settings.isSignedIn || settings.uid != uid) return@runAsync
            // اكتمل الجلب والواجهة متوقفة: تُتجاهل النتيجة ولا
            // تُطبق، حتى يجلب onResume فورًا ويقارن بالمعروض
            // فعلًا فيرسم ويُشعِر عند التغير، بدل بيانات مطبقة
            // لم تُرسم ولم يُشعَر بها.
            if (!activityResumed) return@runAsync
            val (changed, events) = applyFreshOrders(fresh, uid)
            if (changed && !memberDeleted &&
                !MemberLogic.isFrozen(memberStatus) &&
                screenKind in listOf("orders", "orderDetail")
            ) {
                refreshPreservingScroll()
            }
            presentOrderEvents(events)
        }
    }

    /** تحديث يدوي لطلب واحد من شاشة تفاصيله، بنفس حراس التلقائي. */
    private fun refreshSingleOrder(serverId: String) {
        if (!settings.isSignedIn || serverId.isBlank() ||
            ordersLoadInFlightCount > 0
        ) {
            return
        }
        val uid = settings.uid
        ordersLoadInFlightCount++
        var freshOrder: Order? = null
        runAsync({
            freshOrder = FirebaseClient(settings).fetchOrder(serverId)
            local.saveSettings(settings)
            null
        }) { error ->
            ordersLoadInFlightCount--
            val fresh = freshOrder
            if (error != null || fresh == null || activityDestroyed) {
                return@runAsync
            }
            if (!settings.isSignedIn || settings.uid != uid) return@runAsync
            if (!activityResumed) return@runAsync
            val updated = incomingOrders.toMutableList()
            val index = updated.indexOfFirst { it.serverId == serverId }
            if (index >= 0) updated[index] = fresh else updated.add(0, fresh)
            // قائمة جزئية: لا خط أساس منها، والأحداث بعد قيامه فقط.
            val (changed, events) = applyFreshOrders(
                updated, uid, establishBaseline = false
            )
            if (changed && screenKind == "orderDetail") {
                refreshPreservingScroll()
            }
            presentOrderEvents(events)
        }
    }

    // ---------- إشعارات الطلبات الإلزامية بصوت عالٍ ----------

    /**
     * إشعارات الطلبات إلزامية ولا مفتاح إيقاف لها داخل التطبيق:
     * عند طلب جديد أو تغيّر حالة أو إسناد مندوب أو تسليم من
     * التحديث الحي يظهر إشعار منبثق داخل التطبيق، وإشعار على
     * ستار الهاتف بقناة أهمية عالية صوتها نغمة التطبيق، وتُشغَّل
     * النغمة داخل التطبيق بأقصى مستوى يسمح به النظام. إعدادات
     * النظام وحدها (إذن الإشعارات، مستوى الصوت، عدم الإزعاج)
     * قد تخفضها، ولذلك يُطلب الإذن بإلحاح ويبقى تنبيه ثابت عند
     * تعطيلها.
     */

    private fun notificationToneUri(): Uri =
        Uri.parse("android.resource://$packageName/${R.raw.notification_tone}")

    private fun notificationAudioAttributes(): AudioAttributes =
        AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()

    /**
     * قناة إشعارات الطلبات على API 26+: أهمية عالية (منبثقة على
     * الشاشة)، صوتها نغمة التطبيق، واهتزاز. إنشاء القناة
     * بالمعرّف نفسه مرارًا آمن؛ النظام يحتفظ بتعديلات المستخدم
     * عليها من إعداداته إن غيّرها.
     */
    private fun createOrderNotificationChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = getSystemService(Context.NOTIFICATION_SERVICE)
            as? NotificationManager ?: return
        val channel = NotificationChannel(
            ORDER_CHANNEL_ID,
            "طلبات خدماتنا الواردة",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "تنبيهات إلزامية بصوت عالٍ عند وصول طلب جديد " +
                "أو تغيّر حالته أو إسناد مندوب أو تسليمه."
            setSound(notificationToneUri(), notificationAudioAttributes())
            enableVibration(true)
            vibrationPattern = longArrayOf(0L, 350L, 150L, 350L)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }
        manager.createNotificationChannel(channel)
    }

    /** إذن الإشعارات ممنوح؛ قبل أندرويد 13 لا إذن runtime أصلًا. */
    private fun notificationPermissionGranted(): Boolean =
        !NotificationPermissionLogic.needsRuntimePermission(Build.VERSION.SDK_INT) ||
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED

    /**
     * هل تصل إشعارات الستار فعلًا؟ معطلة إن أوقفها المستخدم
     * للتطبيق كله، أو خفّض قناة الطلبات إلى «بدون أهمية».
     */
    private fun orderNotificationsEnabled(): Boolean {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE)
            as? NotificationManager ?: return false
        if (!manager.areNotificationsEnabled()) return false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = manager.getNotificationChannel(ORDER_CHANNEL_ID)
            if (channel != null &&
                channel.importance == NotificationManager.IMPORTANCE_NONE
            ) {
                return false
            }
        }
        return true
    }

    /**
     * التنبيه الثابت أسفل كل الشاشات عند رفض الإذن أو تعطيل
     * الإشعارات، يطلب تفعيلها من الإعدادات ولا يختفي إلا
     * بتفعيلها فعلًا. لا يُعاد بناؤه إلا عند تبدّل حالته.
     */
    private fun updateNotificationBanner() {
        if (!::notificationBanner.isInitialized) return
        val show = NotificationPermissionLogic.shouldShowBanner(
            sdkInt = Build.VERSION.SDK_INT,
            permissionGranted = notificationPermissionGranted(),
            notificationsEnabled = orderNotificationsEnabled()
        )
        if (notificationBannerShown == show) return
        notificationBannerShown = show
        notificationBanner.removeAllViews()
        notificationBanner.visibility = if (show) View.VISIBLE else View.GONE
        if (!show) return
        notificationBanner.setBackgroundColor(Design.RED_SOFT)
        notificationBanner.gravity = Gravity.CENTER_VERTICAL
        notificationBanner.setPadding(dp(14), dp(10), dp(14), dp(10))
        notificationBanner.addView(
            tv(
                "تنبيه: إشعارات الطلبات غير مفعّلة، وقد يفوتك طلب جديد. " +
                    "فعّلها من إعدادات الهاتف لتصلك بصوت عالٍ.",
                13f, Design.RED, bold = true
            ),
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        val action = tv("فتح الإعدادات", 13f, Color.WHITE, bold = true).apply {
            background = Design.pill(this@MainActivity, Design.RED)
            setPadding(dp(14), dp(8), dp(14), dp(8))
            gravity = Gravity.CENTER
            Design.pressable(this)
            setOnClickListener { openNotificationSettings() }
        }
        val actionParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
        actionParams.marginStart = dp(10)
        notificationBanner.addView(action, actionParams)
    }

    /** يفتح إعدادات إشعارات هذا التطبيق في نظام الهاتف. */
    private fun openNotificationSettings() {
        val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
        } else {
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                .setData(Uri.parse("package:$packageName"))
        }
        try {
            startActivity(intent)
        } catch (e: Exception) {
            try {
                startActivity(
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                        .setData(Uri.parse("package:$packageName"))
                )
            } catch (ignored: Exception) {
                toast("افتح إعدادات الهاتف ثم التطبيقات ثم خدماتنا لتفعيل الإشعارات.")
            }
        }
    }

    /**
     * طلب إذن الإشعارات بإلحاح واضح عند أول دخول (أندرويد 13+):
     * شرح صريح أنه لازم لاستقبال الطلبات قبل طلب النظام، وإن
     * رُفض بقي التنبيه الثابت في الشاشة. يُطلب مرة واحدة؛ بعدها
     * التفعيل من الإعدادات عبر التنبيه الثابت.
     */
    private fun maybeRequestNotificationPermissionOnFirstEntry() {
        if (activityDestroyed || isFinishing) return
        if (!NotificationPermissionLogic.shouldRequestPermission(
                Build.VERSION.SDK_INT, notificationPermissionGranted()
            )
        ) {
            return
        }
        if (local.wasNotificationPermissionAsked()) return
        if (permissionDialog?.isShowing == true) return
        val dialog = AlertDialog.Builder(this)
            .setTitle("فعّل إشعارات الطلبات الآن")
            .setMessage(
                "الإشعارات لازم لاستقبال الطلبات: بدونها قد يصلك طلب " +
                    "جديد من عميل ولا تنتبه له فيضيع عليك.\n\n" +
                    "عند تفعيلها ستصلك بصوت عالٍ عند كل طلب جديد وارد، " +
                    "وعند تغيّر حالة طلب أو مرحلة بروتوكوله، وإسناد مندوب، وتسليم الطلب. " +
                    "لا يوجد مفتاح إيقاف لها داخل التطبيق."
            )
            .setPositiveButton("تفعيل الإشعارات الآن") { _, _ ->
                local.markNotificationPermissionAsked()
                requestPermissions(
                    arrayOf(Manifest.permission.POST_NOTIFICATIONS),
                    NOTIFICATION_REQUEST_CODE
                )
            }
            .setNegativeButton("ليس الآن", null)
            .setOnDismissListener {
                local.markNotificationPermissionAsked()
                permissionDialog = null
                updateNotificationBanner()
            }
            .create()
        permissionDialog = dialog
        dialog.show()
    }

    /** الضغط على إشعار الستار يفتح التطبيق، وتفاصيل الطلب إن وُجد. */
    private fun handleNotificationIntent(intent: Intent?) {
        val orderId = intent?.getStringExtra(EXTRA_OPEN_ORDER_ID) ?: return
        intent.removeExtra(EXTRA_OPEN_ORDER_ID)
        if (settings.isSignedIn) openOrderFromNotification(orderId)
    }

    private fun openOrderFromNotification(orderId: String) {
        if (orderId.isNotBlank() &&
            incomingOrders.any { it.serverId == orderId }
        ) {
            replaceRoot(Tab.ORDERS) { ordersScreen() }
            go { orderDetailScreen(orderId) }
        } else {
            replaceRoot(Tab.ORDERS) { ordersScreen() }
        }
    }

    /**
     * يعرض أحداث دفعة واحدة: إشعار ستار لكل حدث، النغمة مرة
     * واحدة بأقصى مستوى، وإشعار منبثق واحد داخل التطبيق يجمعها
     * فلا تتكدس النوافذ. لا شيء عند غياب الأحداث أو تدمير الشاشة.
     */
    private fun presentOrderEvents(events: List<OrderEvent>) {
        if (events.isEmpty() || activityDestroyed) return
        events.forEach { postOrderShadeNotification(it) }
        playNotificationTone()
        if (!activityResumed || isFinishing) return
        // حدث طلب أهم من شرح الإذن المعلّق؛ التنبيه الثابت يبقى.
        permissionDialog?.dismiss()
        eventDialog?.dismiss()
        val single = events.singleOrNull()
        val shownLines = events.take(6).map { "• ${it.title}: ${it.body}" }
        val message = buildString {
            append(shownLines.joinToString("\n"))
            if (events.size > shownLines.size) {
                append("\nو${events.size - shownLines.size} تنبيهات أخرى في قائمة الطلبات.")
            }
        }
        val dialog = AlertDialog.Builder(this)
            .setTitle(single?.title ?: "تنبيهات طلبات (${events.size})")
            .setMessage(message)
            .setPositiveButton(
                if (single != null) "عرض الطلب" else "عرض الطلبات"
            ) { _, _ ->
                if (single != null) {
                    openOrderFromNotification(single.orderId)
                } else {
                    replaceRoot(Tab.ORDERS) { ordersScreen() }
                }
            }
            .setNegativeButton("حسنًا", null)
            .setOnDismissListener { eventDialog = null }
            .create()
        eventDialog = dialog
        dialog.show()
    }

    /**
     * إشعار ستار الهاتف لحدث واحد: قناة أهمية عالية بصوت النغمة
     * على API 26+، وأولوية قصوى والصوت نفسه قبلها (minSdk 24).
     * أيقونة التطبيق، والضغط يفتح التطبيق على الطلب.
     */
    private fun postOrderShadeNotification(event: OrderEvent) {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE)
            as? NotificationManager ?: return
        createOrderNotificationChannel()
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_CLEAR_TOP or
                Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(EXTRA_OPEN_ORDER_ID, event.orderId)
        }
        val pendingIntent = PendingIntent.getActivity(
            this,
            event.fingerprint.hashCode(),
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, ORDER_CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }
        builder
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(event.title)
            .setContentText(event.body)
            .setStyle(Notification.BigTextStyle().bigText(event.body))
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .setCategory(Notification.CATEGORY_ALARM)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setWhen(System.currentTimeMillis())
            .setShowWhen(true)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            @Suppress("DEPRECATION")
            builder.setPriority(Notification.PRIORITY_MAX)
            @Suppress("DEPRECATION")
            builder.setSound(
                notificationToneUri(), AudioManager.STREAM_NOTIFICATION
            )
            builder.setVibrate(longArrayOf(0L, 350L, 150L, 350L))
        }
        val notificationId = (event.fingerprint.hashCode() and Int.MAX_VALUE) + 1_000
        try {
            manager.notify(notificationId, builder.build())
        } catch (e: SecurityException) {
            // إذن الإشعارات مرفوض: التنبيه الثابت والمنبثق والنغمة
            // داخل التطبيق ما زالت تعمل، ولا انهيار.
        } catch (e: Exception) {
            // تعذّر إشعار الستار لا يكسر التحديث الحي.
        }
    }

    /**
     * تشغيل نغمة الإشعار داخل التطبيق عند الحدث المهم بأقصى
     * مستوى للاعب (1.0) على مجرى نغمة الإشعارات؛ مستوى صوت
     * الجهاز وعدم الإزعاج يبقيان بيد نظام الهاتف. نغمة جديدة
     * توقف السابقة فلا تتراكب الأصوات.
     */
    private fun playNotificationTone() {
        releaseNotificationTone()
        var descriptor: android.content.res.AssetFileDescriptor? = null
        try {
            descriptor = resources.openRawResourceFd(R.raw.notification_tone)
            val player = MediaPlayer()
            tonePlayer = player
            player.setAudioAttributes(notificationAudioAttributes())
            player.setDataSource(
                descriptor.fileDescriptor,
                descriptor.startOffset,
                descriptor.length
            )
            player.setVolume(1f, 1f)
            player.setOnCompletionListener { releaseNotificationTone(it) }
            player.setOnErrorListener { mp, _, _ ->
                releaseNotificationTone(mp)
                true
            }
            player.prepare()
            player.start()
        } catch (e: Exception) {
            releaseNotificationTone()
        } finally {
            try {
                descriptor?.close()
            } catch (ignored: Exception) {
                // لا شيء يلزم عند تعذر الإغلاق.
            }
        }
    }

    private fun releaseNotificationTone(player: MediaPlayer? = tonePlayer) {
        if (player == null) return
        if (tonePlayer === player) tonePlayer = null
        try {
            player.stop()
        } catch (ignored: Exception) {
            // لم يبدأ أو انتهى؛ التحرير وحده يكفي.
        }
        try {
            player.release()
        } catch (ignored: Exception) {
            // لا شيء يلزم عند تعذر التحرير.
        }
    }

    /**
     * بطاقة بروتوكول قسم الطلب في تفاصيله: اتفاق الترحيل وطالبه
     * ومدرسته وسائقه، أو روشتة الصيدلية وسعرها المؤكد وبديلها،
     * أو توفر البقالة واستبدالها، مع تنبيه الانتظار عند العميل.
     */
    private fun protocolDetailCard(order: Order): View {
        val section = ProtocolLogic.sectionOf(order)
        val card = cardBox()
        card.addView(
            tv(
                "قسم ${section.label} — ${ProtocolLogic.stageLabel(order)}",
                16f, Design.INK, bold = true
            )
        )
        fun line(text: String) {
            if (text.isNotBlank()) {
                card.addView(tv(text, 14f, Design.INK).apply {
                    setPadding(0, dp(4), 0, 0)
                })
            }
        }
        when (section) {
            OrderSection.SCHOOL_TRANSPORT -> {
                line(
                    if (order.studentName.isNotBlank()) {
                        "الطالب: ${order.studentName}"
                    } else {
                        ""
                    }
                )
                line(
                    if (order.schoolName.isNotBlank()) {
                        "المدرسة: ${order.schoolName}"
                    } else {
                        ""
                    }
                )
                AgreementType.fromServer(order.agreementType)?.let { type ->
                    line("نوع الاتفاق: ${type.label}")
                }
                if (order.agreementPrice > 0L) {
                    line(
                        "سعر فترة الاتفاق: " +
                            Pricing.formatSdg(order.agreementPrice)
                    )
                }
                if (order.agreementStart > 0L) {
                    line("بداية الاتفاق: ${formatDate(order.agreementStart)}")
                }
                if (order.agreementEnd > 0L) {
                    line("نهاية الاتفاق: ${formatDate(order.agreementEnd)}")
                }
                line(
                    if (order.pickupTime.isNotBlank()) {
                        "وقت الاستلام: ${order.pickupTime}"
                    } else {
                        ""
                    }
                )
                line(
                    if (order.returnTime.isNotBlank()) {
                        "وقت العودة: ${order.returnTime}"
                    } else {
                        ""
                    }
                )
                line(
                    if (order.driverName.isNotBlank()) {
                        "السائق: ${order.driverName}"
                    } else {
                        ""
                    }
                )
            }
            OrderSection.PHARMACY -> {
                val prescriptionBlock = proofPhotoBlock(
                    "صورة الروشتة", order.prescriptionPhoto, 0L
                )
                if (prescriptionBlock != null) {
                    card.addView(prescriptionBlock, fullWidth(prescriptionBlock))
                } else {
                    line("لا صورة روشتة مرفقة؛ الدواء المطلوب في الأصناف أسفل.")
                }
                if (order.confirmedPrice > 0L) {
                    line(
                        "السعر النهائي المؤكد: " +
                            Pricing.formatSdg(order.confirmedPrice)
                    )
                }
                line(
                    if (order.availabilityNote.isNotBlank()) {
                        "ملاحظة التوفر: ${order.availabilityNote}"
                    } else {
                        ""
                    }
                )
                line(
                    if (order.substituteNote.isNotBlank()) {
                        "البديل المعروض: ${order.substituteNote}"
                    } else {
                        ""
                    }
                )
            }
            OrderSection.GROCERY -> {
                if (order.confirmedPrice > 0L) {
                    line(
                        "السعر المؤكد: " +
                            Pricing.formatSdg(order.confirmedPrice)
                    )
                }
                line(
                    if (order.availabilityNote.isNotBlank()) {
                        "ملاحظة التوفر: ${order.availabilityNote}"
                    } else {
                        ""
                    }
                )
                line(
                    if (order.substituteNote.isNotBlank()) {
                        "الاستبدال المعروض: ${order.substituteNote}"
                    } else {
                        ""
                    }
                )
                if (order.availabilityNote.isBlank() &&
                    order.substituteNote.isBlank() &&
                    order.confirmedPrice <= 0L
                ) {
                    line("أكّد توفر الأصناف، أو اعرض استبدال غير المتوفر منها.")
                }
            }
            OrderSection.RESTAURANT, OrderSection.OTHER -> {
                line("مرحلة الطلب الحالية: ${order.status.label}")
            }
        }
        if (ProtocolLogic.isWaitingCustomer(order)) {
            card.addView(
                tv(
                    "الكرة الآن عند العميل؛ يصلك إشعار بالنغمة فور تأكيده.",
                    13f, Design.GOLD_DEEP, bold = true
                ).apply { setPadding(0, dp(8), 0, 0) }
            )
        }
        return card
    }

    /**
     * تفاصيل طلب وارد بحسب قسمه: العميل وبروتوكول خدمته
     * والأصناف والمبالغ والخريطة ومراحل قسمه وصورتا الإثبات
     * وأزرار مرحلته فقط.
     */
    private fun orderDetailScreen(serverId: String): View {
        screenKind = "orderDetail"
        val order = incomingOrders.firstOrNull { it.serverId == serverId }
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }
        page.addView(
            backHeader(
                "تفاصيل الطلب",
                order?.let {
                    "${ProtocolLogic.sectionOf(it).label} — " +
                        ProtocolLogic.stageLabel(it)
                } ?: ""
            )
        )
        val body = pageColumn()
        if (order == null) {
            body.addView(spacer(24))
            body.addView(
                tv("الطلب غير موجود الآن، حدّث قائمة الطلبات.", 15f, Design.MUTED)
                    .apply { gravity = Gravity.CENTER }
            )
            page.addView(scrollPage(body))
            return page
        }
        // لا مؤقت خاص بالتفاصيل: نبضة الطلبات العامة كل 3 ثوانٍ
        // تحدّث هذه الشاشة عند تغير البيانات، وأزرار البروتوكول
        // تُبنى من مرحلة الطلب الجديدة.

        val customerCard = cardBox()
        val titleRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            gravity = Gravity.CENTER_VERTICAL
        }
        titleRow.addView(
            tv(order.customerName.ifBlank { "عميل" }, 18f, Design.INK, bold = true),
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        titleRow.addView(protocolChip(order))
        customerCard.addView(titleRow)
        customerCard.addView(tv(formatDate(order.createdAt), 12f, Design.MUTED))
        if (order.phone.isNotBlank()) {
            customerCard.addView(tv("الهاتف: ${order.phone}", 14f, Design.INK))
        }
        val addressText = listOf(order.customerDistrict, order.address)
            .filter { it.isNotBlank() }.joinToString(" — ")
        if (addressText.isNotBlank()) {
            customerCard.addView(tv("العنوان: $addressText", 14f, Design.INK))
        }
        if (order.notes.isNotBlank()) {
            customerCard.addView(tv("ملاحظات العميل: ${order.notes}", 14f, Design.GOLD_DEEP))
        }
        if (order.hasCourier) {
            customerCard.addView(
                tv(
                    "المندوب: ${order.courierName}" +
                        if (order.courierPhone.isNotBlank()) " — ${order.courierPhone}" else "",
                    14f, Design.VIOLET, bold = true
                )
            )
        }
        body.addView(customerCard, fullWidth(customerCard, topMarginDp = 4))

        body.addView(sectionTitle("بروتوكول ${ProtocolLogic.sectionOf(order).label}"))
        val protocolCard = protocolDetailCard(order)
        body.addView(protocolCard, fullWidth(protocolCard))

        val section = ProtocolLogic.sectionOf(order)
        body.addView(
            sectionTitle(
                when (section) {
                    OrderSection.SCHOOL_TRANSPORT -> "تفاصيل طلب الترحيل"
                    OrderSection.PHARMACY -> "الدواء المطلوب"
                    else -> "الأصناف المطلوبة"
                }
            )
        )
        val itemsCard = cardBox()
        val lines = order.lines.ifEmpty { OrderLogic.parseItemsText(order.itemsText) }
        if (lines.isEmpty()) {
            itemsCard.addView(
                tv(
                    order.itemsText.ifBlank {
                        if (section == OrderSection.SCHOOL_TRANSPORT) {
                            "طلب ترحيل مدارس؛ تفاصيله في بطاقة البروتوكول أعلى."
                        } else {
                            "بدون تفاصيل أصناف"
                        }
                    },
                    14f, Design.INK
                )
            )
        } else {
            lines.forEach { line ->
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    layoutDirection = View.LAYOUT_DIRECTION_RTL
                }
                row.addView(
                    tv("${line.quantity} × ${line.name}", 15f, Design.INK),
                    LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                )
                row.addView(tv(Pricing.formatSdg(line.lineTotal), 14f, Design.MUTED))
                itemsCard.addView(row)
            }
        }
        itemsCard.addView(spacer(8))
        if (section == OrderSection.SCHOOL_TRANSPORT &&
            order.agreementPrice > 0L
        ) {
            itemsCard.addView(
                tv(
                    "سعر فترة الاتفاق: ${Pricing.formatSdg(order.agreementPrice)}",
                    16f, Design.GREEN, bold = true
                )
            )
        } else {
            itemsCard.addView(tv("المجموع الفرعي: ${Pricing.formatSdg(order.subtotal)}", 14f, Design.MUTED))
            itemsCard.addView(tv("رسوم التوصيل: ${Pricing.formatSdg(order.deliveryFee)}", 14f, Design.MUTED))
            itemsCard.addView(
                tv("الإجمالي: ${Pricing.formatSdg(order.total)}", 16f, Design.GREEN, bold = true)
            )
            if (order.confirmedPrice > 0L) {
                itemsCard.addView(
                    tv(
                        "السعر النهائي المؤكد: ${Pricing.formatSdg(order.confirmedPrice)}",
                        15f, Design.GOLD_DEEP, bold = true
                    )
                )
            }
        }
        body.addView(itemsCard, fullWidth(itemsCard))

        // خريطة مرسومة: خدمتي والعميل والمندوب إن وجدت مواقعهم.
        val markers = mutableListOf<MapMarker>()
        val route = mutableListOf<GeoPoint>()
        if (order.hasProviderLocation) {
            val point = GeoPoint(order.providerLat, order.providerLng)
            markers.add(MapMarker(point, "خدمتي", MapMarkerKind.PROVIDER))
            route.add(point)
        }
        if (order.hasCourierLocation) {
            val point = GeoPoint(order.courierLat, order.courierLng)
            markers.add(MapMarker(point, "المندوب", MapMarkerKind.COURIER))
            route.add(point)
        }
        if (order.hasCustomerLocation) {
            val point = GeoPoint(order.customerLat, order.customerLng)
            markers.add(MapMarker(point, "العميل", MapMarkerKind.CUSTOMER))
            route.add(point)
        }
        if (markers.isNotEmpty()) {
            body.addView(sectionTitle("الموقع والمسار"))
            val map = DrawnMapView(this, markers, route)
            body.addView(map, fullWidth(map))
        }

        body.addView(sectionTitle("مراحل ${section.label}"))
        val stagesCard = cardBox()
        if (order.status == OrderStatus.CANCELLED) {
            stagesCard.addView(
                tv(
                    "أُلغي الطلب" +
                        if (order.cancelReason.isNotBlank()) ": ${order.cancelReason}" else ".",
                    15f, Design.RED, bold = true
                )
            )
        } else {
            ProtocolLogic.stageSequence(order).forEach { stage ->
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    layoutDirection = View.LAYOUT_DIRECTION_RTL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(0, dp(4), 0, dp(4))
                }
                row.addView(
                    iconBadge(
                        if (stage.reached) IconType.CHECK else IconType.CLOCK,
                        if (stage.current) Design.GOLD_SOFT
                        else if (stage.reached) Design.GREEN_SOFT else Design.SAND,
                        if (stage.current) Design.GOLD_DEEP
                        else if (stage.reached) Design.GREEN else Design.MUTED,
                        36
                    )
                )
                val texts = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    layoutDirection = View.LAYOUT_DIRECTION_RTL
                    setPadding(dp(10), 0, 0, 0)
                }
                texts.addView(
                    tv(
                        stage.label, 15f,
                        if (stage.reached) Design.INK else Design.MUTED,
                        bold = stage.current
                    )
                )
                row.addView(
                    texts,
                    LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                )
                stagesCard.addView(row)
            }
        }
        body.addView(stagesCard, fullWidth(stagesCard))

        // صورتا إثبات الاستلام والتسليم من المندوب مع وقتيهما،
        // ولا يظهر القسم إلا عند وصول إحداهما على الأقل.
        val pickupPhotoBlock = proofPhotoBlock(
            "صورة إثبات الاستلام", order.pickupPhoto, order.pickupPhotoAt
        )
        val deliveryPhotoBlock = proofPhotoBlock(
            "صورة إثبات التسليم", order.deliveryPhoto, order.deliveryPhotoAt
        )
        if (pickupPhotoBlock != null || deliveryPhotoBlock != null) {
            body.addView(sectionTitle("صور إثبات الاستلام والتسليم"))
            val photosCard = cardBox()
            pickupPhotoBlock?.let { photosCard.addView(it, fullWidth(it)) }
            deliveryPhotoBlock?.let { photosCard.addView(it, fullWidth(it)) }
            body.addView(photosCard, fullWidth(photosCard))
        }

        // أزرار مرحلة قسم الطلب فقط، بترتيبها: الأساسي أولًا
        // ثم البديل ثم الإلغاء/الرفض بلون الخطر.
        val actions = ProtocolLogic.actions(order)
        actions.forEachIndexed { index, spec ->
            val style = when {
                spec.action == ProviderProtocolAction.CANCEL ->
                    Design.BtnStyle.DANGER
                index == 0 -> Design.BtnStyle.PRIMARY
                else -> Design.BtnStyle.SOFT
            }
            val actionButton = btn(spec.label, style) {
                handleProtocolAction(order, spec)
            }
            body.addView(
                actionButton,
                fullWidth(actionButton, topMarginDp = if (index == 0) 16 else 10)
            )
        }
        if (actions.isEmpty() && order.status == OrderStatus.READY) {
            body.addView(
                tv(
                    when {
                        section == OrderSection.SCHOOL_TRANSPORT ->
                            "رحلة اليوم جاهزة وبانتظار السائق/المندوب."
                        order.hasCourier ->
                            "المندوب في طريقه لاستلام الطلب منك."
                        else ->
                            "الطلب جاهز وبانتظار مندوب توصيل يقبله ويستلمه منك."
                    },
                    14f, Design.GOLD_DEEP, bold = true
                ).apply {
                    gravity = Gravity.CENTER
                    setPadding(0, dp(16), 0, 0)
                }
            )
        }
        val refreshButton = btn("تحديث الطلب", Design.BtnStyle.SOFT) {
            refreshSingleOrder(order.serverId)
            toast("جارٍ تحديث الطلب…")
        }
        body.addView(refreshButton, fullWidth(refreshButton, topMarginDp = 10))

        page.addView(scrollPage(body))
        return page
    }

    // ---------- بيانات خدمتي ----------

    private fun serviceScreen(): View {
        screenKind = "service"
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }
        page.addView(
            tabHeader(
                "بيانات خدمتي",
                if (myProvider == null) {
                    "سجّل مطعمك أو بقالاتك أو خدمتك لتظهر للعملاء"
                } else {
                    "هذه البيانات يراها العميل كما كتبتها تمامًا"
                }
            )
        )
        val body = pageColumn()
        if (!settings.isSignedIn) {
            val prompt = signInPrompt("ادخل بحساب مقدم الخدمة لتسجل بيانات خدمتك وموقعها ورسوم توصيلها.")
            body.addView(prompt, fullWidth(prompt, topMarginDp = 8))
            page.addView(scrollPage(body))
            return page
        }

        val existing = myProvider
        val card = cardBox()

        card.addView(fieldLabel("نوع الخدمة"))
        val typeSpinner = spinner(
            ProviderType.values().map { it.label },
            ProviderType.values().indexOf(existing?.type ?: ProviderType.RESTAURANT)
        )
        card.addView(typeSpinner, fullWidth(typeSpinner))

        card.addView(fieldLabel("اسم الخدمة"))
        val nameInput = input(
            "مثال: مطعم النيل للأسماك",
            existing?.name ?: profile.name
        )
        card.addView(nameInput, fullWidth(nameInput))

        card.addView(fieldLabel("وصف قصير يظهر للعميل"))
        val descriptionInput = input(
            "مثال: أسماك نيلية طازجة ومشويات على الفحم",
            existing?.description ?: "",
            singleLine = false
        )
        card.addView(descriptionInput, fullWidth(descriptionInput))

        card.addView(fieldLabel("الحي"))
        val districtIndex = Catalog.areas.indexOf(
            existing?.district ?: profile.area
        ).coerceAtLeast(0)
        val districtSpinner = spinner(Catalog.areas, districtIndex)
        card.addView(districtSpinner, fullWidth(districtSpinner))

        card.addView(fieldLabel("العنوان بالتفصيل"))
        val addressInput = input(
            "الشارع وأقرب علامة معروفة",
            existing?.address ?: profile.address,
            singleLine = false
        )
        card.addView(addressInput, fullWidth(addressInput))

        card.addView(fieldLabel("رقم الهاتف"))
        val phoneInput = input(
            "رقم هاتف الخدمة",
            existing?.phone ?: profile.phone,
            InputType.TYPE_CLASS_PHONE
        )
        card.addView(phoneInput, fullWidth(phoneInput))

        val moneyRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }
        val feeColumn = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }
        feeColumn.addView(fieldLabel("رسوم التوصيل (ج.س)"))
        val feeInput = input(
            "مثال: 3000",
            if (existing != null) existing.deliveryFee.toString() else "",
            InputType.TYPE_CLASS_NUMBER
        )
        feeColumn.addView(feeInput, fullWidth(feeInput))
        val minColumn = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }
        minColumn.addView(fieldLabel("الحد الأدنى للطلب (ج.س)"))
        val minInput = input(
            "مثال: 10000",
            if (existing != null) existing.minOrder.toString() else "",
            InputType.TYPE_CLASS_NUMBER
        )
        minColumn.addView(minInput, fullWidth(minInput))
        moneyRow.addView(
            feeColumn,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        val minParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        minParams.marginStart = dp(10)
        moneyRow.addView(minColumn, minParams)
        card.addView(moneyRow, fullWidth(moneyRow))

        card.addView(fieldLabel("حالة الخدمة الآن"))
        var openNow = existing?.open ?: true
        card.addView(
            chipGroup(listOf("مفتوح للطلبات", "مغلق مؤقتًا"), if (openNow) 0 else 1) { index ->
                openNow = index == 0
            }
        )

        card.addView(fieldLabel("موقع الخدمة على الخريطة"))
        val initialLat = existing?.lat ?: profile.latitude
        val initialLng = existing?.lng ?: profile.longitude
        val latInput = input(
            "خط العرض، مثال: 15.5007",
            if (initialLat != 0.0) initialLat.toString() else "",
            InputType.TYPE_CLASS_NUMBER or
                InputType.TYPE_NUMBER_FLAG_DECIMAL or
                InputType.TYPE_NUMBER_FLAG_SIGNED
        )
        card.addView(latInput, fullWidth(latInput))
        val lngInput = input(
            "خط الطول، مثال: 32.5599",
            if (initialLng != 0.0) initialLng.toString() else "",
            InputType.TYPE_CLASS_NUMBER or
                InputType.TYPE_NUMBER_FLAG_DECIMAL or
                InputType.TYPE_NUMBER_FLAG_SIGNED
        )
        card.addView(lngInput, fullWidth(lngInput, topMarginDp = 10))
        val locationButton = btn("التقاط موقعي الحالي", Design.BtnStyle.SOFT) {
            requestDeviceLocation { point ->
                if (point != null && point.isValid) {
                    latInput.setText(point.lat.toString())
                    lngInput.setText(point.lng.toString())
                    toast("التُقط موقع خدمتك، احفظ البيانات لتثبيته.")
                } else {
                    toast("تعذر التقاط الموقع، اكتب الإحداثيات يدويًا إن عرفتها.")
                }
            }
        }
        card.addView(locationButton, fullWidth(locationButton, topMarginDp = 10))
        if (existing != null && existing.hasLocation) {
            card.addView(spacer(12))
            val map = DrawnMapView(
                this,
                listOf(MapMarker(existing.location, existing.name, MapMarkerKind.PROVIDER))
            )
            card.addView(map, fullWidth(map))
        }

        val saveButton = btn(
            if (existing == null) "نشر خدمتي للعملاء" else "حفظ بيانات خدمتي"
        ) {
            saveService(
                type = ProviderType.values()[typeSpinner.selectedItemPosition],
                name = nameInput.text.toString().trim(),
                description = descriptionInput.text.toString().trim(),
                district = Catalog.areas[districtSpinner.selectedItemPosition],
                address = addressInput.text.toString().trim(),
                phone = phoneInput.text.toString().trim(),
                deliveryFeeText = feeInput.text.toString(),
                minOrderText = minInput.text.toString(),
                open = openNow,
                latText = latInput.text.toString(),
                lngText = lngInput.text.toString()
            )
        }
        card.addView(saveButton, fullWidth(saveButton, topMarginDp = 16))
        body.addView(card, fullWidth(card, topMarginDp = 4))

        if (existing != null) {
            val productsButton = btn("إدارة أصنافي وأسعاري", Design.BtnStyle.ACCENT) {
                replaceRoot(Tab.PRODUCTS) { productsScreen() }
            }
            body.addView(productsButton, fullWidth(productsButton, topMarginDp = 12))
        }

        page.addView(scrollPage(body))
        return page
    }

    private fun saveService(
        type: ProviderType,
        name: String,
        description: String,
        district: String,
        address: String,
        phone: String,
        deliveryFeeText: String,
        minOrderText: String,
        open: Boolean,
        latText: String,
        lngText: String
    ) {
        if (!canActOrWarn()) return
        val deliveryFee = if (deliveryFeeText.isBlank()) 0L else parseMoney(deliveryFeeText)
        val minOrder = if (minOrderText.isBlank()) 0L else parseMoney(minOrderText)
        val lat = if (latText.isBlank()) 0.0 else parseCoordinate(latText)
        val lng = if (lngText.isBlank()) 0.0 else parseCoordinate(lngText)
        when {
            name.isBlank() -> toast("اكتب اسم خدمتك كما سيظهر للعميل.")
            phone.isBlank() -> toast("اكتب رقم هاتف خدمتك.")
            deliveryFee == null || deliveryFee < 0L ->
                toast("رسوم التوصيل رقم صحيح بالجنيه، أو اتركها فارغة لصفر.")
            minOrder == null || minOrder < 0L ->
                toast("الحد الأدنى رقم صحيح بالجنيه، أو اتركه فارغًا لصفر.")
            lat == null || lng == null ->
                toast("الإحداثيات أرقام عشرية، أو اتركها فارغة والتقط موقعك.")
            (lat == 0.0) != (lng == 0.0) ->
                toast("اكتب خط العرض وخط الطول معًا، أو اتركهما فارغين.")
            lat != 0.0 && !GeoPoint(lat, lng).isValid ->
                toast("الإحداثيات خارج حدود الخريطة، راجعها.")
            else -> {
                val now = System.currentTimeMillis()
                val existing = myProvider
                val provider = Provider(
                    id = settings.uid,
                    ownerId = settings.uid,
                    name = name,
                    type = type,
                    description = description,
                    district = district,
                    address = address,
                    phone = phone,
                    deliveryFee = deliveryFee!!,
                    minOrder = minOrder!!,
                    open = open,
                    lat = lat!!,
                    lng = lng!!,
                    createdAt = existing?.createdAt?.takeIf { it > 0L } ?: now,
                    updatedAt = now
                )
                toast("جارٍ حفظ بيانات خدمتك…")
                runAsync({
                    FirebaseClient(settings).saveMyProvider(provider, isNew = existing == null)
                    local.saveSettings(settings)
                    null
                }) { error ->
                    if (error == null) {
                        myProvider = provider
                        profile.name = name
                        profile.phone = phone
                        profile.area = district
                        profile.address = address
                        profile.latitude = lat
                        profile.longitude = lng
                        local.saveProfile(profile)
                        toast("تم حفظ خدمتك، وهي ظاهرة الآن للعملاء بتفاصيلها وموقعها.")
                        refresh()
                    } else {
                        toast(error)
                    }
                }
            }
        }
    }

    // ---------- أصنافي ----------

    private fun productsScreen(): View {
        screenKind = "products"
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }
        page.addView(
            tabHeader(
                "أصنافي",
                when {
                    !settings.isSignedIn -> "سجّل الدخول لإدارة أصنافك وأسعارك"
                    myProvider == null -> "سجّل بيانات خدمتك أولًا ثم أضف أصنافك"
                    else -> "أصناف ${myProvider?.name} وأسعارها كما يراها العميل"
                }
            )
        )
        val body = pageColumn()
        if (!settings.isSignedIn) {
            val prompt = signInPrompt("ادخل بحساب مقدم الخدمة لتضيف أطباقك أو بضاعتك وأسعارها.")
            body.addView(prompt, fullWidth(prompt, topMarginDp = 8))
        } else if (myProvider == null) {
            val promptCard = cardBox()
            promptCard.addView(
                tv(
                    "قبل الأصناف سجّل بيانات خدمتك: الاسم والنوع والحي " +
                        "ورسوم التوصيل والموقع، حتى يعرف العميل من يطلب منه.",
                    15f, Design.MUTED
                ).apply { gravity = Gravity.CENTER }
            )
            val setupButton = btn("تسجيل بيانات خدمتي") {
                replaceRoot(Tab.SERVICE) { serviceScreen() }
            }
            promptCard.addView(setupButton, fullWidth(setupButton, topMarginDp = 14))
            body.addView(promptCard, fullWidth(promptCard, topMarginDp = 8))
        } else {
            val addButton = btn("إضافة صنف جديد", Design.BtnStyle.ACCENT) {
                go { productEditScreen(null) }
            }
            body.addView(addButton, fullWidth(addButton, topMarginDp = 4))
            if (myProducts.isEmpty()) {
                body.addView(spacer(28))
                body.addView(iconBadge(IconType.BASKET, Design.SAND, Design.GOLD_DEEP, 84).apply {
                    layoutParams = LinearLayout.LayoutParams(dp(84), dp(84)).apply {
                        gravity = Gravity.CENTER_HORIZONTAL
                    }
                })
                body.addView(spacer(12))
                body.addView(
                    tv(
                        "لسه ما أضفت أصنافًا. أضف أطباقك أو بضاعتك بأسعارها " +
                            "حتى يستطيع العميل الطلب منك.",
                        15f, Design.MUTED
                    ).apply { gravity = Gravity.CENTER }
                )
            } else {
                myProducts.forEach { product ->
                    val card = productCard(product)
                    body.addView(card, fullWidth(card, topMarginDp = 10))
                }
            }
        }
        page.addView(scrollPage(body))
        return page
    }

    private fun productCard(product: ProviderProduct): View {
        val card = cardBox()
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            gravity = Gravity.CENTER_VERTICAL
        }
        val texts = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }
        texts.addView(tv(product.name, 16f, Design.INK, bold = true))
        if (product.category.isNotBlank()) {
            texts.addView(tv(product.category, 12f, Design.GOLD_DEEP, bold = true))
        }
        if (product.description.isNotBlank()) {
            texts.addView(tv(product.description, 13f, Design.MUTED))
        }
        texts.addView(tv(Pricing.formatSdg(product.price), 15f, Design.GREEN, bold = true))
        row.addView(
            texts,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        row.addView(
            tv(
                if (product.available) "متاح" else "غير متاح",
                12f,
                if (product.available) Design.GREEN else Design.RED,
                bold = true
            ).apply {
                background = Design.pill(
                    this@MainActivity,
                    if (product.available) Design.GREEN_SOFT else Design.RED_SOFT
                )
                setPadding(dp(12), dp(5), dp(12), dp(5))
                gravity = Gravity.CENTER
            }
        )
        card.addView(row)

        val actions = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }
        val editButton = btn("تعديل", Design.BtnStyle.SOFT) {
            go { productEditScreen(product.id) }
        }
        val toggleButton = btn(
            if (product.available) "إخفاء" else "إظهار",
            Design.BtnStyle.GHOST
        ) {
            toggleProduct(product)
        }
        val deleteButton = btn("حذف", Design.BtnStyle.DANGER) {
            confirm("حذف الصنف", "سيُحذف «${product.name}» نهائيًا من أصنافك. متأكد؟") {
                deleteProduct(product)
            }
        }
        actions.addView(
            editButton,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        val toggleParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        toggleParams.marginStart = dp(8)
        actions.addView(toggleButton, toggleParams)
        val deleteParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        deleteParams.marginStart = dp(8)
        actions.addView(deleteButton, deleteParams)
        card.addView(actions, fullWidth(actions, topMarginDp = 12))
        return card
    }

    private fun toggleProduct(product: ProviderProduct) {
        if (!canActOrWarn()) return
        val updated = product.copy(
            available = !product.available,
            updatedAt = System.currentTimeMillis()
        )
        runAsync({
            FirebaseClient(settings).updateProduct(updated)
            local.saveSettings(settings)
            null
        }) { error ->
            if (error == null) {
                myProducts = myProducts.map { if (it.id == updated.id) updated else it }
                toast(if (updated.available) "صار الصنف متاحًا للعملاء." else "أُخفي الصنف عن العملاء.")
                refresh()
            } else {
                toast(error)
            }
        }
    }

    private fun deleteProduct(product: ProviderProduct) {
        if (!canActOrWarn()) return
        runAsync({
            FirebaseClient(settings).deleteProduct(product.id)
            local.saveSettings(settings)
            null
        }) { error ->
            if (error == null) {
                myProducts = myProducts.filter { it.id != product.id }
                toast("حُذف الصنف.")
                refresh()
            } else {
                toast(error)
            }
        }
    }

    /** إضافة صنف جديد أو تعديل صنف قائم. */
    private fun productEditScreen(productId: String?): View {
        screenKind = "productEdit"
        val existing = myProducts.firstOrNull { it.id == productId }
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }
        page.addView(
            backHeader(
                if (existing == null) "إضافة صنف" else "تعديل صنف",
                myProvider?.name ?: ""
            )
        )
        val body = pageColumn()
        val card = cardBox()

        card.addView(fieldLabel("اسم الصنف"))
        val nameInput = input(
            "مثال: سمك نيل مقلي، أو سكر 10 كيلو",
            existing?.name ?: ""
        )
        card.addView(nameInput, fullWidth(nameInput))

        card.addView(fieldLabel("وصف قصير"))
        val descriptionInput = input(
            "مثال: يقدم مع الرز والسلطة، أو عبوة عائلية",
            existing?.description ?: "",
            singleLine = false
        )
        card.addView(descriptionInput, fullWidth(descriptionInput))

        card.addView(fieldLabel("القسم"))
        val categoryInput = input(
            "مثال: أطباق رئيسية، مشروبات، خضار وفواكه",
            existing?.category ?: ""
        )
        card.addView(categoryInput, fullWidth(categoryInput))

        card.addView(fieldLabel("السعر بالجنيه السوداني"))
        val priceInput = input(
            "مثال: 15000",
            if (existing != null) existing.price.toString() else "",
            InputType.TYPE_CLASS_NUMBER
        )
        card.addView(priceInput, fullWidth(priceInput))

        card.addView(fieldLabel("الإتاحة للعملاء"))
        var available = existing?.available ?: true
        card.addView(
            chipGroup(listOf("متاح", "غير متاح"), if (available) 0 else 1) { index ->
                available = index == 0
            }
        )

        val saveButton = btn(if (existing == null) "إضافة الصنف" else "حفظ التعديل") {
            saveProduct(
                existing = existing,
                name = nameInput.text.toString().trim(),
                description = descriptionInput.text.toString().trim(),
                category = categoryInput.text.toString().trim(),
                priceText = priceInput.text.toString(),
                available = available
            )
        }
        card.addView(saveButton, fullWidth(saveButton, topMarginDp = 16))
        body.addView(card, fullWidth(card, topMarginDp = 4))
        page.addView(scrollPage(body))
        return page
    }

    private fun saveProduct(
        existing: ProviderProduct?,
        name: String,
        description: String,
        category: String,
        priceText: String,
        available: Boolean
    ) {
        if (!canActOrWarn()) return
        val provider = myProvider
        val price = parseMoney(priceText)
        when {
            provider == null -> toast("سجّل بيانات خدمتك أولًا.")
            name.isBlank() -> toast("اكتب اسم الصنف.")
            price == null || price < 0L -> toast("السعر رقم صحيح بالجنيه.")
            else -> {
                val now = System.currentTimeMillis()
                val product = ProviderProduct(
                    id = existing?.id ?: "",
                    providerId = settings.uid,
                    providerName = provider!!.name,
                    providerType = provider!!.type.serverValue,
                    category = category,
                    name = name,
                    description = description,
                    price = price!!,
                    available = available,
                    createdAt = existing?.createdAt?.takeIf { it > 0L } ?: now,
                    updatedAt = now
                )
                toast("جارٍ حفظ الصنف…")
                runAsync({
                    val client = FirebaseClient(settings)
                    if (existing == null) {
                        val newId = client.createProduct(product)
                        myProducts = (myProducts + product.copy(id = newId))
                            .sortedWith(compareBy({ it.category }, { it.name }))
                    } else {
                        client.updateProduct(product)
                        myProducts = myProducts.map { if (it.id == product.id) product else it }
                    }
                    local.saveSettings(settings)
                    null
                }) { error ->
                    if (error == null) {
                        toast("تم حفظ الصنف، وهو ظاهر للعملاء بسعره.")
                        onBackPressed()
                    } else {
                        toast(error)
                    }
                }
            }
        }
    }

    // ---------- حسابي ----------

    private fun accountScreen(): View {
        screenKind = "account"
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }
        page.addView(
            tabHeader(
                "حسابي",
                if (settings.isSignedIn) {
                    "مسجل الدخول كمقدم خدمة: ${settings.email}"
                } else {
                    "ادخل كمقدم خدمة وسجّل خدمتك وأصنافك"
                }
            )
        )
        val body = pageColumn()

        body.addView(sectionTitle("حسابك في خدماتنا — مقدم الخدمة"))
        val accountCard = cardBox()
        if (settings.isSignedIn) {
            accountCard.addView(
                tv("أهلًا بيك، أنت مسجل الدخول", 15f, Design.GREEN, bold = true)
            )
            accountCard.addView(
                tv(
                    "خدمتك وأصنافك وطلباتك الواردة محفوظة في حسابك " +
                        "${settings.email}، وتظهر لك من أي جهاز تسجل منه.",
                    13f, Design.MUTED
                )
            )
            if (myProvider != null) {
                accountCard.addView(spacer(8))
                accountCard.addView(
                    tv(
                        "خدمتك: ${myProvider?.name} — ${myProvider?.type?.label} — " +
                            if (myProvider?.open == true) "مفتوح للطلبات" else "مغلق مؤقتًا",
                        14f, Design.INK, bold = true
                    )
                )
            }
            val signOutButton = btn("تسجيل الخروج", Design.BtnStyle.GHOST) {
                signOut()
            }
            accountCard.addView(signOutButton, fullWidth(signOutButton, topMarginDp = 12))
        } else {
            accountCard.addView(
                tv(
                    "أنشئ حساب مقدم خدمة أو سجّل الدخول لتسجل مطعمك أو " +
                        "بقالاتك أو صيدليتك أو خدمة ترحيلك، وتضيف أصنافك " +
                        "وأسعارك ورسوم توصيلك وموقعك، وتستقبل طلبات العملاء.",
                    13f, Design.MUTED
                )
            )
            val emailInput = input(
                "البريد الإلكتروني", settings.email,
                InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS
            )
            accountCard.addView(emailInput, fullWidth(emailInput, topMarginDp = 12))
            val passwordInput = input(
                "كلمة المرور (6 أحرف على الأقل)", "",
                InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            )
            accountCard.addView(passwordInput, fullWidth(passwordInput, topMarginDp = 10))
            val authRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutDirection = View.LAYOUT_DIRECTION_RTL
            }
            val signInButton = btn("تسجيل الدخول") {
                authenticate(emailInput, passwordInput, signUp = false)
            }
            val signUpButton = btn("إنشاء حساب", Design.BtnStyle.ACCENT) {
                authenticate(emailInput, passwordInput, signUp = true)
            }
            authRow.addView(
                signInButton,
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            )
            val signUpParams = LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f
            )
            signUpParams.marginStart = dp(10)
            authRow.addView(signUpButton, signUpParams)
            accountCard.addView(authRow, fullWidth(authRow, topMarginDp = 12))
        }
        body.addView(accountCard, fullWidth(accountCard))

        body.addView(sectionTitle("بياناتي الشخصية"))
        val profileCard = cardBox()
        val nameInput = input("الاسم الكامل", profile.name)
        profileCard.addView(nameInput, fullWidth(nameInput))
        val phoneInput = input("رقم الهاتف", profile.phone, InputType.TYPE_CLASS_PHONE)
        profileCard.addView(phoneInput, fullWidth(phoneInput, topMarginDp = 10))
        profileCard.addView(fieldLabel("الحي"))
        val areaIndex = Catalog.areas.indexOf(profile.area).coerceAtLeast(0)
        val areaSpinner = spinner(Catalog.areas, areaIndex)
        profileCard.addView(areaSpinner, fullWidth(areaSpinner))
        val saveProfileButton = btn("حفظ بياناتي") {
            profile.name = nameInput.text.toString().trim()
            profile.phone = phoneInput.text.toString().trim()
            profile.area = Catalog.areas[areaSpinner.selectedItemPosition]
            local.saveProfile(profile)
            if (settings.isSignedIn) {
                runAsync({
                    FirebaseClient(settings).updateMemberProfile(profile)
                    local.saveSettings(settings)
                    null
                }) { /* الحفظ المحلي تم؛ المزامنة تحاول مجددًا لاحقًا */ }
            }
            toast("تم حفظ بياناتك.")
        }
        profileCard.addView(saveProfileButton, fullWidth(saveProfileButton, topMarginDp = 14))
        body.addView(profileCard, fullWidth(profileCard))

        body.addView(sectionTitle("حول التطبيق"))
        val aboutCard = cardBox()
        val aboutRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            gravity = Gravity.CENTER_VERTICAL
        }
        aboutRow.addView(iconBadge(IconType.CLOCHE, Design.GREEN_SOFT, Design.GREEN, 52))
        val aboutTexts = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setPadding(dp(12), 0, 0, 0)
        }
        aboutTexts.addView(
            tv("خدماتنا — تطبيق مقدم الخدمة", 15f, Design.INK, bold = true)
        )
        aboutTexts.addView(tv("الإصدار 1.0.4", 12f, Design.MUTED))
        aboutRow.addView(
            aboutTexts,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        aboutCard.addView(aboutRow)
        aboutCard.addView(spacer(10))
        aboutCard.addView(
            tv(
                "© 2026 وقاص عباس جاويش التوم — جميع الحقوق محفوظة.\n" +
                    "المالك: وقاص عباس جاويش التوم\n" +
                    "البريد: wjaweesh@gmail.com\n" +
                    "الهاتف: +966545237041",
                13f, Design.MUTED
            )
        )
        body.addView(aboutCard, fullWidth(aboutCard))

        page.addView(scrollPage(body))
        return page
    }

    /** شاشة التجميد/الحذف: تمنع العمل حتى قرار الإدارة. */
    private fun frozenScreen(): View {
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            gravity = Gravity.CENTER
            setPadding(dp(28), dp(28), dp(28), dp(28))
        }
        page.addView(
            iconBadge(IconType.USER, Design.RED_SOFT, Design.RED, 84).apply {
                layoutParams = LinearLayout.LayoutParams(dp(84), dp(84)).apply {
                    gravity = Gravity.CENTER_HORIZONTAL
                }
            }
        )
        page.addView(spacer(18))
        page.addView(
            tv(
                if (memberDeleted) MemberLogic.DELETED_MESSAGE
                else MemberLogic.FROZEN_MESSAGE,
                18f, Design.INK, bold = true
            ).apply { gravity = Gravity.CENTER }
        )
        page.addView(spacer(10))
        page.addView(
            tv(
                "لا يمكن استقبال طلبات أو تعديل خدمتك وأصنافك الآن. " +
                    "بياناتك وطلباتك السابقة محفوظة كما هي.",
                14f, Design.MUTED
            ).apply { gravity = Gravity.CENTER }
        )
        val recheckButton = btn("تحقق مجددًا", Design.BtnStyle.SOFT) {
            checkMemberStatus(showResult = true)
        }
        page.addView(recheckButton, fullWidth(recheckButton, topMarginDp = 24))
        val signOutButton = btn("تسجيل الخروج", Design.BtnStyle.GHOST) {
            signOut()
        }
        page.addView(signOutButton, fullWidth(signOutButton, topMarginDp = 10))
        return page
    }

    private fun signOut() {
        FirebaseClient(settings).signOut()
        local.saveSettings(settings)
        memberStatus = MemberStatus.UNKNOWN
        memberDeleted = false
        myProvider = null
        myProducts = emptyList()
        incomingOrders = mutableListOf()
        dataLoadAttempted = false
        resetOrderEventBaseline()
        eventDialog?.dismiss()
        eventDialog = null
        stopOrdersAutoRefresh()
        toast("تم تسجيل الخروج.")
        replaceRoot(Tab.ACCOUNT) { accountScreen() }
    }

    /** بوابة العمل: المجمّد والمحذوف لا يكملان، وغير المسجل يسجل أولًا. */
    private fun canActOrWarn(): Boolean {
        return when {
            !settings.isSignedIn -> {
                toast("سجّل الدخول كمقدم خدمة أولًا.")
                replaceRoot(Tab.ACCOUNT) { accountScreen() }
                false
            }
            memberDeleted -> {
                toast(MemberLogic.DELETED_MESSAGE)
                false
            }
            !MemberLogic.canPlaceOrders(memberStatus) -> {
                toast(MemberLogic.FROZEN_MESSAGE)
                refresh()
                false
            }
            else -> true
        }
    }

    /**
     * يزامن مستند العضو كنوع provider ويقرأ حالته من الإدارة.
     * تعذر الاتصال لا يحبس المقدم؛ تبقى آخر حالة معروفة.
     */
    private fun checkMemberStatus(showResult: Boolean = false) {
        if (!settings.isSignedIn) return
        runAsync({
            val member = FirebaseClient(settings).syncMember(
                profile, local.wasMemberRegistered(settings.uid)
            )
            if (member != null) {
                local.markMemberRegistered(settings.uid)
                memberStatus = member.status
                memberDeleted = false
            } else {
                memberDeleted = true
            }
            local.saveSettings(settings)
            null
        }) { error ->
            if (error == null) {
                if (showResult && !memberDeleted &&
                    !MemberLogic.isFrozen(memberStatus)
                ) {
                    toast("حسابك يعمل من جديد، أهلًا بيك.")
                }
                if (!memberDeleted && !MemberLogic.isFrozen(memberStatus)) {
                    loadAll()
                    // فك التجميد أثناء الواجهة يعيد نبضات الطلبات؛
                    // الحارس يمنع جلبًا فوق تحميل شامل جارٍ.
                    startOrdersAutoRefresh(immediate = true)
                } else {
                    stopOrdersAutoRefresh()
                }
                refresh()
            } else if (showResult) {
                toast(error)
            }
        }
    }

    private fun authenticate(emailInput: EditText, passwordInput: EditText, signUp: Boolean) {
        val email = emailInput.text.toString().trim()
        val password = passwordInput.text.toString()
        when {
            !email.contains("@") || !email.contains(".") ->
                toast("اكتب بريدًا إلكترونيًا صحيحًا.")
            password.length < 6 ->
                toast("كلمة المرور 6 أحرف على الأقل.")
            else -> {
                toast(if (signUp) "جارٍ إنشاء حساب مقدم الخدمة…" else "جارٍ تسجيل الدخول…")
                runAsync({
                    val client = FirebaseClient(settings)
                    if (signUp) client.signUp(email, password) else client.signIn(email, password)
                    val member = client.syncMember(
                        profile, local.wasMemberRegistered(settings.uid)
                    )
                    if (member != null) {
                        local.markMemberRegistered(settings.uid)
                        memberStatus = member.status
                        memberDeleted = false
                    } else {
                        memberDeleted = true
                    }
                    local.saveSettings(settings)
                    null
                }) { error ->
                    if (error == null) {
                        if (!memberDeleted && !MemberLogic.isFrozen(memberStatus)) {
                            toast("أهلًا بيك، تم تسجيل الدخول كمقدم خدمة.")
                            dataLoadAttempted = false
                            // أول تحميل بعد الدخول خط أساس صامت.
                            resetOrderEventBaseline()
                            loadAll(force = true) {
                                if (myProvider == null) {
                                    toast("سجّل بيانات خدمتك لتظهر للعملاء وتصلك الطلبات.")
                                    replaceRoot(Tab.SERVICE) { serviceScreen() }
                                } else {
                                    replaceRoot(Tab.ORDERS) { ordersScreen() }
                                }
                            }
                            // نبضات الطلبات تبدأ من اكتمال التحميل
                            // الشامل، فلا جلب مكرر فوقه.
                        } else {
                            stopOrdersAutoRefresh()
                        }
                        refresh()
                    } else {
                        toast(error)
                    }
                }
            }
        }
    }
}
