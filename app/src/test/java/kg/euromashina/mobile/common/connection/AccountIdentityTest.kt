package kg.euromashina.mobile.common.connection

import kg.euromashina.mobile.common.exchange.ODataClient
import org.junit.Assert.*
import org.junit.Test

class AccountIdentityTest {
    @Test fun separateUsersAndServersHaveSeparateDatabases() {
        val first = AccountIdentity.create(ConnectionSettings("https://example.com/base", "user-a"))
        assertNotEquals(first.databaseName, AccountIdentity.create(ConnectionSettings("https://example.com/base", "user-b")).databaseName)
        assertNotEquals(first.databaseName, AccountIdentity.create(ConnectionSettings("https://example.com/other", "user-a")).databaseName)
        assertTrue(first.databaseName.matches(Regex("account-[0-9a-f]{64}\\.db")))
    }

    @Test fun equivalentPublicationUrlsUseSameDatabase() {
        val first = AccountIdentity.create(ConnectionSettings("https://example.com/base", "user-a"))
        val same = AccountIdentity.create(ConnectionSettings("https://EXAMPLE.com:443/base/odata/standard.odata/", " user-a "))
        assertEquals(first.databaseName, same.databaseName)
    }

    @Test fun rejectsEmptyOrAmbiguousLogins() {
        for (username in listOf("", " ", "user:name", "user\nname")) {
            val settings = ConnectionSettings("https://example.com/base", username)
            assertThrows(IllegalArgumentException::class.java) { AccountIdentity.create(settings) }
        }
    }

    @Test fun cleartextRequiresDebugFlagAndNeverAllowsCredentialsInUrl() {
        assertThrows(IllegalArgumentException::class.java) { ODataClient.normalizeUrl(AccountIdentity.DEVELOPMENT_URL) }
        assertEquals(
            "http://rdp.it-help.kg:85/EM/odata/standard.odata/",
            ODataClient.normalizeUrl(AccountIdentity.DEVELOPMENT_URL, true).toString(),
        )
        for (url in listOf("http://user:secret@example.com/base", "http://example.com/base?password=x", "ftp://example.com/base")) {
            assertThrows(IllegalArgumentException::class.java) { ODataClient.normalizeUrl(url, true) }
        }
        assertEquals(
            "http://example.com/base/odata/standard.odata/",
            ODataClient.normalizeUrl("http://example.com:80/base", true).toString(),
        )
    }
}
