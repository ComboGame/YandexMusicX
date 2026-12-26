package ru.combogame.yamusicx

import android.media.AudioDeviceInfo
import org.junit.Assert.*
import org.junit.Test
import ru.combogame.yamusicx.playback.privateOutput
import ru.combogame.yamusicx.ui.screens.yandexHost

class BoundariesTest {
    @Test fun loginReturnsToMusic() {
        val url = java.net.URI(ru.combogame.yamusicx.ui.screens.LOGIN_URL)
        assertEquals("https", url.scheme)
        assertEquals("passport.yandex.ru", url.host)
        assertTrue("retpath=https://music.yandex.ru/" in url.query.split("&"))
    }

    @Test fun siteNames() {
        assertTrue(yandexHost("passport.yandex.ru"))
        assertTrue(yandexHost("music.yandex.ru"))
        assertFalse(yandexHost("notyandex.ru"))
        assertFalse(yandexHost("yandex.ru.example.org"))
        assertFalse(yandexHost(null))
    }

    @Test fun outputLoss() {
        assertTrue(privateOutput(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP))
        assertTrue(privateOutput(AudioDeviceInfo.TYPE_BLE_HEADSET))
        assertTrue(privateOutput(AudioDeviceInfo.TYPE_WIRED_HEADSET))
        assertTrue(privateOutput(AudioDeviceInfo.TYPE_USB_HEADSET))
        assertFalse(privateOutput(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER))
        assertFalse(privateOutput(AudioDeviceInfo.TYPE_BUILTIN_MIC))
    }
}
