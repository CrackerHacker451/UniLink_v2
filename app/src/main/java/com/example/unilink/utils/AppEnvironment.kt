package com.example.unilink.utils

import com.example.unilink.BuildConfig

enum class AppEnvironment(
    val envName: String,
    val isDebuggable: Boolean,
    val defaultPushOrigin: String
) {
    DEV("Development", true, "https://dev-push.unilink.app"),
    STAGING("Staging", false, "https://staging-push.unilink.app"),
    PROD("Production", false, "https://api.unilink.app");

    companion object {
        val current: AppEnvironment
            get() = when {
                BuildConfig.DEBUG -> DEV
                BuildConfig.BUILD_TYPE.contains("staging", ignoreCase = true) -> STAGING
                else -> PROD
            }

        val pushBackendOrigin: String
            get() {
                val configured = BuildConfig.PUSH_BACKEND_ORIGIN.trim().trimEnd('/')
                return configured.ifEmpty { current.defaultPushOrigin }
            }

        val isProduction: Boolean
            get() = current == PROD
    }
}
