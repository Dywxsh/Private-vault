package com.example.privatevault.ui

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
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

internal val dockClearance = 106.dp

private val destinations = listOf(
    Triple(Screen.Home, "Beranda", Icons.Default.Home),
    Triple(Screen.RootFiles, "Utama", Icons.Default.Image),
    Triple(Screen.Fav, "Favorit", Icons.Default.FavoriteBorder),
    Triple(Screen.Settings, "Pengaturan", Icons.Default.Settings)
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun VaultNavigation(screen: Screen, select: (Screen) -> Unit, add: () -> Unit) {
    var holiday by remember(screen) { mutableStateOf(false) }
    if (holiday) {
        ModalBottomSheet(
            onDismissRequest = { holiday = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = Bg
        ) {
            HolidayShelf { holiday = false }
        }
    }
    val glass = Brush.verticalGradient(
        0f to Card.copy(alpha = .88f),
        .18f to Card2.copy(alpha = .74f),
        .62f to Card.copy(alpha = if (nightMode) .76f else .70f),
        1f to Card2.copy(alpha = .86f)
    )
    Surface(modifier = Modifier.navigationBarsPadding().padding(horizontal = 10.dp, vertical = 10.dp)
        .then(if (nightMode) Modifier.shadow(7.dp, CircleShape) else Modifier).background(glass, CircleShape)
        .border(1.dp, Brush.verticalGradient(listOf(Color.White.copy(.9f), Color.White.copy(.32f), Accent.copy(.38f))), CircleShape),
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
                                Icon(Icons.Default.Add, "Tambah file", Modifier.size(32.dp), tint = Color.White)
                            }
                        } else {
                            IconButton(onClick = { holiday = true }, modifier = Modifier.size(50.dp)
                                .then(if (nightMode) Modifier.shadow(5.dp, CircleShape) else Modifier).background(Brush.verticalGradient(listOf(
                                    Color(0xFF376CF7), Color(0xFF102852))), CircleShape)
                                .border(1.dp, Color.White.copy(.85f), CircleShape)) {
                                androidx.compose.foundation.Image(androidx.compose.ui.res.painterResource(
                                    com.example.privatevault.R.drawable.vault_mark), "Buka sambutan liburan", Modifier.size(36.dp))
                            }
                        }
                    }
                }
                val active = screen == page
                val emphasis by animateFloatAsState(
                    targetValue = if (active) 1f else 0f,
                    animationSpec = spring(dampingRatio = 0.55f, stiffness = 420f),
                    label = "Tab lift"
                )
                val ink = if (active) Accent else MaterialTheme.colorScheme.onSurface.copy(alpha = .88f)
                Column(Modifier.weight(1f).clip(androidx.compose.foundation.shape.RoundedCornerShape(14.dp)).selectable(active, role = Role.Tab) { select(page) }
                    .heightIn(min = 52.dp), horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center) {
                    Icon(icon, null, tint = ink, modifier = Modifier.graphicsLayer {
                        scaleX = 1f + 0.14f * emphasis
                        scaleY = scaleX
                        translationY = -3.dp.toPx() * emphasis
                    })
                    Text(if (page == Screen.Settings) "Setelan" else label, color = ink, style = MaterialTheme.typography.labelSmall, maxLines = 1,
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
