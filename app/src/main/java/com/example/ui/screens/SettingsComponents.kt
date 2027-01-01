package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.ui.components.NexaBottomSheetDialog
import com.example.ui.theme.InterFamily
import com.example.ui.theme.NexaPillSwitch
import com.example.ui.theme.NexaTheme
import com.example.ui.theme.onAccentColor

internal data class SettingsPickerModel(
    val title: String,
    val options: List<String>,
    val selectedIndex: Int,
    val optionColors: List<Color>? = null,
    val onCommit: (Int) -> Unit
)

@Composable
internal fun SettingsSectionHeader(title: String) {
    val palette = NexaTheme.colors
    Text(
        text = title.uppercase(),
        fontFamily = InterFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 11.5.sp,
        letterSpacing = 0.85.sp,
        color = palette.inkSecondary,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp)
    )
}

@Composable
internal fun SettingsItemDivider() {
    val palette = NexaTheme.colors
    val divColor = if (palette.isDark) Color(0xFF141619) else palette.lineSubtle
    HorizontalDivider(
        color = divColor,
        thickness = 0.75.dp,
        modifier = Modifier.padding(horizontal = 16.dp)
    )
}

@Composable
internal fun SettingsIconBox(icon: ImageVector, contentDescription: String) {
    val palette = NexaTheme.colors
    Box(
        modifier = Modifier
            .size(36.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(palette.pillBg),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = palette.inkSilver,
            modifier = Modifier.size(18.dp)
        )
    }
}

@Composable
internal fun SettingsPickerRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    value: String,
    accentColor: Color,
    swatchColor: Color? = null,
    onClick: () -> Unit,
    testTag: String? = null
) {
    val palette = NexaTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 9.dp)
            .then(if (testTag != null) Modifier.testTag(testTag) else Modifier),
        verticalAlignment = Alignment.CenterVertically
    ) {
        SettingsIconBox(icon = icon, contentDescription = title)
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontFamily = InterFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 14.5.sp,
                lineHeight = 18.sp,
                color = palette.inkPrimary
            )
            Spacer(modifier = Modifier.height(1.dp))
            Text(
                text = subtitle,
                fontFamily = InterFamily,
                fontSize = 12.sp,
                lineHeight = 15.5.sp,
                color = palette.inkSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            if (swatchColor != null) {
                Box(
                    modifier = Modifier
                        .size(12.dp)
                        .clip(CircleShape)
                        .background(swatchColor)
                )
            }
            Text(
                text = value,
                fontFamily = InterFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 13.sp,
                color = accentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 128.dp)
            )
            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = palette.inkSecondary,
                modifier = Modifier.size(17.dp)
            )
        }
    }
}

@Composable
internal fun SettingsActionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    actionLabel: String,
    accentColor: Color,
    onClick: () -> Unit,
    testTag: String? = null
) {
    val palette = NexaTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 9.dp)
            .then(if (testTag != null) Modifier.testTag(testTag) else Modifier),
        verticalAlignment = Alignment.CenterVertically
    ) {
        SettingsIconBox(icon = icon, contentDescription = title)
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontFamily = InterFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 14.5.sp,
                lineHeight = 18.sp,
                color = palette.inkPrimary
            )
            Spacer(modifier = Modifier.height(1.dp))
            Text(
                text = subtitle,
                fontFamily = InterFamily,
                fontSize = 12.sp,
                lineHeight = 15.5.sp,
                color = palette.inkSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = actionLabel,
                fontFamily = InterFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 13.sp,
                color = accentColor,
                maxLines = 1
            )
            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = palette.inkSecondary,
                modifier = Modifier.size(17.dp)
            )
        }
    }
}

@Composable
internal fun SettingsToggleRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    accentColor: Color,
    enabled: Boolean = true,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String? = null
) {
    val palette = NexaTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable(enabled = enabled) { onCheckedChange(!checked) }
            .padding(horizontal = 16.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        SettingsIconBox(icon = icon, contentDescription = title)
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontFamily = InterFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 14.5.sp,
                lineHeight = 18.sp,
                color = if (enabled) palette.inkPrimary else palette.inkSecondary
            )
            Spacer(modifier = Modifier.height(1.dp))
            Text(
                text = subtitle,
                fontFamily = InterFamily,
                fontSize = 12.sp,
                lineHeight = 15.5.sp,
                color = palette.inkSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(modifier = Modifier.width(10.dp))
        NexaPillSwitch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            accentColor = accentColor,
            enabled = enabled,
            large = false,
            testTag = testTag
        )
    }
}

/**
 * Fullscreen-overlay Settings Picker Sheet matching HTML #settings-picker-sheet:
 * - Covers full height including bottom bar; NO outer border stroke.
 * - Swipe-down handle dismisses without committing.
 * - Tap option updates pending selection; tap "Done" commits and closes.
 */
@Composable
internal fun SettingsPickerBottomSheet(
    model: SettingsPickerModel,
    accentColor: Color,
    onDismiss: () -> Unit
) {
    val palette = NexaTheme.colors
    val sheetBg = if (palette.isDark) Color(0xFF16181B) else palette.surfaceElevated
    val handleBg = if (palette.isDark) Color(0xFF3A3E46) else palette.borderPopover
    val ringOff = if (palette.isDark) Color(0xFF3E434C) else palette.borderPopover
    val dividerColor = if (palette.isDark) Color(0xFF22252B) else palette.lineSubtle
    val checkInk = onAccentColor(accentColor)

    var tempIndex by remember(model.title, model.selectedIndex) {
        mutableIntStateOf(model.selectedIndex.coerceIn(0, (model.options.size - 1).coerceAtLeast(0)))
    }

    NexaBottomSheetDialog(
        sheetBackground = sheetBg,
        isDark = palette.isDark,
        onDismiss = onDismiss,
        scrimAlpha = 0.70f,
        cornerRadius = 24.dp,
        horizontalPadding = 16.dp,
        topPadding = 10.dp,
        bottomPadding = 8.dp,
        bottomInsetExtra = 6.dp
    ) {
        Box(
            modifier = Modifier
                .align(Alignment.CenterHorizontally)
                .width(40.dp)
                .height(4.dp)
                .clip(CircleShape)
                .background(handleBg)
        )
        Spacer(modifier = Modifier.height(14.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = model.title,
                fontFamily = InterFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 16.sp,
                color = palette.inkPrimary
            )
            Box(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(8.dp))
                    .clickable {
                        model.onCommit(tempIndex)
                        onDismiss()
                    }
                    .padding(horizontal = 10.dp, vertical = 6.dp)
                    .testTag("settings_picker_done"),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Done",
                    fontFamily = InterFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp,
                    color = accentColor
                )
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        HorizontalDivider(color = dividerColor, thickness = 1.dp)

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState())
        ) {
            model.options.forEachIndexed { idx, label ->
                val selected = idx == tempIndex
                val swatch = model.optionColors?.getOrNull(idx)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { tempIndex = idx }
                        .padding(horizontal = 4.dp, vertical = 11.dp)
                        .testTag("settings_picker_option_$idx"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    if (swatch != null) {
                        Box(
                            modifier = Modifier
                                .size(16.dp)
                                .clip(CircleShape)
                                .background(swatch)
                                .border(1.dp, palette.borderPopover, CircleShape)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                    }
                    Text(
                        text = label,
                        fontFamily = InterFamily,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                        fontSize = 14.sp,
                        color = if (selected) palette.inkPrimary else palette.inkSilver,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Box(
                        modifier = Modifier
                            .size(20.dp)
                            .clip(CircleShape)
                            .background(if (selected) accentColor else Color.Transparent)
                            .then(
                                if (selected) Modifier
                                else Modifier.border(2.dp, ringOff, CircleShape)
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        if (selected) {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = "Selected",
                                tint = checkInk,
                                modifier = Modifier.size(13.dp)
                            )
                        }
                    }
                }
                if (idx < model.options.lastIndex) {
                    HorizontalDivider(
                        color = if (palette.isDark) Color(0xFF1E2025) else palette.lineSubtle,
                        thickness = 0.75.dp
                    )
                }
            }
        }
    }
}

@Composable
internal fun SettingsInfoBottomSheet(
    title: String,
    bullets: List<Pair<String, String>>,
    accentColor: Color,
    onDismiss: () -> Unit
) {
    val palette = NexaTheme.colors
    val sheetBg = if (palette.isDark) Color(0xFF16181B) else palette.surfaceElevated
    val handleBg = if (palette.isDark) Color(0xFF3A3E46) else palette.borderPopover
    val onAccent = onAccentColor(accentColor)

    NexaBottomSheetDialog(
        sheetBackground = sheetBg,
        isDark = palette.isDark,
        onDismiss = onDismiss,
        scrimAlpha = 0.70f,
        cornerRadius = 24.dp,
        horizontalPadding = 18.dp,
        topPadding = 10.dp,
        bottomPadding = 8.dp,
        bottomInsetExtra = 6.dp
    ) {
        Box(
            modifier = Modifier
                .align(Alignment.CenterHorizontally)
                .width(40.dp)
                .height(4.dp)
                .clip(CircleShape)
                .background(handleBg)
        )
        Spacer(modifier = Modifier.height(14.dp))
        Text(
            text = title,
            fontFamily = InterFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 17.sp,
            color = palette.inkPrimary
        )
        Spacer(modifier = Modifier.height(12.dp))
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState())
        ) {
            bullets.forEach { (heading, detail) ->
                Column(modifier = Modifier.padding(vertical = 6.dp)) {
                    Text(
                        text = heading,
                        fontFamily = InterFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.5.sp,
                        color = palette.inkPrimary
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = detail,
                        fontFamily = InterFamily,
                        fontSize = 12.5.sp,
                        color = palette.inkSecondary
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(14.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 46.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(accentColor)
                .clickable(onClick = onDismiss),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "Close",
                fontFamily = InterFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp,
                color = onAccent
            )
        }
    }
}

@Composable
internal fun SettingsConfirmDialog(
    title: String,
    body: String,
    confirmLabel: String,
    accentColor: Color,
    isDestructive: Boolean = false,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val palette = NexaTheme.colors
    val dialogBg = if (palette.isDark) Color(0xFF1E2126) else palette.surfaceElevated
    val btnBg = if (isDestructive) palette.danger else accentColor
    val btnText = if (isDestructive) Color.White else onAccentColor(accentColor)

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.65f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss
                )
                .padding(horizontal = 26.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 360.dp)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp))
                    .background(dialogBg)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) {}
                    .padding(horizontal = 22.dp, vertical = 20.dp)
            ) {
                Text(
                    text = title,
                    fontFamily = InterFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp,
                    color = palette.inkPrimary
                )
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = body,
                    fontFamily = InterFamily,
                    fontSize = 13.5.sp,
                    color = palette.inkSilver
                )
                Spacer(modifier = Modifier.height(20.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End)
                ) {
                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(50))
                            .background(if (palette.isDark) Color(0xFF282C33) else palette.pillBg)
                            .clickable(onClick = onDismiss)
                            .padding(horizontal = 20.dp, vertical = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Cancel",
                            fontFamily = InterFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.5.sp,
                            color = palette.inkSilver
                        )
                    }
                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(50))
                            .background(btnBg)
                            .clickable {
                                onConfirm()
                                onDismiss()
                            }
                            .padding(horizontal = 20.dp, vertical = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = confirmLabel,
                            fontFamily = InterFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.5.sp,
                            color = btnText
                        )
                    }
                }
            }
        }
    }
}
