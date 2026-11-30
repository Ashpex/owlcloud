package eu.opencloud.android.presentation.authentication.oauth

import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [28])
class OAuthClientAuthenticationTest {
    @Test fun publicClientSendsIdWithoutSecretOrBasicHeader() {
        for (secret in listOf(null, "")) {
            for (supportsPost in listOf(false, true)) {
                val result = OAuthUtils.tokenClientAuthentication("opencloud-android", secret, supportsPost)
                assertEquals("", result.authorization)
                assertEquals("opencloud-android", result.clientId)
                assertNull(result.clientSecret)
            }
        }
    }

    @Test fun confidentialClientKeepsCredentialsWhenProviderAlsoSupportsPublicClients() {
        val post = OAuthUtils.tokenClientAuthentication("client", "secret", true)
        assertEquals("", post.authorization)
        assertEquals("client", post.clientId)
        assertEquals("secret", post.clientSecret)
        val basic = OAuthUtils.tokenClientAuthentication("client", "secret", false)
        assertEquals("Basic Y2xpZW50OnNlY3JldA==", basic.authorization)
        assertNull(basic.clientId)
        assertNull(basic.clientSecret)
    }
}
