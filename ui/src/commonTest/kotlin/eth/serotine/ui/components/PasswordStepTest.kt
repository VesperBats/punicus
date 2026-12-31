package eth.serotine.ui.components

import eth.serotine.domain.repository.KeyProtection
import eth.serotine.domain.repository.KeyStoreDescription
import eth.serotine.domain.repository.PasswordCost
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** What simple mode's few words about the key protection must still say. */
class PasswordStepTest {

    private fun brief(protection: KeyProtection, cost: PasswordCost = PasswordCost.STANDARD) =
        KeyStoreDescription.Ready(passwordSet = true, protection, passwordCost = cost).briefProtectionText

    @Test
    fun secureHardwareNeedsNoWarning() {
        assertEquals("Encrypted on this device.", brief(KeyProtection.HARDWARE))
    }

    @Test
    fun whatWeakensTheProtectionIsSaidInSight() {
        assertTrue("without secure hardware" in brief(KeyProtection.SOFTWARE_KEY_STORE))
        assertTrue("password alone" in brief(KeyProtection.PASSWORD_ONLY))
        assertTrue("password alone" in brief(KeyProtection.PASSWORD_ONLY_TPM_NOT_USED))
        KeyProtection.entries.forEach {
            assertTrue("Lighter protection" in brief(it, PasswordCost.LESS_MEMORY), "$it")
        }
    }
}
