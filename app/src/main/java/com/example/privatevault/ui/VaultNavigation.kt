package com.example.privatevault.ui

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.border
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.privatevault.Screen
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.IntSize

internal val dockClearance = 106.dp

private val destinations = listOf(
    Triple(Screen.Home, "Beranda", Icons.Default.Home),
    Triple(Screen.RootFiles, "Utama", Icons.Default.Image),
    Triple(Screen.Fav, "Favorit", Icons.Default.FavoriteBorder),
    Triple(Screen.Settings, "Pengaturan", Icons.Default.Settings)
)

internal class DockFrost(val source: Modifier, val bounds: Modifier, val supported: Boolean, val clear: () -> Unit = {})
internal val LocalProgressGlass = staticCompositionLocalOf<DockFrost?> { null }

// The light sky and card can be nearly white. Keep the lower rim visible against both.
private val dayGlassRim get() = Brush.verticalGradient(listOf(
    Color(0x99557792), Color(0xAA467599), Color(0xBF305E81)
))
private val rimWidth get() = if (nightMode) 1.dp else 1.25.dp

internal val glassTint get() = Card.copy(if (android.os.Build.VERSION.SDK_INT < 31) .92f else if (nightMode) .74f else .70f)
internal val glassBrush get() = Brush.verticalGradient(listOf(
    glassTint, Card2.copy(if (android.os.Build.VERSION.SDK_INT < 31) .85f else .53f), glassTint
))

@Composable
internal fun rememberDockFrost(): DockFrost {
    if (android.os.Build.VERSION.SDK_INT < 31) return DockFrost(Modifier, Modifier, false)
    val page = rememberGraphicsLayer()
    val strip = rememberGraphicsLayer()
    var origin by remember { mutableStateOf(Offset.Zero) }
    var dock by remember { mutableStateOf(Rect.Zero) }
    val bounds = Modifier.onGloballyPositioned {
        val pos = it.positionInRoot()
        dock = Rect(pos.x, pos.y, pos.x + it.size.width, pos.y + it.size.height)
    }
    val density = androidx.compose.ui.platform.LocalDensity.current
    val radius = with(density) { 6.dp.toPx() }
    val effect = remember(radius) { BlurEffect(radius, radius, TileMode.Clamp) }
    val source = Modifier.onGloballyPositioned { origin = it.positionInRoot() }.drawWithContent {
        if (dock.isEmpty || !drawContext.canvas.nativeCanvas.isHardwareAccelerated) {
            drawContent()
            return@drawWithContent
        }
        page.record { this@drawWithContent.drawContent() }
        drawLayer(page)
        // Only filter a narrow strip. Include surrounding pixels so the rim has no hard seams.
        val box = dock.translate(-origin)
        val margin = radius * 2
        val x = box.left - margin
        val y = box.top - margin
        strip.renderEffect = effect
        strip.record(size = IntSize((box.width + 2 * margin).toInt(), (box.height + 2 * margin).toInt())) {
            translate(-x, -y) { drawLayer(page) }
        }
        val pill = Path().apply { addRoundRect(RoundRect(box, CornerRadius(box.height / 2))) }
        clipPath(pill) { translate(x, y) { drawLayer(strip) } }
    }
    return DockFrost(source, bounds, true) { dock = Rect.Zero }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun VaultNavigation(frost: DockFrost, screen: Screen, select: (Screen) -> Unit, add: () -> Unit) {
    var holiday by remember(screen) { mutableStateOf(false) }
    if (holiday) {
        ModalBottomSheet(
            onDismissRequest = { holiday = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = glassTint
        ) {
            FrostWindow()
            HolidayShelf { holiday = false }
        }
    }
    val glass = glassBrush
    Surface(modifier = Modifier.navigationBarsPadding().padding(horizontal = 10.dp, vertical = 10.dp)
        .then(frost.bounds)
        .then(if (nightMode) Modifier.shadow(7.dp, CircleShape) else Modifier).background(glass, CircleShape)
        .border(rimWidth, if (nightMode) Brush.verticalGradient(listOf(
            Color.White.copy(.9f), Color.White.copy(.32f), Accent.copy(.38f))) else dayGlassRim, CircleShape),
        shape = CircleShape, color = Color.Transparent) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 9.dp).selectableGroup(),
            verticalAlignment = Alignment.CenterVertically) {
            destinations.forEachIndexed { index, (page, label, icon) ->
                if (index == 2) {
                    Box(Modifier.size(54.dp).background(Color.White.copy(.38f), CircleShape), contentAlignment = Alignment.Center) {
                        if (screen == Screen.Home || screen == Screen.RootFiles) {
                            IconButton(onClick = add, modifier = Modifier.size(48.dp)
                                .then(if (nightMode) Modifier.shadow(5.dp, CircleShape) else Modifier)
                                .background(Brush.verticalGradient(listOf(Color(0xFF66DEFF),
                                    Color(0xFF1386DD), Color(0xFF074BA4))), CircleShape)
                                .border(1.dp, Color(0x88E1FAFF), CircleShape)) {
                                Icon(Icons.Default.Add, null, Modifier.offset(y = 2.dp).size(32.dp), tint = Color(0x99002F70))
                                Icon(Icons.Default.Add, tr("Tambah file"), Modifier.size(32.dp), tint = Color.White)
                            }
                        } else {
                            IconButton(onClick = { holiday = true }, modifier = Modifier.size(50.dp)
                                .then(if (nightMode) Modifier.shadow(5.dp, CircleShape) else Modifier).background(Brush.verticalGradient(listOf(
                                    Color(0xFF376CF7), Color(0xFF102852))), CircleShape)
                                .border(1.dp, Color.White.copy(.85f), CircleShape)) {
                                androidx.compose.foundation.Image(androidx.compose.ui.res.painterResource(
                                    com.example.privatevault.R.drawable.vault_mark), tr("Buka sambutan liburan"), Modifier.size(36.dp))
                            }
                        }
                    }
                }
                val active = screen == page
                val emphasis by animateFloatAsState(
                    targetValue = if (active) 1f else 0f,
                    animationSpec = tween(155, easing = FastOutSlowInEasing),
                    label = "Tab lift"
                )
                val ink = if (active) Accent else MaterialTheme.colorScheme.onSurface.copy(alpha = .88f)
                var pulse by remember { mutableIntStateOf(0) }
                val spread = remember { Animatable(0f) }
                LaunchedEffect(pulse) {
                    if (pulse > 0) {
                        spread.snapTo(0f)
                        spread.animateTo(1f, tween(185, easing = LinearOutSlowInEasing))
                    }
                }
                val highlight = Accent
                val dark = nightMode
                Column(Modifier.weight(1f).clip(CircleShape).drawBehind {
                    val phase = if (active && pulse == 0) 1f else spread.value
                    val width = (size.width - 4.dp.toPx()).coerceAtLeast(0f) * phase
                    val height = size.height - 4.dp.toPx()
                    if (width > 2.dp.toPx()) {
                        val origin = Offset((size.width - width) / 2f, 2.dp.toPx())
                        val area = androidx.compose.ui.geometry.Size(width, height)
                        val radius = CornerRadius(height / 2)
                        val power = (.42f * (1f - phase) + emphasis).coerceIn(0f, 1f)
                        drawRoundRect(Brush.verticalGradient(listOf(
                            Color.White.copy(.44f * power), highlight.copy(.12f * power),
                            highlight.copy(.24f * power), Color.White.copy(.16f * power)
                        )), origin, area, radius)
                        val edge = if (dark) listOf(Color.White.copy(.8f * power),
                            highlight.copy(.26f * power), Color.White.copy(.38f * power))
                        else listOf(highlight.copy(.65f * power), highlight.copy(.48f * power),
                            highlight.copy(.80f * power))
                        drawRoundRect(Brush.verticalGradient(edge), origin, area, radius,
                            style = androidx.compose.ui.graphics.drawscope.Stroke((if (dark) 1.dp else 1.25.dp).toPx()))
                    }
                }.selectable(active, interactionSource = remember { MutableInteractionSource() },
                    indication = null, role = Role.Tab) { pulse++; if (!active) select(page) }
                    .heightIn(min = 52.dp), horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center) {
                    Icon(icon, null, tint = ink, modifier = Modifier.graphicsLayer {
                        scaleX = 1f + 0.08f * emphasis
                        scaleY = scaleX
                        translationY = -1.5.dp.toPx() * emphasis
                    })
                    Text(tr(if (page == Screen.Settings) "Setelan" else label), color = ink, style = MaterialTheme.typography.labelSmall, maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
internal fun VaultMark(event: Any) {
    val lift = remember { Animatable(0f) }
    LaunchedEffect(event) {
        lift.snapTo(1f)
        lift.animateTo(0f, spring(dampingRatio = 0.6f))
    }
    androidx.compose.foundation.Image(
        androidx.compose.ui.res.painterResource(com.example.privatevault.R.drawable.vault_mark), null,
        Modifier.size(42.dp).graphicsLayer { rotationZ = -9f * lift.value; translationY = -4.dp.toPx() * lift.value }
    )
}

internal fun Modifier.dockGlass(selected: Boolean = false): Modifier {
    val tint = if (selected) Accent else Card2
    return clip(CircleShape).background(glassBrush)
        .background(Brush.verticalGradient(listOf(
            Color.White.copy(if (nightMode) .14f else .48f), tint.copy(.12f),
            tint.copy(if (selected) .32f else .16f), Color.White.copy(.10f))))
        .border(rimWidth, if (nightMode) Brush.verticalGradient(listOf(Color.White.copy(.78f),
            Accent.copy(if (selected) .54f else .25f), Color.White.copy(.38f))) else dayGlassRim, CircleShape)
}
