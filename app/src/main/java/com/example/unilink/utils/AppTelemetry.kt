package com.example.unilink.utils

import android.os.Bundle
import android.util.Log
import com.example.unilink.UniLinkApp
import com.google.firebase.analytics.FirebaseAnalytics
import com.google.firebase.crashlytics.FirebaseCrashlytics

object AppTelemetry {

    private const val TAG = "AppTelemetry"

    fun logEvent(eventName: String, params: Map<String, Any> = emptyMap()) {
        try {
            val bundle = Bundle()
            params.forEach { (key, value) ->
                when (value) {
                    is String -> bundle.putString(key, value)
                    is Int -> bundle.putInt(key, value)
                    is Long -> bundle.putLong(key, value)
                    is Double -> bundle.putDouble(key, value)
                    is Boolean -> bundle.putBoolean(key, value)
                    else -> bundle.putString(key, value.toString())
                }
            }
            FirebaseAnalytics.getInstance(UniLinkApp.instance).logEvent(eventName, bundle)
        } catch (e: Exception) {
            Log.w(TAG, "Telemetry unavailable")
        }
    }

    fun recordError(throwable: Throwable, reason: String? = null) {
        try {
            reason?.let { FirebaseCrashlytics.getInstance().setCustomKey("error_reason", it) }
            FirebaseCrashlytics.getInstance().recordException(throwable)
        } catch (_: Exception) {}
    }

    fun logSecurityAudit(action: String, targetUid: String? = null) {
        logEvent("security_audit", mapOf(
            "action" to action,
            "environment" to AppEnvironment.current.name
        ))
    }
}
