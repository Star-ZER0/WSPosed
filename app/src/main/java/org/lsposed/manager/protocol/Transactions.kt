package org.lsposed.manager.protocol

/** Actual on-wire transaction codes, not AIDL-assigned IDs (which are offset by one).
 * Verified against 7921, 7954 and 7971; daemon fingerprints are in docs/protocol.md.
 * Reserved/removed transactions are deliberately absent.
 */
internal object Transactions {
    const val DESCRIPTOR = "org.lsposed.lspd.ILSPManagerService"
    const val PACKAGES = 3
    const val ENABLED_MODULES = 4
    const val SET_MODULE_ENABLED = 5
    const val SET_SCOPE = 7
    const val GET_SCOPE = 8
    const val ENABLED_MODULE_COUNT = 9
    const val VERBOSE_ENABLED = 12
    const val SET_VERBOSE = 13
    const val VERBOSE_LOG = 17
    const val MODULE_LOG = 18
    const val VERSION_CODE = 19
    const val VERSION_NAME = 20
    const val API_VERSION = 21
    const val CLEAR_LOG = 22
    const val PACKAGE_INFO = 23
    const val FORCE_STOP = 24
    const val REBOOT = 25
    const val UNINSTALL = 26
    const val USERS = 28
    const val INSTALL_EXISTING = 29
    const val SYSTEM_SERVER = 30
    const val START_ACTIVITY = 31
    const val QUERY_ACTIVITIES = 32
    const val DEX2OAT_FLAGS = 33
    const val HIDE_ICON = 34
    const val EXPORT_LOGS = 35
    const val RESTART_FOR = 36
    const val FLASH_ZIP = 40
    const val COMPILE = 41
    const val DEX_FLAGS = 43
    const val SET_DEX_OBFUSCATION = 44
    const val DEX2OAT_COMPATIBILITY = 45
    const val STATUS_NOTIFICATION = 48
    const val SET_STATUS_NOTIFICATION = 49
    const val SAFE_MODE = 50
    const val DISABLE_ALL_MODULES = 51
    const val REGISTER_DISPATCH = 52
    const val UNREGISTER_DISPATCH = 53
    const val MODULES = 54
    const val MODULE_INFO = 55
    const val RESET_SCOPE_REQUEST_BLOCK = 56
    const val SET_HOOK_DEBUG = 57
    const val HOOK_DEBUG = 58
    const val EXPORT_DIAGNOSTICS = 59
    const val INLINE_HOOK_EXCLUSIONS = 60
    const val SET_INLINE_HOOKS_DISABLED = 61
    const val BACKUP = 62
    const val RESTORE = 63
    const val LOG_TO_DAEMON = 64
    const val SET_LOG_TO_DAEMON = 65
    const val PATCH_SCOPE = 66
    const val HYPEROS_RUNTIME_STATUS = 67
    const val DEVELOPER_MODE = 68
    const val SET_DEVELOPER_MODE = 69
    const val SAFE_MODE_DISABLED = 70
    const val SET_SAFE_MODE_DISABLED = 71
}
