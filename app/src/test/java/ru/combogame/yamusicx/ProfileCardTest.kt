package ru.combogame.yamusicx

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import ru.combogame.yamusicx.data.yandex.*

class ProfileCardTest {
    private val account = JSONObject().put("uid",123).put("displayName","  Алиса  ")
        .put("avatarHash","12345/Ab_1-k")
    private val status = JSONObject().put("account",account)

    @Test fun onlyShowsPublicFieldsOfTheCurrentAccount() {
        val plus = JSONObject().put("hasPlus",true)
        status.put("plus",plus)
        assertEquals(AccountCard("Алиса","https://avatars.yandex.net/get-yapic/12345/Ab_1-k/islands-200",true),
            accountCard(status,"123"))
        plus.put("hasPlus",false)
        assertEquals(false,accountCard(status,"123")?.plus)
        assertNull(accountCard(status,"456"))
        account.remove("uid")
        assertNull(accountCard(status,"123"))
        assertNull(accountCard(status,""))
    }

    @Test fun unknownSubscriptionAndUntrustedAvatarHaveNoFallbackToPrivateData() {
        account.put("displayName"," ").put("login","private").put("email","private@example.org")
        status.put("plus",JSONObject().put("hasPlus","false"))
        listOf("https://example.org/a","//example.org","123/../456","a?token=b","").forEach { hash ->
            account.put("avatarHash",hash)
            assertEquals(AccountCard(null,null,null),accountCard(status,"123"))
        }
    }
}
