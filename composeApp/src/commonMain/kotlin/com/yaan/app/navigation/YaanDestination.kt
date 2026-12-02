package com.yaan.app.navigation

/**
 * Destinations corresponding to the core design surfaces from Stitch MCP
 */
enum class YaanDestination(val title: String) {
    Home(title = "Home"),
    Plan(title = "Plan"),
    AskYaan(title = "Ask YAAN"),
    Notes(title = "Notes"),
    You(title = "You");

    companion object {
        fun fromDeepLink(uri: String): DeepLinkParseResult = DeepLinkRouter.parse(uri)
    }
}
