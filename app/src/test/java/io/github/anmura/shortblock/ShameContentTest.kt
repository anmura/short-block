package io.github.anmura.shortblock

import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ShameContentTest {

    @Test
    fun `every font is bundled with its license`() {
        val assets = File("src/main/assets")
        ShameFonts.all.forEach { font ->
            assertTrue("Missing ${font.assetPath}", File(assets, font.assetPath).isFile)
        }
        assertTrue(File(assets, "fonts/licenses").listFiles().orEmpty().size >= ShameFonts.all.size)
    }

    @Test
    fun `phrases are not blank and do not repeat`() {
        assertTrue(ShameMessages.all.none { it.isBlank() })
        assertTrue(ShameMessages.all.size == ShameMessages.all.toSet().size)
    }

    @Test
    fun `the same phrase and font are not shown twice in a row`() {
        repeat(50) {
            val phrase = ShameMessages.random()
            assertNotEquals(phrase, ShameMessages.random(previous = phrase))
            val font = ShameFonts.random()
            assertNotEquals(font, ShameFonts.random(previous = font))
        }
    }
}
