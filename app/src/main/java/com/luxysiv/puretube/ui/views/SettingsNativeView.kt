package com.luxysiv.puretube.ui.views
import com.luxysiv.puretube.ui.adaptive.LayoutMetricsAwareView

import android.content.Context
import android.util.AttributeSet
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.materialswitch.MaterialSwitch
import com.luxysiv.puretube.BuildConfig
import com.luxysiv.puretube.R
import com.luxysiv.puretube.data.model.SponsorCategory
import com.luxysiv.puretube.data.model.SponsorMode
import com.luxysiv.puretube.player.PurePlayerState
import com.luxysiv.puretube.ui.adaptive.WindowWidthClass
import com.luxysiv.puretube.ui.adaptive.settingsColumnsForWidth
import com.luxysiv.puretube.ui.adaptive.windowWidthClassForWidth
import com.luxysiv.puretube.util.Formatters

/** Toàn bộ trạng thái cài đặt mà màn hình cần hiển thị. */
data class SettingsState(
    val isBackgroundPlayEnabled: Boolean = false,
    val isAutoNextEnabled: Boolean = false,
    val isAutoPiPEnabled: Boolean = false,
    val isResumeEnabled: Boolean = false,
    val isSponsorBlockEnabled: Boolean = true,
    val isSkipSilenceEnabled: Boolean = false,
    val sleepTimerMinutes: Int = 0,
    val playbackSpeed: Float = 1f,
    val playbackPitch: Float = 1f,
    val wifiQualityLabel: String = "",
    val mobileQualityLabel: String = "",
    val wifiQualityHeight: Int = 0,
    val mobileQualityHeight: Int = 0,
    val isDataSaverEnabled: Boolean = false,
    val availableQualities: List<Int> = emptyList(),
    val sponsorNotify: Boolean = false,
    val sponsorShowSkipButton: Boolean = false,
    val sponsorGracefulRewind: Boolean = true,
    val sponsorApiUrl: String = "",
    val sponsorCategoryModes: Map<String, SponsorMode> = emptyMap(),
    val sponsorWhitelistCount: Int = 0,
    val isCurrentChannelSponsorWhitelisted: Boolean = false,
    val hideComments: Boolean = false,
    val hideRelated: Boolean = false,
    val hideDescription: Boolean = false
)

/**
 * Chuyển trạng thái phát/cài đặt thành [SettingsState] hiển thị.
 *
 * Trước đây Activity chép tay từng trường; gom vào một mapping duy nhất để
 * thêm trường mới không bị bỏ sót và có thể test mà không cần Activity.
 */
fun PurePlayerState.toSettingsState(): SettingsState = SettingsState(
    isBackgroundPlayEnabled = isBackgroundPlayEnabled,
    isAutoNextEnabled = isAutoNextEnabled,
    isAutoPiPEnabled = isAutoPiPEnabled,
    isResumeEnabled = isResumeEnabled,
    isSponsorBlockEnabled = isSponsorBlockEnabled,
    isSkipSilenceEnabled = isSkipSilenceEnabled,
    sleepTimerMinutes = sleepTimerMinutes,
    playbackSpeed = playbackSpeed,
    playbackPitch = playbackPitch,
    wifiQualityLabel = wifiQualityLabel,
    mobileQualityLabel = mobileQualityLabel,
    wifiQualityHeight = wifiQualityHeight,
    mobileQualityHeight = mobileQualityHeight,
    isDataSaverEnabled = isDataSaverEnabled,
    availableQualities = availableQualities,
    sponsorNotify = sponsorNotify,
    sponsorShowSkipButton = sponsorShowSkipButton,
    sponsorGracefulRewind = sponsorGracefulRewind,
    sponsorApiUrl = sponsorApiUrl,
    sponsorCategoryModes = sponsorCategoryModes,
    sponsorWhitelistCount = sponsorWhitelistCount,
    isCurrentChannelSponsorWhitelisted = isCurrentChannelSponsorWhitelisted,
    hideComments = hideComments,
    hideRelated = hideRelated,
    hideDescription = hideDescription
)

/**
 * Nội dung Cài đặt native.
 *
 * Mỗi mục là một dòng trong RecyclerView (công tắc hoặc lựa chọn). Các hộp
 * thoại lựa chọn/xác nhận do Activity dựng để dùng chung MaterialAlertDialog.
 */
class SettingsNativeView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : LinearLayout(context, attrs, defStyleAttr), LayoutMetricsAwareView {

    private val list: RecyclerView
    private val settingsNav: RecyclerView
    private val navDivider: View
    private val adapter = SettingsAdapter()
    private val navAdapter = SettingsNavAdapter()

    private var state = SettingsState()
    private var currentRows: List<SettingsRow> = emptyList()
    private var columns = 1

    var onBack: (() -> Unit)? = null
    var onToggleBackgroundPlay: (() -> Unit)? = null
    var onToggleAutoNext: (() -> Unit)? = null
    var onToggleAutoPiP: (() -> Unit)? = null
    var onToggleResume: (() -> Unit)? = null
    var onToggleSponsorBlock: (() -> Unit)? = null
    var onToggleSkipSilence: (() -> Unit)? = null
    var onToggleDataSaver: (() -> Unit)? = null
    var onSetSponsorNotify: ((Boolean) -> Unit)? = null
    var onSetSponsorShowSkipButton: ((Boolean) -> Unit)? = null
    var onSetSponsorGracefulRewind: ((Boolean) -> Unit)? = null
    var onSetHideComments: ((Boolean) -> Unit)? = null
    var onSetHideRelated: ((Boolean) -> Unit)? = null
    var onSetHideDescription: ((Boolean) -> Unit)? = null
    var onToggleCurrentChannelSponsorWhitelist: (() -> Unit)? = null
    var onPickSleepTimer: (() -> Unit)? = null
    var onPickWifiQuality: (() -> Unit)? = null
    var onPickMobileQuality: (() -> Unit)? = null
    var onPickSpeed: (() -> Unit)? = null
    var onPickPitch: (() -> Unit)? = null
    var onPickSponsorApi: (() -> Unit)? = null
    var onPickSponsorCategory: ((SponsorCategory) -> Unit)? = null
    var onPickSponsorWhitelist: (() -> Unit)? = null
    var onClearHistory: (() -> Unit)? = null
    var onClearSearchHistory: (() -> Unit)? = null
    var onExportBackup: (() -> Unit)? = null
    var onImportBackup: (() -> Unit)? = null
    var onExportLogcat: (() -> Unit)? = null
    var onOpenSource: (() -> Unit)? = null
    var onOpenLicense: (() -> Unit)? = null

    init {
        orientation = VERTICAL
        LayoutInflater.from(context).inflate(R.layout.view_settings, this, true)

        list = findViewById(R.id.settings_list)
        settingsNav = findViewById(R.id.settings_nav)
        navDivider = findViewById(R.id.settings_nav_divider)
        list.adapter = adapter
        settingsNav.layoutManager = LinearLayoutManager(context)
        settingsNav.adapter = navAdapter
        findViewById<ImageButton>(R.id.settings_back).setOnClickListener {
            onBack?.invoke()
        }

        updateLayoutMetrics()
    }

    // ------------------------------------------------------------------
    // Trạng thái từ ViewModel
    // ------------------------------------------------------------------

    fun setState(state: SettingsState) {
        this.state = state
        currentRows = buildRows(state)
        adapter.submit(currentRows)
        refreshNav()
    }

    override fun onWindowWidthChanged(widthDp: Int) = updateLayoutMetrics(widthDp)

    fun updateLayoutMetrics(widthDp: Int = currentWindowWidthDp()) {
        val widthClass = windowWidthClassForWidth(widthDp)
        // §4.3: Expanded tách nhóm cài đặt sang pane trái; phần nội dung bên
        // phải hẹp hơn nên dùng 1 cột để giữ chú thích dễ đọc.
        val useSupportingPane = widthClass == WindowWidthClass.Expanded
        settingsNav.visibility = if (useSupportingPane) View.VISIBLE else View.GONE
        navDivider.visibility = if (useSupportingPane) View.VISIBLE else View.GONE
        val newColumns = if (useSupportingPane) 1 else settingsColumnsForWidth(widthDp)
        val padding = context.dp(
            when (widthClass) {
                WindowWidthClass.Compact -> 16f
                WindowWidthClass.Medium -> 24f
                WindowWidthClass.Expanded -> 32f
            }
        )

        if (newColumns != columns || list.layoutManager == null) {
            columns = newColumns
            val manager = GridLayoutManager(context, columns)
            manager.spanSizeLookup = object : GridLayoutManager.SpanSizeLookup() {
                override fun getSpanSize(position: Int): Int =
                    if (adapter.isFullSpan(position)) columns else 1
            }
            list.layoutManager = manager
        }
        if (list.itemDecorationCount == 0) {
            list.addItemDecoration(SpacingItemDecoration(context.dp(8f)))
        }
        list.setPadding(
            padding - context.dp(4f),
            context.dp(4f),
            padding - context.dp(4f),
            context.dp(32f)
        )
        if (useSupportingPane) refreshNav()
        adapter.notifyDataSetChanged()
    }

    /** Dựng danh mục bên trái từ các hàng Section hiện có. */
    private fun refreshNav() {
        if (settingsNav.visibility != View.VISIBLE) return
        val items = ArrayList<NavItem>()
        currentRows.forEachIndexed { index, row ->
            val label = when (row) {
                SettingsRow.Profile -> context.getString(R.string.settings_nav_profile)
                is SettingsRow.Section -> row.title
                SettingsRow.About -> context.getString(R.string.settings_section_about)
                else -> return@forEachIndexed
            }
            items += NavItem(label, index)
        }
        navAdapter.submit(items)
    }

    private data class NavItem(val label: String, val targetPosition: Int)

    private inner class SettingsNavAdapter : RecyclerView.Adapter<SettingsNavAdapter.NavHolder>() {
        private var items: List<NavItem> = emptyList()
        private var selectedPosition = 0

        fun submit(newItems: List<NavItem>) {
            items = newItems
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): NavHolder {
            val view = LayoutInflater.from(parent.context)
                .inflate(R.layout.view_settings_nav_item, parent, false)
            return NavHolder(view)
        }

        override fun getItemCount(): Int = items.size

        override fun onBindViewHolder(holder: NavHolder, position: Int) {
            val item = items[position]
            holder.bind(item, position == selectedPosition)
            holder.itemView.setOnClickListener {
                selectedPosition = position
                notifyDataSetChanged()
                val manager = list.layoutManager
                if (manager is LinearLayoutManager) {
                    manager.scrollToPositionWithOffset(item.targetPosition, 0)
                }
            }
        }

        inner class NavHolder(view: View) : RecyclerView.ViewHolder(view) {
            val label: TextView = view.findViewById(R.id.settings_nav_label)

            fun bind(item: NavItem, selected: Boolean) {
                label.text = item.label
                label.contentDescription = item.label
                label.isSelected = selected
                label.setBackgroundResource(
                    if (selected) R.drawable.bg_nav_item_selected else R.drawable.bg_nav_item
                )
                label.setTextColor(
                    ContextCompat.getColor(
                        context,
                        if (selected) R.color.pure_nav_selected
                        else R.color.pure_on_surface_variant
                    )
                )
            }
        }
    }

    private fun buildRows(state: SettingsState): List<SettingsRow> {
        val rows = ArrayList<SettingsRow>()
        rows += SettingsRow.Profile
        rows += SettingsRow.Section(context.getString(R.string.settings_section_playback))

        rows += toggle(
            R.drawable.ic_headphones,
            context.getString(R.string.settings_background_play),
            context.getString(R.string.settings_background_play_desc),
            state.isBackgroundPlayEnabled
        ) { onToggleBackgroundPlay?.invoke() }

        rows += toggle(
            R.drawable.ic_skip_next,
            context.getString(R.string.settings_auto_next),
            context.getString(R.string.settings_auto_next_desc),
            state.isAutoNextEnabled
        ) { onToggleAutoNext?.invoke() }

        rows += toggle(
            R.drawable.ic_picture_in_picture,
            context.getString(R.string.settings_auto_pip),
            context.getString(R.string.settings_auto_pip_desc),
            state.isAutoPiPEnabled
        ) { onToggleAutoPiP?.invoke() }

        rows += toggle(
            R.drawable.ic_restore,
            context.getString(R.string.settings_resume),
            context.getString(R.string.settings_resume_desc),
            state.isResumeEnabled
        ) { onToggleResume?.invoke() }

        rows += toggle(
            R.drawable.ic_block,
            context.getString(R.string.settings_sponsor_block),
            context.getString(R.string.settings_sponsor_block_desc),
            state.isSponsorBlockEnabled
        ) { onToggleSponsorBlock?.invoke() }

        // Khi SponsorBlock tắt thì ẩn toàn bộ cấu hình liên quan: người dùng chỉ
        // còn thấy công tắc tổng, tránh hiểu nhầm là các tuỳ chọn vẫn tác dụng.
        if (state.isSponsorBlockEnabled) {
            rows += SettingsRow.Section(context.getString(R.string.settings_section_sponsor))

            rows += toggle(
                R.drawable.ic_block,
                context.getString(R.string.settings_sponsor_whitelist_current),
                context.getString(R.string.settings_sponsor_whitelist_current_desc),
                state.isCurrentChannelSponsorWhitelisted
            ) { onToggleCurrentChannelSponsorWhitelist?.invoke() }

            rows += toggle(
                R.drawable.ic_info,
                context.getString(R.string.settings_sponsor_notify),
                context.getString(R.string.settings_sponsor_notify_desc),
                state.sponsorNotify
            ) { onSetSponsorNotify?.invoke(it) }

            rows += toggle(
                R.drawable.ic_skip_next,
                context.getString(R.string.settings_sponsor_skip_button),
                context.getString(R.string.settings_sponsor_skip_button_desc),
                state.sponsorShowSkipButton
            ) { onSetSponsorShowSkipButton?.invoke(it) }

            rows += toggle(
                R.drawable.ic_restore,
                context.getString(R.string.settings_sponsor_graceful_rewind),
                context.getString(R.string.settings_sponsor_graceful_rewind_desc),
                state.sponsorGracefulRewind
            ) { onSetSponsorGracefulRewind?.invoke(it) }

            rows += SettingsRow.Choice(
                iconRes = R.drawable.ic_code,
                title = context.getString(R.string.settings_sponsor_api_title),
                description = context.getString(R.string.settings_sponsor_api_desc),
                valueText = if (state.sponsorApiUrl.isBlank() ||
                    state.sponsorApiUrl.contains("sponsor.ajay.app")
                ) {
                    context.getString(R.string.settings_default)
                } else {
                    context.getString(R.string.settings_custom)
                },
                onClick = { onPickSponsorApi?.invoke() }
            )

            rows += SettingsRow.Section(
                context.getString(R.string.settings_section_sponsor_categories)
            )

            SponsorCategory.entries.forEach { category ->
                val mode = state.sponsorCategoryModes[category.apiName] ?: category.defaultMode
                rows += SettingsRow.Choice(
                    iconRes = R.drawable.ic_block,
                    title = category.label,
                    description = context.getString(R.string.settings_sponsor_category_desc),
                    valueText = mode.label,
                    onClick = { onPickSponsorCategory?.invoke(category) }
                )
            }

            rows += SettingsRow.Choice(
                iconRes = R.drawable.ic_delete_sweep,
                title = context.getString(R.string.settings_sponsor_whitelist),
                description = context.getString(R.string.settings_sponsor_whitelist_desc),
                valueText = if (state.sponsorWhitelistCount > 0) {
                    context.getString(R.string.settings_k_channel, state.sponsorWhitelistCount)
                } else {
                    context.getString(R.string.settings_empty)
                },
                onClick = { onPickSponsorWhitelist?.invoke() }
            )
        }

        rows += SettingsRow.Section(context.getString(R.string.settings_section_content))

        rows += toggle(
            R.drawable.ic_block,
            context.getString(R.string.settings_hide_comments),
            context.getString(R.string.settings_hide_comments_desc),
            state.hideComments
        ) { onSetHideComments?.invoke(it) }

        rows += toggle(
            R.drawable.ic_block,
            context.getString(R.string.settings_hide_related),
            context.getString(R.string.settings_hide_related_desc),
            state.hideRelated
        ) { onSetHideRelated?.invoke(it) }

        rows += toggle(
            R.drawable.ic_block,
            context.getString(R.string.settings_hide_description),
            context.getString(R.string.settings_hide_description_desc),
            state.hideDescription
        ) { onSetHideDescription?.invoke(it) }

        rows += SettingsRow.Choice(
            iconRes = R.drawable.ic_wifi,
            title = context.getString(R.string.settings_wifi_quality),
            description = context.getString(R.string.settings_wifi_quality_desc),
            valueText = state.wifiQualityLabel,
            onClick = { onPickWifiQuality?.invoke() }
        )

        rows += SettingsRow.Choice(
            iconRes = R.drawable.ic_signal_cellular,
            title = context.getString(R.string.settings_mobile_quality),
            description = context.getString(R.string.settings_mobile_quality_desc),
            valueText = state.mobileQualityLabel,
            onClick = { onPickMobileQuality?.invoke() }
        )

        rows += toggle(
            R.drawable.ic_data_saver,
            context.getString(R.string.settings_data_saver),
            context.getString(R.string.settings_data_saver_desc),
            state.isDataSaverEnabled
        ) { onToggleDataSaver?.invoke() }

        rows += SettingsRow.Choice(
            iconRes = R.drawable.ic_play_circle,
            title = context.getString(R.string.settings_speed),
            description = context.getString(R.string.settings_speed_desc),
            valueText = "${Formatters.speed(state.playbackSpeed)}x",
            onClick = { onPickSpeed?.invoke() }
        )

        rows += SettingsRow.Choice(
            iconRes = R.drawable.ic_graphic_eq,
            title = context.getString(R.string.settings_pitch),
            description = context.getString(R.string.settings_pitch_desc),
            valueText = "${Formatters.speed(state.playbackPitch)}x",
            onClick = { onPickPitch?.invoke() }
        )

        rows += toggle(
            R.drawable.ic_volume_off,
            context.getString(R.string.settings_skip_silence),
            context.getString(R.string.settings_skip_silence_desc),
            state.isSkipSilenceEnabled
        ) { onToggleSkipSilence?.invoke() }

        rows += SettingsRow.Choice(
            iconRes = R.drawable.ic_timer,
            title = context.getString(R.string.settings_sleep_timer),
            description = if (state.sleepTimerMinutes > 0) {
                context.getString(
                    R.string.settings_sleep_timer_active_desc,
                    state.sleepTimerMinutes
                )
            } else {
                context.getString(R.string.settings_sleep_timer_desc)
            },
            valueText = if (state.sleepTimerMinutes > 0) {
                context.getString(R.string.settings_minutes_short, state.sleepTimerMinutes)
            } else {
                context.getString(R.string.settings_off)
            },
            onClick = { onPickSleepTimer?.invoke() }
        )

        rows += SettingsRow.Section(context.getString(R.string.settings_section_data))

        rows += SettingsRow.Choice(
            iconRes = R.drawable.ic_delete,
            title = context.getString(R.string.settings_clear_history),
            description = context.getString(R.string.settings_clear_history_desc),
            valueText = context.getString(R.string.settings_delete),
            onClick = { onClearHistory?.invoke() }
        )

        rows += SettingsRow.Choice(
            iconRes = R.drawable.ic_delete_sweep,
            title = context.getString(R.string.settings_clear_search_history),
            description = context.getString(R.string.settings_clear_search_history_desc),
            valueText = context.getString(R.string.settings_delete),
            onClick = { onClearSearchHistory?.invoke() }
        )

        rows += SettingsRow.Choice(
            iconRes = R.drawable.ic_restore,
            title = context.getString(R.string.settings_export_backup),
            description = context.getString(R.string.settings_export_backup_desc),
            valueText = context.getString(R.string.settings_export),
            onClick = { onExportBackup?.invoke() }
        )

        rows += SettingsRow.Choice(
            iconRes = R.drawable.ic_restore,
            title = context.getString(R.string.settings_import_backup),
            description = context.getString(R.string.settings_import_backup_desc),
            valueText = context.getString(R.string.settings_import),
            onClick = { onImportBackup?.invoke() }
        )

        rows += SettingsRow.Choice(
            iconRes = R.drawable.ic_share,
            title = context.getString(R.string.settings_export_logcat),
            description = context.getString(R.string.settings_export_logcat_desc),
            valueText = context.getString(R.string.settings_export),
            onClick = { onExportLogcat?.invoke() }
        )

        rows += SettingsRow.Section(context.getString(R.string.settings_section_about))
        rows += SettingsRow.About
        rows += SettingsRow.Disclaimer
        return rows
    }

    private fun toggle(
        iconRes: Int,
        title: String,
        description: String,
        checked: Boolean,
        onToggle: (Boolean) -> Unit
    ): SettingsRow.Toggle = SettingsRow.Toggle(
        iconRes = iconRes,
        title = title,
        description = description,
        checked = checked,
        onToggle = onToggle
    )

    // ------------------------------------------------------------------
    // Adapter
    // ------------------------------------------------------------------

    private sealed interface SettingsRow {
        data object Profile : SettingsRow
        data class Section(val title: String) : SettingsRow
        data class Toggle(
            val iconRes: Int,
            val title: String,
            val description: String,
            val checked: Boolean,
            val onToggle: (Boolean) -> Unit
        ) : SettingsRow

        data class Choice(
            val iconRes: Int,
            val title: String,
            val description: String,
            val valueText: String,
            val onClick: () -> Unit
        ) : SettingsRow

        data object About : SettingsRow
        data object Disclaimer : SettingsRow
    }

    private inner class SettingsAdapter : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

        private var rows: List<SettingsRow> = emptyList()

        fun submit(newRows: List<SettingsRow>) {
            val oldRows = rows
            val diff = DiffUtil.calculateDiff(object : DiffUtil.Callback() {
                override fun getOldListSize(): Int = oldRows.size
                override fun getNewListSize(): Int = newRows.size

                override fun areItemsTheSame(oldItemPosition: Int, newItemPosition: Int): Boolean {
                    val old = oldRows[oldItemPosition]
                    val new = newRows[newItemPosition]
                    return when {
                        old is SettingsRow.Section && new is SettingsRow.Section -> old.title == new.title
                        old is SettingsRow.Toggle && new is SettingsRow.Toggle ->
                            old.title == new.title && old.iconRes == new.iconRes
                        old is SettingsRow.Choice && new is SettingsRow.Choice ->
                            old.title == new.title && old.iconRes == new.iconRes
                        old is SettingsRow.Profile && new is SettingsRow.Profile -> true
                        old is SettingsRow.About && new is SettingsRow.About -> true
                        old is SettingsRow.Disclaimer && new is SettingsRow.Disclaimer -> true
                        else -> false
                    }
                }

                override fun areContentsTheSame(oldItemPosition: Int, newItemPosition: Int): Boolean {
                    val old = oldRows[oldItemPosition]
                    val new = newRows[newItemPosition]
                    return when {
                        old is SettingsRow.Toggle && new is SettingsRow.Toggle ->
                            old.iconRes == new.iconRes && old.title == new.title &&
                                old.description == new.description && old.checked == new.checked
                        old is SettingsRow.Choice && new is SettingsRow.Choice ->
                            old.iconRes == new.iconRes && old.title == new.title &&
                                old.description == new.description && old.valueText == new.valueText
                        else -> old == new
                    }
                }
            })
            rows = newRows
            diff.dispatchUpdatesTo(this)
        }

        fun isFullSpan(position: Int): Boolean = when (rows.getOrNull(position)) {
            SettingsRow.Profile, is SettingsRow.Section, SettingsRow.About,
            SettingsRow.Disclaimer -> true

            else -> false
        }

        override fun getItemCount(): Int = rows.size

        override fun getItemViewType(position: Int): Int = when (rows[position]) {
            SettingsRow.Profile -> TYPE_PROFILE
            is SettingsRow.Section -> TYPE_SECTION
            is SettingsRow.Toggle -> TYPE_TOGGLE
            is SettingsRow.Choice -> TYPE_CHOICE
            SettingsRow.About -> TYPE_ABOUT
            SettingsRow.Disclaimer -> TYPE_DISCLAIMER
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
            val inflater = LayoutInflater.from(parent.context)
            return when (viewType) {
                TYPE_PROFILE -> ProfileHolder(inflater.inflate(R.layout.view_settings_profile, parent, false))
                TYPE_SECTION -> SectionHolder(inflater.inflate(R.layout.view_settings_section, parent, false))
                TYPE_TOGGLE -> ToggleHolder(inflater.inflate(R.layout.view_settings_row_toggle, parent, false))
                TYPE_CHOICE -> ChoiceHolder(inflater.inflate(R.layout.view_settings_row_choice, parent, false))
                TYPE_ABOUT -> AboutHolder(inflater.inflate(R.layout.view_settings_about, parent, false))
                else -> SimpleHolder(inflater.inflate(R.layout.view_settings_disclaimer, parent, false))
            }
        }

        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
            when (val row = rows[position]) {
                SettingsRow.Profile -> (holder as? ProfileHolder)?.bind()
                is SettingsRow.Section -> (holder as SectionHolder).title.text = row.title
                is SettingsRow.Toggle -> (holder as ToggleHolder).bind(row)
                is SettingsRow.Choice -> (holder as ChoiceHolder).bind(row)
                SettingsRow.About -> (holder as AboutHolder).bind()
                SettingsRow.Disclaimer -> Unit
            }
        }
    }

    private class ProfileHolder(view: View) : RecyclerView.ViewHolder(view) {
        private val subtitle: TextView = view.findViewById(R.id.settings_account_subtitle)

        fun bind() {
            subtitle.text = itemView.context.getString(
                R.string.settings_account_subtitle,
                BuildConfig.VERSION_NAME
            )
        }
    }

    private class SectionHolder(view: View) : RecyclerView.ViewHolder(view) {
        val title: TextView = view.findViewById(R.id.settings_section_title)
    }

    private inner class ToggleHolder(view: View) : RecyclerView.ViewHolder(view) {
        private val icon: ImageView = view.findViewById(R.id.settings_row_icon)
        private val title: TextView = view.findViewById(R.id.settings_row_title)
        private val description: TextView = view.findViewById(R.id.settings_row_description)
        private val switch: MaterialSwitch = view.findViewById(R.id.settings_row_switch)

        fun bind(row: SettingsRow.Toggle) {
            icon.setImageResource(row.iconRes)
            androidx.core.widget.ImageViewCompat.setImageTintList(
                icon,
                android.content.res.ColorStateList.valueOf(
                    androidx.core.content.ContextCompat.getColor(
                        itemView.context,
                        if (row.checked) R.color.pure_primary else R.color.pure_on_surface_variant
                    )
                )
            )
            title.text = row.title
            description.text = row.description
            itemView.contentDescription = row.title
            switch.contentDescription = row.title
            switch.setOnCheckedChangeListener(null)
            switch.isChecked = row.checked
            switch.setOnCheckedChangeListener { _, checked -> row.onToggle(checked) }
            itemView.setOnClickListener { row.onToggle(!switch.isChecked) }
        }
    }

    private class ChoiceHolder(view: View) : RecyclerView.ViewHolder(view) {
        private val icon: ImageView = view.findViewById(R.id.settings_row_icon)
        private val title: TextView = view.findViewById(R.id.settings_row_title)
        private val description: TextView = view.findViewById(R.id.settings_row_description)
        private val value: TextView = view.findViewById(R.id.settings_row_value)

        fun bind(row: SettingsRow.Choice) {
            icon.setImageResource(row.iconRes)
            title.text = row.title
            description.text = row.description
            value.text = row.valueText
            itemView.contentDescription = row.title
            itemView.setOnClickListener { row.onClick() }
        }
    }

    private inner class AboutHolder(view: View) : RecyclerView.ViewHolder(view) {
        private val title: TextView = view.findViewById(R.id.settings_about_title)
        private val source: View = view.findViewById(R.id.settings_source_button)
        private val license: View = view.findViewById(R.id.settings_license_button)

        init {
            source.setOnClickListener { onOpenSource?.invoke() }
            license.setOnClickListener { onOpenLicense?.invoke() }
        }

        fun bind() {
            title.text = itemView.context.getString(
                R.string.settings_about_title,
                BuildConfig.VERSION_NAME
            )
        }
    }

    private class SimpleHolder(view: View) : RecyclerView.ViewHolder(view)

    private companion object {
        const val TYPE_PROFILE = 0
        const val TYPE_SECTION = 1
        const val TYPE_TOGGLE = 2
        const val TYPE_CHOICE = 3
        const val TYPE_ABOUT = 4
        const val TYPE_DISCLAIMER = 5
    }
}
