package com.wolfberserkr.huginn.health

import androidx.health.connect.client.PermissionController
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.WeightRecord

object HealthPermissions {
    /** Read-only access to weight; nothing else is required. */
    val WEIGHT: String = HealthPermission.getReadPermission(WeightRecord::class)

    /** Lets the hourly worker read while the app is closed; requested only where the feature is available. */
    const val BACKGROUND: String = HealthPermission.PERMISSION_READ_HEALTH_DATA_IN_BACKGROUND

    /** Launch with the set to request; the result is the set of permissions granted. */
    fun requestContract() = PermissionController.createRequestPermissionResultContract()
}
