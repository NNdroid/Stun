package app.fjj.stun.ui

import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.BitmapDrawable
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import androidx.core.view.ViewCompat
import app.fjj.stun.R
import app.fjj.stun.core.R as CoreR
import app.fjj.stun.databinding.ItemProfileBinding
import app.fjj.stun.repo.Profile
import app.fjj.stun.repo.ProfileIconManager
import app.fjj.stun.repo.ProfileImageLoader
import app.fjj.stun.repo.ProfileBackgroundManager
import app.fjj.stun.repo.SubscriptionAppearanceManager
import app.fjj.stun.repo.ProfileBackgroundContrast
import app.fjj.stun.repo.SettingsManager
import app.fjj.stun.repo.SubscriptionManager
import app.fjj.stun.util.ThemeColors
import app.fjj.stun.util.LatencyQuality
import androidx.appcompat.widget.PopupMenu
import kotlin.math.pow

class ProfileAdapter(
    private var selectedProfileId: String?,
    private val onProfileClick: (Profile) -> Unit,
    private val onEditClick: (Profile) -> Unit,
    private val onDeleteClick: (Profile) -> Unit,
    private val onShareClick: (Profile) -> Unit,
    private val onPushToTvClick: (Profile) -> Unit,
    private val onFavoriteToggle: (Profile) -> Unit,
    private val onOrderChanged: (List<Profile>) -> Unit
) : ListAdapter<Profile, ProfileAdapter.ProfileViewHolder>(ProfileDiffCallback()) {

    companion object {
        const val PAYLOAD_TRAFFIC = "payload_traffic"
        const val PAYLOAD_DELAY = "payload_delay"

        /** 列表筛选 tab（与 fragment_home 的 chip_group_node_tabs 一一对应）。 */
        const val FILTER_ALL = 0
        const val FILTER_FAVORITES = 1
        const val FILTER_RECENT = 2

        /**
         * 使用真实 [ItemProfileBinding] 渲染节点卡片预览（供头像与背景编辑器共用）。
         * 与列表卡片走同一套布局测量与对比度/背景/头像裁切逻辑，高度随当前设备自适应。
         */
        fun bindPreviewCard(
            binding: ItemProfileBinding,
            profile: Profile,
            delayDisplay: String,
            backgroundBitmap: android.graphics.Bitmap? = null,
            iconBitmap: android.graphics.Bitmap? = null,
        ) {
            val context = binding.root.context
            ProfileImageLoader.cancel(binding.ivAvatarImage)
            ProfileImageLoader.cancel(binding.ivCardBackground)
            binding.tvName.text = profile.name

            val avatarLetterText = when (profile.iconType) {
                Profile.ICON_TYPE_EMOJI -> profile.iconValue
                else -> (profile.name.takeIf { it.isNotBlank() }?.firstOrNull()?.toString() ?: "S").uppercase()
            }
            binding.tvAvatarLetter.text = avatarLetterText
            val cachedAvatar = iconBitmap ?: when (profile.iconType) {
                Profile.ICON_TYPE_URL -> SubscriptionAppearanceManager.peekProfileIconBitmap(profile.iconValue)
                Profile.ICON_TYPE_IMAGE -> ProfileIconManager.peekCachedBitmap(profile.iconValue)
                else -> null
            }
            if (cachedAvatar != null) {
                applyAvatarBitmap(binding, cachedAvatar)
            } else {
                binding.ivAvatarImage.setImageDrawable(null)
                binding.ivAvatarImage.visibility = View.GONE
                binding.tvAvatarLetter.visibility = View.VISIBLE
            }

            bindCardDetails(binding, profile)
            bindFavoriteVisual(binding, profile)

            val primaryColor = getThemeColor(context, "colorPrimary", Color.BLUE)
            val fallbackColor = getThemeColor(context, "colorSurfaceContainerLow", Color.LTGRAY)
            binding.cardView.strokeWidth = 0

            val renderedCustom = when (profile.backgroundType) {
                Profile.BACKGROUND_TYPE_SOLID, Profile.BACKGROUND_TYPE_GRADIENT ->
                    renderStaticCustomBackground(binding, profile, fallbackColor, isSelected = false)
                Profile.BACKGROUND_TYPE_IMAGE, Profile.BACKGROUND_TYPE_URL -> {
                    val remote = profile.backgroundType == Profile.BACKGROUND_TYPE_URL
                    val focusX = if (remote) 0.5f else profile.backgroundFocusX
                    val focusY = if (remote) 0.5f else profile.backgroundFocusY
                    val bmp = backgroundBitmap ?: if (profile.backgroundImageHash.isBlank()) null
                    else if (remote) SubscriptionAppearanceManager.peekProfileBackgroundBitmap(profile.backgroundImageHash)
                    else ProfileBackgroundManager.peekCachedBitmap(profile.backgroundImageHash)
                    if (bmp != null) {
                        applyBackgroundBitmap(binding, profile, bmp, focusX, focusY, fallbackColor, isSelected = false)
                        true
                    } else {
                        clearCardBackground(binding, fallbackColor, isSelected = false, primaryColor)
                        false
                    }
                }
                else -> {
                    clearCardBackground(binding, fallbackColor, isSelected = false, primaryColor)
                    false
                }
            }
            applyCardTextColors(binding, profile, fallbackColor, renderedCustom)
            applyCardChromeContrast(binding, profile, fallbackColor, delayDisplay)

            binding.root.isClickable = false
            binding.root.isFocusable = false
            binding.btnFavorite.isClickable = false
            binding.btnFavorite.isFocusable = false
            binding.btnMore.isClickable = false
            binding.btnMore.isFocusable = false
        }

        private fun bindCardDetails(binding: ItemProfileBinding, profile: Profile): String {
            val context = binding.root.context
            binding.apply {
                val chain = when (profile.tunnelType) {
                    Profile.TUNNEL_TYPE_RAW -> if (profile.tunnelTlsEnabled) "${profile.proxyAddr} ➔ ${profile.sshAddr}" else profile.sshAddr
                    Profile.TUNNEL_TYPE_DNS -> {
                        val servers = profile.dnsTunnelServers.ifBlank { profile.proxyAddr }
                        "DNS ($servers) ➔ ${profile.sshAddr}"
                    }
                    else -> "${profile.proxyAddr} ➔ ${profile.sshAddr}"
                }
                tvAddr.text = chain

                tvUserInfo.text = context.getString(CoreR.string.label_user, profile.user)
                tvUserInfo.visibility = if (profile.user.isNotBlank()) View.VISIBLE else View.GONE

                tvType.text = when (profile.tunnelType) {
                    Profile.TUNNEL_TYPE_DNS -> "DNS (${profile.dnsTunnelType.uppercase()})"
                    Profile.TUNNEL_TYPE_KCP -> "KCP"
                    else -> profile.tunnelType.uppercase()
                }

                val isTlsFixed = profile.tunnelType in listOf(
                    Profile.TUNNEL_TYPE_QUIC, Profile.TUNNEL_TYPE_H3, Profile.TUNNEL_TYPE_MASQUE,
                    Profile.TUNNEL_TYPE_WEBTRANSPORT
                )
                val isTlsCapable = profile.tunnelType in listOf(
                    Profile.TUNNEL_TYPE_RAW, Profile.TUNNEL_TYPE_WEBSOCKET, Profile.TUNNEL_TYPE_H2,
                    Profile.TUNNEL_TYPE_GRPC, Profile.TUNNEL_TYPE_XHTTP
                )
                val isTlsActive = isTlsFixed || (isTlsCapable && profile.tunnelTlsEnabled)

                ivSshAuthKey.visibility = if (profile.authType == Profile.AUTH_TYPE_PRIVATEKEY) View.VISIBLE else View.GONE
                ivSshAuthPassword.visibility = if (profile.authType == Profile.AUTH_TYPE_PASSWORD) View.VISIBLE else View.GONE

                val isCustomHostSupported = when (profile.tunnelType) {
                    Profile.TUNNEL_TYPE_WEBSOCKET, Profile.TUNNEL_TYPE_H2 -> true
                    Profile.TUNNEL_TYPE_RAW -> profile.tunnelTlsEnabled
                    Profile.TUNNEL_TYPE_QUIC, Profile.TUNNEL_TYPE_KCP, Profile.TUNNEL_TYPE_DNS,
                    Profile.TUNNEL_TYPE_UDP_CUSTOM, Profile.TUNNEL_TYPE_ICMP_CUSTOM -> false
                    else -> true
                }

                if (isTlsActive && profile.serverName.isNotBlank()) {
                    tvSni.text = context.getString(CoreR.string.label_sni, profile.serverName)
                    tvSni.visibility = View.VISIBLE
                } else {
                    tvSni.visibility = View.GONE
                }

                if (profile.tunnelType == Profile.TUNNEL_TYPE_DNS) {
                    val domain = profile.dnsTunnelDomain.ifBlank { profile.customHost }
                    if (domain.isNotBlank()) {
                        tvHost.text = context.getString(CoreR.string.label_domain, domain)
                        tvHost.visibility = View.VISIBLE
                    } else {
                        tvHost.visibility = View.GONE
                    }
                } else if (profile.tunnelType == Profile.TUNNEL_TYPE_UDP_CUSTOM) {
                    tvHost.text = context.getString(CoreR.string.label_magic, profile.udpCustomMagic.ifBlank { "UDPC" })
                    tvHost.visibility = View.VISIBLE
                } else if (isCustomHostSupported && profile.customHost.isNotBlank()) {
                    tvHost.text = context.getString(CoreR.string.label_host, profile.customHost)
                    tvHost.visibility = View.VISIBLE
                } else {
                    tvHost.visibility = View.GONE
                }

                val subId = profile.subId.trim()
                val subLabel = if (subId.isBlank()) "" else SubscriptionManager.subscriptionNameFor(context, subId)
                tvSubBadge.visibility = if (subLabel.isNotBlank()) View.VISIBLE else View.GONE
                tvSubBadge.text = subLabel
                tvSubBadge.contentDescription =
                    context.getString(CoreR.string.subscription_title) + ": " + subLabel

                val hasNoiseKey = when (profile.tunnelType) {
                    Profile.TUNNEL_TYPE_DNS -> (profile.dnsTunnelPublicKey.ifBlank { profile.noisePublicKey }).isNotBlank()
                    Profile.TUNNEL_TYPE_UDP_CUSTOM -> (profile.udpCustomPublicKey.ifBlank { profile.noisePublicKey }).isNotBlank()
                    Profile.TUNNEL_TYPE_ICMP_CUSTOM -> (profile.icmpCustomPublicKey.ifBlank { profile.noisePublicKey }).isNotBlank()
                    else -> false
                }
                ivDnsBadge.visibility = if (hasNoiseKey) View.VISIBLE else View.GONE
                ivSshFingerprintAuth.visibility = if (profile.verifyFingerprint) View.VISIBLE else View.GONE
                ivTlsFingerprintAuth.visibility = if (profile.verifyCertFingerprint) View.VISIBLE else View.GONE

                run {
                    val autoOn = SettingsManager.isWebDavAutoBackupEnabled(context)
                    val intervalMs = SettingsManager.getWebDavBackupIntervalHours(context)
                        .coerceIn(1, 720) * 3_600_000L
                    val last = SettingsManager.getWebDavLastBackupTime(context)
                    val dotColor = when {
                        !autoOn -> 0xFF9E9E9E
                        last > 0 && System.currentTimeMillis() - last <= intervalMs -> 0xFF4CAF50
                        else -> 0xFFE53935
                    }.toInt()
                    dotBackupStatus.visibility = View.VISIBLE
                    dotBackupStatus.backgroundTintList =
                        android.content.res.ColorStateList.valueOf(dotColor)
                }

                ivKeyAuth.visibility = if (isTlsActive) View.VISIBLE else View.GONE

                if (profile.lastConnectedAt > 0) {
                    tvLastConnected.visibility = View.VISIBLE
                    tvLastConnected.text = context.getString(
                        CoreR.string.last_connected_fmt,
                        android.text.format.DateUtils.getRelativeTimeSpanString(profile.lastConnectedAt).toString()
                    )
                } else {
                    tvLastConnected.visibility = View.GONE
                }

                if (profile.totalTx > 0 || profile.totalRx > 0) {
                    tvStats.visibility = View.VISIBLE
                    tvStats.text = context.getString(
                        CoreR.string.tv_traffic_total_format,
                        formatBytes(profile.totalTx),
                        formatBytes(profile.totalRx)
                    )
                } else {
                    tvStats.visibility = View.GONE
                }
                return chain
            }
        }

        private fun bindFavoriteVisual(binding: ItemProfileBinding, profile: Profile) {
            val context = binding.root.context
            binding.btnFavorite.setImageResource(
                if (profile.favorite) R.drawable.ic_star else R.drawable.ic_star_border
            )
            binding.btnFavorite.imageTintList = android.content.res.ColorStateList.valueOf(
                androidx.core.content.ContextCompat.getColor(
                    context,
                    if (profile.favorite) R.color.connection_favorite_active else R.color.connection_favorite_inactive
                )
            )
            binding.btnFavorite.contentDescription = context.getString(
                if (profile.favorite) R.string.connection_favorite_remove else R.string.connection_favorite_add
            )
        }

        private fun applyAvatarBitmap(binding: ItemProfileBinding, bitmap: android.graphics.Bitmap) {
            binding.tvAvatarLetter.visibility = View.GONE
            binding.ivAvatarImage.scaleType = if (ProfileIconManager.shouldFitCenter(bitmap)) {
                android.widget.ImageView.ScaleType.FIT_CENTER
            } else {
                android.widget.ImageView.ScaleType.CENTER_CROP
            }
            binding.ivAvatarImage.setImageBitmap(bitmap)
            binding.ivAvatarImage.visibility = View.VISIBLE
        }

        private fun renderStaticCustomBackground(
            binding: ItemProfileBinding,
            profile: Profile,
            fallbackColor: Int,
            isSelected: Boolean,
        ): Boolean {
            val image = binding.ivCardBackground
            return when (profile.backgroundType) {
                Profile.BACKGROUND_TYPE_SOLID -> {
                    ProfileBackgroundManager.setFocusCrop(image, null)
                    val color = runCatching { Color.parseColor(profile.backgroundColor) }.getOrDefault(fallbackColor)
                    binding.cardView.setCardBackgroundColor(Color.TRANSPARENT)
                    image.clearColorFilter()
                    image.setImageDrawable(GradientDrawable().apply { setColor(color) })
                    image.visibility = View.VISIBLE
                    if (isSelected) {
                        binding.cardView.strokeColor = ProfileBackgroundContrast.focusColor(color)
                    }
                    true
                }
                Profile.BACKGROUND_TYPE_GRADIENT -> {
                    ProfileBackgroundManager.setFocusCrop(image, null)
                    val start = runCatching { Color.parseColor(profile.backgroundColor) }.getOrDefault(fallbackColor)
                    val end = runCatching { Color.parseColor(profile.backgroundColorEnd) }.getOrDefault(start)
                    binding.cardView.setCardBackgroundColor(Color.TRANSPARENT)
                    image.clearColorFilter()
                    image.setImageDrawable(ProfileBackgroundManager.gradientDrawable(start, end, profile.backgroundGradientAngle))
                    image.visibility = View.VISIBLE
                    if (isSelected) {
                        binding.cardView.strokeColor = ProfileBackgroundContrast.focusColor(start, end, gradient = true)
                    }
                    true
                }
                else -> false
            }
        }

        private fun clearCardBackground(
            binding: ItemProfileBinding,
            fallbackColor: Int,
            isSelected: Boolean,
            primaryColor: Int,
        ) {
            val image = binding.ivCardBackground
            ProfileBackgroundManager.setFocusCrop(image, null)
            image.setImageDrawable(null)
            image.visibility = View.GONE
            image.clearColorFilter()
            binding.cardView.setCardBackgroundColor(fallbackColor)
            if (isSelected) binding.cardView.strokeColor = primaryColor
        }

        private fun applyCardTextColors(
            binding: ItemProfileBinding,
            profile: Profile,
            fallbackColor: Int,
            renderedCustom: Boolean,
        ) {
            if (renderedCustom) {
                val contrast = cardContrastColor(profile, fallbackColor)
                listOf(binding.tvName, binding.tvAddr, binding.tvUserInfo, binding.tvSni, binding.tvHost, binding.tvLastConnected, binding.tvStats)
                    .forEach { it.setTextColor(contrast) }
            } else {
                val context = binding.root.context
                binding.tvName.setTextColor(getThemeColor(context, "colorOnSurface", Color.WHITE))
                listOf(binding.tvAddr, binding.tvUserInfo, binding.tvSni, binding.tvHost, binding.tvLastConnected, binding.tvStats)
                    .forEach { it.setTextColor(getThemeColor(context, "colorOnSurfaceVariant", Color.LTGRAY)) }
            }
        }

        private fun applyBackgroundBitmap(
            binding: ItemProfileBinding,
            profile: Profile,
            bitmap: android.graphics.Bitmap,
            focusX: Float,
            focusY: Float,
            fallbackColor: Int,
            isSelected: Boolean
        ) {
            val image = binding.ivCardBackground
            binding.cardView.setCardBackgroundColor(Color.TRANSPARENT)
            ProfileBackgroundManager.setFocusCrop(image, bitmap, focusX, focusY)
            image.setColorFilter(
                Color.argb(ProfileBackgroundContrast.IMAGE_SCRIM_ALPHA, 0, 0, 0),
                android.graphics.PorterDuff.Mode.SRC_ATOP
            )
            image.visibility = View.VISIBLE
            if (isSelected) {
                binding.cardView.strokeColor = ProfileBackgroundContrast.imageFocusColor(bitmap)
            }
            val contrast = cardContrastColor(profile, fallbackColor)
            listOf(binding.tvName, binding.tvAddr, binding.tvUserInfo, binding.tvSni, binding.tvHost, binding.tvLastConnected, binding.tvStats)
                .forEach { it.setTextColor(contrast) }
        }

        private fun cardContrastColor(profile: Profile, fallback: Int): Int {
            if (profile.backgroundType == Profile.BACKGROUND_TYPE_IMAGE || profile.backgroundType == Profile.BACKGROUND_TYPE_URL) return Color.WHITE
            val start = runCatching { Color.parseColor(profile.backgroundColor) }.getOrDefault(fallback)
            val gradient = profile.backgroundType == Profile.BACKGROUND_TYPE_GRADIENT
            val end = if (gradient) runCatching {
                Color.parseColor(profile.backgroundColorEnd)
            }.getOrDefault(start) else start
            return ProfileBackgroundContrast.textColor(start, end, gradient)
        }

        private fun isCustomBackgroundActive(binding: ItemProfileBinding, profile: Profile): Boolean =
            profile.backgroundType in setOf(
                Profile.BACKGROUND_TYPE_SOLID,
                Profile.BACKGROUND_TYPE_GRADIENT,
                Profile.BACKGROUND_TYPE_IMAGE,
                Profile.BACKGROUND_TYPE_URL
            ) && (profile.backgroundType !in setOf(Profile.BACKGROUND_TYPE_IMAGE, Profile.BACKGROUND_TYPE_URL) || binding.ivCardBackground.visibility == View.VISIBLE)

        private fun chipSurfaceFor(foreground: Int): Int =
            if (foreground == Color.WHITE) Color.argb(150, 0, 0, 0) else Color.argb(190, 255, 255, 255)

        private fun bindDelayDisplay(
            binding: ItemProfileBinding,
            profile: Profile,
            fallback: Int,
            delay: String,
        ) {
            if (isCustomBackgroundActive(binding, profile)) {
                val foreground = cardContrastColor(profile, fallback)
                val chipSurface = chipSurfaceFor(foreground)
                LatencyQuality.applyToTextView(
                    view = binding.tvDelay,
                    display = delay,
                    customChipSurface = chipSurface,
                    onDarkCustomSurface = (foreground == Color.WHITE),
                    hideWhenBlank = true,
                )
            } else {
                LatencyQuality.applyToTextView(
                    view = binding.tvDelay,
                    display = delay,
                    customChipSurface = null,
                    onDarkCustomSurface = null,
                    hideWhenBlank = true,
                )
            }
        }

        private fun applyCardChromeContrast(
            binding: ItemProfileBinding,
            profile: Profile,
            fallback: Int,
            delay: String,
        ) {
            val custom = isCustomBackgroundActive(binding, profile)
            val context = binding.root.context
            if (!custom) {
                restoreBadge(binding.tvType, "colorOnTertiaryContainer", null)
                restoreBadge(binding.tvSni, "colorOnSecondaryContainer", "colorSecondaryContainer")
                restoreBadge(binding.tvHost, "colorOnTertiaryContainer", "colorTertiaryContainer")
                restoreBadge(binding.tvSubBadge, "colorOnSecondaryContainer", "colorSecondaryContainer")
                binding.tvSubBadge.compoundDrawableTintList = colorStateList(context, "colorOnSecondaryContainer")
                binding.ivDnsBadge.imageTintList = colorStateList(context, "colorTertiary")
                listOf(binding.ivDnsBadge, binding.ivKeyAuth, binding.ivTlsFingerprintAuth,
                    binding.ivSshFingerprintAuth, binding.ivSshAuthKey, binding.ivSshAuthPassword).forEach {
                    it.background = null
                }
                listOf(binding.ivKeyAuth, binding.ivTlsFingerprintAuth, binding.ivSshFingerprintAuth,
                    binding.ivSshAuthKey, binding.ivSshAuthPassword).forEach {
                    it.imageTintList = colorStateList(context, "colorSecondary")
                }
                binding.avatarCard.setCardBackgroundColor(getThemeColor(context, "colorPrimaryContainer", Color.LTGRAY))
                binding.tvAvatarLetter.setTextColor(getThemeColor(context, "colorOnPrimaryContainer", Color.WHITE))
                binding.btnMore.imageTintList = colorStateList(context, "colorOnSurfaceVariant")
                binding.btnMore.background = themedSelectableBackground(binding.btnMore)
                binding.btnFavorite.background = themedSelectableBackground(binding.btnFavorite)
                bindDelayDisplay(binding, profile, fallback, delay)
                return
            }

            val foreground = cardContrastColor(profile, fallback)
            val chipSurface = chipSurfaceFor(foreground)
            binding.avatarCard.setCardBackgroundColor(chipSurface)
            binding.tvAvatarLetter.setTextColor(foreground)
            listOf(binding.tvType, binding.tvSni, binding.tvHost, binding.tvSubBadge).forEach { badge ->
                badge.setTextColor(foreground)
                badge.backgroundTintList = null
                badge.background = GradientDrawable().apply {
                    cornerRadius = 6f * context.resources.displayMetrics.density
                    setColor(chipSurface)
                }
            }
            binding.tvSubBadge.compoundDrawableTintList = android.content.res.ColorStateList.valueOf(foreground)
            listOf(binding.ivDnsBadge, binding.ivKeyAuth, binding.ivTlsFingerprintAuth,
                binding.ivSshFingerprintAuth, binding.ivSshAuthKey, binding.ivSshAuthPassword).forEach {
                it.imageTintList = android.content.res.ColorStateList.valueOf(foreground)
                it.background = GradientDrawable().apply {
                    cornerRadius = 5f * context.resources.displayMetrics.density
                    setColor(chipSurface)
                }
            }

            val ripple = android.content.res.ColorStateList.valueOf(
                if (foreground == Color.WHITE) 0x66FFFFFF else 0x55000000
            )
            fun actionSurface(view: View) {
                val content = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(chipSurface)
                }
                view.background = android.graphics.drawable.RippleDrawable(ripple, content, null)
            }
            binding.btnMore.imageTintList = android.content.res.ColorStateList.valueOf(foreground)
            binding.btnFavorite.imageTintList = android.content.res.ColorStateList.valueOf(
                if (profile.favorite) {
                    androidx.core.content.ContextCompat.getColor(context, R.color.connection_favorite_active)
                } else {
                    foreground
                }
            )
            actionSurface(binding.btnMore)
            actionSurface(binding.btnFavorite)
            bindDelayDisplay(binding, profile, fallback, delay)
        }

        private fun restoreBadge(view: android.widget.TextView, textAttr: String, backgroundAttr: String?) {
            val context = view.context
            view.setBackgroundResource(R.drawable.bg_badge_type)
            view.setTextColor(getThemeColor(context, textAttr, Color.WHITE))
            view.backgroundTintList = backgroundAttr?.let { colorStateList(context, it) }
        }

        private fun colorStateList(context: android.content.Context, attrName: String): android.content.res.ColorStateList =
            android.content.res.ColorStateList.valueOf(getThemeColor(context, attrName, Color.WHITE))

        private fun themedSelectableBackground(view: View): android.graphics.drawable.Drawable? {
            val value = android.util.TypedValue()
            return if (view.context.theme.resolveAttribute(
                    android.R.attr.selectableItemBackgroundBorderless, value, true
                )) {
                androidx.appcompat.content.res.AppCompatResources.getDrawable(view.context, value.resourceId)
            } else null
        }

        private fun getThemeColor(context: android.content.Context, attrName: String, default: Int): Int =
            ThemeColors.color(context, attrName, default)

        private fun formatBytes(bytes: Long): String {
            if (bytes <= 0) return "0 B"
            val units = arrayOf("B", "KB", "MB", "GB", "TB")
            val digitGroups = (kotlin.math.log10(bytes.toDouble()) / kotlin.math.log10(1024.0)).toInt().coerceIn(0, units.size - 1)
            return String.format(java.util.Locale.US, "%.1f %s", bytes / 1024.0.pow(digitGroups.toDouble()), units[digitGroups])
        }
    }

    private var allProfiles: List<Profile> = emptyList()
    private val delays = mutableMapOf<String, String>()
    private var currentQuery: String = ""
    private var filterMode: Int = FILTER_ALL

    class ProfileViewHolder(val binding: ItemProfileBinding) : RecyclerView.ViewHolder(binding.root)

    override fun onViewRecycled(holder: ProfileViewHolder) {
        ProfileImageLoader.cancel(holder.binding.ivAvatarImage)
        ProfileImageLoader.cancel(holder.binding.ivCardBackground)
        super.onViewRecycled(holder)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ProfileViewHolder {
        val binding = ItemProfileBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return ProfileViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ProfileViewHolder, position: Int, payloads: MutableList<Any>) {
        if (payloads.isEmpty()) {
            super.onBindViewHolder(holder, position, payloads)
        } else {
            val profile = getItem(position)
            for (payload in payloads) {
                when (payload) {
                    PAYLOAD_TRAFFIC -> {
                        val context = holder.binding.root.context
                        val surfaceLow = getThemeColor(context, "colorSurfaceContainerLow", Color.LTGRAY)
                        val surfaceHigh = getThemeColor(context, "colorSurfaceContainerHigh", Color.GRAY)
                        val fallback = if (profile.id == selectedProfileId) surfaceHigh else surfaceLow
                        bindFavorite(holder.binding, profile)
                        applyFavoriteChromeContrast(holder.binding, profile, fallback)
                        if (profile.totalTx > 0 || profile.totalRx > 0) {
                            holder.binding.tvStats.visibility = View.VISIBLE
                            holder.binding.tvStats.text = context.getString(
                                CoreR.string.tv_traffic_total_format,
                                formatBytes(profile.totalTx),
                                formatBytes(profile.totalRx)
                            )
                        } else {
                            holder.binding.tvStats.visibility = View.GONE
                        }
                    }
                    PAYLOAD_DELAY -> {
                        val context = holder.binding.root.context
                        val surfaceLow = getThemeColor(context, "colorSurfaceContainerLow", Color.LTGRAY)
                        val surfaceHigh = getThemeColor(context, "colorSurfaceContainerHigh", Color.GRAY)
                        val fallback = if (profile.id == selectedProfileId) surfaceHigh else surfaceLow
                        bindDelay(holder.binding, profile, fallback)
                    }
                }
            }
        }
    }

    override fun onBindViewHolder(holder: ProfileViewHolder, position: Int) {
        val profile = getItem(position)
        holder.binding.apply {
            val context = root.context
            tvName.text = profile.name
            
            // Check memory cache synchronously first so partial rebinds/scrolls never flash the placeholder.
            ProfileImageLoader.cancel(ivAvatarImage)
            val avatarLetterText = when (profile.iconType) {
                Profile.ICON_TYPE_EMOJI -> profile.iconValue
                else -> (profile.name.takeIf { it.isNotBlank() }?.firstOrNull()?.toString() ?: "S").uppercase()
            }
            tvAvatarLetter.text = avatarLetterText
            val isImageAvatar = profile.iconType == Profile.ICON_TYPE_IMAGE || profile.iconType == Profile.ICON_TYPE_URL
            val cachedAvatar = if (isImageAvatar) {
                if (profile.iconType == Profile.ICON_TYPE_URL) {
                    SubscriptionAppearanceManager.peekProfileIconBitmap(profile.iconValue)
                } else {
                    ProfileIconManager.peekCachedBitmap(profile.iconValue)
                }
            } else null
            if (cachedAvatar != null) {
                applyAvatarBitmap(this, cachedAvatar)
            } else {
                ivAvatarImage.setImageDrawable(null)
                ivAvatarImage.visibility = View.GONE
                tvAvatarLetter.visibility = View.VISIBLE
                if (isImageAvatar) {
                    val remote = profile.iconType == Profile.ICON_TYPE_URL
                    val iconSource = profile.iconValue
                    ProfileImageLoader.load(
                        ivAvatarImage,
                        "avatar:${profile.id}:$iconSource",
                        isRemote = remote,
                        loader = {
                            (if (remote) SubscriptionAppearanceManager.loadProfileIconBitmap(context, iconSource)
                            else ProfileIconManager.loadBitmap(context, iconSource))?.also { ProfileIconManager.shouldFitCenter(it) }
                        }
                    ) { bitmap ->
                        if (bitmap != null) {
                            applyAvatarBitmap(this, bitmap)
                        }
                    }
                }
            }
            
            val chain = bindCardDetails(this, profile)

            val isSelected = profile.id == selectedProfileId
            root.isActivated = isSelected
            root.isSelected = isSelected
            bindFavorite(this, profile)
            ViewCompat.setStateDescription(
                root,
                if (isSelected) context.getString(CoreR.string.tv_profile_selected_badge) else null
            )
            root.contentDescription = listOfNotNull(
                profile.name.takeIf { it.isNotBlank() },
                chain.takeIf { it.isNotBlank() },
                tvType.text?.toString()?.takeIf { it.isNotBlank() }
            ).joinToString(", ")
            
            // Safe color resolution using runtime lookup
            val primaryColor = getThemeColor(context, "colorPrimary", Color.BLUE)
            val surfaceLow = getThemeColor(context, "colorSurfaceContainerLow", Color.LTGRAY)
            val surfaceHigh = getThemeColor(context, "colorSurfaceContainerHigh", Color.GRAY)
            val fallbackColor = if (isSelected) surfaceHigh else surfaceLow

            val selectedStrokePx = (2.5f * context.resources.displayMetrics.density + 0.5f).toInt().coerceAtLeast(3)
            cardView.strokeWidth = if (isSelected) selectedStrokePx else 0
            cardView.strokeColor = primaryColor

            renderCardBackground(this, profile, fallbackColor, isSelected, primaryColor)
            applyCardChromeContrast(this, profile, fallbackColor, delays[profile.id] ?: "")
            bindDelay(this, profile, fallbackColor)

            root.setOnClickListener { onProfileClick(profile) }
            btnMore.setOnClickListener { anchor ->
                PopupMenu(context, anchor).apply {
                    inflate(R.menu.profile_context_menu)
                    setOnMenuItemClickListener { item ->
                        when (item.itemId) {
                            R.id.action_share -> onShareClick(profile)
                            R.id.action_push_to_tv -> onPushToTvClick(profile)
                            R.id.action_edit -> onEditClick(profile)
                            R.id.action_delete -> onDeleteClick(profile)
                            else -> return@setOnMenuItemClickListener false
                        }
                        true
                    }
                }.show()
            }
        }
    }

    private fun renderCardBackground(
        binding: ItemProfileBinding,
        profile: Profile,
        fallbackColor: Int,
        isSelected: Boolean,
        primaryColor: Int
    ) {
        val image = binding.ivCardBackground
        var renderedCustom = false
        ProfileImageLoader.cancel(image)
        when (profile.backgroundType) {
            Profile.BACKGROUND_TYPE_SOLID, Profile.BACKGROUND_TYPE_GRADIENT -> {
                renderedCustom = renderStaticCustomBackground(binding, profile, fallbackColor, isSelected)
            }
            Profile.BACKGROUND_TYPE_IMAGE, Profile.BACKGROUND_TYPE_URL -> {
                val context = binding.root.context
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
                    applyBackgroundBitmap(binding, profile, cached, focusX, focusY, fallbackColor, isSelected)
                    return
                }
                clearCardBackground(binding, fallbackColor, isSelected, primaryColor)
                ProfileImageLoader.load(
                    image,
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
                        applyBackgroundBitmap(binding, profile, bitmap, focusX, focusY, fallbackColor, isSelected)
                        applyCardChromeContrast(binding, profile, fallbackColor, delays[profile.id] ?: "")
                    }
                }
            }
            else -> {
                clearCardBackground(binding, fallbackColor, isSelected, primaryColor)
            }
        }
        applyCardTextColors(binding, profile, fallbackColor, renderedCustom)
    }

    private fun applyFavoriteChromeContrast(
        binding: ItemProfileBinding,
        profile: Profile,
        fallback: Int
    ) {
        if (!isCustomBackgroundActive(binding, profile)) {
            binding.btnFavorite.background = themedSelectableBackground(binding.btnFavorite)
            return
        }
        val foreground = cardContrastColor(profile, fallback)
        val chipSurface = chipSurfaceFor(foreground)
        val ripple = android.content.res.ColorStateList.valueOf(
            if (foreground == Color.WHITE) 0x66FFFFFF else 0x55000000
        )
        val content = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(chipSurface)
        }
        binding.btnFavorite.background = android.graphics.drawable.RippleDrawable(ripple, content, null)
        binding.btnFavorite.imageTintList = android.content.res.ColorStateList.valueOf(
            if (profile.favorite) {
                androidx.core.content.ContextCompat.getColor(binding.root.context, R.color.connection_favorite_active)
            } else {
                foreground
            }
        )
    }

    private fun bindDelay(
        binding: ItemProfileBinding,
        profile: Profile,
        fallback: Int,
    ) {
        bindDelayDisplay(binding, profile, fallback, delays[profile.id] ?: "")
    }

    private fun bindFavorite(binding: ItemProfileBinding, profile: Profile) {
        bindFavoriteVisual(binding, profile)
        binding.btnFavorite.setOnClickListener { onFavoriteToggle(profile) }
    }

    fun getProfiles() = allProfiles

    fun updateProfiles(newProfiles: List<Profile>, newSelectedId: String?) {
        val oldSelectedId = selectedProfileId
        allProfiles = newProfiles
        selectedProfileId = newSelectedId
        applyFilterAndSubmit(oldSelectedId)
    }

    fun filter(query: String) {
        currentQuery = query
        applyFilterAndSubmit(selectedProfileId)
    }

    /** 切换筛选 tab（[FILTER_ALL] / [FILTER_FAVORITES] / [FILTER_RECENT]）。 */
    fun setFilterMode(mode: Int) {
        if (filterMode == mode) return
        filterMode = mode
        applyFilterAndSubmit(selectedProfileId)
    }

    fun onItemMove(fromPosition: Int, toPosition: Int) {
        // 搜索态与非「全部」tab 下顺序都不是用户维护的那份（recent 还按时间重排过），拖动会写错 sortIndex。
        if (currentQuery.isNotEmpty() || filterMode != FILTER_ALL) return

        val list = currentList.toMutableList()
        java.util.Collections.swap(list, fromPosition, toPosition)
        submitList(list)
    }

    fun onDragFinished() {
        if (currentQuery.isEmpty() && filterMode == FILTER_ALL) {
            onOrderChanged(currentList)
        }
    }

    /**
     * 选中态（[selectedProfileId]）是适配器级状态，不在 [Profile] 的相等性里，因此
     * "列表内容不变、只有选中项变了"时 DiffUtil 算不出差异，受影响行的高亮不会重绘。
     * 提交后在 commitCallback 中只定点重绘旧/新选中这两行，取代原来的全表 notifyDataSetChanged；
     * 用 commitCallback 而非就地调用，是因为列表提交是异步的，必须等新列表真正落地再取下标。
     */
    private fun applyFilterAndSubmit(oldSelectedId: String?) {
        val byMode = when (filterMode) {
            FILTER_FAVORITES -> allProfiles.filter { it.favorite }
            // 「最近」= 连过的节点，按最近一次成功连接时间倒序；从未连过的不配进这个 tab。
            FILTER_RECENT -> allProfiles.filter { it.lastConnectedAt > 0 }
                .sortedByDescending { it.lastConnectedAt }
            else -> allProfiles
        }
        val filteredList = if (currentQuery.isEmpty()) {
            byMode
        } else {
            byMode.filter { it.name.contains(currentQuery, ignoreCase = true) }
        }
        submitList(filteredList) {
            if (oldSelectedId != selectedProfileId) {
                currentList.indexOfFirst { it.id == oldSelectedId }
                    .takeIf { it >= 0 }?.let { notifyItemChanged(it) }
                currentList.indexOfFirst { it.id == selectedProfileId }
                    .takeIf { it >= 0 }?.let { notifyItemChanged(it) }
            }
        }
    }

    fun updateDelay(profileId: String, delay: String) {
        delays[profileId] = delay
        val index = currentList.indexOfFirst { it.id == profileId }
        if (index != -1) {
            notifyItemChanged(index, PAYLOAD_DELAY)
        }
    }

    fun updateDelays(newDelays: Map<String, String>) {
        if (newDelays.isEmpty()) return
        val changedIds = mutableSetOf<String>()
        newDelays.forEach { (id, delay) ->
            if (delays[id] != delay) {
                delays[id] = delay
                changedIds.add(id)
            }
        }
        if (changedIds.isEmpty()) return
        currentList.forEachIndexed { index, profile ->
            if (profile.id in changedIds) {
                notifyItemChanged(index, PAYLOAD_DELAY)
            }
        }
    }

    class ProfileDiffCallback : DiffUtil.ItemCallback<Profile>() {
        override fun areItemsTheSame(oldItem: Profile, newItem: Profile): Boolean {
            return oldItem.id == newItem.id
        }

        override fun areContentsTheSame(oldItem: Profile, newItem: Profile): Boolean {
            return oldItem == newItem
        }

        override fun getChangePayload(oldItem: Profile, newItem: Profile): Any? {
            return if (oldItem.totalTx != newItem.totalTx || oldItem.totalRx != newItem.totalRx) {
                PAYLOAD_TRAFFIC
            } else {
                super.getChangePayload(oldItem, newItem)
            }
        }
    }
}
