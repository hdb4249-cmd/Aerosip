package com.example.voip

import android.telecom.Connection
import android.telecom.DisconnectCause

class AeroSipConnection : Connection() {

    private fun clearIfCurrent() {
        if (AeroSipConnectionService.currentConnection === this) {
            AeroSipConnectionService.currentConnection = null
        }
    }

    override fun onAnswer() {
        super.onAnswer()
        try { setActive() } catch (_: Throwable) {}
        AeroSipTelecomBridge.notifyAnswer()
    }

    override fun onReject() {
        super.onReject()
        clearIfCurrent()
        try { setDisconnected(DisconnectCause(DisconnectCause.REJECTED)) } catch (_: Throwable) {}
        try { destroy() } catch (_: Throwable) {}
        AeroSipTelecomBridge.notifyReject()
    }

    override fun onDisconnect() {
        super.onDisconnect()
        clearIfCurrent()
        try { setDisconnected(DisconnectCause(DisconnectCause.LOCAL)) } catch (_: Throwable) {}
        try { destroy() } catch (_: Throwable) {}
        AeroSipTelecomBridge.notifyDisconnect()
    }

    override fun onHold() {
        super.onHold()
        try { setOnHold() } catch (_: Throwable) {}
        AeroSipTelecomBridge.notifyHold(true)
    }

    override fun onUnhold() {
        super.onUnhold()
        try { setActive() } catch (_: Throwable) {}
        AeroSipTelecomBridge.notifyHold(false)
    }

    override fun onPlayDtmfTone(c: Char) {
        super.onPlayDtmfTone(c)
        AeroSipTelecomBridge.notifyDtmf(c)
    }
}
