package ru.combogame.yamusicx

import org.junit.Assert.*
import org.junit.Test
import ru.combogame.yamusicx.data.yandex.*

class PreviewSourceTest {
    private val source = PreviewSource()
    @Test fun cancelDoesNotSignIn() {
        source.completeLogin(false)
        assertEquals(CollectionResult.Error(Issue.SignedOut), source.collection())
    }

    @Test fun restartAndLogout() {
        var flag = false
        fun restart() = PreviewSource(flag) { flag = it }
        restart().completeLogin(true)
        assertTrue(restart().signedIn)
        restart().logout()
        assertFalse(restart().signedIn)
    }

    @Test fun revocationClearsSession() {
        source.completeLogin(true)
        source.simulate(Issue.Revoked)
        assertFalse(source.signedIn)
        assertEquals(CollectionResult.Error(Issue.Revoked), source.collection())
    }

    @Test fun emptyResponseIsNotAnError() {
        source.completeLogin(true)
        source.simulate(Issue.Empty)
        assertEquals(CollectionResult.Tracks(emptyList()), source.collection())
    }

    private fun retainsSession(issue: Issue) {
        source.completeLogin(true)
        source.simulate(issue)
        assertEquals(CollectionResult.Error(issue), source.collection())
        assertTrue(source.signedIn)
        source.simulate(null)
        assertEquals(CollectionResult.Tracks(Sample.entries), source.collection())
    }

    @Test fun forbidden() = retainsSession(Issue.Forbidden)
    @Test fun rateLimit() = retainsSession(Issue.RateLimit)
    @Test fun offline() = retainsSession(Issue.Offline)
    @Test fun unavailable() = retainsSession(Issue.Unavailable)
}
