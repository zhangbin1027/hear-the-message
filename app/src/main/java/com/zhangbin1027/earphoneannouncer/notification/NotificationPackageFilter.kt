package com.zhangbin1027.earphoneannouncer.notification

class NotificationPackageFilter(
    selectedPackages: Set<String> = setOf(NotificationParser.WECHAT_PACKAGE),
) {
    @Volatile
    private var selected: Set<String> = normalize(selectedPackages)

    fun isSelected(packageName: String): Boolean = packageName in selected

    /** Replace the in-memory selection; DataStore integration is supplied by a later task. */
    fun updateSelectedPackages(packageNames: Set<String>) {
        selected = normalize(packageNames)
    }

    fun selectedPackages(): Set<String> = selected

    private fun normalize(packageNames: Set<String>): Set<String> {
        return packageNames.asSequence()
            .map(String::trim)
            .filter(String::isNotEmpty)
            .toSet()
            .ifEmpty { setOf(NotificationParser.WECHAT_PACKAGE) }
    }
}
