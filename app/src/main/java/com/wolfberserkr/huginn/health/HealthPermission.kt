package com.wolfberserkr.huginn.health

import androidx.health.connect.client.PermissionController
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.WeightRecord

object HealthPermissions {
    /** Read-only access to weight; nothing else is requested. */
    val PERMISSIONS: Set<String> = setOf(HealthPermission.getReadPermission(WeightRecord::class))

    /** Launch with [PERMISSIONS]; the result is the set of permissions granted. */
    fun requestContract() = PermissionController.createRequestPermissionResultContract()
}
