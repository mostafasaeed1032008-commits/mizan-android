package com.mizan.screenguard.data

import org.junit.Assert.assertEquals
import org.junit.Test

class StarterAppClassifierTest {
    @Test
    fun `known social apps and Android video and game categories start as distracting`() {
        assertEquals(AppCategory.DISTRACTING, StarterAppClassifier.category("com.facebook.katana"))
        assertEquals(AppCategory.DISTRACTING, StarterAppClassifier.category("com.example.video", 3))
        assertEquals(AppCategory.DISTRACTING, StarterAppClassifier.category("com.example.game", 0))
        assertEquals(AppCategory.DISTRACTING, StarterAppClassifier.category("com.example.social", 5))
    }

    @Test
    fun `protected and unrelated audio or image apps are not marked distracting`() {
        assertEquals(AppCategory.NEUTRAL, StarterAppClassifier.category("com.mizan.screenguard", 0))
        assertEquals(AppCategory.NEUTRAL, StarterAppClassifier.category("com.example.audio", 2))
        assertEquals(AppCategory.NEUTRAL, StarterAppClassifier.category("com.example.image", 4))
        assertEquals(AppCategory.NEUTRAL, StarterAppClassifier.category("com.whatsapp"))
    }
}
