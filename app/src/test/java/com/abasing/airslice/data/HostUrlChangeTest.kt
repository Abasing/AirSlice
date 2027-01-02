package com.abasing.airslice.data

import com.abasing.airslice.domain.model.AppLanguage
import com.abasing.airslice.domain.model.AppTheme
import com.abasing.airslice.domain.repository.SettingsRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.net.Socket
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap

class HostUrlChangeTest {

    private lateinit var securityManager: SecurityManager
    private lateinit var connectedSessionManager: ConnectedSessionManager
    private lateinit var connectionApprovalManager: ConnectionApprovalManager
    private lateinit var hotspotClientTracker: HotspotClientTracker
    private lateinit var activeClientSockets: MutableSet<Socket>
    private lateinit var hostUrlChangeHandler: HostUrlChangeHandler

    private class FakeSettingsRepository : SettingsRepository {

        override fun getConnectionApprovalRequired(): kotlinx.coroutines.flow.Flow<Boolean> =
            kotlinx.coroutines.flow.MutableStateFlow(false)

        override suspend fun setConnectionApprovalRequired(required: Boolean) {
        }

        override fun getTrustedApprovalIps(): kotlinx.coroutines.flow.Flow<Set<String>> =
            kotlinx.coroutines.flow.MutableStateFlow(emptySet())

        override suspend fun setTrustedApprovalIps(ips: Set<String>) {
        }

        override fun getBlockedClientIps(): kotlinx.coroutines.flow.Flow<Set<String>> =
            kotlinx.coroutines.flow.MutableStateFlow(emptySet())

        override suspend fun blockClientIp(ip: String) {
        }

        override suspend fun unblockClientIp(ip: String) {
        }

        override fun getAutoOffIdleMinutes(): kotlinx.coroutines.flow.Flow<Int> =
            kotlinx.coroutines.flow.MutableStateFlow(0)

        override suspend fun setAutoOffIdleMinutes(minutes: Int) {
        }
        private val deviceNameFlow = kotlinx.coroutines.flow.MutableStateFlow("")
        override fun getDeviceName(): kotlinx.coroutines.flow.Flow<String> = deviceNameFlow
        override suspend fun setDeviceName(name: String) { deviceNameFlow.value = name }
        private val pinFlow = MutableStateFlow(true)
        override fun getAppTheme(): Flow<AppTheme> = emptyFlow()
        override suspend fun setAppTheme(theme: AppTheme) {}
        override fun getAppLanguage(): Flow<AppLanguage> = emptyFlow()
        override suspend fun setAppLanguage(language: AppLanguage) {}
        override fun getRequirePinAuth(): Flow<Boolean> = pinFlow
        override suspend fun setRequirePinAuth(requirePin: Boolean) { pinFlow.value = requirePin }
        override fun getShowHiddenFiles(): Flow<Boolean> = emptyFlow()
        override suspend fun setShowHiddenFiles(showHidden: Boolean) {}
        override fun getServerPort(): Flow<Int> = emptyFlow()
        override suspend fun setServerPort(port: Int) {}
        override fun getKeepScreenOn(): Flow<Boolean> = emptyFlow()
        override suspend fun setKeepScreenOn(keepScreenOn: Boolean) {}
        override fun getSharedFolders(): Flow<Set<String>> = emptyFlow()

        override fun getSharedFiles(): Flow<Set<String>> = emptyFlow()
        override suspend fun setSharedFiles(files: Set<String>) = Unit

        override fun getDisableAnimations(): Flow<Boolean> = emptyFlow()
        override suspend fun setDisableAnimations(disable: Boolean) {}

        override fun getDisableVibrations(): Flow<Boolean> = emptyFlow()
        override suspend fun setDisableVibrations(disable: Boolean) {}

        override fun getMaxConcurrentGuests(): Flow<Int> = emptyFlow()
        override suspend fun setMaxConcurrentGuests(limit: Int) {}

        override fun getRememberedDeviceHashes(): Flow<Set<String>> = emptyFlow()
        override suspend fun setRememberedDeviceHashes(entries: Set<String>) = Unit

        override fun getAllowedClientTypes(): Flow<Set<String>> = emptyFlow()
        override suspend fun setAllowedClientTypes(types: Set<String>) = Unit

        override fun getOnboardingComplete(): Flow<Boolean> = emptyFlow()
        override suspend fun setOnboardingComplete(complete: Boolean) = Unit
        override suspend fun setSharedFolders(folders: Set<String>) {}
        override fun getAcceptIncomingFiles(): Flow<Boolean> = emptyFlow()
        override suspend fun setAcceptIncomingFiles(accept: Boolean) {}
        override fun getPrivateStream(): Flow<Boolean> = emptyFlow()
        override suspend fun setPrivateStream(privateStream: Boolean) {}
        override fun getAllowedSenderIps(): Flow<Set<String>> = emptyFlow()
        override suspend fun setAllowedSenderIps(ips: Set<String>) {}
    }

    @Before
    fun setUp() {
        securityManager = SecurityManager(FakeSettingsRepository())
        connectedSessionManager = ConnectedSessionManager(object : DeviceAuditSink {
            override fun touchDevice(clientIp: String, userAgentSummary: String, aliasSeedUserAgent: String) = Unit
            override fun recordEvent(clientIp: String, kind: String, detail: String) = Unit
        })
        connectionApprovalManager = ConnectionApprovalManager()
        hotspotClientTracker = HotspotClientTracker()
        activeClientSockets = Collections.newSetFromMap(ConcurrentHashMap())

        hostUrlChangeHandler = HostUrlChangeHandler(
            securityManager = securityManager,
            connectedSessionManager = connectedSessionManager,
            connectionApprovalManager = connectionApprovalManager,
            hotspotClientTracker = hotspotClientTracker,
            activeClientSockets = activeClientSockets
        )
    }

    @Test
    fun hostUrlChangeInvalidatesSessionsClosesSocketsAndClearsTrackers() {
        // 1. Setup active pairing session and client
        securityManager.generateNewPairingSession()
        val oldToken = securityManager.sessionToken
        val clientIp = "192.168.1.55"
        connectedSessionManager.registerSession(oldToken, clientIp, "Mozilla/5.0")
        assertTrue("Session must be initially valid", connectedSessionManager.isSessionValid(oldToken, clientIp))
        assertEquals(1, connectedSessionManager.connectedClients.value.size)

        // 2. Setup pending approval request
        val pendingReq = connectionApprovalManager.createApprovalRequest("192.168.1.60", "Chrome")
        assertNotNull(pendingReq)
        assertEquals(pendingReq, connectionApprovalManager.pendingRequest.value)

        // 3. Setup active client sockets
        val socket1 = Socket()
        val socket2 = Socket()
        activeClientSockets.add(socket1)
        activeClientSockets.add(socket2)
        assertFalse(socket1.isClosed)
        assertFalse(socket2.isClosed)
        assertEquals(2, activeClientSockets.size)

        // 4. Setup tracked client for hotspot detection
        val testNow = 100_000L
        hotspotClientTracker.recordClient("192.168.43.10", testNow)
        assertTrue(hotspotClientTracker.hasConnectedHotspotClient("192.168.43.1", "ap0", testNow))

        // 5. Trigger host URL changed (e.g. Wi-Fi -> Hotspot)
        hostUrlChangeHandler.handleHostUrlChanged("192.168.43.1")

        // 6. Verify: Sockets are closed and collection cleared
        assertTrue("Tracked socket 1 must be closed", socket1.isClosed)
        assertTrue("Tracked socket 2 must be closed", socket2.isClosed)
        assertTrue("activeClientSockets collection must be cleared", activeClientSockets.isEmpty())

        // 7. Verify: Active sessions wiped
        assertTrue("Connected clients list must be empty", connectedSessionManager.connectedClients.value.isEmpty())
        assertFalse("Old session token must be invalidated", securityManager.validateToken(oldToken))

        // 8. Verify: Pending approval wiped
        assertNull("Pending approval request must be cleared", connectionApprovalManager.pendingRequest.value)

        // 9. Verify: Hotspot client tracker cleared
        assertFalse("Hotspot client tracker must be cleared", hotspotClientTracker.hasConnectedHotspotClient("192.168.43.1", "ap0", testNow))

        // 10. Verify: New session token exists for incoming connections on new URL
        assertTrue("New valid session token should be generated", securityManager.sessionToken.isNotBlank())
        assertTrue(securityManager.sessionToken != oldToken)
    }

    @Test
    fun hostUrlChangeKeepsThePairingPinStable() {
        securityManager.generateNewPairingSession()
        val pinBeforeHandover = securityManager.currentPin
        val oldToken = securityManager.sessionToken

        hostUrlChangeHandler.handleHostUrlChanged("192.168.43.1")

        assertEquals("The PIN must stay stable across a URL handover", pinBeforeHandover, securityManager.currentPin)
        assertTrue("The session token must rotate on handover", securityManager.sessionToken != oldToken)
        assertFalse("The old token must stop validating", securityManager.validateToken(oldToken))
        assertTrue("The same PIN must still validate", securityManager.validatePin(pinBeforeHandover))
    }

    @Test
    fun rotateSessionTokenKeepsPinAndRotatesToken() {
        securityManager.generateNewPairingSession()
        val originalPin = securityManager.currentPin
        val originalToken = securityManager.sessionToken

        securityManager.rotateSessionToken()

        assertEquals("rotateSessionToken must not change the PIN", originalPin, securityManager.currentPin)
        assertTrue("rotateSessionToken must issue a new token", securityManager.sessionToken != originalToken)
        assertFalse(securityManager.validateToken(originalToken))
        assertTrue(securityManager.validateToken(securityManager.sessionToken))
    }
}
