package app.polyleaf

import android.os.Build

/** Frosted blur needs Android 12; older phones get a solid surface. */
val canBlur: Boolean get() = Build.VERSION.SDK_INT >= 31

/** Text search, selection, read aloud and reflow use PDF text APIs added in Android 15. */
val canReadText: Boolean get() = Build.VERSION.SDK_INT >= 35
