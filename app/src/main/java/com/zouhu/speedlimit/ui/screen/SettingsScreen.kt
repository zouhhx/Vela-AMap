package com.zouhu.speedlimit.ui.screen

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.zouhu.speedlimit.BuildConfig
import com.zouhu.speedlimit.data.map.amap.AmapMapStyle
import com.zouhu.speedlimit.data.nav.NavCameraConfig
import com.zouhu.speedlimit.data.service.ServiceHealth
import com.zouhu.speedlimit.data.service.ServiceStatus
import com.zouhu.speedlimit.data.service.label
import com.zouhu.speedlimit.data.settings.AppSigningInfo
import com.zouhu.speedlimit.data.tts.VoiceConfig
import com.zouhu.speedlimit.feature.accel.ui.AccelActivity
import com.zouhu.speedlimit.ui.component.SlmDialog
import com.zouhu.speedlimit.ui.component.SlmSegmented
import com.zouhu.speedlimit.ui.component.SlmSwitch
import com.zouhu.speedlimit.ui.component.SlmToastHost
import com.zouhu.speedlimit.ui.component.SlmToastState
import com.zouhu.speedlimit.ui.component.SlmTopBar
import com.zouhu.speedlimit.ui.component.rememberSlmToastState
import com.zouhu.speedlimit.ui.theme.LocalSlmColors
import com.zouhu.speedlimit.ui.theme.SlmMotion
import com.zouhu.speedlimit.ui.theme.SlmRadius
import com.zouhu.speedlimit.ui.theme.SlmShapes
import com.zouhu.speedlimit.ui.theme.SlmSpace
import com.zouhu.speedlimit.ui.theme.SlmTypography
import com.zouhu.speedlimit.ui.theme.ThemePolicy
import com.zouhu.speedlimit.ui.theme.rememberReducedMotion
import com.zouhu.speedlimit.ui.theme.slmPressable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val GITHUB_URL = "https://github.com/zouhhx/Velora"
private const val GITHUB_LABEL = "github.com/zouhhx/Velora"

/** Taps on the version label needed to reveal the debug-only developer options. */
private const val DEV_TAP_THRESHOLD = 7
/** A pause longer than this restarts the tap gesture. */
private const val DEV_TAP_WINDOW_MS = 3_000L

private val THRESHOLD_OPTIONS = listOf(0, 5, 10, 15, 20)
private val THRESHOLD_LABELS = THRESHOLD_OPTIONS.map { "+$it%" }
private val APPEARANCE_MODES = listOf(
    ThemePolicy.MODE_SYSTEM,
    ThemePolicy.MODE_LIGHT,
    ThemePolicy.MODE_DARK,
)
private val APPEARANCE_LABELS = listOf("跟随系统", "浅色模式", "深色模式")
private val MAP_STYLE_IDS = AmapMapStyle.OPTIONS.map { it.id }
private val MAP_STYLE_LABELS = AmapMapStyle.OPTIONS.map { it.label }
private val VOICE_SOURCES = listOf(VoiceConfig.SOURCE_COMPACT, VoiceConfig.SOURCE_BAIDU_NATIVE)
private val VOICE_SOURCE_LABELS = listOf("精简播报", "高德原生")
private val BAIDU_MODES = listOf(
    VoiceConfig.BAIDU_MODE_DETAILED,
    VoiceConfig.BAIDU_MODE_CONCISE,
    VoiceConfig.BAIDU_MODE_WARNING,
    VoiceConfig.BAIDU_MODE_MUTE,
)
private val BAIDU_MODE_LABELS = listOf("详细", "简洁", "仅警示", "静音")
private val MIMO_VOICE_LABELS = VoiceConfig.MIMO_VOICE_OPTIONS.map { it.label }
private val NAV_CAMERA_HEIGHT_MODES = NavCameraConfig.OPTIONS.map { it.id }
private val NAV_CAMERA_HEIGHT_LABELS = NavCameraConfig.OPTIONS.map { it.label }

data class SettingsUi(
    val thresholdPct: Int = 10,
    val keepScreenOn: Boolean = true,
    val ttsEnabled: Boolean = true,
    val navVoiceSource: String = VoiceConfig.SOURCE_COMPACT,
    val baiduVoiceMode: String = VoiceConfig.BAIDU_MODE_DETAILED,
    val mimoVoice: String = VoiceConfig.MIMO_VOICE_DEFAULT,
    val appearanceMode: String = ThemePolicy.MODE_SYSTEM,
    val mapStyle: String = AmapMapStyle.STYLE_VELORA,
    val navCameraHeight: String = NavCameraConfig.MODE_AUTO,
    val serverAkMasked: String = "",
    val serverAkConfigured: Boolean = false,
    val serverSkMasked: String = "",
    val serverSkConfigured: Boolean = false,
    val mimoMasked: String = "",
    val mimoConfigured: Boolean = false,
    val mapAkMasked: String = "",
    val mapAkConfigured: Boolean = false,
    val serviceStatus: ServiceStatus = ServiceStatus(),
)

@Composable
fun SettingsScreen(
    state: SettingsUi,
    onThreshold: (Int) -> Unit,
    onTts: (Boolean) -> Unit,
    onNavVoiceSource: (String) -> Unit,
    onBaiduVoiceMode: (String) -> Unit,
    onMimoVoice: (String) -> Unit,
    onKeepScreenOn: (Boolean) -> Unit,
    onAppearanceMode: (String) -> Unit,
    onMapStyle: (String) -> Unit = {},
    onNavCameraHeight: (String) -> Unit = {},
    onOpenDataServices: () -> Unit,
    onClose: () -> Unit,
) {
    val colors = LocalSlmColors.current
    val context = LocalContext.current
    val scrollState = rememberScrollState()
    val toast = rememberSlmToastState()
    // Developer options stay hidden until the version label is tapped repeatedly.
    var devOptionsVisible by rememberSaveable { mutableStateOf(false) }
    var versionTapCount by remember { mutableIntStateOf(0) }
    var lastVersionTapAt by remember { mutableLongStateOf(0L) }

    fun onVersionTap() {
        if (!BuildConfig.DEBUG) return
        val now = System.currentTimeMillis()
        // A pause longer than the window restarts the gesture.
        versionTapCount = if (now - lastVersionTapAt > DEV_TAP_WINDOW_MS) 1 else versionTapCount + 1
        lastVersionTapAt = now
        when {
            versionTapCount >= DEV_TAP_THRESHOLD -> {
                versionTapCount = 0
                devOptionsVisible = true
                toast.show("开发者选项已开启")
            }
            versionTapCount >= DEV_TAP_THRESHOLD - 2 ->
                toast.show("再点 ${DEV_TAP_THRESHOLD - versionTapCount} 次开启开发者选项")
        }
    }

    Box(Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(colors.bg)
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding(),
        ) {
            SlmTopBar(title = "设置", onBack = onClose)

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .verticalScroll(scrollState)
                    .padding(horizontal = SlmSpace.screenH, vertical = SlmSpace.xs),
                verticalArrangement = Arrangement.spacedBy(SlmSpace.sectionGap),
            ) {
                SettingsSection(title = "提醒") {
                    SegmentRow(
                        title = "超速阈值",
                        options = THRESHOLD_LABELS,
                        selectedIndex = THRESHOLD_OPTIONS.indexOf(state.thresholdPct),
                        onSelect = { onThreshold(THRESHOLD_OPTIONS[it]) },
                    )
                    SettingsDivider()
                    ToggleRow("导航语音播报", state.ttsEnabled, onTts)
                    VoiceConfigGroup(
                        state = state,
                        onNavVoiceSource = onNavVoiceSource,
                        onBaiduVoiceMode = onBaiduVoiceMode,
                        onMimoVoice = onMimoVoice,
                    )
                }

                SettingsSection(title = "显示") {
                    ToggleRow("保持屏幕常亮", state.keepScreenOn, onKeepScreenOn)
                    SettingsDivider()
                    SegmentRow(
                        title = "外观模式",
                        options = APPEARANCE_LABELS,
                        selectedIndex = APPEARANCE_MODES.indexOf(state.appearanceMode),
                        onSelect = { onAppearanceMode(APPEARANCE_MODES[it]) },
                    )
                    SettingsDivider()
                    SegmentRow(
                        title = "底图风格",
                        options = MAP_STYLE_LABELS,
                        selectedIndex = MAP_STYLE_IDS.indexOf(state.mapStyle).coerceAtLeast(0),
                        onSelect = { onMapStyle(MAP_STYLE_IDS[it]) },
                    )
                    SettingsDivider()
                    SegmentRow(
                        title = "导航视角高度",
                        options = NAV_CAMERA_HEIGHT_LABELS,
                        selectedIndex = NAV_CAMERA_HEIGHT_MODES.indexOf(state.navCameraHeight).coerceAtLeast(0),
                        onSelect = { onNavCameraHeight(NAV_CAMERA_HEIGHT_MODES[it]) },
                    )
                }

                SettingsSection(title = "工具与服务") {
                    NavigationRow(
                        title = "零百加速",
                        onClick = {
                            runCatching {
                                context.startActivity(Intent(context, AccelActivity::class.java))
                            }
                        },
                    )
                    SettingsDivider()
                    NavigationRow(
                        title = "数据服务与密钥",
                        statusColor = serviceSummaryColor(state),
                        statusDescription = serviceSummaryDescription(state),
                        onClick = onOpenDataServices,
                    )
                }

                SettingsSection(title = "关于") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = SlmSpace.screenH, vertical = SlmSpace.rowV),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Velora",
                            color = colors.text,
                            style = SlmTypography.bodyMedium,
                        )
                        Text(
                            text = "v${BuildConfig.VERSION_NAME}",
                            color = colors.muted,
                            style = SlmTypography.bodySmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.slmPressable(
                                pressedScale = 0.96f,
                                haptic = false,
                                role = null,
                                onClick = { onVersionTap() },
                            ),
                        )
                    }
                    SettingsDivider()
                    NavigationRow(
                        title = "GitHub",
                        trailingText = GITHUB_LABEL,
                        trailingColor = colors.accent,
                        onClick = {
                            val opened = runCatching {
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(GITHUB_URL)))
                            }.isSuccess
                            if (!opened) toast.show("未找到浏览器")
                        },
                    )
                }

                // Developer tools are hidden behind a version-tap gesture and only exist in
                // debug builds. They used to sit in the main list as a normal-looking
                // "诊断" section, which advertised non-product tooling to anyone running a
                // debug APK. The two activities themselves are deliberately untouched.
                if (BuildConfig.DEBUG && devOptionsVisible) {
                    SettingsSection(title = "开发者选项") {
                        NavigationRow(
                            title = "高德真实模拟导航",
                            onClick = {
                                runCatching {
                                    context.startActivity(
                                        Intent().setClassName(
                                            context.packageName,
                                            "com.zouhu.speedlimit.diag.AmapEmulatorNavActivity",
                                        ),
                                    )
                                }
                            },
                        )
                        SettingsDivider()
                        NavigationRow(
                            title = "高德实时回调诊断",
                            onClick = {
                                runCatching {
                                    context.startActivity(
                                        Intent().setClassName(
                                            context.packageName,
                                            "com.zouhu.speedlimit.diag.AmapDiagActivity",
                                        ),
                                    )
                                }
                            },
                        )
                        SettingsDivider()
                        NavigationRow(
                            title = "导航诊断与日志",
                            onClick = {
                                runCatching {
                                    context.startActivity(
                                        Intent().setClassName(
                                            context.packageName,
                                            "com.zouhu.speedlimit.diag.NavDiagActivity",
                                        ),
                                    )
                                }
                            },
                        )
                        SettingsDivider()
                        NavigationRow(
                            title = "导航提醒效果演示",
                            onClick = {
                                runCatching {
                                    context.startActivity(
                                        Intent().setClassName(
                                            context.packageName,
                                            "com.zouhu.speedlimit.diag.NavAlertDemoActivity",
                                        ),
                                    )
                                }
                            },
                        )
                        SettingsDivider()
                        NavigationRow(
                            title = "主页巡航胶囊效果演示",
                            onClick = {
                                runCatching {
                                    context.startActivity(
                                        Intent().setClassName(
                                            context.packageName,
                                            "com.zouhu.speedlimit.diag.CruiseDemoActivity",
                                        ),
                                    )
                                }
                            },
                        )
                    }
                }

                Spacer(Modifier.height(SlmSpace.sectionGap))
            }
        }
        SlmToastHost(toast, Modifier.statusBarsPadding())
    }
}

/**
 * Nested voice configuration.
 *
 * Size and alpha must change together. A fade-only `AnimatedVisibility` reserves its full
 * layout slot on the very first frame, so the card jumped to its final height while the
 * content was still invisible; on collapse the content faded out at full height and only
 * then did the card snap down. An inner `animateContentSize` made it worse: the card had
 * already reserved the space while the column inside it was still growing, which showed up
 * as a blank block. `expandVertically` / `shrinkVertically` animate the slot itself, so the
 * card grows and the content is revealed in one motion.
 */
@Composable
private fun VoiceConfigGroup(
    state: SettingsUi,
    onNavVoiceSource: (String) -> Unit,
    onBaiduVoiceMode: (String) -> Unit,
    onMimoVoice: (String) -> Unit,
) {
    val reducedMotion = rememberReducedMotion()
    val sizeSpec = SlmMotion.motionOrSnap(reducedMotion, SlmMotion.snappySpring<IntSize>())
    val fadeInSpec = SlmMotion.motionOrSnap(reducedMotion, SlmMotion.FadeInSpec)
    val fadeOutSpec = SlmMotion.motionOrSnap(reducedMotion, SlmMotion.FadeOutSpec)

    AnimatedVisibility(
        visible = state.ttsEnabled,
        enter = fadeIn(fadeInSpec) + expandVertically(sizeSpec),
        exit = fadeOut(fadeOutSpec) + shrinkVertically(sizeSpec),
    ) {
        Column(Modifier.fillMaxWidth()) {
            SettingsDivider()
            SegmentRow(
                title = "播报内容",
                options = VOICE_SOURCE_LABELS,
                selectedIndex = VOICE_SOURCES.indexOf(state.navVoiceSource).coerceAtLeast(0),
                onSelect = { onNavVoiceSource(VOICE_SOURCES[it]) },
            )
            AnimatedVisibility(
                visible = state.navVoiceSource == VoiceConfig.SOURCE_BAIDU_NATIVE,
                enter = fadeIn(fadeInSpec) + expandVertically(sizeSpec),
                exit = fadeOut(fadeOutSpec) + shrinkVertically(sizeSpec),
            ) {
                Column(Modifier.fillMaxWidth()) {
                    SettingsDivider()
                    SegmentRow(
                        title = "播报档位",
                        options = BAIDU_MODE_LABELS,
                        selectedIndex = BAIDU_MODES.indexOf(state.baiduVoiceMode).coerceAtLeast(0),
                        onSelect = { onBaiduVoiceMode(BAIDU_MODES[it]) },
                    )
                }
            }
            SettingsDivider()
            SegmentRow(
                title = "播报音色",
                options = MIMO_VOICE_LABELS,
                selectedIndex = VoiceConfig.MIMO_VOICE_OPTIONS
                    .indexOfFirst { it.id == state.mimoVoice }
                    .coerceAtLeast(0),
                onSelect = { onMimoVoice(VoiceConfig.MIMO_VOICE_OPTIONS[it].id) },
            )
        }
    }
}

private enum class SecretField(
    val title: String,
    val help: String,
    val placeholder: String,
) {
    SERVER_AK(
        "服务端 AK",
        "百度服务端 AK，保存后立即重连。",
        "粘贴服务端 AK",
    ),
    MIMO(
        "MiMo / TTS Key",
        "保存后下一次播报生效。",
        "粘贴 MiMo Key",
    ),
    MAP(
        "高德 Android Key",
        "需绑定包名 ${BuildConfig.APPLICATION_ID} 与签名 SHA-1，保存后重启生效。",
        "粘贴高德 Android Key",
    ),
}

@Composable
internal fun DataServicesPage(
    state: SettingsUi,
    onSaveServerAk: (String) -> Unit,
    onSaveMimoKey: (String) -> Unit,
    onSaveMapAk: (String) -> Unit,
    onResetServerAk: () -> Unit,
    onResetMimoKey: () -> Unit,
    onResetMapAk: () -> Unit,
    onBack: () -> Unit,
) {
    val colors = LocalSlmColors.current
    val context = LocalContext.current
    // Saveable so a font-scale / locale change no longer discards a pasted key.
    var editingName by rememberSaveable { mutableStateOf<String?>(null) }
    var editText by rememberSaveable { mutableStateOf("") }
    var resetName by rememberSaveable { mutableStateOf<String?>(null) }
    val toast = rememberSlmToastState()
    val editing = editingName?.let { name -> SecretField.entries.firstOrNull { it.name == name } }
    val resetTarget = resetName?.let { name -> SecretField.entries.firstOrNull { it.name == name } }

    fun openEditor(field: SecretField) {
        editingName = field.name
        editText = ""
    }

    Box(Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(colors.bg)
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding(),
        ) {
            SlmTopBar(title = "数据服务与密钥", onBack = onBack)

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = SlmSpace.screenH, vertical = SlmSpace.xs),
                verticalArrangement = Arrangement.spacedBy(SlmSpace.sectionGap),
            ) {
                SettingsSection(title = "密钥配置") {
                    SecretRow(
                        label = "高德 Android Key",
                        masked = state.mapAkMasked,
                        configured = state.mapAkConfigured,
                        onEdit = { openEditor(SecretField.MAP) },
                        onReset = { resetName = SecretField.MAP.name },
                    )
                    SettingsDivider()
                    SecurityCodeRow(context, toast)
                    SettingsDivider()
                    SecretRow(
                        label = "MiMo / TTS Key",
                        masked = state.mimoMasked,
                        configured = state.mimoConfigured,
                        onEdit = { openEditor(SecretField.MIMO) },
                        onReset = { resetName = SecretField.MIMO.name },
                    )
                }

                SettingsSection(title = "服务状态") {
                    ServiceStatusRow("高德电子狗巡航", state.serviceStatus.cruise)
                }

                Spacer(Modifier.height(SlmSpace.sectionGap))
            }
        }
        SlmToastHost(toast, Modifier.statusBarsPadding())
    }

    editing?.let { field ->
        SlmDialog(
            title = field.title,
            onDismiss = { editingName = null },
            confirmLabel = "保存",
            confirmEnabled = editText.isNotBlank(),
            onConfirm = {
                val value = editText.trim()
                when (field) {
                    SecretField.SERVER_AK -> onSaveServerAk(value)
                    SecretField.MIMO -> onSaveMimoKey(value)
                    SecretField.MAP -> onSaveMapAk(value)
                }
                editingName = null
                editText = ""
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(SlmSpace.sm)) {
                    Text(
                        text = field.help,
                        color = colors.muted,
                        style = SlmTypography.bodySmall,
                    )
                    SlmSecretInput(
                        value = editText,
                        onValueChange = { editText = it },
                        placeholder = field.placeholder,
                    )
                }
            },
        )
    }

    resetTarget?.let { field ->
        SlmDialog(
            title = "恢复内置：${field.title}",
            onDismiss = { resetName = null },
            confirmLabel = "恢复",
            onConfirm = {
                when (field) {
                    SecretField.SERVER_AK -> onResetServerAk()
                    SecretField.MIMO -> onResetMimoKey()
                    SecretField.MAP -> onResetMapAk()
                }
                resetName = null
            },
            text = {
                Text(
                    text = if (field == SecretField.MAP) {
                        "清除本机地图 AK 并恢复内置值，重启后生效。"
                    } else {
                        "清除本机配置并恢复内置值。"
                    },
                    color = colors.muted,
                    style = SlmTypography.bodyMedium,
                )
            },
        )
    }
}

/** Self-drawn filled secret input replacing the Material 3 `OutlinedTextField`. */
@Composable
private fun SlmSecretInput(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
) {
    val colors = LocalSlmColors.current
    var focused by remember { mutableStateOf(false) }
    val borderColor = if (focused) colors.accent else colors.hairlineStrong

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = SlmSpace.touchMin)
            .clip(SlmShapes.md)
            .background(colors.surface2)
            .border(if (focused) 1.dp else 0.5.dp, borderColor, SlmShapes.md)
            .padding(horizontal = SlmSpace.sm),
        contentAlignment = Alignment.CenterStart,
    ) {
        if (value.isEmpty()) {
            Text(
                text = placeholder,
                color = colors.muted,
                style = SlmTypography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            textStyle = SlmTypography.bodyMedium.copy(color = colors.text),
            cursorBrush = SolidColor(colors.accent),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = {}),
            modifier = Modifier
                .fillMaxWidth()
                .onFocusChanged { focused = it.isFocused },
        )
    }
}

@Composable
private fun SettingsSection(
    title: String,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = LocalSlmColors.current
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = title,
            color = colors.muted,
            style = SlmTypography.bodySmall.copy(fontWeight = FontWeight.Medium),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            // Aligned to the same 16dp axis as the row text below it.
            modifier = Modifier.padding(start = SlmSpace.screenH, bottom = SlmSpace.xs),
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(SlmShapes.lg)
                .background(colors.surface)
                .border(0.5.dp, colors.hairline, SlmShapes.lg),
            content = content,
        )
    }
}

@Composable
private fun SettingsDivider() {
    val colors = LocalSlmColors.current
    HorizontalDivider(
        modifier = Modifier.padding(horizontal = SlmSpace.screenH),
        thickness = 0.5.dp,
        color = colors.hairline,
    )
}

@Composable
private fun NavigationRow(
    title: String,
    trailingText: String? = null,
    trailingColor: Color? = null,
    statusColor: Color? = null,
    statusDescription: String? = null,
    onClick: () -> Unit,
) {
    val colors = LocalSlmColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .slmPressable(pressedScale = 0.985f, onClickLabel = title, onClick = onClick)
            .padding(horizontal = SlmSpace.screenH, vertical = SlmSpace.rowV),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(SlmSpace.xs),
    ) {
        Text(
            text = title,
            color = colors.text,
            style = SlmTypography.bodyMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (statusColor != null) {
            Box(
                Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(statusColor)
                    // The dot is colour-only; this is its only non-colour channel.
                    .semantics { contentDescription = statusDescription ?: "服务状态" },
            )
        }
        if (trailingText != null) {
            Text(
                text = trailingText,
                color = trailingColor ?: colors.muted,
                style = SlmTypography.bodySmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        RowChevron(colors.dim)
    }
}

@Composable
private fun RowChevron(color: Color) {
    Spacer(
        modifier = Modifier
            .size(16.dp)
            .drawWithCache {
                val path = Path().apply {
                    moveTo(size.width * 0.36f, size.height * 0.22f)
                    lineTo(size.width * 0.66f, size.height * 0.50f)
                    lineTo(size.width * 0.36f, size.height * 0.78f)
                }
                val stroke = Stroke(1.8.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                onDrawBehind { drawPath(path, color, style = stroke) }
            },
    )
}

@Composable
private fun SecurityCodeRow(context: Context, toast: SlmToastState) {
    val colors = LocalSlmColors.current
    val sha1 by produceState(initialValue = "—", key1 = context) {
        value = withContext(Dispatchers.IO) { AppSigningInfo.sha1(context) }
    }
    val packageName = context.packageName
    val copyText = "SHA-1: $sha1; package: $packageName"
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = SlmSpace.screenH, vertical = SlmSpace.rowV),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(SlmSpace.sm),
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = "当前安全码",
                color = colors.muted,
                style = SlmTypography.labelSmall,
            )
            Text(
                text = sha1,
                color = colors.text,
                style = SlmTypography.labelSmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = packageName,
                color = colors.dim,
                style = SlmTypography.labelSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Box(
            modifier = Modifier
                .heightIn(min = SlmSpace.touchMin)
                .clip(SlmShapes.pill)
                .background(colors.accentDim)
                .slmPressable(
                    pressedScale = 0.94f,
                    onClickLabel = "复制安全码",
                    onClick = {
                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                        if (clipboard == null) {
                            toast.show("复制失败：剪贴板不可用")
                        } else {
                            clipboard.setPrimaryClip(ClipData.newPlainText("Velora signing", copyText))
                            toast.show("安全码已复制")
                        }
                    },
                )
                .padding(horizontal = SlmSpace.sm),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = "复制",
                color = colors.accent,
                style = SlmTypography.labelLarge,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun serviceSummaryColor(state: SettingsUi): Color {
    val colors = LocalSlmColors.current
    if (!state.mapAkConfigured) return colors.amber
    return when (state.serviceStatus.cruise) {
        ServiceHealth.ACTIVE -> colors.green
        ServiceHealth.EXPIRED, ServiceHealth.QUOTA, ServiceHealth.UNAVAILABLE -> colors.amber
        ServiceHealth.CONNECTING -> colors.blue
        else -> colors.dim
    }
}

/** Non-colour channel for the Settings-home status dot. */
internal fun serviceSummaryDescription(state: SettingsUi): String {
    if (!state.serverAkConfigured) return "数据服务异常：服务端 AK 未配置"
    val statuses = listOf(
        state.serviceStatus.cruise,
        state.serviceStatus.horizon,
        state.serviceStatus.lamp,
    )
    return when {
        statuses.all { it == ServiceHealth.ACTIVE } -> "数据服务正常"
        statuses.any { it == ServiceHealth.EXPIRED } -> "数据服务异常：未开通或已过期"
        statuses.any { it == ServiceHealth.QUOTA } -> "数据服务异常：配额已用尽"
        statuses.any { it == ServiceHealth.UNAVAILABLE } -> "数据服务异常：暂不可用"
        statuses.any { it == ServiceHealth.CONNECTING } -> "数据服务连接中"
        else -> "数据服务未连接"
    }
}

/** Actionable next step for each health state, shown under the status label. */
internal fun serviceAdvice(health: ServiceHealth): String? = when (health) {
    ServiceHealth.ACTIVE -> null
    ServiceHealth.CONNECTING -> null
    ServiceHealth.IDLE -> "进入巡航后自动连接"
    ServiceHealth.UNCONFIGURED -> "在上方填写对应 AK 后生效"
    ServiceHealth.EXPIRED -> "到百度控制台续期高级服务后自动恢复"
    ServiceHealth.QUOTA -> "约 15 分钟后自动重试，也可换用新的 AK"
    ServiceHealth.UNAVAILABLE -> "稍后自动重试；若持续请检查网络"
}

@Composable
private fun SecretRow(
    label: String,
    masked: String,
    configured: Boolean,
    onEdit: () -> Unit,
    onReset: () -> Unit,
) {
    val colors = LocalSlmColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = SlmSpace.screenH, vertical = SlmSpace.rowV),
        horizontalArrangement = Arrangement.spacedBy(SlmSpace.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = label,
                color = colors.text,
                style = SlmTypography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = if (configured) masked else "未配置",
                color = if (configured) colors.muted else colors.amber,
                style = SlmTypography.labelSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Box(
            modifier = Modifier
                .heightIn(min = SlmSpace.touchMin)
                .clip(SlmShapes.sm)
                .slmPressable(pressedScale = 0.94f, onClickLabel = "修改$label", onClick = onEdit)
                .padding(horizontal = SlmSpace.xs),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = "修改",
                color = colors.accent,
                style = SlmTypography.labelLarge,
                maxLines = 1,
            )
        }
        if (configured) {
            Box(
                modifier = Modifier
                    .heightIn(min = SlmSpace.touchMin)
                    .clip(SlmShapes.sm)
                    .slmPressable(
                        pressedScale = 0.94f,
                        onClickLabel = "恢复内置$label",
                        onClick = onReset,
                    )
                    .padding(horizontal = SlmSpace.xs),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "恢复内置",
                    color = colors.dim,
                    style = SlmTypography.labelSmall,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun ServiceStatusRow(label: String, health: ServiceHealth) {
    val colors = LocalSlmColors.current
    val color = when (health) {
        ServiceHealth.ACTIVE -> colors.green
        ServiceHealth.EXPIRED, ServiceHealth.QUOTA, ServiceHealth.UNAVAILABLE -> colors.amber
        ServiceHealth.CONNECTING -> colors.blue
        ServiceHealth.UNCONFIGURED, ServiceHealth.IDLE -> colors.dim
    }
    val advice = serviceAdvice(health)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = SlmSpace.screenH, vertical = SlmSpace.rowV),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                color = colors.text,
                style = SlmTypography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(SlmSpace.xs),
            ) {
                Box(
                    Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(color),
                )
                Text(
                    text = health.label(),
                    color = color,
                    style = SlmTypography.labelSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (advice != null) {
            Text(
                text = advice,
                color = colors.muted,
                style = SlmTypography.labelSmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun ToggleRow(
    label: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
) {
    val colors = LocalSlmColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .slmPressable(
                pressedScale = 0.985f,
                role = null,
                onClickLabel = label,
                onClick = { onChange(!checked) },
            )
            .padding(horizontal = SlmSpace.screenH, vertical = SlmSpace.rowV),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            color = colors.text,
            style = SlmTypography.bodyMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(end = SlmSpace.sm),
        )
        SlmSwitch(
            checked = checked,
            onCheckedChange = onChange,
            onClickLabel = label,
        )
    }
}

@Composable
private fun SegmentRow(
    title: String,
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    hint: String? = null,
) {
    val colors = LocalSlmColors.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            // 10dp inset completes the concentric chain with the 20dp card.
            .padding(horizontal = SlmRadius.sm, vertical = SlmSpace.rowV),
        verticalArrangement = Arrangement.spacedBy(SlmSpace.sm),
    ) {
        Text(
            text = title,
            color = colors.text,
            style = SlmTypography.bodyMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = SlmSpace.xs),
        )
        SlmSegmented(
            options = options,
            selectedIndex = selectedIndex,
            onSelect = onSelect,
        )
        if (!hint.isNullOrBlank()) {
            Text(
                text = hint,
                color = colors.muted,
                style = SlmTypography.labelSmall,
                modifier = Modifier.padding(start = SlmSpace.xs),
            )
        }
    }
}
