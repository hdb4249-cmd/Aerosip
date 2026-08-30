package com.example

import com.example.voip.LinphoneProtocolDriver
import com.example.voip.ProtocolCredentials
import com.example.voip.ProtocolEngineFactory
import com.example.voip.RegistrationState
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test

class LinphoneDriverTest {

    @Test
    fun testProtocolEngineFactoryReturnsLinphoneDriverForUdp() {
        val driver = ProtocolEngineFactory.createDriver("SIP", "UDP")
        assertTrue("Factory must return LinphoneProtocolDriver for SIP UDP", driver is LinphoneProtocolDriver)
    }

    @Test
    fun testLinphoneDriverInitialState() {
        val driver = LinphoneProtocolDriver()
        assertTrue("Initial registration state must be UNREGISTERED", driver.state.value == RegistrationState.UNREGISTERED)
    }

    @Test
    fun testLinphoneDriverRegistrationAttempt() = runBlocking {
        val driver = LinphoneProtocolDriver()
        val credentials = ProtocolCredentials(
            username = "testuser",
            domain = "sip.example.com",
            password = "testpassword",
            port = 5060,
            transport = "UDP"
        )
        // Initiate register on Linphone.Core wrapper
        driver.register(credentials)
        // State should have progressed beyond UNREGISTERED (REGISTERING, FAILED, or REGISTERED depending on network)
        val state = driver.state.value
        assertTrue("State should transition from UNREGISTERED", state != RegistrationState.UNREGISTERED)
        
        driver.unregister()
        assertTrue("State should reset to UNREGISTERED after unregister", driver.state.value == RegistrationState.UNREGISTERED)
    }
}
