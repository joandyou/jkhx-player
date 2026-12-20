package com.lagradost.cloudstream3

import android.app.Activity
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import java.lang.ref.WeakReference

/**
 * Shim tương thích cho CommonActivity của CloudStream để các plugin .cs3 có thể truy cập
 * Activity hiện tại hoặc hiển thị Toast mà không gây NoClassDefFoundError.
 */
object CommonActivity {
    private var activityRef: WeakReference<Activity>? = null

    var activity: Activity?
        get() = activityRef?.get()
        set(value) {
            activityRef = if (value != null) WeakReference(value) else null
        }

    fun showToast(message: String?, duration: Int? = Toast.LENGTH_SHORT) {
        val msg = message?.takeIf { it.isNotBlank() } ?: return
        val ctx = activity ?: CloudStreamApp.context ?: return
        Handler(Looper.getMainLooper()).post {
            runCatching {
                Toast.makeText(ctx, msg, duration ?: Toast.LENGTH_SHORT).show()
            }
        }
    }
}
