package com.airdoodle.domain

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExactColorFloodFillTest {
    @Test
    fun fillsOnlyTheFourConnectedRegionWithTheExactTargetColor() {
        val pixels = intArrayOf(
            1, 1, 2, 1,
            1, 2, 2, 1,
            1, 1, 1, 2
        )

        assertTrue(ExactColorFloodFill.apply(pixels, 4, 3, 0, 0, 9))

        assertArrayEquals(
            intArrayOf(
                9, 9, 2, 1,
                9, 2, 2, 1,
                9, 9, 9, 2
            ),
            pixels
        )
    }

    @Test
    fun doesNothingWhenTheReplacementColorAlreadyMatches() {
        val pixels = intArrayOf(7, 7, 4)

        assertFalse(ExactColorFloodFill.apply(pixels, 3, 1, 1, 0, 7))
        assertArrayEquals(intArrayOf(7, 7, 4), pixels)
    }
}
