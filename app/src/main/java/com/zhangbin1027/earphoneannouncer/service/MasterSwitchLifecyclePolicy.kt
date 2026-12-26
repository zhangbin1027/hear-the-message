package com.zhangbin1027.earphoneannouncer.service

enum class KeepAliveAction { NONE, START_AND_REBIND, STOP_SERVICE }

/**
 * Pure lifecycle policy for the master switch's keep-alive side effect.
 * OFF stops the foreground keep-alive service (self-check timer is cancelled by the service's
 * onDestroy) and TTS/focus release is handled by applying enabled=false to the coordinator.
 * ON restarts keep-alive and rebinds the listener. No user settings are ever cleared.
 */
object MasterSwitchLifecyclePolicy {
    fun onSettingsChanged(enabled: Boolean, previousMasterEnabled: Boolean?): KeepAliveAction =
        when {
            !enabled -> KeepAliveAction.STOP_SERVICE
            previousMasterEnabled != true -> KeepAliveAction.START_AND_REBIND
            else -> KeepAliveAction.NONE
        }
}
