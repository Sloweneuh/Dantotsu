package ani.dantotsu.settings

import android.content.Context
import android.content.Intent
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.job

/**
 * One tab of the extensions screen: plain state and a composable, owned by [ExtensionsActivity]
 * rather than a fragment, so the screen can be drawn by Compose alone.
 *
 * Its coroutines run in [lifecycleScope], which ends with the activity or when the page is dropped
 * ([dispose]). The fragment-style helpers keep the tabs' code as it was.
 */
abstract class ExtensionsPage {
    lateinit var activity: ExtensionsActivity
        private set

    lateinit var lifecycleScope: CoroutineScope
        private set

    /** Puts the page on [activity] and starts it. */
    internal fun attach(activity: ExtensionsActivity) {
        this.activity = activity
        val parent = activity.lifecycleScope
        lifecycleScope = CoroutineScope(parent.coroutineContext + SupervisorJob(parent.coroutineContext.job))
        start()
    }

    /** Called once on [attach]: where a page starts collecting what it shows. */
    protected open fun start() {}

    open fun onResume() {}

    /** Stops whatever the page still has running. */
    internal fun dispose() = lifecycleScope.cancel()

    @Composable
    abstract fun Content()

    val isAdded: Boolean get() = !activity.isDestroyed
    val isResumed: Boolean get() = activity.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)

    fun requireContext(): Context = activity
    fun requireActivity(): ExtensionsActivity = activity
    fun getString(@StringRes id: Int): String = activity.getString(id)
    fun getString(@StringRes id: Int, vararg args: Any?): String = activity.getString(id, *args)
    fun startActivity(intent: Intent) = activity.startActivity(intent)
}
