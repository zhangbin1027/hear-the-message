package com.zhangbin1027.earphoneannouncer.service

data class ServiceLeaseState(val references: Int = 0) {
    init {
        require(references >= 0)
    }
}

/** Pure reference-count policy shared by service lifecycle tests and runtime ownership. */
object ForegroundServiceLifecyclePolicy {
    fun acquire(state: ServiceLeaseState): ServiceLeaseState =
        state.copy(references = state.references + 1)

    fun release(state: ServiceLeaseState): ServiceLeaseState =
        state.copy(references = (state.references - 1).coerceAtLeast(0))

    fun shouldCreateResources(state: ServiceLeaseState): Boolean = state.references == 0

    fun shouldCloseResources(state: ServiceLeaseState): Boolean = state.references == 1
}
