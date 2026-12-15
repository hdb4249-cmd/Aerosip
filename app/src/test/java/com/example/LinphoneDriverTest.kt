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

    @Test
    fun testLinphoneDispatcherPinsAllWorkToSingleDedicatedThread() = runBlocking {
        val threadIds = java.util.Collections.synchronizedSet(mutableSetOf<Long>())
        val threadNames = java.util.Collections.synchronizedSet(mutableSetOf<String>())
        val jobs = (1..20).map {
            kotlinx.coroutines.withContext(LinphoneProtocolDriver.linphoneDispatcher) {
                threadIds.add(Thread.currentThread().id)
                threadNames.add(Thread.currentThread().name)
            }
        }
        assertTrue(
            "All Linphone JNI dispatches must execute on a single dedicated thread, saw ids=$threadIds names=$threadNames",
            jobs.size == 20 && threadIds.size == 1 && threadNames.all { it.startsWith("AeroSIP-LinphoneCore") }
        )
    }

    @Test
    fun testMultipleDriversCleanUpWithoutLeakingSharedHostSlots() = runBlocking {
        val d1 = LinphoneProtocolDriver()
        val d2 = LinphoneProtocolDriver()
        d1.register(ProtocolCredentials("1001", "pbx1.example.com", "pw1", 5060, "UDP"))
        d2.register(ProtocolCredentials("1002", "pbx2.example.com", "pw2", 5061, "TLS"))
        d1.unregister()
        d2.unregister()
        assertTrue(d1.state.value == RegistrationState.UNREGISTERED)
        assertTrue(d2.state.value == RegistrationState.UNREGISTERED)
        assertTrue("Shared host must have zero active drivers after unregister", com.example.voip.LinphoneCoreHost.activeDriverCount() == 0)
    }
}
