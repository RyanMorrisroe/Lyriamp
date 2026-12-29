package com.ryanmorrisroe.lyriamp.feature.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ryanmorrisroe.lyriamp.data.persistence.Appearance
import com.ryanmorrisroe.lyriamp.data.persistence.ColorSchemeSource
import com.ryanmorrisroe.lyriamp.ui.glyph.BackArrowIcon
import java.util.Locale
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LookAndFeelScreen(
    viewModel: DisplayPreferencesViewModel,
    onBack: () -> Unit,
    onDisplay: () -> Unit,
    onColors: () -> Unit
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    Scaffold(
        topBar = { SettingsTopBar(title = "Look and Feel", onBack = onBack) }
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
        ) {
            ThemePreview(state)
            ListItem(
                modifier = Modifier.clickable(onClick = onDisplay),
                headlineContent = { Text("Display") },
                supportingContent = {
                    Text("Light, dark, AMOLED, or follow system")
                }
            )
            ListItem(
                modifier = Modifier.clickable(onClick = onColors),
                headlineContent = { Text("Colors") },
                supportingContent = {
                    Text("Android wallpaper colors or your own")
                }
            )
            PreferenceError(state, viewModel::retry)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DisplaySettingsScreen(
    viewModel: DisplayPreferencesViewModel,
    onBack: () -> Unit
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    Scaffold(
        topBar = { SettingsTopBar(title = "Display", onBack = onBack) }
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
        ) {
            Text(
                "Theme",
                Modifier.padding(start = 16.dp, top = 12.dp, end = 16.dp, bottom = 4.dp),
                style = MaterialTheme.typography.titleMedium
            )
            listOf(
                Appearance.SYSTEM to (
                    "Follow system" to "Match your device's light or dark setting"
                    ),
                Appearance.LIGHT to ("Light" to "Use a light appearance"),
                Appearance.DARK to ("Dark" to "Use a dark appearance"),
                Appearance.AMOLED to ("AMOLED" to "Dark theme with pure-black surfaces")
            ).forEach { (appearance, option) ->
                ListItem(
                    modifier = Modifier.clickable {
                        viewModel.setAppearance(appearance)
                    },
                    headlineContent = { Text(option.first) },
                    supportingContent = { Text(option.second) },
                    leadingContent = {
                        RadioButton(
                            selected = state.preferences.appearance == appearance,
                            onClick = { viewModel.setAppearance(appearance) }
                        )
                    }
                )
            }
            PreferenceError(state, viewModel::retry)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ColorSettingsScreen(
    viewModel: DisplayPreferencesViewModel,
    onBack: () -> Unit
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var showColorPicker by remember { mutableStateOf(false) }
    Scaffold(
        topBar = { SettingsTopBar(title = "Colors", onBack = onBack) }
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
        ) {
            Text(
                "Color source",
                Modifier.padding(start = 16.dp, top = 12.dp, end = 16.dp, bottom = 4.dp),
                style = MaterialTheme.typography.titleMedium
            )
            listOf(
                ColorSchemeSource.SYSTEM to (
                    "Android wallpaper colors" to
                        "Use the active Material palette from your wallpaper settings"
                    ),
                ColorSchemeSource.CUSTOM to (
                    "Custom color" to
                        "Generate coordinated light and dark Material palettes"
                    )
            ).forEach { (source, option) ->
                ListItem(
                    modifier = Modifier.clickable {
                        viewModel.setColorSchemeSource(source)
                    },
                    headlineContent = { Text(option.first) },
                    supportingContent = { Text(option.second) },
                    leadingContent = {
                        RadioButton(
                            selected = state.preferences.colorSchemeSource == source,
                            onClick = { viewModel.setColorSchemeSource(source) }
                        )
                    }
                )
            }
            if (state.preferences.colorSchemeSource == ColorSchemeSource.CUSTOM) {
                ListItem(
                    modifier = Modifier.clickable { showColorPicker = true },
                    headlineContent = { Text("Custom seed color") },
                    supportingContent = {
                        Text(state.preferences.customSeedColor.toHexString())
                    },
                    leadingContent = {
                        Box(
                            Modifier
                                .size(32.dp)
                                .background(
                                    state.preferences.customSeedColor.toComposeColor(),
                                    CircleShape
                                )
                                .semantics {
                                    contentDescription = "Current custom seed color"
                                }
                        )
                    },
                    trailingContent = {
                        TextButton(onClick = { showColorPicker = true }) {
                            Text("Choose")
                        }
                    }
                )
                ThemePreview(state)
            }
            PreferenceError(state, viewModel::retry)
        }
    }

    if (showColorPicker) {
        ColorPickerDialog(
            initialColor = state.preferences.customSeedColor,
            onDismiss = { showColorPicker = false },
            onConfirm = { color ->
                viewModel.setCustomSeedColor(color)
                showColorPicker = false
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SettingsTopBar(
    title: String,
    onBack: () -> Unit
) {
    TopAppBar(
        title = { Text(title) },
        navigationIcon = {
            IconButton(
                onClick = onBack,
                modifier = Modifier.semantics { contentDescription = "Back" }
            ) {
                BackArrowIcon(
                    MaterialTheme.colorScheme.onSurface,
                    Modifier.size(24.dp)
                )
            }
        }
    )
}

@Composable
private fun ThemePreview(state: DisplayPreferencesState) {
    val appearance = when (state.preferences.appearance) {
        Appearance.SYSTEM -> "Follow system"
        Appearance.LIGHT -> "Light"
        Appearance.DARK -> "Dark"
        Appearance.AMOLED -> "AMOLED"
    }
    val colorSource = when (state.preferences.colorSchemeSource) {
        ColorSchemeSource.SYSTEM -> "Android wallpaper colors"
        ColorSchemeSource.CUSTOM -> "Custom color"
    }
    Column(
        Modifier
            .fillMaxWidth()
            .padding(16.dp)
    ) {
        Text("Current appearance", style = MaterialTheme.typography.titleSmall)
        Text(
            "$appearance · $colorSource",
            Modifier.padding(top = 4.dp, bottom = 12.dp),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(
                MaterialTheme.colorScheme.primary,
                MaterialTheme.colorScheme.secondary,
                MaterialTheme.colorScheme.tertiary
            ).forEachIndexed { index, color ->
                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .height(38.dp)
                        .semantics {
                            contentDescription = "Theme color ${index + 1}"
                        },
                    color = color,
                    shape = RoundedCornerShape(10.dp)
                ) {}
            }
        }
    }
}

@Composable
private fun PreferenceError(
    state: DisplayPreferencesState,
    onRetry: () -> Unit
) {
    state.error?.let { message ->
        Text(
            message,
            Modifier.padding(16.dp),
            color = MaterialTheme.colorScheme.error
        )
        TextButton(
            onClick = onRetry,
            modifier = Modifier.padding(horizontal = 8.dp)
        ) {
            Text("Retry")
        }
    }
}

@Composable
private fun ColorPickerDialog(
    initialColor: Int,
    onDismiss: () -> Unit,
    onConfirm: (Int) -> Unit
) {
    val initialHsv = remember(initialColor) {
        FloatArray(3).also { android.graphics.Color.colorToHSV(initialColor, it) }
    }
    var hue by remember(initialColor) { mutableFloatStateOf(initialHsv[0]) }
    var saturation by remember(initialColor) { mutableFloatStateOf(initialHsv[1]) }
    var brightness by remember(initialColor) { mutableFloatStateOf(initialHsv[2]) }
    val selectedColor = Color.hsv(hue, saturation, brightness)
    var hex by remember(initialColor) { mutableStateOf(initialColor.toHexString()) }
    var isHexValid by remember(initialColor) { mutableStateOf(true) }

    LaunchedEffect(hue, saturation, brightness) {
        hex = selectedColor.toArgb().toHexString()
        isHexValid = true
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Choose seed color") },
        text = {
            Column(
                Modifier
                    .heightIn(max = 440.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .background(selectedColor, RoundedCornerShape(12.dp))
                )
                ColorChannelSlider(
                    label = "Hue",
                    value = hue,
                    valueRange = 0f..360f,
                    valueDescription = "${hue.roundToInt()} degrees",
                    onValueChange = { hue = it }
                )
                ColorChannelSlider(
                    label = "Saturation",
                    value = saturation,
                    valueRange = 0f..1f,
                    valueDescription = "${(saturation * 100).roundToInt()} percent",
                    onValueChange = { saturation = it }
                )
                ColorChannelSlider(
                    label = "Brightness",
                    value = brightness,
                    valueRange = 0f..1f,
                    valueDescription = "${(brightness * 100).roundToInt()} percent",
                    onValueChange = { brightness = it }
                )
                OutlinedTextField(
                    value = hex,
                    onValueChange = { input ->
                        hex = input
                        parseHexColor(input)?.let { color ->
                            val hsv = FloatArray(3)
                            android.graphics.Color.colorToHSV(color, hsv)
                            hue = hsv[0]
                            saturation = hsv[1]
                            brightness = hsv[2]
                            isHexValid = true
                        } ?: run {
                            isHexValid = false
                        }
                    },
                    label = { Text("Hex color") },
                    supportingText = {
                        if (!isHexValid) Text("Enter a 6-digit hex color.")
                    },
                    isError = !isHexValid,
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Characters,
                        keyboardType = KeyboardType.Ascii
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics { contentDescription = "Hex color input" }
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(selectedColor.toArgb()) },
                enabled = isHexValid
            ) {
                Text("Apply")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

@Composable
private fun ColorChannelSlider(
    label: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    valueDescription: String,
    onValueChange: (Float) -> Unit
) {
    Column {
        Text(
            "$label · $valueDescription",
            style = MaterialTheme.typography.labelLarge
        )
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = valueRange,
            modifier = Modifier.semantics { contentDescription = label }
        )
    }
}

private fun Int.toHexString(): String =
    "#" + (this and 0x00FFFFFF).toString(16).padStart(6, '0').uppercase(Locale.ROOT)

private fun Int.toComposeColor(): Color = Color(
    red = ((this shr 16) and 0xFF) / 255f,
    green = ((this shr 8) and 0xFF) / 255f,
    blue = (this and 0xFF) / 255f,
    alpha = ((this ushr 24) and 0xFF) / 255f
)

private fun parseHexColor(input: String): Int? {
    val digits = input.removePrefix("#")
    if (!digits.matches(Regex("[0-9A-Fa-f]{6}"))) return null
    return 0xFF000000.toInt() or digits.toLong(16).toInt()
}
