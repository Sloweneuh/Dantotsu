package ani.dantotsu.profile


import android.text.SpannableString
import android.text.TextUtils
import android.view.View
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.viewbinding.ViewBinding
import ani.dantotsu.R
import ani.dantotsu.blurImage
import ani.dantotsu.databinding.ItemFollowerBinding
import ani.dantotsu.databinding.ItemFollowerGridBinding
import ani.dantotsu.loadImage
import ani.dantotsu.toPx
import com.xwray.groupie.viewbinding.BindableItem

class FollowerItem(
    private val grid: Boolean,
    private val id: Int,
    private val name: SpannableString,
    private val avatar: String?,
    private val banner: String?,
    val clickCallback: (Int) -> Unit,
    /** Set on a follow request row (list layout only): the buttons that answer or withdraw it. */
    private val requestActions: RequestActions? = null,
) : BindableItem<ViewBinding>() {

    /**
     * [sent]: the viewer's own request, which can only be withdrawn; otherwise one sent to them.
     * [onAction] gets true for Accept, false for Decline or Withdraw.
     */
    class RequestActions(val sent: Boolean, val onAction: (accept: Boolean) -> Unit)

    /** Re-enables the buttons after an action that failed. */
    fun setBusy(busy: Boolean) {
        this.busy = busy
        listBinding?.let {
            it.followerAccept.isEnabled = !busy
            it.followerDecline.isEnabled = !busy
        }
    }

    private var busy = false

    /** The row it is bound to, in the list layout; [setBusy] restyles it in place. */
    private var listBinding: ItemFollowerBinding? = null

    override fun bind(viewBinding: ViewBinding, position: Int) {
        if (grid) {
            val binding = viewBinding as ItemFollowerGridBinding
            binding.profileUserName.text = name
            avatar?.let { binding.profileUserAvatar.loadImage(it) }
            binding.root.setOnClickListener { clickCallback(id) }
        } else {
            val binding = viewBinding as ItemFollowerBinding
            listBinding = binding
            binding.profileUserName.text = name
            avatar?.let { binding.profileUserAvatar.loadImage(it) }
            blurImage(binding.profileBannerImage, banner ?: avatar)
            binding.root.setOnClickListener { clickCallback(id) }
            bindRequestActions(binding)
        }
    }

    private fun bindRequestActions(binding: ItemFollowerBinding) {
        val actions = requestActions
        binding.followerActions.isVisible = actions != null
        binding.profileUserInfoContainer.updateLayoutParams<ViewGroup.MarginLayoutParams> {
            marginEnd = if (actions == null) 0 else (if (actions.sent) 64 else 112).toPx
        }
        if (actions == null) return
        binding.profileUserName.maxLines = 1
        binding.profileUserName.ellipsize = TextUtils.TruncateAt.END
        binding.followerAccept.isVisible = !actions.sent
        binding.followerDecline.contentDescription = binding.root.context.getString(
            if (actions.sent) R.string.follow_request_withdraw else R.string.follow_request_decline
        )
        binding.followerAccept.isEnabled = !busy
        binding.followerDecline.isEnabled = !busy
        binding.followerAccept.setOnClickListener {
            busy = true
            binding.followerAccept.isEnabled = false
            binding.followerDecline.isEnabled = false
            actions.onAction(true)
        }
        binding.followerDecline.setOnClickListener {
            busy = true
            binding.followerAccept.isEnabled = false
            binding.followerDecline.isEnabled = false
            actions.onAction(false)
        }
    }

    override fun getLayout(): Int {
        return if (grid) R.layout.item_follower_grid else R.layout.item_follower
    }

    override fun initializeViewBinding(view: View): ViewBinding {
        return if (grid) ItemFollowerGridBinding.bind(view) else ItemFollowerBinding.bind(view)
    }
}