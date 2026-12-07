package app.fjj.stun.repo

import android.os.Handler
import android.os.Looper
import android.view.View
import app.fjj.stun.core.R
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.Future
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.ThreadFactory
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * View-scoped asynchronous loader for content-addressed profile images.
 *
 * Disk reads, digest verification and bitmap decoding run off the main thread.
 * A result is applied only while its exact request token is still attached to
 * the target View, preventing recycled ViewHolders from displaying stale images.
 */
object ProfileImageLoader {
    private class Request(val key: String) {
        @Volatile var future: Future<*>? = null
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private val threadIds = AtomicInteger()
    private val executor = ThreadPoolExecutor(
        3,
        3,
        0L,
        TimeUnit.MILLISECONDS,
        ArrayBlockingQueue(64),
        ThreadFactory { task ->
            Thread(task, "profile-image-${threadIds.incrementAndGet()}").apply { isDaemon = true }
        },
        ThreadPoolExecutor.AbortPolicy(),
    )

    /** [onLoaded] always runs on the main thread; decode or I/O failures return null. */
    fun <T : Any> load(
        view: View,
        key: String,
        loader: () -> T?,
        onLoaded: (T?) -> Unit,
    ) {
        cancel(view)
        val request = Request(key)
        view.setTag(R.id.profile_image_request, request)
        try {
            request.future = executor.submit {
                val result = runCatching(loader).getOrNull()
                mainHandler.post {
                    if (view.getTag(R.id.profile_image_request) === request) {
                        view.setTag(R.id.profile_image_request, null)
                        onLoaded(result)
                    }
                }
            }
        } catch (_: RejectedExecutionException) {
            // Never fall back to decoding on the UI thread when the bounded queue is full.
            if (view.getTag(R.id.profile_image_request) === request) {
                view.setTag(R.id.profile_image_request, null)
                onLoaded(null)
            }
        }
    }

    /** Cancel pending work and invalidate callbacks already queued on the main thread. */
    fun cancel(view: View) {
        (view.getTag(R.id.profile_image_request) as? Request)?.let { request ->
            view.setTag(R.id.profile_image_request, null)
            request.future?.let { future ->
                future.cancel(true)
                (future as? Runnable)?.let(executor::remove)
            }
        }
    }
}
