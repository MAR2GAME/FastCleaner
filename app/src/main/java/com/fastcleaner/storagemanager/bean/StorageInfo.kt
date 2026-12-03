package com.fastcleaner.storagemanager.bean

data class StorageInfo(
    var totalSpace: Long,
    var usedSpace: Long,
    var usagePercentage: Float
)