package com.example.voip

/**
 * Pure Kotlin state machine for deterministic VoIP call lifecycle & network reconnection handling.
 * Adapted from the SwiftCall state-machine architecture for unit-testable call transitions.
 */
enum class VoipCallLifecycle {
    IDLE,
    CALLING,
    RINGING,
    IN_CALL,
    RECONNECTING_SELF,
    RECONNECTING_PEER,
    ENDED
}

enum class CallEndReason {
    LOCAL_HANGUP,
    REMOTE_BYE,
    CANCELLED,
    REJECTED,
    NETWORK_FAILURE,
    TIMEOUT,
    DRIVER_ERROR
}

sealed interface CallLifecycleEvent {
    data object StartOutgoing : CallLifecycleEvent
    data object StartIncoming : CallLifecycleEvent
    data object RemoteRinging : CallLifecycleEvent
    data object MediaConnected : CallLifecycleEvent
    data object LocalNetworkLost : CallLifecycleEvent
    data object LocalNetworkRestored : CallLifecycleEvent
    data object PeerConnectionInterrupted : CallLifecycleEvent
    data object PeerConnectionRestored : CallLifecycleEvent
    data class End(val reason: CallEndReason) : CallLifecycleEvent
    data object Reset : CallLifecycleEvent
}

class CallStateMachine(
    initialState: VoipCallLifecycle = VoipCallLifecycle.IDLE
) {
    var state: VoipCallLifecycle = initialState
        private set

    var lastEndReason: CallEndReason? = null
        private set

    var onStateChanged: ((VoipCallLifecycle, CallEndReason?) -> Unit)? = null

    val isActiveCall: Boolean
        get() = state != VoipCallLifecycle.IDLE && state != VoipCallLifecycle.ENDED

    val isReconnecting: Boolean
        get() = state == VoipCallLifecycle.RECONNECTING_SELF || state == VoipCallLifecycle.RECONNECTING_PEER

    fun tryApply(event: CallLifecycleEvent): Boolean {
        val nextState = nextStateFor(state, event) ?: return false
        val endReason = (event as? CallLifecycleEvent.End)?.reason
        if (event is CallLifecycleEvent.StartOutgoing ||
            event is CallLifecycleEvent.StartIncoming ||
            event is CallLifecycleEvent.Reset
        ) {
            lastEndReason = null
        } else if (endReason != null) {
            lastEndReason = endReason
        }
        state = nextState
        onStateChanged?.invoke(nextState, lastEndReason)
        return true
    }

    fun reset() {
        lastEndReason = null
        state = VoipCallLifecycle.IDLE
        onStateChanged?.invoke(VoipCallLifecycle.IDLE, null)
    }

    companion object {
        fun nextStateFor(current: VoipCallLifecycle, event: CallLifecycleEvent): VoipCallLifecycle? {
            return when (current) {
                VoipCallLifecycle.IDLE -> when (event) {
                    CallLifecycleEvent.StartOutgoing -> VoipCallLifecycle.CALLING
                    CallLifecycleEvent.StartIncoming -> VoipCallLifecycle.RINGING
                    CallLifecycleEvent.Reset -> VoipCallLifecycle.IDLE
                    else -> null
                }

                VoipCallLifecycle.CALLING -> when (event) {
                    CallLifecycleEvent.RemoteRinging -> VoipCallLifecycle.RINGING
                    CallLifecycleEvent.MediaConnected -> VoipCallLifecycle.IN_CALL
                    CallLifecycleEvent.LocalNetworkLost -> VoipCallLifecycle.RECONNECTING_SELF
                    is CallLifecycleEvent.End -> VoipCallLifecycle.ENDED
                    CallLifecycleEvent.Reset -> VoipCallLifecycle.IDLE
                    else -> null
                }

                VoipCallLifecycle.RINGING -> when (event) {
                    CallLifecycleEvent.MediaConnected -> VoipCallLifecycle.IN_CALL
                    CallLifecycleEvent.LocalNetworkLost -> VoipCallLifecycle.RECONNECTING_SELF
                    is CallLifecycleEvent.End -> VoipCallLifecycle.ENDED
                    CallLifecycleEvent.Reset -> VoipCallLifecycle.IDLE
                    else -> null
                }

                VoipCallLifecycle.IN_CALL -> when (event) {
                    CallLifecycleEvent.LocalNetworkLost -> VoipCallLifecycle.RECONNECTING_SELF
                    CallLifecycleEvent.PeerConnectionInterrupted -> VoipCallLifecycle.RECONNECTING_PEER
                    is CallLifecycleEvent.End -> VoipCallLifecycle.ENDED
                    CallLifecycleEvent.Reset -> VoipCallLifecycle.IDLE
                    else -> null
                }

                VoipCallLifecycle.RECONNECTING_SELF -> when (event) {
                    CallLifecycleEvent.LocalNetworkRestored,
                    CallLifecycleEvent.MediaConnected -> VoipCallLifecycle.IN_CALL
                    CallLifecycleEvent.PeerConnectionInterrupted -> VoipCallLifecycle.RECONNECTING_PEER
                    is CallLifecycleEvent.End -> VoipCallLifecycle.ENDED
                    CallLifecycleEvent.Reset -> VoipCallLifecycle.IDLE
                    else -> null
                }

                VoipCallLifecycle.RECONNECTING_PEER -> when (event) {
                    CallLifecycleEvent.PeerConnectionRestored,
                    CallLifecycleEvent.MediaConnected -> VoipCallLifecycle.IN_CALL
                    CallLifecycleEvent.LocalNetworkLost -> VoipCallLifecycle.RECONNECTING_SELF
                    is CallLifecycleEvent.End -> VoipCallLifecycle.ENDED
                    CallLifecycleEvent.Reset -> VoipCallLifecycle.IDLE
                    else -> null
                }

                VoipCallLifecycle.ENDED -> when (event) {
                    CallLifecycleEvent.Reset -> VoipCallLifecycle.IDLE
                    CallLifecycleEvent.StartOutgoing -> VoipCallLifecycle.CALLING
                    CallLifecycleEvent.StartIncoming -> VoipCallLifecycle.RINGING
                    else -> null
                }
            }
        }
    }
}
