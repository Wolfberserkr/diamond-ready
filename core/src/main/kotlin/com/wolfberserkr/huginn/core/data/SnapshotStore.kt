package com.wolfberserkr.huginn.core.data

interface SnapshotStore {
    suspend fun load(): Snapshot?
    suspend fun save(s: Snapshot)
}
