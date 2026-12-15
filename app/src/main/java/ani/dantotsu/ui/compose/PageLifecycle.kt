package ani.dantotsu.ui.compose

import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry

/**
 * A lifecycle for a page that was a fragment: it follows [parent] (the activity) until [destroy],
 * so LiveData observed with it stops delivering, and lets go, once the page is dropped — as a
 * fragment's viewLifecycleOwner did when its tab went away.
 */
class PageLifecycle(private val parent: LifecycleOwner) : LifecycleOwner {
    private val registry = LifecycleRegistry(this)
    override val lifecycle: Lifecycle get() = registry

    private val follow = LifecycleEventObserver { _, _ ->
        registry.currentState = parent.lifecycle.currentState
    }

    init {
        registry.currentState = parent.lifecycle.currentState
        parent.lifecycle.addObserver(follow)
    }

    fun destroy() {
        parent.lifecycle.removeObserver(follow)
        // DESTROYED can't be reached from INITIALIZED; a page made before onCreate finished is
        // brought up first.
        if (registry.currentState == Lifecycle.State.INITIALIZED) registry.currentState = Lifecycle.State.CREATED
        registry.currentState = Lifecycle.State.DESTROYED
    }
}
