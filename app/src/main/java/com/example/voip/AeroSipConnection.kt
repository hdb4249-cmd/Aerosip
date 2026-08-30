package com.example.voip

import android.telecom.Connection
import android.telecom.DisconnectCause

class AeroSipConnection : Connection() {

    override fun onAnswer() {
        super.onAnswer()
        setActive()
        AeroSipTelecomBridge.notifyAnswer()
    }

    override fun onReject() {
        super.onReject()
        setDisconnected(DisconnectCause(DisconnectCause.REJECTED))
        destroy()
        AeroSipTelecomBridge.notifyReject()
    }

    override fun onDisconnect() {
        super.onDisconnect()
        setDisconnected(DisconnectCause(DisconnectCause.LOCAL))
        destroy()
        AeroSipTelecomBridge.notifyDisconnect()
    }

    override fun onHold() {
        super.onHold()
        setOnHold()
        AeroSipTelecomBridge.notifyHold(true)
    }

    override fun onUnhold() {
        super.onUnhold()
        setActive()
        AeroSipTelecomBridge.notifyHold(false)
    }

    override fun onPlayDtmfTone(c: Char) {
        super.onPlayDtmfTone(c)
        AeroSipTelecomBridge.notifyDtmf(c)
    }
}
