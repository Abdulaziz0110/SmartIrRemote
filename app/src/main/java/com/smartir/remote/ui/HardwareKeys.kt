package com.smartir.remote.ui

/** Lets the remote screen take over the phone's volume keys. Set only while that screen is visible. */
object HardwareKeys {
    /** key code, and whether this is a new press (false while the key is held) */
    @Volatile var handler: ((Int, Boolean) -> Unit)? = null
}
