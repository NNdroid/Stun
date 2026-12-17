package app.fjj.stun.repo

import android.os.Handler
import android.os.Looper
import android.view.View
import app.fjj.stun.core.R
import java.util.concurrent.Future
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.ThreadFactory
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * View-scoped asynchronous loader for content-addressed and remote profile images.
 *
 * Disk reads, digest verification and bitmap decoding run off the main thread in a local pool;
 * remote URL fetches run in a separate bounded pool so slow networks never stall cached WebPs.
 * A result is applied only while its exact request token is still attached to the target View,
 * preventing recycled ViewHolders from displaying stale images.
 */
object ProfileImageLoader {
    private class Request(val key: String) {
        @Volatile var future: Future<*>? = null
        @Volatile var executor: ThreadPoolExecutor? = null
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private val localThreadIds = AtomicInteger()
    private val remoteThreadIds = AtomicInteger()
    private val localExecutor = ThreadPoolExecutor(
        4,
        4,
        0L,
        TimeUnit.MILLISECONDS,
        LinkedBlockingQueue(),
        ThreadFactory { task ->
            Thread(task, "profile-image-local-${localThreadIds.incrementAndGet()}").apply { isDaemon = true }
        },
    )
    private val remoteExecutor = ThreadPoolExecutor(
        4,
        4,
        30L,
        TimeUnit.SECONDS,
        LinkedBlockingQueue(),
        ThreadFactory { task ->
            Thread(task, "profile-image-remote-${remoteThreadIds.incrementAndGet()}").apply { isDaemon = true }
        },
    ).apply { allowCoreThreadTimeOut(true) }

    /** [onLoaded] always runs on the main thread; decode or I/O failures return null. */
    fun <T : Any> load(
        view: View,
        key: String,
        loader: () -> T?,
        onLoaded: (T?) -> Unit,
    ) = load(view = view, key = key, isRemote = false, loader = loader, onLoaded = onLoaded)

    /** [onLoaded] always runs on the main thread; decode or I/O failures return null. */
    fun <T : Any> load(
        view: View,
        key: String,
        isRemote: Boolean,
        loader: () -> T?,
        onLoaded: (T?) -> Unit,
    ) {
        cancel(view)
        val request = Request(key)
        val targetExecutor = if (isRemote) remoteExecutor else localExecutor
        request.executor = targetExecutor
        view.setTag(R.id.profile_image_request, request)
        request.future = targetExecutor.submit {
            if (Thread.currentThread().isInterrupted || view.getTag(R.id.profile_image_request) !== request) {
                return@submit
            }
            val result = runCatching(loader).getOrNull()
            if (Thread.currentThread().isInterrupted || view.getTag(R.id.profile_image_request) !== request) {
                return@submit
            }
            mainHandler.post {
                if (view.getTag(R.id.profile_image_request) === request) {
                    view.setTag(R.id.profile_image_request, null)
                    onLoaded(result)
                }
            }
        }
    }

    /** Cancel pending work and invalidate callbacks already queued on the main thread. */
    fun cancel(view: View) {
        (view.getTag(R.id.profile_image_request) as? Request)?.let { request ->
            view.setTag(R.id.profile_image_request, null)
            request.future?.let { future ->
                future.cancel(true)
                (future as? Runnable)?.let { runnable ->
                    request.executor?.remove(runnable)
                }
            }
        }
    }
}
