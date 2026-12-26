package com.example.ui.screens

import androidx.compose.material.icons.filled.Settings
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Casino
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.example.R
import com.example.model.WeaponCatalog
import com.example.model.WeaponSpec
import com.example.ui.components.AngledHudPanel
import com.example.ui.components.NeonActionButton
import com.example.ui.components.SciFiBackdrop
import com.example.ui.components.StatusPulseBadge
import com.example.ui.components.WeaponStatBar
import com.example.ui.theme.AlertRed
import com.example.ui.theme.HullSlate
import com.example.ui.theme.IceWhite
import com.example.ui.theme.MutedSteel
import com.example.ui.theme.NeonCyan
import com.example.ui.theme.PanelSurface
import com.example.ui.theme.PlasmaMagenta
import com.example.ui.theme.SilverMist
import com.example.ui.theme.VoidObsidian
import kotlinx.coroutines.launch
import kotlin.math.absoluteValue

@Composable
fun HomeScreen(
    username: String,
    selectedWeaponIndex: Int,
    usernameError: Boolean,
    onUsernameChange: (String) -> Unit,
    onRandomizeUsername: () -> Unit,
    onWeaponSelected: (Int) -> Unit,
    onPlayClick: () -> Unit,
    onSoloClick: () -> Unit
) {
    val weapons = WeaponCatalog.weapons
    val pagerState = rememberPagerState(
        initialPage = selectedWeaponIndex.coerceIn(0, weapons.lastIndex),
        pageCount = { weapons.size }
    )
    val scope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current

    // Sync pager swipes back to ViewModel
    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.currentPage }.collect { page ->
            if (page != selectedWeaponIndex) com.example.audio.GunSounds.tick()
            onWeaponSelected(page)
        }
    }

    val activeWeapon = weapons[pagerState.currentPage]
    val accentColor by animateColorAsState(
        targetValue = activeWeapon.accentColor,
        animationSpec = tween(durationMillis = 320),
        label = "home_accent"
    )

    val safeInsets = WindowInsets.displayCutout

    SciFiBackdrop(
        accentColor = accentColor,
        secondaryAccent = PlasmaMagenta
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(safeInsets)
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 20.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // --- TOP HUD HEADER: Brand + Callsign Input ---
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(10.dp)
                                .clip(CutCornerShape(2.dp))
                                .background(accentColor)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.app_name).uppercase(),
                            style = MaterialTheme.typography.headlineMedium,
                            color = IceWhite,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Text(
                        text = stringResource(R.string.brand_tag),
                        style = MaterialTheme.typography.labelSmall,
                        color = accentColor.copy(alpha = 0.85f),
                        maxLines = 1
                    )
                }

                var showSettings by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
                androidx.compose.material3.IconButton(onClick = { showSettings = true }) {
                    androidx.compose.material3.Icon(
                        androidx.compose.material.icons.Icons.Filled.Settings, "Settings", tint = IceWhite
                    )
                }
                if (showSettings) com.example.ui.components.SettingsDialog { showSettings = false }

                CallsignInputStrip(
                    username = username,
                    isError = usernameError,
                    accentColor = accentColor,
                    onUsernameChange = onUsernameChange,
                    onRandomize = onRandomizeUsername,
                    onDone = { focusManager.clearFocus() }
                )
            }

            // --- CENTER HERO: Swipeable Gun Selection Pager ---
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(vertical = 8.dp),
                contentAlignment = Alignment.Center
            ) {
                HorizontalPager(
                    state = pagerState,
                    beyondViewportPageCount = 0,
                    contentPadding = PaddingValues(horizontal = 48.dp),
                    pageSpacing = 18.dp,
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("weapon_pager")
                ) { page ->
                    val weapon = weapons[page]
                    val pageOffset = (
                        (pagerState.currentPage - page) + pagerState.currentPageOffsetFraction
                        ).absoluteValue

                    WeaponShowcaseCard(
                        weapon = weapon,
                        isSelected = page == pagerState.currentPage,
                        pageOffset = pageOffset,
                        modifier = Modifier.fillMaxSize()
                    )
                }

                // Prev arrow button (48dp touch target)
                IconButton(
                    onClick = {
                        val prev = (pagerState.currentPage - 1).coerceAtLeast(0)
                        scope.launch { pagerState.animateScrollToPage(prev) }
                    },
                    enabled = pagerState.currentPage > 0,
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .testTag("weapon_prev_button")
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CutCornerShape(8.dp))
                            .background(HullSlate.copy(alpha = 0.85f))
                            .border(
                                width = 1.dp,
                                color = if (pagerState.currentPage > 0) accentColor.copy(alpha = 0.7f) else MutedSteel.copy(alpha = 0.25f),
                                shape = CutCornerShape(8.dp)
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                            contentDescription = stringResource(R.string.weapon_prev),
                            tint = if (pagerState.currentPage > 0) accentColor else MutedSteel.copy(alpha = 0.4f),
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }

                // Next arrow button (48dp touch target)
                IconButton(
                    onClick = {
                        val next = (pagerState.currentPage + 1).coerceAtMost(weapons.lastIndex)
                        scope.launch { pagerState.animateScrollToPage(next) }
                    },
                    enabled = pagerState.currentPage < weapons.lastIndex,
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .testTag("weapon_next_button")
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CutCornerShape(8.dp))
                            .background(HullSlate.copy(alpha = 0.85f))
                            .border(
                                width = 1.dp,
                                color = if (pagerState.currentPage < weapons.lastIndex) accentColor.copy(alpha = 0.7f) else MutedSteel.copy(alpha = 0.25f),
                                shape = CutCornerShape(8.dp)
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = stringResource(R.string.weapon_next),
                            tint = if (pagerState.currentPage < weapons.lastIndex) accentColor else MutedSteel.copy(alpha = 0.4f),
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }

            // --- BOTTOM ACTION BAR: Swipe Hint + Page Indicators + Play Button ---
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.SwapHoriz,
                        contentDescription = null,
                        tint = MutedSteel,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = stringResource(R.string.swipe_hint),
                        style = MaterialTheme.typography.labelSmall,
                        color = MutedSteel,
                        maxLines = 1
                    )
                }

                // Animated neon pager indicator pills
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    weapons.forEachIndexed { idx, spec ->
                        val active = idx == pagerState.currentPage
                        val pillWidth by animateDpAsState(
                            targetValue = if (active) 28.dp else 8.dp,
                            animationSpec = spring(dampingRatio = 0.7f, stiffness = 400f),
                            label = "dot_w_$idx"
                        )
                        Box(
                            modifier = Modifier
                                .size(width = maxOf(pillWidth, 8.dp), height = 6.dp)
                                .clip(CircleShape)
                                .background(
                                    if (active) spec.accentColor else MutedSteel.copy(alpha = 0.35f)
                                )
                                .clickable {
                                    scope.launch { pagerState.animateScrollToPage(idx) }
                                }
                        )
                    }
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    NeonActionButton(
                        text = stringResource(R.string.solo_button),
                        accentColor = PlasmaMagenta,
                        outlined = true,
                        onClick = {
                            focusManager.clearFocus()
                            onSoloClick()
                        },
                        testTag = "solo_button",
                        modifier = Modifier.widthIn(min = 122.dp)
                    )
                    NeonActionButton(
                        text = stringResource(R.string.play_button),
                        icon = Icons.Default.PlayArrow,
                        accentColor = accentColor,
                        contentColor = VoidObsidian,
                        onClick = {
                            focusManager.clearFocus()
                            onPlayClick()
                        },
                        testTag = "play_button",
                        modifier = Modifier.widthIn(min = 148.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun CallsignInputStrip(
    username: String,
    isError: Boolean,
    accentColor: Color,
    onUsernameChange: (String) -> Unit,
    onRandomize: () -> Unit,
    onDone: () -> Unit
) {
    var isFocused by remember { mutableStateOf(false) }
    val borderColor = when {
        isError -> AlertRed
        isFocused -> accentColor
        else -> accentColor.copy(alpha = 0.42f)
    }

    Column(horizontalAlignment = Alignment.End) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .clip(CutCornerShape(topStart = 10.dp, bottomEnd = 10.dp, topEnd = 3.dp, bottomStart = 3.dp))
                .background(PanelSurface.copy(alpha = 0.9f))
                .border(
                    width = if (isFocused || isError) 1.5.dp else 1.dp,
                    color = borderColor,
                    shape = CutCornerShape(topStart = 10.dp, bottomEnd = 10.dp, topEnd = 3.dp, bottomStart = 3.dp)
                )
                .padding(start = 12.dp, end = 2.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Person,
                contentDescription = null,
                tint = if (isError) AlertRed else accentColor,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Box(
                modifier = Modifier
                    .widthIn(min = 120.dp, max = 168.dp)
                    .padding(vertical = 8.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                if (username.isEmpty()) {
                    Text(
                        text = stringResource(R.string.callsign_hint),
                        style = MaterialTheme.typography.labelLarge,
                        color = MutedSteel,
                        maxLines = 1
                    )
                }
                BasicTextField(
                    value = username,
                    onValueChange = onUsernameChange,
                    singleLine = true,
                    textStyle = MaterialTheme.typography.labelLarge.copy(
                        color = IceWhite,
                        fontWeight = FontWeight.Bold
                    ),
                    cursorBrush = SolidColor(accentColor),
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Characters,
                        imeAction = ImeAction.Done
                    ),
                    keyboardActions = KeyboardActions(onDone = { onDone() }),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("username_input")
                        .onFocusChanged { isFocused = it.isFocused }
                )
            }
            IconButton(
                onClick = onRandomize,
                modifier = Modifier.testTag("randomize_username_button")
            ) {
                Icon(
                    imageVector = Icons.Default.Casino,
                    contentDescription = stringResource(R.string.callsign_randomize),
                    tint = accentColor,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
        if (isError) {
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = stringResource(R.string.callsign_error_empty),
                style = MaterialTheme.typography.labelSmall,
                color = AlertRed,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun WeaponShowcaseCard(
    weapon: WeaponSpec,
    isSelected: Boolean,
    pageOffset: Float,
    modifier: Modifier = Modifier
) {
    val infiniteTransition = rememberInfiniteTransition(label = "float_${weapon.id}")
    val hoverY by infiniteTransition.animateFloat(
        initialValue = -5f,
        targetValue = 5f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2400, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "weapon_hover"
    )

    val scale = lerp(0.86f, 1f, 1f - pageOffset.coerceIn(0f, 1f))
    val alpha = lerp(0.45f, 1f, 1f - pageOffset.coerceIn(0f, 1f))

    Row(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                this.alpha = alpha
            }
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Left/Center floating weapon render with glowing energy pedestal
        Box(
            modifier = Modifier
                .weight(1.38f)
                .fillMaxHeight()
                .clip(CutCornerShape(topStart = 18.dp, bottomEnd = 18.dp, topEnd = 6.dp, bottomStart = 6.dp))
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            weapon.accentColor.copy(alpha = if (isSelected) 0.22f else 0.08f),
                            VoidObsidian
                        )
                    )
                )
                .border(
                    width = if (isSelected) 1.5.dp else 1.dp,
                    color = weapon.accentColor.copy(alpha = if (isSelected) 0.65f else 0.2f),
                    shape = CutCornerShape(topStart = 18.dp, bottomEnd = 18.dp, topEnd = 6.dp, bottomStart = 6.dp)
                )
                .drawBehind {
                    // Subtle glowing floor ellipse
                    val glowWidth = size.width * 0.72f
                    val glowHeight = size.height * 0.14f
                    drawOval(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                weapon.accentColor.copy(alpha = if (isSelected) 0.30f else 0.1f),
                                Color.Transparent
                            ),
                            center = Offset(size.width / 2f, size.height * 0.84f),
                            radius = glowWidth / 2f
                        ),
                        topLeft = Offset((size.width - glowWidth) / 2f, size.height * 0.77f),
                        size = androidx.compose.ui.geometry.Size(glowWidth, glowHeight)
                    )
                }
                .padding(14.dp),
            contentAlignment = Alignment.Center
        ) {
            Image(
                painter = painterResource(id = weapon.imageRes),
                contentDescription = weapon.name,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        translationY = if (isSelected) hoverY else 0f
                    }
            )

            // Weapon serial code stamp in top-left corner
            Text(
                text = weapon.code,
                style = MaterialTheme.typography.labelMedium,
                color = weapon.accentColor.copy(alpha = 0.85f),
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(4.dp)
            )
        }

        // Right telemetry card
        AngledHudPanel(
            borderColor = weapon.accentColor.copy(alpha = if (isSelected) 0.6f else 0.22f),
            backgroundColor = HullSlate.copy(alpha = 0.88f),
            modifier = Modifier
                .weight(0.92f)
                .fillMaxHeight()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${weapon.weaponClass} // ${weapon.cellType}",
                            style = MaterialTheme.typography.labelSmall,
                            color = weapon.accentColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        if (isSelected) {
                            Spacer(modifier = Modifier.width(6.dp))
                            StatusPulseBadge(
                                label = stringResource(R.string.weapon_equipped),
                                color = weapon.accentColor,
                                isPulsing = true
                            )
                        }
                    }

                    Text(
                        text = weapon.name,
                        style = MaterialTheme.typography.titleLarge,
                        color = IceWhite,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )

                    Text(
                        text = weapon.tagline,
                        style = MaterialTheme.typography.bodyMedium,
                        color = SilverMist,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    WeaponStatBar(
                        label = stringResource(R.string.stat_damage),
                        value = weapon.damage,
                        accentColor = weapon.accentColor
                    )
                    WeaponStatBar(
                        label = stringResource(R.string.stat_rate),
                        value = weapon.fireRate,
                        accentColor = weapon.accentColor
                    )
                    WeaponStatBar(
                        label = stringResource(R.string.stat_range),
                        value = weapon.range,
                        accentColor = weapon.accentColor
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        val reloadSec = String.format(java.util.Locale.US, "%.1fs", weapon.reloadTimeMs / 1000f)
                        Text(
                            text = "DMG ${weapon.damagePoints} (${weapon.damagePoints * 2} HS)",
                            style = MaterialTheme.typography.labelSmall,
                            color = weapon.accentColor,
                            maxLines = 1
                        )
                        Text(
                            text = "MAG ${weapon.magazineSize}",
                            style = MaterialTheme.typography.labelSmall,
                            color = IceWhite,
                            maxLines = 1
                        )
                        Text(
                            text = "RLD $reloadSec",
                            style = MaterialTheme.typography.labelSmall,
                            color = SilverMist,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}
