package com.luxysiv.puretube.ui.base

import android.Manifest
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.view.View
import android.widget.ImageView
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import androidx.core.widget.ImageViewCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.google.android.material.snackbar.Snackbar
import com.luxysiv.puretube.R
import com.luxysiv.puretube.ui.adaptive.WindowWidthClass
import com.luxysiv.puretube.ui.adaptive.windowWidthClassForWidth
import com.luxysiv.puretube.ui.navigation.AppTab
import com.luxysiv.puretube.ui.navigation.PageNavigator
import com.luxysiv.puretube.ui.scaffold.MiniPlayerView
import java.lang.ref.WeakReference
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * Khung chung cho mọi trang có thanh điều hướng và mini player.
 *
 * Mỗi trang vẫn là một Activity riêng với ViewModel riêng; lớp này chỉ chứa
 * phần giao diện lặp lại (snackbar, mini player, bottom bar/rail/drawer).
 *
 * Giai đoạn 6 của quá trình chuyển sang XML View: toàn bộ giao diện đã là View
 * native, khung trang chỉ còn thanh điều hướng, snackbar và mini player dùng
 * chung; mỗi trang tự cung cấp nội dung qua [createPageView].
 */
abstract class PageActivity : AppCompatActivity() {

    protected abstract val viewModel: PureTubeViewModel

    protected abstract val currentTab: AppTab

    /** Trả về nội dung native của trang (View/XML). */
    protected abstract fun createPageView(): View

    private lateinit var pageRoot: View
    private lateinit var pageMain: View
    private lateinit var contentContainer: android.view.ViewGroup
    private lateinit var sideNav: View
    private lateinit var rail: View
    private lateinit var drawer: View
    private lateinit var bottomNav: View
    private lateinit var miniPlayer: MiniPlayerView

    private var widthClass = WindowWidthClass.Compact
    private var snackbar: Snackbar? = null

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* Từ chối vẫn phát được, chỉ thiếu notification điều khiển */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_page)

        bindShellViews()
        bindNavigation()
        applyResponsiveLayout()
        applyWindowInsets()
        setUpPageContent()
        setUpMiniPlayer()
        collectUiState()

        requestNotificationPermissionOnce()
        registerBackNavigation()
    }

    private fun bindShellViews() {
        pageRoot = findViewById(R.id.page_root)
        pageMain = findViewById(R.id.page_main)
        contentContainer = findViewById(R.id.page_content_container)
        sideNav = findViewById(R.id.page_side_nav)
        rail = findViewById(R.id.page_rail)
        drawer = findViewById(R.id.page_drawer)
        bottomNav = findViewById(R.id.page_bottom_nav)
        miniPlayer = findViewById(R.id.page_mini_player)
    }

    private fun setUpPageContent() {
        val nativeView = createPageView()
        contentContainer.addView(
            nativeView,
            android.view.ViewGroup.LayoutParams.MATCH_PARENT,
            android.view.ViewGroup.LayoutParams.MATCH_PARENT
        )
    }

    private fun setUpMiniPlayer() {
        miniPlayer.attachToLifecycle(this)
        miniPlayer.bindPlayer(viewModel.player)
        miniPlayer.onExpand = {
            PageNavigator.openPlayer(this, fromMiniPlayer = true)
        }
        miniPlayer.onTogglePlayPause = viewModel::togglePlayPause
        miniPlayer.onNext = { viewModel.playNextVideo(force = true) }
        miniPlayer.onClose = viewModel::closePlayer
    }

    /**
     * Vị trí khung video của mini player trên màn hình, dùng làm đích cho hiệu
     * ứng thu nhỏ trình phát. Trả về null khi mini player chưa hiển thị hoặc
     * chưa được đo (PlayerActivity sẽ tự ước lượng vị trí dự phòng).
     */
    /** Phát video và mở trình phát (dùng chung cho các trang nội dung). */
    protected fun playAndOpenPlayer(video: com.luxysiv.puretube.data.model.VideoItem) {
        viewModel.playVideo(video)
        PageNavigator.openPlayer(this)
    }

    /** Phát mix và mở trình phát (dùng chung cho các trang nội dung). */
    protected fun playMixAndOpenPlayer(mix: com.luxysiv.puretube.data.model.MixPlaylist) {
        viewModel.playHomeMix(mix)
        PageNavigator.openPlayer(this)
    }

    fun miniPlayerVideoBoundsOnScreen(): Rect? {
        if (miniPlayer.visibility != View.VISIBLE) return null
        val target = miniPlayer.findViewById<View>(R.id.mini_player_video_container)
            ?: return null
        if (target.width <= 0 || target.height <= 0) return null
        val location = IntArray(2)
        target.getLocationOnScreen(location)
        return Rect(
            location[0],
            location[1],
            location[0] + target.width,
            location[1] + target.height
        )
    }

    /**
     * Ảnh chụp nội dung trang để làm nền cho hiệu ứng thu nhỏ.
     *
     * Trang xem nằm trên một cửa sổ đục nên khi nội dung mờ dần sẽ lộ nền
     * trắng của theme. Ảnh chụp này giúp hiệu ứng trông như đang thu nhỏ về
     * đúng trang phía sau, giống YouTube.
     *
     * Chụp ở nửa độ phân giải vì ảnh chỉ hiện trong lúc thu nhỏ và nằm sau
     * khung video, không cần sắc nét.
     */
    fun minimizeBackdrop(): Bitmap? {
        val decor = window?.decorView ?: return null
        val width = decor.width
        val height = decor.height
        if (width <= 0 || height <= 0) return null
        val scale = 0.5f
        // TextureView không vẽ được vào canvas phần mềm; ẩn khung video của
        // mini player khi chụp để tránh lỗi và để lộ nền đen của thumbnail.
        val videoContainer =
            miniPlayer.findViewById<View>(R.id.mini_player_video_container)
        val previousVisibility = videoContainer?.visibility
        videoContainer?.visibility = View.INVISIBLE
        return try {
            val bitmap = Bitmap.createBitmap(
                (width * scale).toInt().coerceAtLeast(1),
                (height * scale).toInt().coerceAtLeast(1),
                Bitmap.Config.RGB_565
            )
            val canvas = Canvas(bitmap)
            // Phòng trường hợp view con không vẽ được, nền vẫn là màu trang.
            canvas.drawColor(ContextCompat.getColor(this, R.color.pure_background))
            canvas.scale(scale, scale)
            decor.draw(canvas)
            bitmap
        } catch (_: Throwable) {
            null
        } finally {
            if (previousVisibility != null) videoContainer?.visibility = previousVisibility
        }
    }

    private fun collectUiState() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    viewModel.playerState.collect { state ->
                        // Player có thể được tạo lại khi engine khởi động; gắn
                        // lại nếu cần trước khi render trạng thái mới.
                        miniPlayer.bindPlayer(viewModel.player)
                        miniPlayer.visibility =
                            if (state.currentVideo != null) View.VISIBLE else View.GONE
                        miniPlayer.render(state)
                    }
                }
                launch {
                    viewModel.position.collect { position ->
                        miniPlayer.setProgress(position.progressFraction)
                    }
                }
                launch {
                    viewModel.message.collect { text ->
                        if (text != null) {
                            showSnackbar(text)
                            viewModel.consumeMessage()
                        }
                    }
                }
            }
        }
    }

    private fun showSnackbar(text: String) {
        snackbar?.dismiss()
        val anchor = if (widthClass == WindowWidthClass.Compact) {
            bottomNav
        } else if (miniPlayer.visibility == View.VISIBLE) {
            miniPlayer
        } else {
            pageMain
        }
        snackbar = Snackbar.make(pageRoot, text, Snackbar.LENGTH_SHORT)
            .setAnchorView(anchor)
        snackbar?.show()
    }

    // ------------------------------------------------------------------
    // Điều hướng
    // ------------------------------------------------------------------

    private data class NavItem(
        val tab: AppTab,
        val rowId: Int,
        val iconId: Int,
        val labelId: Int,
        val iconRes: Int
    )

    private fun bottomNavItems(): List<NavItem> = listOf(
        NavItem(
            AppTab.HOME,
            R.id.bottom_nav_home,
            R.id.bottom_nav_home_icon,
            R.id.bottom_nav_home_label,
            R.drawable.ic_home
        ),
        NavItem(
            AppTab.SUBSCRIPTIONS,
            R.id.bottom_nav_subscriptions,
            R.id.bottom_nav_subscriptions_icon,
            R.id.bottom_nav_subscriptions_label,
            R.drawable.ic_subscriptions
        ),
        NavItem(
            AppTab.LIBRARY,
            R.id.bottom_nav_library,
            R.id.bottom_nav_library_icon,
            R.id.bottom_nav_library_label,
            R.drawable.ic_account_circle
        )
    )

    private fun railNavItems(): List<NavItem> = listOf(
        NavItem(
            AppTab.HOME,
            R.id.rail_nav_home,
            R.id.rail_nav_home_icon,
            R.id.rail_nav_home_label,
            R.drawable.ic_home
        ),
        NavItem(
            AppTab.SUBSCRIPTIONS,
            R.id.rail_nav_subscriptions,
            R.id.rail_nav_subscriptions_icon,
            R.id.rail_nav_subscriptions_label,
            R.drawable.ic_subscriptions
        ),
        NavItem(
            AppTab.LIBRARY,
            R.id.rail_nav_library,
            R.id.rail_nav_library_icon,
            R.id.rail_nav_library_label,
            R.drawable.ic_account_circle
        ),
        NavItem(
            AppTab.SETTINGS,
            R.id.rail_settings,
            R.id.rail_settings_icon,
            R.id.rail_settings_label,
            R.drawable.ic_settings
        )
    )

    private fun drawerNavItems(): List<NavItem> = listOf(
        NavItem(
            AppTab.HOME,
            R.id.drawer_nav_home,
            R.id.drawer_nav_home_icon,
            R.id.drawer_nav_home_label,
            R.drawable.ic_home
        ),
        NavItem(
            AppTab.SUBSCRIPTIONS,
            R.id.drawer_nav_subscriptions,
            R.id.drawer_nav_subscriptions_icon,
            R.id.drawer_nav_subscriptions_label,
            R.drawable.ic_subscriptions
        ),
        NavItem(
            AppTab.LIBRARY,
            R.id.drawer_nav_library,
            R.id.drawer_nav_library_icon,
            R.id.drawer_nav_library_label,
            R.drawable.ic_account_circle
        ),
        NavItem(
            AppTab.SETTINGS,
            R.id.drawer_settings,
            R.id.drawer_settings_icon,
            R.id.drawer_settings_label,
            R.drawable.ic_settings
        )
    )

    private fun bindNavigation() {
        bottomNavItems().forEach { item ->
            findViewById<View>(item.rowId).setOnClickListener { openTab(item.tab) }
        }
        railNavItems().forEach { item ->
            findViewById<View>(item.rowId).setOnClickListener { openTab(item.tab) }
        }
        drawerNavItems().forEach { item ->
            findViewById<View>(item.rowId).setOnClickListener { openTab(item.tab) }
        }
        findViewById<View>(R.id.rail_brand).setOnClickListener { openTab(AppTab.HOME) }
        findViewById<View>(R.id.drawer_brand).setOnClickListener { openTab(AppTab.HOME) }
    }

    private fun openTab(tab: AppTab) {
        if (tab != currentTab) PageNavigator.open(this, tab)
    }

    private fun updateNavigationSelection() {
        bottomNavItems().forEach { applyNavVisual(it, it.tab == currentTab, drawerRow = false) }
        railNavItems().forEach { applyNavVisual(it, it.tab == currentTab, drawerRow = false) }
        drawerNavItems().forEach { applyNavVisual(it, it.tab == currentTab, drawerRow = true) }
    }

    private fun applyNavVisual(item: NavItem, selected: Boolean, drawerRow: Boolean) {
        val color = ContextCompat.getColor(
            this,
            if (selected) R.color.pure_nav_selected else R.color.pure_nav_unselected
        )
        val icon = findViewById<ImageView>(item.iconId)
        icon.setImageResource(item.iconRes)
        ImageViewCompat.setImageTintList(icon, ColorStateList.valueOf(color))
        findViewById<TextView>(item.labelId).setTextColor(color)
        if (drawerRow) {
            findViewById<View>(item.rowId).setBackgroundResource(
                if (selected) R.drawable.bg_nav_item_selected else R.drawable.bg_nav_item
            )
        }
    }

    // ------------------------------------------------------------------
    // Bố cục thích ứng + system bar
    // ------------------------------------------------------------------

    private fun applyResponsiveLayout() {
        widthClass = windowWidthClassForWidth(resources.configuration.screenWidthDp)
        val wide = widthClass != WindowWidthClass.Compact

        sideNav.visibility = if (wide) View.VISIBLE else View.GONE
        bottomNav.visibility = if (wide) View.GONE else View.VISIBLE
        rail.visibility = if (widthClass == WindowWidthClass.Medium) View.VISIBLE else View.GONE
        drawer.visibility = if (widthClass == WindowWidthClass.Expanded) View.VISIBLE else View.GONE

        if (wide) {
            val widthRes = if (widthClass == WindowWidthClass.Expanded) {
                R.dimen.page_drawer_width
            } else {
                R.dimen.page_rail_width
            }
            val params = sideNav.layoutParams
            params.width = resources.getDimensionPixelSize(widthRes)
            sideNav.layoutParams = params
        }

        updateNavigationSelection()
        applyBarAppearance()
    }

    private fun applyBarAppearance() {
        val nightMode = (resources.configuration.uiMode and
            Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        WindowCompat.getInsetsController(window, pageRoot).apply {
            isAppearanceLightStatusBars = !nightMode
            isAppearanceLightNavigationBars = !nightMode
        }
    }

    private fun applyWindowInsets() {
        ViewCompat.setOnApplyWindowInsetsListener(pageRoot) { _, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            val railBase = dp(4)
            val drawerBase = dp(8)

            pageRoot.setPadding(bars.left, 0, bars.right, 0)
            contentContainer.updatePadding(top = bars.top)

            if (widthClass == WindowWidthClass.Compact) {
                pageMain.updatePadding(bottom = 0)
                bottomNav.updatePadding(bottom = bars.bottom)
                rail.updatePadding(top = railBase, bottom = railBase)
                drawer.updatePadding(top = drawerBase, bottom = drawerBase)
            } else {
                pageMain.updatePadding(bottom = bars.bottom)
                bottomNav.updatePadding(bottom = 0)
                rail.updatePadding(top = bars.top + railBase, bottom = bars.bottom + railBase)
                drawer.updatePadding(
                    top = bars.top + drawerBase,
                    bottom = bars.bottom + drawerBase
                )
            }
            insets
        }
        ViewCompat.requestApplyInsets(pageRoot)
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).roundToInt()

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        applyResponsiveLayout()
        ViewCompat.requestApplyInsets(pageRoot)
    }

    override fun onResume() {
        super.onResume()
        latestInstance = WeakReference(this)
    }

    override fun onDestroy() {
        if (latestInstance?.get() === this) latestInstance = null
        super.onDestroy()
    }

    // ------------------------------------------------------------------
    // Quyền thông báo + Back
    // ------------------------------------------------------------------

    /**
     * Giữ nguyên cách thoát của bản một-Activity cũ:
     * - Trang chủ: Back thoát hẳn ứng dụng (`finishAffinity` cũng dọn các trang
     *   còn nằm dưới trong task do chuyển tab bằng reorder-to-front).
     * - Cài đặt: quay về "Bạn"; các trang khác quay về Trang chủ.
     *
     * BackHandler trong từng màn (ví dụ xoá kết quả tìm kiếm) được ưu tiên vì
     * được đăng ký sau callback này.
     */
    private fun registerBackNavigation() {
        onBackPressedDispatcher.addCallback(
            this,
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    if (currentTab == AppTab.HOME) {
                        finishAffinity()
                        return
                    }
                    val parentTab =
                        if (currentTab == AppTab.SETTINGS) AppTab.LIBRARY else AppTab.HOME
                    PageNavigator.open(this@PageActivity, parentTab)
                    finish()
                }
            }
        )
    }

    private fun requestNotificationPermissionOnce() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        synchronized(notificationPermissionRequested) {
            if (notificationPermissionRequested.get()) return
            notificationPermissionRequested.set(true)
        }
        notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    companion object {
        /** Chỉ hỏi quyền thông báo một lần trong toàn bộ phiên app. */
        private val notificationPermissionRequested = java.util.concurrent.atomic.AtomicBoolean(false)

        /** Trang hiển thị gần nhất; xem [latestVisiblePage]. */
        private var latestInstance: WeakReference<PageActivity>? = null

        /**
         * Trang đang hiển thị gần nhất (chưa finish/destroy).
         *
         * [com.luxysiv.puretube.ui.player.PlayerActivity] dùng tham chiếu này để
         * đưa task chứa trang nền xuống dưới khi người dùng bấm nút PiP. PiP chỉ
         * ghim Activity trên cùng, nên nếu không đưa task xuống nền thì trang
         * phía sau sẽ lộ ra và ứng dụng trông như vẫn đang mở.
         */
        fun latestVisiblePage(): PageActivity? =
            latestInstance?.get()?.takeIf { !it.isFinishing && !it.isDestroyed }
    }
}
