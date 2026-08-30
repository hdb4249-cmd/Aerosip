package com.example.voip

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

object AeroSipTelecomBridge {
    interface CallEventListener {
        fun onTelecomAnswer()
        fun onTelecomReject()
        fun onTelecomDisconnect()
        fun onTelecomHold(hold: Boolean)
        fun onTelecomDtmf(digit: Char)
    }

    private var activeListener: CallEventListener? = null
    private val scope = CoroutineScope(Dispatchers.Main)

    fun registerListener(listener: CallEventListener) {
        activeListener = listener
    }

    fun unregisterListener(listener: CallEventListener) {
        if (activeListener == listener) {
            activeListener = null
        }
    }

    fun notifyAnswer() {
        scope.launch { activeListener?.onTelecomAnswer() }
    }

    fun notifyReject() {
        scope.launch { activeListener?.onTelecomReject() }
    }

    fun notifyDisconnect() {
        scope.launch { activeListener?.onTelecomDisconnect() }
    }

    fun notifyHold(hold: Boolean) {
        scope.launch { activeListener?.onTelecomHold(hold) }
    }

    fun notifyDtmf(digit: Char) {
        scope.launch { activeListener?.onTelecomDtmf(digit) }
    }
}
