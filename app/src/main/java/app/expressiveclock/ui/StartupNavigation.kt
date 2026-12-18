package app.expressiveclock.ui

import app.expressiveclock.data.DefaultStartupPage

internal fun initialClockTab(
    coldStart: Boolean, defaultPage: DefaultStartupPage, lastPage: DefaultStartupPage,
): Tab {
    val page = if (coldStart && defaultPage != DefaultStartupPage.LAST_USED) defaultPage else lastPage
    return Tab.entries.firstOrNull { it.key == page.tabKey } ?: Tab.ALARMS
}

internal data class StartupNavigation(val tab: Tab?, val handledRequestId: Long?)

/** A restored Activity intent is not a new navigation request after a configuration change. */
internal fun resolveStartupNavigation(
    current: Tab?, requestedKey: String?, requestId: Long, handledRequestId: Long?,
    settingsLoaded: Boolean, defaultTab: Tab,
): StartupNavigation {
    val requested = Tab.entries.firstOrNull { it.key == requestedKey }
    return when {
        requested != null && handledRequestId != requestId -> StartupNavigation(requested, requestId)
        current != null -> StartupNavigation(current, requestId)
        settingsLoaded && handledRequestId != requestId -> StartupNavigation(defaultTab, requestId)
        else -> StartupNavigation(current, handledRequestId)
    }
}
