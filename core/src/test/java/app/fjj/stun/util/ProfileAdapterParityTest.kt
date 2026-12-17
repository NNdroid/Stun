package app.fjj.stun.util

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 「三端节点列表必须共用 `ProfileRowAdapter`」的机械护栏。
 *
 * 三个 `ProfileAdapter{Car,XR,Wear}` 曾经各写一遍完整逻辑（60% 非空行逐字相同），
 * 而且**已经漂移出行为差异**：只有 XR 有 `updateDelays()`（批量回填），
 * car 逐个 `updateDelay()` ⇒ 一轮测速触发 N 次 `notifyDataSetChanged()`。
 *
 * 钉住三条：
 *  1. 三端适配器都继承 [app.fjj.stun.ui.ProfileRowAdapter]，各自只剩 `createRowViews`；
 *  2. 列表数据与延迟的持有字段只在基类里（不许在子类复制一份 `profiles` / `delayMap`）；
 *  3. 测速回填一律走 `updateDelays` 批量版。
 */
class ProfileAdapterParityTest {

    private val repoRoot: File by lazy {
        generateSequence(File(".").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle").isFile || File(it, "settings.gradle.kts").isFile }
            ?: throw AssertionError("从 ${File(".").absolutePath} 往上找不到 settings.gradle")
    }

    /** 剥掉注释只看代码：这些文件的 KDoc 里大量解释"为什么不自己写"（护栏存在的理由）。 */
    private fun code(relative: String): String {
        val f = File(repoRoot, relative)
        if (!f.isFile) throw AssertionError("找不到 ${relative}（解析为 ${f.absolutePath}）")
        val src = f.readText()
        val out = StringBuilder(src.length)
        var i = 0
        while (i < src.length) {
            when {
                src[i] == '"' -> {
                    val start = i; i++
                    while (i < src.length && src[i] != '"') { if (src[i] == '\\') i++; i++ }
                    i = (i + 1).coerceAtMost(src.length)
                    out.append(src, start, i)
                }
                src.startsWith("//", i) -> { while (i < src.length && src[i] != '\n') i++ }
                src.startsWith("/*", i) -> {
                    i += 2
                    while (i < src.length && !src.startsWith("*/", i)) i++
                    i = (i + 2).coerceAtMost(src.length)
                }
                else -> { out.append(src[i]); i++ }
            }
        }
        return out.toString()
    }

    private val adapters = listOf(
        "car" to "car/src/main/java/app/fjj/stun/car/ProfileAdapterCar.kt",
        "xr" to "xr/src/main/java/app/fjj/stun/xr/ProfileAdapterXR.kt",
        "wear" to "wear/src/main/java/app/fjj/stun/wear/ProfileAdapterWear.kt",
    )

    @Test
    fun allThreeAdaptersExtendTheSharedBase() {
        for ((name, path) in adapters) {
            val c = code(path)
            assertTrue("$name 适配器应继承 ProfileRowAdapter", c.contains("ProfileRowAdapter("))
            assertTrue("$name 应只实现 createRowViews", c.contains("override fun createRowViews"))
        }
    }

    /**
     * 子类不许自带数据源。
     *
     * 反事实：若有人图方便在子类里加一个 `private val profiles = mutableListOf<Profile>()`
     * 准备做局部优化，基类的 `getItemCount()` 与它就会脱节 —— 表现为"清空后列表还显示旧数据"
     * 这类极难查的问题。所以直接禁掉字段名。
     */
    @Test
    fun allThreeLayoutsBindTheSharedProfileBackgroundLayer() {
        for ((name, path) in adapters) {
            val adapter = code(path)
            assertTrue("$name 应把背景 ImageView 注入共享适配器", adapter.contains("binding.profileRowBackground"))
            val layoutPath = "$name/src/main/res/layout/item_profile_$name.xml"
            val layout = File(repoRoot, layoutPath).readText()
            assertTrue("$name 布局应有独立背景覆盖层", layout.contains("@+id/profile_row_background"))
            assertTrue("$name 背景覆盖层不应参与行内容测量", layout.contains("android:scaleType=\"centerCrop\""))
        }
        val base = code("core/src/main/java/app/fjj/stun/ui/ProfileRowAdapter.kt")
        assertTrue("共享适配器应渲染三种背景模式", base.contains("Profile.BACKGROUND_TYPE_SOLID") &&
            base.contains("Profile.BACKGROUND_TYPE_GRADIENT") && base.contains("Profile.BACKGROUND_TYPE_IMAGE"))
    }

    @Test
    fun customBackgroundContrastAlsoCoversBadgesAndCornerActions() {
        val appAdapter = code("app/src/main/java/app/fjj/stun/ui/ProfileAdapter.kt")
        assertTrue("手机端应统一处理卡片徽标对比度", appAdapter.contains("applyCardChromeContrast"))
        assertTrue("手机端更多操作按钮应使用对比色", appAdapter.contains("btnMore.imageTintList"))
        assertTrue("收藏操作按钮应保持可辨识", appAdapter.contains("actionSurface(binding.btnFavorite)"))

        val tvAdapter = code("tv/src/main/java/app/fjj/stun/tv/ProfileAdapterTV.kt")
        assertTrue("TV 协议徽标应应用对比度", tvAdapter.contains("applyBadgeContrast"))
        assertTrue("TV 选中徽标应应用对比度", tvAdapter.contains("holder.tvSelectedBadge"))
        assertTrue("TV 图片背景应复用统一的可读性遮罩", tvAdapter.contains("ProfileBackgroundContrast.IMAGE_SCRIM_ALPHA"))
        assertTrue("TV 自定义纯色背景应动态选择焦点描边颜色", tvAdapter.contains("ProfileBackgroundContrast.focusColor(backgroundColor)"))
        assertTrue("TV 自定义渐变应按整个渐变范围选择焦点描边颜色", tvAdapter.contains("focusColor(start, end, gradient = true)"))
        assertTrue("TV 自定义图片应按应用遮罩后的像素选择焦点描边颜色", tvAdapter.contains("ProfileBackgroundContrast.imageFocusColor(bitmap)"))
        assertTrue("选中态和遥控焦点态都应使用自适应描边", tvAdapter.contains("val adaptiveStroke = holder.focusStrokeColor"))
        assertFalse("TV 不应使用较弱的硬编码图片遮罩", tvAdapter.contains("Color.argb(92, 0, 0, 0)"))

        val shared = code("core/src/main/java/app/fjj/stun/ui/ProfileRowAdapter.kt")
        assertTrue("Car/XR/Wear 协议徽标应应用对比度", shared.contains("views.type.setTextColor(custom)"))
    }

    @Test
    fun profileEditorUsesTheSameAvatarCropPolicyAsTheNodeList() {
        val editor = code("app/src/main/java/app/fjj/stun/ui/ProfileEditActivity.kt")
        assertTrue("编辑页头像预览应使用透明内容边界判断", editor.contains("ProfileIconManager.shouldFitCenter(bitmap)"))
        assertTrue("编辑页应完整显示透明 Logo", editor.contains("ImageView.ScaleType.FIT_CENTER"))
        assertTrue("编辑页应裁剪普通照片填满头像", editor.contains("ImageView.ScaleType.CENTER_CROP"))
    }

    @Test
    fun profileBackgroundEditorDecodesPreviewsOffMainThreadAndRejectsStaleResults() {
        val editor = code("app/src/main/java/app/fjj/stun/ui/ProfileEditActivity.kt")
        assertEquals(
            "背景编辑器只能通过一个受控的 IO 加载入口读取和解码背景图",
            1,
            Regex("ProfileBackgroundManager\\.loadBitmap").findAll(editor).count(),
        )
        val loadStart = editor.indexOf("backgroundBitmapJob = lifecycleScope.launch")
        val loadEnd = editor.indexOf("val updateImagePanel: () -> Unit", loadStart)
        assertTrue("背景图加载任务应存在", loadStart >= 0 && loadEnd > loadStart)
        val loader = editor.substring(loadStart, loadEnd)
        assertTrue("背景图读取必须运行在 Dispatchers.IO", loader.contains("withContext(Dispatchers.IO)"))
        assertTrue("异步结果必须检查请求 generation", loader.contains("generation == backgroundBitmapGeneration"))
        assertTrue("异步结果必须检查编辑器会话仍有效", loader.contains("backgroundEditorActive"))
        assertTrue("异步结果必须检查当前草稿图片 hash", loader.contains("backgroundImageHash == hash"))
        assertTrue("弹窗关闭时必须取消加载任务", editor.contains("backgroundBitmapJob?.cancel()"))
    }

    @Test
    fun imageBackgroundEditorHidesTheEntireColorPalette() {
        val editor = code("app/src/main/java/app/fjj/stun/ui/ProfileEditActivity.kt")
        val bgSheetLayout = code("app/src/main/res/layout/bottom_sheet_profile_background.xml")
        val colorCardStart = bgSheetLayout.indexOf("android:id=\"@+id/card_bg_color_controls\"")
        val swatchPos = bgSheetLayout.indexOf("android:id=\"@+id/layout_palette_swatches\"")
        val imageCardStart = bgSheetLayout.indexOf("android:id=\"@+id/card_bg_image_controls\"")
        assertTrue(
            "纯色和渐变控件应统一收纳在颜色面板中",
            colorCardStart >= 0 && swatchPos > colorCardStart && swatchPos < imageCardStart,
        )
        assertTrue(
            "图片模式不得显示颜色面板",
            editor.contains("sheetBinding.cardBgColorControls.visibility = if (showColorControls) View.VISIBLE else View.GONE"),
        )
        assertTrue(
            "颜色面板只允许纯色和渐变模式显示",
            editor.contains("draft.backgroundType == Profile.BACKGROUND_TYPE_SOLID") &&
                editor.contains("draft.backgroundType == Profile.BACKGROUND_TYPE_GRADIENT"),
        )
    }

    @Test
    fun noAdapterKeepsItsOwnDataSource() {
        for ((name, path) in adapters) {
            val c = code(path)
            assertFalse("$name 不该自带 profiles 列表", c.contains("mutableListOf<Profile>"))
            assertFalse("$name 不该自带 delayMap", c.contains("mutableMapOf<String, String>"))
            assertFalse("$name 不该自带 selectedProfileId", c.contains("selectedProfileId"))
        }
    }

    /** 基类必须提供批量回填，且**不提供**单个版 —— 否则"逐个刷"这个坑会被再踩一次。 */
    @Test
    fun sharedBaseProvidesBatchDelayUpdateOnly() {
        val c = code("core/src/main/java/app/fjj/stun/ui/ProfileRowAdapter.kt")
        assertTrue("基类应提供 updateDelays 批量回填", c.contains("fun updateDelays("))
        assertFalse(
            "基类不该再提供单个 updateDelay（那是 N 次全量重绘的来源）",
            c.contains("fun updateDelay("),
        )
    }

    /**
     * 测速回填必须走批量版 —— **只针对共用基类的三端**。
     *
     * 这是本护栏存在的直接原因：car 曾是 `profiles.forEach { adapter.updateDelay(...) }`
     * ⇒ 一轮测速 N 次 `notifyDataSetChanged()`（整表重绘）；XR 早就是 `updateDelays(filled)`。
     *
     * ⚠️ **不要把 app 的 `ProfileAdapter` 与 tv 的 `ProfileAdapterTV` 也列进来**：
     * 那两个是独立的 `ListAdapter` + DiffUtil 实现，`updateDelay` 内部是
     * `notifyItemChanged(index, PAYLOAD_DELAY)`（**只刷一行**，且带 payload 避免整行重绑）。
     * 那里逐个调用是正确且高效的实现，不是漂移 —— 第一版把五个文件全列进去，
     * 测试直接变红，核对后确认是护栏范围划错，不是代码有问题。
     */
    @Test
    fun theThreeSharedBaseAdaptersDontPingNodesOneByOne() {
        val activities = listOf(
            "car" to "car/src/main/java/app/fjj/stun/car/CarMainActivity.kt",
            "xr" to "xr/src/main/java/app/fjj/stun/xr/XRMainActivity.kt",
            "wear" to "wear/src/main/java/app/fjj/stun/wear/WearMainActivity.kt",
        )
        val offenders = activities
            .map { (name, path) -> name to code(path) }
            // 形态是 forEach 里出现 updateDelay( —— 那就是逐次 notifyDataSetChanged
            .filter { (_, c) -> Regex("""forEach\s*\{[^}]*\.updateDelay\(""").containsMatchIn(c) }
            .map { it.first }
        assertTrue("这些地方逐个回填延迟，应改用 updateDelays 批量版：$offenders", offenders.isEmpty())
    }

    /**
     * 布局**刻意不合并** —— 这是有意决策，护栏钉住它以防将来有人"顺手去重"。
     *
     * `item_profile_{car,xr,wear}.xml` 看着像重复，实则是真实端差异：
     * 车机 64dp 带地址+延迟两行；手表 48dp 只有名称+协议徽章。
     * 合并要引入一堆 `visibility` 开关 + `?attr/` 条件，比留三份更难维护。
     */
    @Test
    fun rowLayoutsStayPerModule() {
        val modules = listOf("car", "xr", "wear")
        val layouts = modules.map { File(repoRoot, "$it/src/main/res/layout/item_profile_$it.xml") }
        assertEquals("三端各留一份自己的行布局（端差异，不要合并）", 3, layouts.count { it.isFile })
        // 确认真的是端差异：手表那份没有地址/延迟控件
        val wear = File(repoRoot, "wear/src/main/res/layout/item_profile_wear.xml").readText()
        assertFalse("手表布局本就没有地址控件", wear.contains("item_addr"))
        assertFalse("手表布局本就没有延迟控件", wear.contains("item_delay"))
    }
}
