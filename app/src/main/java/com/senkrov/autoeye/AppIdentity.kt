package com.senkrov.autoeye

/**
 * Shipped identity for the Phase 0 shell. Gradle `applicationId` / SDK levels stay the source
 * of truth for the manifest; this object is the JVM-testable contract those values must match.
 */
object AppIdentity {
    const val APPLICATION_ID = "com.senkrov.autoeye"
    const val MIN_SDK = 34
    const val TARGET_SDK = 36
}
