package com.example.voip

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

object AeroSipTelecomBridge {
    interface CallEventListener {
        fun onTelecomAnswer()
        fun onTelecomReject()
        fun onTelecomDisconnect()
        fun onTelecomHold(hold: Boolean)
        fun onTelecomDtmf(digit: Char)
    }

    @Volatile
    private var activeListener: CallEventListener? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    fun registerListener(listener: CallEventListener) {
        activeListener = listener
    }

    fun unregisterListener(listener: CallEventListener) {
        if (activeListener === listener) {
            activeListener = null
        }
    }

    fun notifyAnswer() {
        scope.launch { try { activeListener?.onTelecomAnswer() } catch (_: Throwable) {} }
    }

    fun notifyReject() {
        scope.launch { try { activeListener?.onTelecomReject() } catch (_: Throwable) {} }
    }

    fun notifyDisconnect() {
        scope.launch { try { activeListener?.onTelecomDisconnect() } catch (_: Throwable) {} }
    }

    fun notifyHold(hold: Boolean) {
        scope.launch { try { activeListener?.onTelecomHold(hold) } catch (_: Throwable) {} }
    }

    fun notifyDtmf(digit: Char) {
        scope.launch { try { activeListener?.onTelecomDtmf(digit) } catch (_: Throwable) {} }
    }
}
