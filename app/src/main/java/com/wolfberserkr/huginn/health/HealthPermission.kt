package com.wolfberserkr.huginn.health

import androidx.health.connect.client.PermissionController
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.BodyFatRecord
import androidx.health.connect.client.records.WeightRecord

object HealthPermissions {
    /** Read-only access to weight; the only permission weigh-in sync needs. */
    val WEIGHT: String = HealthPermission.getReadPermission(WeightRecord::class)

    /** Read-only access to body fat, for the Trends chart. */
    val BODY_FAT: String = HealthPermission.getReadPermission(BodyFatRecord::class)

    /** Reads older than 30 days before the first grant; used once to import weight history. Where available only. */
    const val HISTORY: String = HealthPermission.PERMISSION_READ_HEALTH_DATA_HISTORY

    /** Lets the hourly worker read while the app is closed; requested only where the feature is available. */
    const val BACKGROUND: String = HealthPermission.PERMISSION_READ_HEALTH_DATA_IN_BACKGROUND

    /** Launch with the set to request; the result is the set of permissions granted. */
    fun requestContract() = PermissionController.createRequestPermissionResultContract()
}
