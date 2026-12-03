package com.fastcleaner.storagemanager.base.config

object AppConfig {

    const val TERMS_URL = "https://sites.google.com/view/fastcleanerstoragemanager/home"
    const val PRIVACY_URL = "https://sites.google.com/view/fast-cleaner-storage-manager/home"
    const val  IS_SCAN_PHONE="is_scan_phone"
    const val NEXT_TAG="next_tag"
    const val IS_SP_FIRST_SET="sp_first_set"
    const val TASK_TITLE="task_title"
    const val TASK_CONTENT="task_content"
    const val PROCESS_TIME = "config_process_time_setting"

    const val ADVHost = "https://api-server.filerecovery.online/"

    val ParseTokenUrl: String
        get() = "$ADVHost/parseToken"

    const val PARAM_SCENE = "scene"



}