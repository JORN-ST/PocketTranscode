package dev.jorn.pocket

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.*
import org.junit.Test

class ThemeTest {
    private fun contrast(a: Color, b: Color): Float {
        val x=a.luminance()
        val y=b.luminance()
        return (maxOf(x,y)+.05f)/(minOf(x,y)+.05f)
    }

    @Test fun followsSystemMode() {
        assertSame(Day, studioColors(false))
        assertSame(Night, studioColors(true))
        assertTrue(Day.background.luminance()>.8f)
        assertTrue(Night.background.luminance()<.05f)
    }

    @Test fun textContrast() {
        for (c in listOf(Day,Night)) {
            val pairs=listOf(c.primary to c.onPrimary,c.secondaryContainer to c.onSecondaryContainer,
                c.error to c.onError,c.background to c.error,c.background to c.secondary) +
                listOf(c.background,c.surface,c.surfaceVariant,c.primaryContainer,c.secondaryContainer)
                    .flatMap { bg -> listOf(c.onSurface,c.onSurfaceVariant,c.primary).map { bg to it } }
            for ((a,b) in pairs) {
                val ratio=contrast(a,b)
                assertTrue("$a and $b contrast $ratio",ratio>=4.5f)
            }
        }
    }
}
