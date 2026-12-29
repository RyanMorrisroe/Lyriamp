package com.ryanmorrisroe.lyriamp.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.core.graphics.ColorUtils
import com.ryanmorrisroe.lyriamp.data.persistence.ColorSchemeSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class ThemeColorSchemeTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun customSeedGeneratesAContrastAwareMaterialPalette() {
        val seed = 0xFF12A46B.toInt()
        var colorScheme: ColorScheme? = null
        compose.setContent {
            LyriampTheme(
                darkTheme = false,
                dynamicColor = false,
                colorSchemeSource = ColorSchemeSource.CUSTOM,
                customSeedColor = seed
            ) {
                colorScheme = MaterialTheme.colorScheme
            }
        }

        compose.runOnIdle {
            val generated = requireNotNull(colorScheme)
            val seedColor = Color(
                red = 0x12 / 255f,
                green = 0xA4 / 255f,
                blue = 0x6B / 255f
            )
            assertNotEquals(seedColor, generated.primary)
            assertTrue(
                ColorUtils.calculateContrast(
                    generated.onPrimary.toArgb(),
                    generated.primary.toArgb()
                ) >= 4.5
            )
        }
    }

    @Test
    fun amoledThemeUsesBlackSurfacesAndReadableOnSurfaceColor() {
        var colorScheme: ColorScheme? = null
        compose.setContent {
            LyriampTheme(
                darkTheme = true,
                dynamicColor = false,
                colorSchemeSource = ColorSchemeSource.CUSTOM,
                customSeedColor = 0xFF12A46B.toInt(),
                amoled = true
            ) {
                colorScheme = MaterialTheme.colorScheme
            }
        }

        compose.runOnIdle {
            val scheme = requireNotNull(colorScheme)
            assertEquals(Color.Black, scheme.background)
            assertEquals(Color.Black, scheme.surface)
            assertEquals(Color.Black, scheme.surfaceContainer)
            assertNotEquals(Color.Black, scheme.onSurface)
            assertTrue(
                ColorUtils.calculateContrast(
                    scheme.onSurface.toArgb(),
                    scheme.surface.toArgb()
                ) >= 4.5
            )
        }
    }
}
