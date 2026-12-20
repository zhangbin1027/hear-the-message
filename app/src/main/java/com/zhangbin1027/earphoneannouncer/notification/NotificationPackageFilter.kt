package com.zhangbin1027.earphoneannouncer.notification

/**
 * In-memory package gate for the notification listener.
 *
 * [selected] stays null until the first DataStore snapshot arrives: before that first frame we
 * must not fall back to a built-in default (e.g. WeChat), otherwise a user who deselected WeChat
 * would still hear it right after the service binds.
 */
class NotificationPackageFilter {
    @Volatile
    private var selected: Set<String>? = null

    /** False until the first settings snapshot has been applied. */
    fun isSelected(packageName: String): Boolean = selected?.contains(packageName) == true

    /** Replace the in-memory selection; an explicit empty set means no package is enabled. */
    fun updateSelectedPackages(packageNames: Set<String>) {
        selected = packageNames.asSequence()
            .map(String::trim)
            .filter(String::isNotEmpty)
            .toSet()
    }

    fun selectedPackages(): Set<String> = selected ?: emptySet()

    fun hasReceivedFirstSnapshot(): Boolean = selected != null
}
