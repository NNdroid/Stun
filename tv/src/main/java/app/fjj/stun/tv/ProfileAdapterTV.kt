package app.fjj.stun.tv

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.LayoutInflater
import android.view.SoundEffectConstants
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import android.widget.ImageView
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import app.fjj.stun.core.R as CoreR
import app.fjj.stun.repo.Profile
import app.fjj.stun.repo.ProfileIconManager
import app.fjj.stun.repo.ProfileImageLoader
import app.fjj.stun.repo.ProfileBackgroundManager
import app.fjj.stun.repo.SubscriptionAppearanceManager
import app.fjj.stun.repo.ProfileBackgroundContrast
import app.fjj.stun.util.AppUtils
import app.fjj.stun.util.LatencyQuality
import com.google.android.material.card.MaterialCardView
import java.util.Locale

class ProfileAdapterTV(
    private var selectedId: String?,
    private val onProfileClick: (Profile) -> Unit,
    private val onProfileLongClick: ((Profile) -> Unit)? = null
) : ListAdapter<Profile, ProfileAdapterTV.ViewHolder>(ProfileDiffCallback()) {

    companion object {
        private const val PAYLOAD_DELAY = "payload_delay"
        private const val PAYLOAD_TRAFFIC = "payload_traffic"
        private const val PAYLOAD_SELECTED = "payload_selected"
        private const val DELAY_PLACEHOLDER = "—"
    }

    /** 节点名里直接写了旗子 emoji 就认它，别去查地区词。 */
    private val FLAG_REGEX = Regex("[\\uD83C][\\uDDE6-\\uDDFF][\\uD83C][\\uDDE6-\\uDDFF]")

    private class FlagRule(val emoji: String, val keywords: List<String>)

    // 顺序敏感（先命中的赢），与旧版逐行 when 的判定顺序一致
    private val FLAG_RULES = listOf(
        FlagRule("🇭🇰", listOf("香港", "hk", "hongkong")),
        FlagRule("🇯🇵", listOf("日本", "jp", "japan", "东京", "大阪")),
        FlagRule("🇺🇸", listOf("美国", "us", "usa", "洛杉矶", "硅谷")),
        FlagRule("🇸🇬", listOf("新加坡", "sg", "singapore", "狮城")),
        FlagRule("🇹🇼", listOf("台湾", "tw", "taiwan", "台北")),
        FlagRule("🇩🇪", listOf("德国", "de", "germany", "法兰克福")),
        FlagRule("🇬🇧", listOf("英国", "uk", "london", "伦敦")),
        FlagRule("🇰🇷", listOf("韩国", "kr", "korea", "首尔")),
        FlagRule("🇫🇷", listOf("法国", "fr", "france", "巴黎")),
        FlagRule("🇨🇦", listOf("加拿大", "ca", "canada")),
        FlagRule("🇦🇺", listOf("澳大利亚", "au", "australia", "悉尼")),
        FlagRule("🇨🇳", listOf("中国", "cn", "china")),
    )

    // 测速结果（内存态，不落库），与手机端 adapter.delays 语义一致
    private val delays = mutableMapOf<String, String>()

    /** Last focused node survives RecyclerView detach/rebind so the Activity can restore D-pad focus. */
    var lastFocusedProfileId: String? = null
        private set
    private var attachedRecyclerView: RecyclerView? = null

    override fun onAttachedToRecyclerView(recyclerView: RecyclerView) {
        super.onAttachedToRecyclerView(recyclerView)
        attachedRecyclerView = recyclerView
    }

    override fun onDetachedFromRecyclerView(recyclerView: RecyclerView) {
        if (attachedRecyclerView === recyclerView) attachedRecyclerView = null
        super.onDetachedFromRecyclerView(recyclerView)
    }

    class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val card: MaterialCardView = view.findViewById(R.id.cardView)
        val cardBackground: ImageView = view.findViewById(R.id.ivCardBackground)
        val tvName: TextView = view.findViewById(R.id.tvName)
        val tvAddr: TextView = view.findViewById(R.id.tvAddr)
        val defaultNameColor: Int = tvName.currentTextColor
        val defaultAddrColor: Int = tvAddr.currentTextColor
        val tvAvatar: TextView = view.findViewById(R.id.tvAvatar)
        val ivAvatarImage: ImageView = view.findViewById(R.id.ivAvatarImage)
        val tvType: TextView = view.findViewById(R.id.tvType)
        val defaultTypeColor: Int = tvType.currentTextColor
        val defaultTypeTint = tvType.backgroundTintList
        val defaultTypeBackground = tvType.background?.constantState
        val tvSubBadge: TextView = view.findViewById(R.id.tvSubBadge)
        val defaultSubBadgeColor: Int = tvSubBadge.currentTextColor
        val defaultSubBadgeTint = tvSubBadge.backgroundTintList
        val defaultSubBadgeBackground = tvSubBadge.background?.constantState
        val tvTraffic: TextView = view.findViewById(R.id.tvTraffic)
        val defaultTrafficColor: Int = tvTraffic.currentTextColor
        val tvDelay: TextView = view.findViewById(R.id.tvDelay)
        val tvSelectedBadge: TextView = view.findViewById(R.id.tvSelectedBadge)
        val defaultSelectedBadgeColor: Int = tvSelectedBadge.currentTextColor
        val defaultSelectedBadgeTint = tvSelectedBadge.backgroundTintList
        val defaultSelectedBadgeBackground = tvSelectedBadge.background?.constantState
        var boundSelected: Boolean? = null
        var focusStrokeColor: Int? = null
        val tvFocusHint: TextView = view.findViewById(R.id.tvFocusHint)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.item_profile_tv, parent, false)
        return ViewHolder(view)
    }

    /** Cancel stale animations and reset transform when a ViewHolder is recycled. */
    override fun onViewRecycled(holder: ViewHolder) {
        super.onViewRecycled(holder)
        ProfileImageLoader.cancel(holder.ivAvatarImage)
        ProfileImageLoader.cancel(holder.cardBackground)
        holder.card.animate().cancel()
        holder.card.scaleX = 1.0f
        holder.card.scaleY = 1.0f
        holder.card.alpha = 1.0f
        holder.card.cardElevation = dp(holder.itemView.context, 3f).toFloat()
        holder.card.translationZ = 0f
        holder.tvFocusHint.visibility = View.INVISIBLE
        holder.tvSelectedBadge.animate().cancel()
        holder.tvSelectedBadge.alpha = 1f
        holder.tvSelectedBadge.scaleX = 1f
        holder.tvSelectedBadge.scaleY = 1f
        holder.boundSelected = null
        holder.focusStrokeColor = null
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        bind(holder, getItem(position), position)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int, payloads: MutableList<Any>) {
        if (payloads.isEmpty()) {
            bind(holder, getItem(position), position)
            return
        }
        val profile = getItem(position)
        if (payloads.contains(PAYLOAD_TRAFFIC)) {
            holder.tvTraffic.text = trafficText(holder.itemView.context, profile)
        }
        if (payloads.contains(PAYLOAD_DELAY)) {
            renderDelay(holder, profile)
        }
        if (payloads.contains(PAYLOAD_SELECTED)) {
            updateSelectionVisuals(holder, profile)
        }
    }

    private fun bind(holder: ViewHolder, profile: Profile, position: Int) {
        val context = holder.itemView.context
        // Make the left edge of the node grid deterministic: from the first column,
        // LEFT returns to the primary action. Other columns keep normal grid traversal.
        updateLeftFocusBoundary(
            holder.itemView,
            position,
            attachedRecyclerView?.layoutManager as? GridLayoutManager
        )

        holder.tvName.text = profile.name
        holder.tvAddr.text = profile.sshAddr
        // Keep a deterministic placeholder while the image is decoded off the UI thread,
        // or bind synchronously when the bitmap is already warm in memory.
        ProfileImageLoader.cancel(holder.ivAvatarImage)
        holder.tvAvatar.text = if (profile.iconType == Profile.ICON_TYPE_EMOJI) {
            profile.iconValue
        } else {
            getFlagOrMonogram(profile.name)
        }
        val isImageAvatar = profile.iconType == Profile.ICON_TYPE_IMAGE || profile.iconType == Profile.ICON_TYPE_URL
        val cachedAvatar = if (isImageAvatar) {
            if (profile.iconType == Profile.ICON_TYPE_URL) {
                SubscriptionAppearanceManager.peekProfileIconBitmap(profile.iconValue)
            } else {
                ProfileIconManager.peekCachedBitmap(profile.iconValue)
            }
        } else null
        if (cachedAvatar != null) {
            holder.tvAvatar.visibility = View.GONE
            holder.ivAvatarImage.scaleType = if (ProfileIconManager.shouldFitCenter(cachedAvatar)) {
                ImageView.ScaleType.FIT_CENTER
            } else {
                ImageView.ScaleType.CENTER_CROP
            }
            holder.ivAvatarImage.setImageBitmap(cachedAvatar)
            holder.ivAvatarImage.visibility = View.VISIBLE
        } else {
            holder.ivAvatarImage.setImageDrawable(null)
            holder.ivAvatarImage.visibility = View.GONE
            holder.tvAvatar.visibility = View.VISIBLE
            if (isImageAvatar) {
                val remote = profile.iconType == Profile.ICON_TYPE_URL
                val iconSource = profile.iconValue
                ProfileImageLoader.load(
                    holder.ivAvatarImage,
                    "avatar:${profile.id}:$iconSource",
                    isRemote = remote,
                    loader = {
                        (if (remote) SubscriptionAppearanceManager.loadProfileIconBitmap(context, iconSource)
                        else ProfileIconManager.loadBitmap(context, iconSource))?.also { ProfileIconManager.shouldFitCenter(it) }
                    }
                ) { bitmap ->
                    if (bitmap != null) {
                        holder.tvAvatar.visibility = View.GONE
                        holder.ivAvatarImage.scaleType = if (ProfileIconManager.shouldFitCenter(bitmap)) {
                            ImageView.ScaleType.FIT_CENTER
                        } else {
                            ImageView.ScaleType.CENTER_CROP
                        }
                        holder.ivAvatarImage.setImageBitmap(bitmap)
                        holder.ivAvatarImage.visibility = View.VISIBLE
                    }
                }
            }
        }
        holder.tvType.text = profileTypeLabel(profile)

        // 子特征徽标：UDP 的 magic/PSK、DNS/KCP 的加密方式、其余是认证方式
        val subFeature = buildSubFeatureText(context, profile)
        if (subFeature.isNotBlank()) {
            holder.tvSubBadge.text = subFeature
            holder.tvSubBadge.visibility = View.VISIBLE
        } else {
            holder.tvSubBadge.visibility = View.GONE
        }

        // 节点累计流量（来自 Room，随引擎 addTrafficStats 实时刷新）
        holder.tvTraffic.text = trafficText(context, profile)

        // 节点测速延迟（内存态）与颜色
        renderDelay(holder, profile)

        renderCardBackground(holder, profile)
        applyBadgeContrast(holder, profile)
        updateSelectionVisuals(holder, profile)
        applyFocusVisuals(holder, holder.itemView.hasFocus(), playSound = false)
        if (holder.itemView.hasFocus()) lastFocusedProfileId = profile.id

        holder.itemView.setOnClickListener {
            // Selection is committed by the Activity only after any reconnect confirmation
            // succeeds. Do not optimistically mark a node selected here: cancelling the
            // confirmation must leave the old selected node visually and persistently selected.
            onProfileClick(profile)
        }
        holder.itemView.setOnLongClickListener {
            onProfileLongClick?.invoke(profile)
            true
        }
        holder.itemView.setOnFocusChangeListener { _, hasFocus ->
            if (hasFocus) lastFocusedProfileId = profile.id
            updateSelectionVisuals(holder, profile)
            applyFocusVisuals(holder, hasFocus, playSound = true)
        }
    }

    /**
     * 选中态 × 焦点态的样式矩阵。bind / 焦点变化 / 局部刷新三条路径都过这里，
     * 首帧不至于「全员高亮」、焦点一动才集体变暗。
     */
    private fun updateSelectionVisuals(holder: ViewHolder, profile: Profile) {
        val context = holder.itemView.context
        val selected = profile.id == selectedId
        val focused = holder.itemView.hasFocus()

        val selectionChanged = holder.boundSelected != null && holder.boundSelected != selected
        holder.boundSelected = selected
        holder.tvSelectedBadge.visibility = if (selected) View.VISIBLE else View.INVISIBLE
        if (selectionChanged && selected) {
            holder.tvSelectedBadge.alpha = 0f
            holder.tvSelectedBadge.scaleX = 0.82f
            holder.tvSelectedBadge.scaleY = 0.82f
            holder.tvSelectedBadge.animate().cancel()
            holder.tvSelectedBadge.animate()
                .alpha(1f).scaleX(1f).scaleY(1f)
                .setDuration(180L)
                .start()
        } else if (!selected) {
            holder.tvSelectedBadge.animate().cancel()
            holder.tvSelectedBadge.alpha = 1f
            holder.tvSelectedBadge.scaleX = 1f
            holder.tvSelectedBadge.scaleY = 1f
        }
        // User-supplied solid/gradient/photo backgrounds can have any hue or luminance.
        // Use a per-card contrast-optimized ring instead of assuming brand amber is visible.
        val adaptiveStroke = holder.focusStrokeColor
        holder.card.strokeColor = when {
            selected && focused -> adaptiveStroke ?: context.getColor(R.color.tv_focus_border)
            selected -> adaptiveStroke ?: primaryColor(context)
            focused -> adaptiveStroke ?: context.getColor(R.color.tv_focus_border)
            else -> context.getColor(R.color.tv_card_stroke)
        }
        holder.card.strokeWidth = when {
            selected && focused -> dp(context, 5f)
            selected -> dp(context, 3f)
            focused -> dp(context, 4f)
            else -> dp(context, 1f)
        }
        if (profile.backgroundType == Profile.BACKGROUND_TYPE_DEFAULT) {
            holder.card.setCardBackgroundColor(when {
                selected && focused -> context.getColor(R.color.tv_card_selected_focused_bg)
                selected -> context.getColor(R.color.tv_card_bg)
                focused -> context.getColor(R.color.tv_card_focused_bg)
                else -> context.getColor(R.color.tv_card_bg)
            })
        }
        // 未聚焦压暗在这里统一驱动
        holder.itemView.alpha = if (focused) 1f else 0.88f
    }

    private fun renderCardBackground(holder: ViewHolder, profile: Profile) {
        val view = holder.cardBackground
        val context = holder.itemView.context
        var renderedCustom = false
        ProfileImageLoader.cancel(view)
        ProfileBackgroundManager.setFocusCrop(view, null)
        holder.focusStrokeColor = null
        when (profile.backgroundType) {
            Profile.BACKGROUND_TYPE_SOLID -> {
                val backgroundColor = runCatching { Color.parseColor(profile.backgroundColor) }
                    .getOrDefault(context.getColor(R.color.tv_card_bg))
                holder.focusStrokeColor = ProfileBackgroundContrast.focusColor(backgroundColor)
                holder.card.setCardBackgroundColor(Color.TRANSPARENT)
                view.clearColorFilter()
                view.setImageDrawable(GradientDrawable().apply { setColor(backgroundColor) })
                view.visibility = View.VISIBLE
                renderedCustom = true
            }
            Profile.BACKGROUND_TYPE_GRADIENT -> {
                val start = runCatching { Color.parseColor(profile.backgroundColor) }.getOrDefault(context.getColor(R.color.tv_card_bg))
                val end = runCatching { Color.parseColor(profile.backgroundColorEnd) }.getOrDefault(start)
                holder.focusStrokeColor = ProfileBackgroundContrast.focusColor(start, end, gradient = true)
                holder.card.setCardBackgroundColor(Color.TRANSPARENT)
                view.clearColorFilter()
                view.setImageDrawable(ProfileBackgroundManager.gradientDrawable(start, end, profile.backgroundGradientAngle))
                view.visibility = View.VISIBLE
                renderedCustom = true
            }
            Profile.BACKGROUND_TYPE_IMAGE, Profile.BACKGROUND_TYPE_URL -> {
                val remote = profile.backgroundType == Profile.BACKGROUND_TYPE_URL
                val imageSource = profile.backgroundImageHash
                val focusX = if (remote) 0.5f else profile.backgroundFocusX
                val focusY = if (remote) 0.5f else profile.backgroundFocusY
                val cached = if (remote) {
                    SubscriptionAppearanceManager.peekProfileBackgroundBitmap(imageSource)
                } else {
                    ProfileBackgroundManager.peekCachedBitmap(imageSource)
                }
                if (cached != null) {
                    applyBackgroundBitmap(holder, profile, cached, focusX, focusY)
                    return
                }
                holder.card.setCardBackgroundColor(context.getColor(R.color.tv_card_bg))
                view.setImageDrawable(null)
                view.clearColorFilter()
                view.visibility = View.GONE
                ProfileImageLoader.load(
                    view,
                    "background:${profile.id}:$imageSource",
                    isRemote = remote,
                    loader = {
                        val bmp = if (remote) SubscriptionAppearanceManager.loadProfileBackgroundBitmap(
                            context, imageSource, focusX, focusY
                        ) else ProfileBackgroundManager.loadBitmap(context, imageSource)
                        bmp?.also { ProfileBackgroundContrast.imageFocusColor(it) }
                    }
                ) { bitmap ->
                    if (bitmap != null) {
                        applyBackgroundBitmap(holder, profile, bitmap, focusX, focusY)
                        applyBadgeContrast(holder, profile)
                        updateSelectionVisuals(holder, profile)
                    }
                }
            }
            else -> { view.visibility = View.GONE; view.clearColorFilter() }
        }
        if (renderedCustom) {
            val contrast = if (profile.backgroundType == Profile.BACKGROUND_TYPE_IMAGE || profile.backgroundType == Profile.BACKGROUND_TYPE_URL) Color.WHITE else {
                val start = runCatching { Color.parseColor(profile.backgroundColor) }.getOrDefault(context.getColor(R.color.tv_card_bg))
                val gradient = profile.backgroundType == Profile.BACKGROUND_TYPE_GRADIENT
                val end = if (gradient) runCatching {
                    Color.parseColor(profile.backgroundColorEnd)
                }.getOrDefault(start) else start
                ProfileBackgroundContrast.textColor(start, end, gradient)
            }
            holder.tvName.setTextColor(contrast)
            holder.tvAddr.setTextColor(contrast)
            holder.tvTraffic.setTextColor(contrast)
        } else {
            holder.tvName.setTextColor(holder.defaultNameColor)
            holder.tvAddr.setTextColor(holder.defaultAddrColor)
            holder.tvTraffic.setTextColor(holder.defaultTrafficColor)
        }
    }

    /** Keep protocol, sub-feature and selected-state chips legible over custom card artwork. */
    private fun applyBadgeContrast(holder: ViewHolder, profile: Profile) {
        val custom = profile.backgroundType in setOf(
            Profile.BACKGROUND_TYPE_SOLID,
            Profile.BACKGROUND_TYPE_GRADIENT,
            Profile.BACKGROUND_TYPE_IMAGE,
            Profile.BACKGROUND_TYPE_URL
        ) && (profile.backgroundType !in setOf(Profile.BACKGROUND_TYPE_IMAGE, Profile.BACKGROUND_TYPE_URL) || holder.cardBackground.visibility == View.VISIBLE)
        if (!custom) {
            holder.tvType.setTextColor(holder.defaultTypeColor)
            holder.tvType.backgroundTintList = holder.defaultTypeTint
            holder.tvType.background = holder.defaultTypeBackground?.newDrawable()?.mutate()
            holder.tvSubBadge.setTextColor(holder.defaultSubBadgeColor)
            holder.tvSubBadge.backgroundTintList = holder.defaultSubBadgeTint
            holder.tvSubBadge.background = holder.defaultSubBadgeBackground?.newDrawable()?.mutate()
            holder.tvSelectedBadge.setTextColor(holder.defaultSelectedBadgeColor)
            holder.tvSelectedBadge.backgroundTintList = holder.defaultSelectedBadgeTint
            holder.tvSelectedBadge.background = holder.defaultSelectedBadgeBackground?.newDrawable()?.mutate()
            return
        }
        val context = holder.itemView.context
        val foreground = if (profile.backgroundType in setOf(Profile.BACKGROUND_TYPE_IMAGE, Profile.BACKGROUND_TYPE_URL)) {
            Color.WHITE
        } else {
            val fallback = context.getColor(R.color.tv_card_bg)
            val start = runCatching { Color.parseColor(profile.backgroundColor) }.getOrDefault(fallback)
            val gradient = profile.backgroundType == Profile.BACKGROUND_TYPE_GRADIENT
            val end = if (gradient) runCatching {
                Color.parseColor(profile.backgroundColorEnd)
            }.getOrDefault(start) else start
            ProfileBackgroundContrast.textColor(start, end, gradient)
        }
        val chipSurface = if (foreground == Color.WHITE) Color.argb(150, 0, 0, 0)
            else Color.argb(190, 255, 255, 255)
        listOf(holder.tvType, holder.tvSubBadge, holder.tvSelectedBadge).forEach { badge ->
            badge.setTextColor(foreground)
            badge.backgroundTintList = null
            badge.background = GradientDrawable().apply {
                cornerRadius = 6f * context.resources.displayMetrics.density
                setColor(chipSurface)
            }
        }
        applyDelayBadgeSurface(holder, profile, chipSurface)
    }

    private fun applyBackgroundBitmap(
        holder: ViewHolder,
        profile: Profile,
        bitmap: android.graphics.Bitmap,
        focusX: Float,
        focusY: Float
    ) {
        val view = holder.cardBackground
        holder.card.setCardBackgroundColor(Color.TRANSPARENT)
        ProfileBackgroundManager.setFocusCrop(view, bitmap, focusX, focusY)
        holder.focusStrokeColor = ProfileBackgroundContrast.imageFocusColor(bitmap)
        view.setColorFilter(
            Color.argb(ProfileBackgroundContrast.IMAGE_SCRIM_ALPHA, 0, 0, 0),
            android.graphics.PorterDuff.Mode.SRC_ATOP
        )
        view.visibility = View.VISIBLE
        holder.tvName.setTextColor(Color.WHITE)
        holder.tvAddr.setTextColor(Color.WHITE)
        holder.tvTraffic.setTextColor(Color.WHITE)
    }

    private fun applyDelayBadgeSurface(holder: ViewHolder, profile: Profile, chipSurface: Int?) {
        val tv = holder.tvDelay
        val text = tv.text?.toString().orEmpty()
        val hasCustomBg = profile.backgroundType in setOf(
            Profile.BACKGROUND_TYPE_SOLID,
            Profile.BACKGROUND_TYPE_GRADIENT,
            Profile.BACKGROUND_TYPE_IMAGE,
            Profile.BACKGROUND_TYPE_URL
        ) && (profile.backgroundType !in setOf(Profile.BACKGROUND_TYPE_IMAGE, Profile.BACKGROUND_TYPE_URL) || holder.cardBackground.visibility == View.VISIBLE)
        if (!hasCustomBg || chipSurface == null || text == DELAY_PLACEHOLDER || text.isBlank()) {
            tv.background = null
            tv.setPadding(0, 0, 0, 0)
            return
        }
        val context = holder.itemView.context
        tv.setPadding(dp(context, 6f), dp(context, 1f), dp(context, 6f), dp(context, 1f))
        tv.background = GradientDrawable().apply {
            cornerRadius = 6f * context.resources.displayMetrics.density
            setColor(chipSurface)
        }
    }

    /** 焦点三件套：焦点音 + 提示条 + 放大/抬升（描边由 updateSelectionVisuals 驱动）。 */
    private fun applyFocusVisuals(holder: ViewHolder, hasFocus: Boolean, playSound: Boolean) {
        if (hasFocus && playSound) holder.itemView.playSoundEffect(SoundEffectConstants.CLICK)
        // INVISIBLE (not GONE) keeps every grid row at a stable height while focus moves.
        holder.tvFocusHint.visibility = if (hasFocus) View.VISIBLE else View.INVISIBLE

        // TV focus needs a visible, animated target from a sofa distance: scale, lift,
        // border and a stable hint all change together. Use dp for elevation across densities.
        val scale = if (hasFocus) 1.035f else 1.0f
        holder.card.animate().cancel()
        holder.card.animate()
            .scaleX(scale)
            .scaleY(scale)
            .translationZ(if (hasFocus) dp(holder.itemView.context, 8f).toFloat() else 0f)
            .setDuration(if (hasFocus) 180L else 140L)
            .setInterpolator(android.view.animation.DecelerateInterpolator())
            .start()
        holder.card.cardElevation = dp(holder.itemView.context, if (hasFocus) 12f else 3f).toFloat()
    }

    /** Recalculate visible card exits after GridSpans changes the column count on resize. */
    fun refreshFocusBoundaries(recyclerView: RecyclerView) {
        val grid = recyclerView.layoutManager as? GridLayoutManager
        for (index in 0 until recyclerView.childCount) {
            val child = recyclerView.getChildAt(index)
            val position = recyclerView.getChildAdapterPosition(child)
            if (position != RecyclerView.NO_POSITION) {
                updateLeftFocusBoundary(child, position, grid)
            }
        }
    }

    private fun updateLeftFocusBoundary(
        itemView: View,
        position: Int,
        grid: GridLayoutManager?
    ) {
        val spanCount = grid?.spanCount ?: 1
        val spanIndex = grid?.spanSizeLookup?.getSpanIndex(position, spanCount)
            ?: (position % spanCount)
        val isLeftEdge = if (itemView.layoutDirection == View.LAYOUT_DIRECTION_RTL) {
            spanIndex == spanCount - 1
        } else {
            spanIndex == 0
        }
        itemView.nextFocusLeftId = if (isLeftEdge) R.id.btnConnect else View.NO_ID
    }

    private fun dp(context: Context, value: Float): Int =
        (value * context.resources.displayMetrics.density + 0.5f).toInt()

    private fun renderDelay(holder: ViewHolder, profile: Profile) {
        val delayStr = delays[profile.id] ?: DELAY_PLACEHOLDER
        holder.tvDelay.text = delayStr
        applyDelayColor(holder.tvDelay, delayStr)
        val hasCustomBg = profile.backgroundType in setOf(
            Profile.BACKGROUND_TYPE_SOLID,
            Profile.BACKGROUND_TYPE_GRADIENT,
            Profile.BACKGROUND_TYPE_IMAGE,
            Profile.BACKGROUND_TYPE_URL
        ) && (profile.backgroundType !in setOf(Profile.BACKGROUND_TYPE_IMAGE, Profile.BACKGROUND_TYPE_URL) || holder.cardBackground.visibility == View.VISIBLE)
        if (hasCustomBg) {
            val context = holder.itemView.context
            val foreground = if (profile.backgroundType in setOf(Profile.BACKGROUND_TYPE_IMAGE, Profile.BACKGROUND_TYPE_URL)) {
                Color.WHITE
            } else {
                val fallback = context.getColor(R.color.tv_card_bg)
                val start = runCatching { Color.parseColor(profile.backgroundColor) }.getOrDefault(fallback)
                val gradient = profile.backgroundType == Profile.BACKGROUND_TYPE_GRADIENT
                val end = if (gradient) runCatching { Color.parseColor(profile.backgroundColorEnd) }.getOrDefault(start) else start
                ProfileBackgroundContrast.textColor(start, end, gradient)
            }
            val chipSurface = if (foreground == Color.WHITE) Color.argb(150, 0, 0, 0) else Color.argb(190, 255, 255, 255)
            applyDelayBadgeSurface(holder, profile, chipSurface)
        } else {
            applyDelayBadgeSurface(holder, profile, null)
        }
    }

    private fun trafficText(context: Context, profile: Profile): String =
        context.getString(
            CoreR.string.tv_traffic_total_format,
            AppUtils.formatBytes(profile.totalTx),
            AppUtils.formatBytes(profile.totalRx)
        )

    private fun profileTypeLabel(profile: Profile): String = when (profile.tunnelType) {
        Profile.TUNNEL_TYPE_UDP_CUSTOM -> "UDP CUSTOM"
        Profile.TUNNEL_TYPE_DNS -> "DNS"
        Profile.TUNNEL_TYPE_KCP -> "KCP"
        else -> profile.tunnelType.uppercase()
    }

    private fun buildSubFeatureText(context: Context, profile: Profile): String = buildString {
        when (profile.tunnelType) {
            Profile.TUNNEL_TYPE_UDP_CUSTOM -> {
                append(profile.udpCustomMagic.ifBlank { "UDPC" })
                if (profile.udpCustomPsk.isNotBlank()) append(" · 🔒 PSK")
            }
            Profile.TUNNEL_TYPE_DNS -> append(profile.dnsTunnelType.uppercase())
            Profile.TUNNEL_TYPE_KCP -> append(profile.kcpCrypt.uppercase())
            else -> append(authBadge(context, profile))
        }
    }

    private fun authBadge(context: Context, profile: Profile): String =
        if (profile.authType == Profile.AUTH_TYPE_PRIVATEKEY)
            "🗝️ " + context.getString(CoreR.string.auth_private_key_badge)
        else
            "🔑 " + context.getString(CoreR.string.auth_password_badge)

    private fun getFlagOrMonogram(name: String): String =
        FLAG_REGEX.find(name)?.value
            ?: FLAG_RULES.firstOrNull { rule -> rule.keywords.any { name.lowercase().contains(it) } }?.emoji
            ?: name.take(1).uppercase().ifBlank { "🌐" }

    private fun applyDelayColor(tv: TextView, delay: String) {
        val colorRes = when (LatencyQuality.classify(delay)) {
            LatencyQuality.Level.GOOD -> CoreR.color.status_connected
            LatencyQuality.Level.FAIR -> CoreR.color.status_connecting
            LatencyQuality.Level.POOR -> CoreR.color.status_disconnected
            LatencyQuality.Level.UNKNOWN -> CoreR.color.md_theme_light_onSurfaceVariant
        }
        tv.setTextColor(tv.context.getColor(colorRes))
    }

    fun updateSelectedId(id: String?) {
        val oldId = selectedId
        selectedId = id
        notifySelectionChange(oldId, id)
    }

    private fun notifySelectionChange(oldId: String?, newId: String?) {
        val oldIndex = currentList.indexOfFirst { it.id == oldId }
        val newIndex = currentList.indexOfFirst { it.id == newId }
        if (oldIndex != -1) notifyItemChanged(oldIndex, PAYLOAD_SELECTED)
        if (newIndex != -1 && newIndex != oldIndex) notifyItemChanged(newIndex, PAYLOAD_SELECTED)
    }

    fun updateDelay(profileId: String, delay: String) {
        delays[profileId] = delay
        val index = currentList.indexOfFirst { it.id == profileId }
        if (index != -1) {
            notifyItemChanged(index, PAYLOAD_DELAY)
        }
    }

    private fun primaryColor(context: Context): Int =
        getThemeColor(context, "colorPrimary", context.getColor(CoreR.color.md_theme_light_primary))

    private fun getThemeColor(context: Context, attrName: String, default: Int): Int {
        val attrId = context.resources.getIdentifier(attrName, "attr", context.packageName).takeIf { it != 0 }
            ?: context.resources.getIdentifier(attrName, "attr", "android").takeIf { it != 0 }
            ?: return default

        val typedValue = TypedValue()
        return if (context.theme.resolveAttribute(attrId, typedValue, true)) {
            if (typedValue.resourceId != 0) {
                ContextCompat.getColor(context, typedValue.resourceId)
            } else {
                typedValue.data
            }
        } else {
            default
        }
    }

    class ProfileDiffCallback : DiffUtil.ItemCallback<Profile>() {
        override fun areItemsTheSame(oldItem: Profile, newItem: Profile) = oldItem.id == newItem.id
        override fun areContentsTheSame(oldItem: Profile, newItem: Profile) = oldItem == newItem

        override fun getChangePayload(oldItem: Profile, newItem: Profile): Any? {
            // When only totalTx/totalRx changes (1Hz background traffic tick), send payload to avoid full re-render & blinking
            if (oldItem.copy(totalTx = newItem.totalTx, totalRx = newItem.totalRx) == newItem) {
                return PAYLOAD_TRAFFIC
            }
            return super.getChangePayload(oldItem, newItem)
        }
    }
}
