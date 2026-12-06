package com.mizan.screenguard.data

import android.content.pm.ApplicationInfo
import org.junit.Assert.assertEquals
import org.junit.Test

class StarterAppClassifierTest {
    @Test
    fun `known social apps and correct Android video game social and news categories are distracting`() {
        assertEquals(AppCategory.DISTRACTING, StarterAppClassifier.category("com.facebook.katana"))
        assertEquals(AppCategory.DISTRACTING, StarterAppClassifier.category("com.instagram.android"))
        assertEquals(AppCategory.DISTRACTING, StarterAppClassifier.category("com.zhiliaoapp.musically"))
        assertEquals(AppCategory.DISTRACTING, StarterAppClassifier.category("com.google.android.youtube"))
        assertEquals(
            AppCategory.DISTRACTING,
            StarterAppClassifier.category("com.example.game", ApplicationInfo.CATEGORY_GAME)
        )
        assertEquals(
            AppCategory.DISTRACTING,
            StarterAppClassifier.category("com.example.video", ApplicationInfo.CATEGORY_VIDEO)
        )
        assertEquals(
            AppCategory.DISTRACTING,
            StarterAppClassifier.category("com.example.social", ApplicationInfo.CATEGORY_SOCIAL)
        )
        assertEquals(
            AppCategory.DISTRACTING,
            StarterAppClassifier.category("com.example.news", ApplicationInfo.CATEGORY_NEWS)
        )
    }

    @Test
    fun `protected unrelated image audio and productivity apps are not marked distracting`() {
        assertEquals(AppCategory.NEUTRAL, StarterAppClassifier.category("com.mizan.screenguard", 0))
        assertEquals(AppCategory.NEUTRAL, StarterAppClassifier.category("com.example.audio", ApplicationInfo.CATEGORY_AUDIO))
        assertEquals(AppCategory.NEUTRAL, StarterAppClassifier.category("com.example.image", ApplicationInfo.CATEGORY_IMAGE))
        assertEquals(AppCategory.NEUTRAL, StarterAppClassifier.category("com.whatsapp"))
        assertEquals(AppCategory.NEUTRAL, StarterAppClassifier.category("com.android.settings"))
    }
}
