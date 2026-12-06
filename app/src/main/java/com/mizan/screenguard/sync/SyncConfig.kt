package com.mizan.screenguard.sync

/** Resolves sync configuration without inventing credentials. */
object SyncConfig {
    /**
     * Runtime value wins; otherwise the compile-time build value is used.
     * Returns a trimmed root without a trailing slash, or "" when unset.
     */
    fun resolveBaseUrl(runtimeValue: String?, buildValue: String?): String =
        runtimeValue?.trim()?.takeIf { it.isNotEmpty() }?.trimEnd('/')
            ?: buildValue?.trim()?.takeIf { it.isNotEmpty() }?.trimEnd('/')
            ?: ""

    /** Sync can only run with both a backend URL and a real access token. */
    fun isReady(baseUrl: String, accessToken: String?): Boolean =
        baseUrl.isNotBlank() && !accessToken.isNullOrBlank()
}
