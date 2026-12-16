package com.example.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateRectAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.theme.LocalKhaznatyColors
import kotlin.math.roundToInt

enum class TutorialTargetId {
    NET_WORTH_CARD,
    MARKET_RATES_SECTION,
    QUICK_TX_BUTTON,
    TAB_WALLETS,
    TAB_ASSETS,
    TAB_ANALYTICS,
    TAB_ALERTS,
    TUTORIAL_HELP_BUTTON,
}

data class TutorialStepSpec(
    val targetId: TutorialTargetId,
    val tab: KhaznatyTab,
    val title: String,
    val description: String,
    val tip: String,
)

@Stable
class TutorialController {
    private val targetBounds = mutableStateMapOf<TutorialTargetId, Rect>()

    fun registerTarget(id: TutorialTargetId, boundsInRoot: Rect) {
        if (boundsInRoot.width > 0f && boundsInRoot.height > 0f) {
            targetBounds[id] = boundsInRoot
        }
    }

    fun getTargetBounds(id: TutorialTargetId): Rect? = targetBounds[id]

    companion object {
        val DEFAULT_STEPS: List<TutorialStepSpec> = listOf(
            TutorialStepSpec(
                targetId = TutorialTargetId.NET_WORTH_CARD,
                tab = KhaznatyTab.DASHBOARD,
                title = "لوحة ثروتك وأصولك",
                description = "هنا بتتابع إجمالي صافي ثروتك بالجنيه لحظياً، وتقدر تعدّل رصيد الكاش في اليد بضغطة واحدة أو تتابع توزيع المحافظ والذهب والعملات.",
                tip = "تلميح: اضغط «تعديل الكاش» لتسجيل السيولة النقدية الحالية فوراً.",
            ),
            TutorialStepSpec(
                targetId = TutorialTargetId.MARKET_RATES_SECTION,
                tab = KhaznatyTab.DASHBOARD,
                title = "أسعار الذهب والدولار الحية",
                description = "اضغط على هذا القسم لفتحه ومتابعة أسعار الصرف وعيارات الذهب الحية مع إمكانية التبديل بين آي صاغة، جولد بيليون، إي دهب، أو السعر العالمي.",
                tip = "تلميح: البيانات تتحدث تلقائياً ومُخزنة بذكاء لتقليل استهلاك الإنترنت.",
            ),
            TutorialStepSpec(
                targetId = TutorialTargetId.QUICK_TX_BUTTON,
                tab = KhaznatyTab.DASHBOARD,
                title = "إضافة معاملة سريعة (+ معاملة)",
                description = "من أي شاشة داخل التطبيق، اضغط هنا لإضافة دخل أو مصروف جديد واختيار القناة (كاش، حساب بنكي، أو محفظة إلكترونية).",
                tip = "تلميح: يتم تحديث رصيد المحفظة أو الكاش تلقائياً مع كل معاملة.",
            ),
            TutorialStepSpec(
                targetId = TutorialTargetId.TAB_WALLETS,
                tab = KhaznatyTab.WALLETS,
                title = "تبويب المحافظ والتحويلات",
                description = "أضف محافظك الإلكترونية (فودافون، اتصالات، أورنج، وي باي، إنستاباي) والحسابات البنكية، وسجّل التحويلات أو السحب مع حساب الرسوم والحدود اليومية.",
                tip = "تلميح: يدعم السحب النقدي وإضافة المبلغ المسحوب للكاش في اليد تلقائياً.",
            ),
            TutorialStepSpec(
                targetId = TutorialTargetId.TAB_ASSETS,
                tab = KhaznatyTab.ASSETS,
                title = "تبويب الأصول (الذهب والعملات)",
                description = "سجّل سبائكك وعيارات الذهب (24، 21، 18، الجنيه الذهب) أو العملات الأجنبية بسعر الشراء، وتابع أرباحك مع إمكانية البيع الجزئي أو الكلي وإيداع العائد في محفظتك.",
                tip = "تلميح: يمكنك أيضاً ضبط نسبة الفارق المحلي للذهب يدوياً أو تلقائياً.",
            ),
            TutorialStepSpec(
                targetId = TutorialTargetId.TAB_ANALYTICS,
                tab = KhaznatyTab.ANALYTICS,
                title = "التحليل الشهري وسجل المعاملات",
                description = "استعرض ملخص الدخل والمصروفات بالرسوم البيانية حسب الفئة، وإذا حذفت أي معاملة من السجل يعود الرصيد لحالته السابقة تلقائياً.",
                tip = "تلميح: اضغط على أيقونة الحذف بجانب أي معاملة للتراجع عنها بأمان.",
            ),
            TutorialStepSpec(
                targetId = TutorialTargetId.TAB_ALERTS,
                tab = KhaznatyTab.ALERTS,
                title = "تنبيهات تغير الأسعار",
                description = "أنشئ قواعد تنبيه ذكية للذهب أو العملات عند تجاوز سعر معين أو الهبوط أو التغير بنسبة مئوية لتصلك إشعارات فورية.",
                tip = "تلميح: تقدر تتحكم في وتيرة التحديث التلقائي من نفس الصفحة.",
            ),
            TutorialStepSpec(
                targetId = TutorialTargetId.TUTORIAL_HELP_BUTTON,
                tab = KhaznatyTab.SECURITY,
                title = "الأمان والنسخ — وإعادة الجولة",
                description = "في تبويب الأمان يمكنك تفعيل رمز PIN والبصمة وأخذ نسخة احتياطية سحابية أو محلية. وللرجوع لهذه الجولة التعريفية في أي وقت اضغط على علامة (?) هنا أو من صفحة الأمان.",
                tip = "أنت الآن جاهز! رصيدك يبدأ نظيفاً لتسجيل بياناتك الحقيقية.",
            ),
        )
    }
}

val LocalTutorialController = compositionLocalOf<TutorialController?> { null }

fun Modifier.tutorialTarget(id: TutorialTargetId): Modifier = composed {
    val controller = LocalTutorialController.current
    if (controller == null) {
        this
    } else {
        this.onGloballyPositioned { coords ->
            if (coords.isAttached) {
                controller.registerTarget(id, coords.boundsInRoot())
            }
        }
    }
}

@Composable
fun SpotlightTutorialOverlay(
    visible: Boolean,
    stepIndex: Int,
    steps: List<TutorialStepSpec>,
    controller: TutorialController,
    onStepChange: (Int) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (!visible || steps.isEmpty()) return

    val safeIndex = stepIndex.coerceIn(0, steps.lastIndex)
    val currentStep = steps[safeIndex]
    val ext = LocalKhaznatyColors.current
    val density = LocalDensity.current
    val safeInsets = WindowInsets.safeDrawing.asPaddingValues()

    BackHandler(enabled = visible) {
        if (safeIndex > 0) {
            onStepChange(safeIndex - 1)
        } else {
            onDismiss()
        }
    }

    var rootOrigin by remember { mutableStateOf(Offset.Zero) }
    var rootSize by remember { mutableStateOf(IntSize.Zero) }
    var cardSize by remember { mutableStateOf(IntSize.Zero) }

    val rawBounds = controller.getTargetBounds(currentStep.targetId)
    val localBounds = remember(rawBounds, currentStep.targetId, rootOrigin, rootSize) {
        if (rawBounds != null && rootSize.width > 0 && rootSize.height > 0) {
            val translated = rawBounds.translate(-rootOrigin.x, -rootOrigin.y)
            val padPx = with(density) { 6.dp.toPx() }
            Rect(
                left = (translated.left - padPx).coerceAtLeast(0f),
                top = (translated.top - padPx).coerceAtLeast(0f),
                right = (translated.right + padPx).coerceAtMost(rootSize.width.toFloat()),
                bottom = (translated.bottom + padPx).coerceAtMost(rootSize.height.toFloat()),
            )
        } else {
            val cx = (rootSize.width / 2f).coerceAtLeast(100f)
            val cy = (rootSize.height / 2f).coerceAtLeast(100f)
            Rect(cx - 80f, cy - 40f, cx + 80f, cy + 40f)
        }
    }

    val animatedRect by animateRectAsState(
        targetValue = localBounds,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMediumLow,
        ),
        label = "spotlight_rect",
    )

    val pulseTransition = rememberInfiniteTransition(label = "spotlight_pulse")
    val pulseScale by pulseTransition.animateFloat(
        initialValue = 0f,
        targetValue = with(density) { 5.dp.toPx() },
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1000, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "pulse_offset",
    )
    val primaryColor = MaterialTheme.colorScheme.primary

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(220)),
        exit = fadeOut(tween(180)),
        modifier = modifier
            .fillMaxSize()
            .onGloballyPositioned { coords ->
                rootOrigin = coords.positionInRoot()
            }
            .onSizeChanged { rootSize = it }
            .pointerInput(safeIndex) {
                // Consume background taps so user doesn't accidentally click underneath while reading
                detectTapGestures { }
            },
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            // Dimmed overlay with crisp spotlight cutout + glowing hover ring
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen),
            ) {
                drawRect(color = Color.Black.copy(alpha = 0.74f))

                if (rawBounds != null && animatedRect.width > 4f && animatedRect.height > 4f) {
                    val cornerPx = 18.dp.toPx()
                    drawRoundRect(
                        color = Color.Transparent,
                        topLeft = Offset(animatedRect.left, animatedRect.top),
                        size = Size(animatedRect.width, animatedRect.height),
                        cornerRadius = CornerRadius(cornerPx, cornerPx),
                        blendMode = BlendMode.Clear,
                    )

                    // Outer soft hover glow ring
                    drawRoundRect(
                        color = primaryColor.copy(alpha = 0.42f),
                        topLeft = Offset(animatedRect.left - pulseScale, animatedRect.top - pulseScale),
                        size = Size(
                            animatedRect.width + pulseScale * 2f,
                            animatedRect.height + pulseScale * 2f,
                        ),
                        cornerRadius = CornerRadius(cornerPx + pulseScale, cornerPx + pulseScale),
                        style = Stroke(width = 3.dp.toPx()),
                    )

                    // Crisp inner highlight border
                    drawRoundRect(
                        color = primaryColor,
                        topLeft = Offset(animatedRect.left, animatedRect.top),
                        size = Size(animatedRect.width, animatedRect.height),
                        cornerRadius = CornerRadius(cornerPx, cornerPx),
                        style = Stroke(width = 2.dp.toPx()),
                    )
                }
            }

            // Compute smart non-overlapping tooltip card Y coordinate
            val topSafePx = with(density) { (safeInsets.calculateTopPadding() + 12.dp).toPx() }
            val bottomSafePx = with(density) { (safeInsets.calculateBottomPadding() + 16.dp).toPx() }
            val gapPx = with(density) { 14.dp.toPx() }
            val rootH = rootSize.height.toFloat().coerceAtLeast(1f)
            val cardH = cardSize.height.toFloat()

            val targetY = if (rawBounds == null || cardH <= 0f) {
                ((rootH - cardH) / 2f).coerceIn(topSafePx, (rootH - bottomSafePx - cardH).coerceAtLeast(topSafePx))
            } else {
                val spaceBelow = rootH - bottomSafePx - (animatedRect.bottom + gapPx)
                val spaceAbove = (animatedRect.top - gapPx) - topSafePx
                val preferredY = when {
                    spaceBelow >= cardH -> animatedRect.bottom + gapPx
                    spaceAbove >= cardH -> animatedRect.top - gapPx - cardH
                    animatedRect.center.y > rootH / 2f -> topSafePx
                    else -> rootH - bottomSafePx - cardH
                }
                preferredY.coerceIn(topSafePx, (rootH - bottomSafePx - cardH).coerceAtLeast(topSafePx))
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .offset { IntOffset(0, targetY.roundToInt()) }
                    .padding(horizontal = 16.dp),
                contentAlignment = Alignment.TopCenter,
            ) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 500.dp)
                        .onSizeChanged { cardSize = it }
                        .testTag("tutorial_tooltip_card"),
                    shape = RoundedCornerShape(22.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)),
                    tonalElevation = 8.dp,
                    shadowElevation = 12.dp,
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = MaterialTheme.colorScheme.primaryContainer,
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.AutoAwesome,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(15.dp),
                                        )
                                        Text(
                                            text = "الخطوة ${safeIndex + 1} من ${steps.size}",
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.primary,
                                        )
                                    }
                                }
                            }

                            IconButton(
                                onClick = onDismiss,
                                modifier = Modifier.testTag("tutorial_close_icon"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = stringResource(R.string.tutorial_skip),
                                    tint = ext.mutedText,
                                )
                            }
                        }

                        LinearProgressIndicator(
                            progress = { (safeIndex + 1).toFloat() / steps.size.toFloat() },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(5.dp),
                            color = MaterialTheme.colorScheme.primary,
                            trackColor = ext.subtleSurface,
                        )

                        Text(
                            text = currentStep.title,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                        )

                        Text(
                            text = currentStep.description,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.88f),
                        )

                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            color = ext.subtleSurface,
                        ) {
                            Text(
                                text = currentStep.tip,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            )
                        }

                        Spacer(modifier = Modifier.height(2.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            TextButton(
                                onClick = onDismiss,
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("tutorial_skip_button"),
                            ) {
                                Text(
                                    text = stringResource(R.string.tutorial_skip),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = ext.mutedText,
                                )
                            }

                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                if (safeIndex > 0) {
                                    OutlinedButton(
                                        onClick = { onStepChange(safeIndex - 1) },
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .testTag("tutorial_prev_button"),
                                        shape = RoundedCornerShape(12.dp),
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp),
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(
                                            text = stringResource(R.string.tutorial_prev),
                                            style = MaterialTheme.typography.labelLarge,
                                        )
                                    }
                                }

                                val isLast = safeIndex == steps.lastIndex
                                Button(
                                    onClick = {
                                        if (isLast) onDismiss() else onStepChange(safeIndex + 1)
                                    },
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("tutorial_next_button"),
                                    shape = RoundedCornerShape(12.dp),
                                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                                ) {
                                    Text(
                                        text = if (isLast) {
                                            stringResource(R.string.tutorial_finish)
                                        } else {
                                            stringResource(R.string.tutorial_next)
                                        },
                                        style = MaterialTheme.typography.labelLarge,
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Icon(
                                        imageVector = if (isLast) Icons.Rounded.Check else Icons.AutoMirrored.Rounded.ArrowForward,
                                        contentDescription = null,
                                        modifier = Modifier.size(17.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
