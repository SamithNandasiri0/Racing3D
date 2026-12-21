package com.nitroapex.racing3d.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ShaderSourceValidationTest {

    @Test
    fun allSixShadersHaveValidGles300HeadersPrecisionLayoutsAndBalancedBraces() {
        assertEquals(6, Shaders.ALL_SHADERS.size)

        for (shader in Shaders.ALL_SHADERS) {
            validateStage(shader.name, "vertex", shader.vertex, isVertex = true)
            validateStage(shader.name, "fragment", shader.fragment, isVertex = false)
        }
    }

    @Test
    fun shadersContainRequiredUniformContracts() {
        assertTrue(Shaders.CAR_PBR.fragment.contains("uBrakeIntensity"))
        assertTrue(Shaders.CAR_PBR.fragment.contains("uPaintColor"))
        assertTrue(Shaders.CAR_PBR.fragment.contains("uUnderglowColor"))

        assertTrue(Shaders.TRACK_PBR.fragment.contains("uWetness"))
        assertTrue(Shaders.TRACK_PBR.fragment.contains("uCarShadowPos[6]"))
        assertTrue(Shaders.TRACK_PBR.fragment.contains("uCarShadowHeight[6]"))
        assertTrue(Shaders.TRACK_PBR.fragment.contains("uHeadlightStrength"))

        assertTrue(Shaders.POST_FX.fragment.contains("uSpeedBlur"))
        assertTrue(Shaders.POST_FX.fragment.contains("uShockwavePulse"))
        assertTrue(Shaders.POST_FX.fragment.contains("acesFilmic"))
    }

    private fun validateStage(name: String, stage: String, src: String, isVertex: Boolean) {
        val lines = src.lines()
        assertTrue("$name $stage must have at least 3 lines", lines.size >= 3)
        assertEquals("$name $stage line 1 must be #version 300 es", "#version 300 es", lines[0].trim())
        assertTrue("$name $stage line 2 must contain precision highp float;", lines[1].trim() == "precision highp float;")

        assertTrue("$name $stage must contain void main()", src.contains("void main()"))
        assertFalse("$name $stage must not use legacy GLSL attribute", src.contains("attribute "))
        assertFalse("$name $stage must not use legacy GLSL varying", src.contains("varying "))
        assertFalse("$name $stage must not use legacy gl_FragColor", src.contains("gl_FragColor"))
        assertFalse("$name $stage must not use legacy texture2D", src.contains("texture2D("))

        if (isVertex) {
            for (loc in 0..4) {
                assertTrue(
                    "$name vertex shader must declare layout(location = $loc)",
                    src.contains("layout(location = $loc)")
                )
            }
        } else {
            assertTrue("$name fragment shader must declare out vec4 fragColor;", src.contains("out vec4 fragColor;"))
        }

        // Balanced braces and parentheses
        var braceBalance = 0
        var parenBalance = 0
        for (ch in src) {
            when (ch) {
                '{' -> braceBalance++
                '}' -> {
                    braceBalance--
                    assertTrue("$name $stage unmatched closing brace", braceBalance >= 0)
                }
                '(' -> parenBalance++
                ')' -> {
                    parenBalance--
                    assertTrue("$name $stage unmatched closing paren", parenBalance >= 0)
                }
            }
        }
        assertEquals("$name $stage unbalanced braces", 0, braceBalance)
        assertEquals("$name $stage unbalanced parentheses", 0, parenBalance)

        // Ensure literal smoothstep(edge0, edge1, x) always has edge0 < edge1
        val smoothRegex = Regex("""smoothstep\(\s*(-?\d+(?:\.\d+)?)\s*,\s*(-?\d+(?:\.\d+)?)\s*,""")
        for (m in smoothRegex.findAll(src)) {
            val e0 = m.groupValues[1].toDouble()
            val e1 = m.groupValues[2].toDouble()
            assertTrue("$name $stage smoothstep($e0, $e1) must satisfy edge0 < edge1", e0 < e1)
        }
    }
}
