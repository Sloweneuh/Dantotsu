package ani.dantotsu.profile.notification

import android.os.Build
import android.text.Html
import android.view.View
import android.view.ViewGroup
import androidx.core.view.isVisible
import ani.dantotsu.R
import ani.dantotsu.blurImage
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.anilist.api.Notification
import ani.dantotsu.connections.anilist.api.NotificationType
import ani.dantotsu.databinding.ItemNotificationBinding
import ani.dantotsu.getAppString
import ani.dantotsu.loadImage
import ani.dantotsu.notifications.NotificationReadState
import ani.dantotsu.notifications.comment.CommentStore
import ani.dantotsu.notifications.subscription.SubscriptionStore
import ani.dantotsu.notifications.unread.UnreadChapterStore
import ani.dantotsu.profile.activity.ActivityItemBuilder
import ani.dantotsu.profile.notification.NotificationFragment.Companion.NotificationClickType
import ani.dantotsu.profile.notification.NotificationFragment.Companion.NotificationType.COMMENT
import ani.dantotsu.profile.notification.NotificationFragment.Companion.NotificationType.SUBSCRIPTION
import ani.dantotsu.profile.notification.NotificationFragment.Companion.NotificationType.UNREAD_CHAPTER
import ani.dantotsu.setAnimation
import ani.dantotsu.snackString
import ani.dantotsu.util.AppScope
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.toPx
import com.xwray.groupie.GroupieAdapter
import com.xwray.groupie.viewbinding.BindableItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class NotificationItem(
    private val notification: Notification,
    val type: NotificationFragment.Companion.NotificationType,
    val parentAdapter: GroupieAdapter,
    val clickCallback: (Int, Int?, NotificationClickType, View?) -> Unit,
    /** [NotificationReadState] key; what tapping the card marks read. */
    private val readKey: String,
    private var unread: Boolean,
    /** Whether this tab is filtered to unread-only, i.e. AniList/NotificationActivity's "show all" is off. */
    private val unreadOnly: Boolean,
    /** Run after this card removes itself from [parentAdapter], so the empty-state text can refresh. */
    private val onListChanged: () -> Unit,
) : BindableItem<ItemNotificationBinding>() {
    val isUnread: Boolean get() = unread

    private lateinit var binding: ItemNotificationBinding
    override fun bind(viewBinding: ItemNotificationBinding, position: Int) {
        binding = viewBinding
        // A recycled row may still hold the last swipe on another card.
        NotificationSwipeCallback.showSwipe(binding, 0f, unread, 0f)
        setAnimation(binding.root.context, binding.root)
        setBinding()
        bindReadState()
    }

    /** A read-state change only restyles; a full rebind would replay the card's entry animation. */
    override fun bind(viewBinding: ItemNotificationBinding, position: Int, payloads: MutableList<Any>) {
        if (payloads.contains(PAYLOAD_READ_STATE)) {
            binding = viewBinding
            bindReadState()
        } else {
            super.bind(viewBinding, position, payloads)
        }
    }

    /** Unread cards carry the accent dot at full strength; read ones sit back, dimmed. */
    private fun bindReadState() {
        binding.notificationUnreadDot.isVisible = unread
        binding.notificationReadScrim.isVisible = !unread
    }

    /**
     * Restyles the card as read. The card stays put rather than vanishing from an unread-only
     * list under the user's finger; the next reload drops it. The stored state is the caller's
     * to update: one tap marks its own key, "mark all as read" clears the tab in one go.
     */
    fun setRead() {
        if (!unread) return
        unread = false
        notifyChanged(PAYLOAD_READ_STATE)
    }

    /** The reverse of [setRead], for a swipe on a card that was already read. */
    private fun setUnread() {
        if (unread) return
        unread = true
        notifyChanged(PAYLOAD_READ_STATE)
    }

    /**
     * Every tap target on the card goes through here: opening what a notification is about is
     * what counts as reading it.
     */
    private fun open(id: Int, optional: Int?, clickType: NotificationClickType, sharedView: View?) {
        if (unread) {
            NotificationReadState.markRead(readKey)
            setRead()
        }
        clickCallback(id, optional, clickType, sharedView)
    }

    /** Whether a left swipe can delete this card: only notifications kept in a local store can be. */
    val canDelete: Boolean
        get() = type == COMMENT || type == SUBSCRIPTION || type == UNREAD_CHAPTER

    /**
     * A right swipe: marks the notification read, or unread again if it already was. Marking read
     * is what clears an unread-only tab, as "mark all as read" does, so the card leaves it;
     * anywhere else it slides back restyled. The snackbar's Undo reverses either.
     *
     * @return whether the card stays in the list.
     */
    fun onSwipedRead(): Boolean {
        val position = parentAdapter.getAdapterPosition(this)
        if (unread) {
            NotificationReadState.markRead(readKey)
            if (unreadOnly) {
                unread = false
                leaveList()
            } else {
                setRead()
            }
            offerUndo(R.string.notification_marked_read) {
                NotificationReadState.markUnread(readKey)
                if (unreadOnly) {
                    unread = true
                    returnToList(position)
                } else {
                    setUnread()
                }
            }
            return !unreadOnly
        }
        NotificationReadState.markUnread(readKey)
        setUnread()
        offerUndo(R.string.notification_marked_unread) {
            NotificationReadState.markRead(readKey)
            setRead()
        }
        return true
    }

    /**
     * A left swipe, only offered when [canDelete]: drops it from its store, with an Undo.
     *
     * @return whether the card stays in the list.
     */
    fun onSwipedDelete(): Boolean {
        val position = parentAdapter.getAdapterPosition(this)
        val wasUnread = unread
        val restore = when (type) {
            COMMENT -> removeStored<CommentStore>(PrefName.CommentNotificationStore) {
                it.commentId == notification.commentId
            }
            SUBSCRIPTION -> removeStored<SubscriptionStore>(PrefName.SubscriptionNotificationStore) {
                (it.time / 1000L).toInt() == notification.createdAt
            }
            UNREAD_CHAPTER -> removeStored<UnreadChapterStore>(PrefName.UnreadChapterNotificationStore) {
                (it.time / 1000L).toInt() == notification.createdAt
            }
            else -> return true
        }
        NotificationReadState.markRead(readKey)
        leaveList()
        offerUndo(R.string.notification_deleted) {
            restore()
            if (wasUnread) NotificationReadState.markUnread(readKey)
            returnToList(position)
        }
        return false
    }

    /** Removes the entries [matches] picks from [pref]'s store; the returned function puts them back. */
    private fun <T> removeStored(pref: PrefName, matches: (T) -> Boolean): () -> Unit {
        val stored = PrefManager.getNullableVal<List<T>>(pref, null) ?: listOf()
        val removed = stored.filter(matches)
        PrefManager.setVal(pref, stored.filterNot(matches))
        return {
            val now = PrefManager.getNullableVal<List<T>>(pref, null) ?: listOf()
            PrefManager.setVal(pref, now + removed)
        }
    }

    private fun leaveList() {
        parentAdapter.remove(this)
        onListChanged()
    }

    private fun returnToList(position: Int) {
        parentAdapter.add(position.coerceIn(0, parentAdapter.itemCount), this)
        onListChanged()
    }

    private fun offerUndo(messageRes: Int, undo: () -> Unit) {
        ani.dantotsu.util.InAppMessages.post(
            binding.root.context.getString(messageRes),
            long = true,
            actionRes = R.string.undo,
            onAction = undo,
        )
    }

    override fun getLayout(): Int {
        return R.layout.item_notification
    }

    override fun initializeViewBinding(view: View): ItemNotificationBinding {
        return ItemNotificationBinding.bind(view)
    }

    private fun image(
        user: Boolean = false,
        commentNotification: Boolean = false,
        newRelease: Boolean = false
    ) {

        val cover = if (user) notification.user?.bannerImage
            ?: notification.user?.avatar?.medium else notification.media?.bannerImage
            ?: notification.media?.coverImage?.large
        blurImage(binding.notificationBannerImage, if (newRelease) notification.banner else cover)

        val defaultHeight = 153.toPx

        val userHeight = 90.toPx

        val textMarginStart = 125.toPx

        if (user) {
            binding.notificationCover.visibility = View.GONE
            binding.notificationCoverUser.visibility = View.VISIBLE
            binding.notificationCoverUserContainer.visibility = View.VISIBLE
            if (commentNotification) {
                binding.notificationCoverUser.setImageResource(R.drawable.ic_dantotsu_round)
                binding.notificationCoverUser.scaleX = 1.4f
                binding.notificationCoverUser.scaleY = 1.4f
            } else {
                binding.notificationCoverUser.loadImage(notification.user?.avatar?.large)
            }
            binding.notificationBannerImage.layoutParams.height = userHeight
            binding.notificationGradiant.layoutParams.height = userHeight
            (binding.notificationTextContainer.layoutParams as ViewGroup.MarginLayoutParams).marginStart =
                userHeight
        } else {
            binding.notificationCover.visibility = View.VISIBLE
            binding.notificationCoverUser.visibility = View.VISIBLE
            binding.notificationCoverUserContainer.visibility = View.GONE
            binding.notificationCover.loadImage(if (newRelease) notification.image else notification.media?.coverImage?.large)
            binding.notificationBannerImage.layoutParams.height = defaultHeight
            binding.notificationGradiant.layoutParams.height = defaultHeight
            (binding.notificationTextContainer.layoutParams as ViewGroup.MarginLayoutParams).marginStart =
                textMarginStart
        }
    }

    /** The card text with its HTML (chapter entries use bold/small/line breaks) rendered. */
    private fun styledContent(): CharSequence {
        val contentText = ActivityItemBuilder.getContent(notification)
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            Html.fromHtml(contentText, Html.FROM_HTML_MODE_COMPACT)
        } else {
            @Suppress("DEPRECATION")
            Html.fromHtml(contentText)
        }
    }

    private fun setBinding() {
        // A recycled row may have been a follow request.
        binding.notificationActions.isVisible = false
        val notificationType = NotificationType.of(notification.notificationType) ?: return

        binding.notificationText.text = styledContent()
        
        // Ensure text wraps and displays fully
        binding.notificationText.maxLines = Int.MAX_VALUE
        
        binding.notificationDate.text = ActivityItemBuilder.getDateTime(notification.createdAt)

        when (notificationType) {
            NotificationType.ACTIVITY_MESSAGE -> {
                binding.notificationCover.loadImage(notification.user?.avatar?.large)
                image(true)
                binding.notificationCoverUser.setOnClickListener {
                    open(
                        notification.user?.id ?: 0, null, NotificationClickType.USER, null
                    )
                }
                binding.notificationBannerImage.setOnClickListener {
                    open(
                        notification.activityId ?: 0, null, NotificationClickType.ACTIVITY, null
                    )
                }
            }

            NotificationType.ACTIVITY_REPLY -> {
                binding.notificationCover.loadImage(notification.user?.avatar?.large)
                image(true)
                binding.notificationCoverUser.setOnClickListener {
                    open(
                        notification.user?.id ?: 0, null, NotificationClickType.USER, null
                    )
                }
                binding.notificationBannerImage.setOnClickListener {
                    open(
                        notification.activityId ?: 0, null, NotificationClickType.ACTIVITY, null
                    )
                }
            }

            NotificationType.FOLLOWING -> {
                binding.notificationCover.loadImage(notification.user?.avatar?.large)
                image(true)
                binding.notificationCoverUser.setOnClickListener {
                    open(
                        notification.user?.id ?: 0, null, NotificationClickType.USER, null
                    )
                }
                binding.notificationBannerImage.setOnClickListener {
                    open(
                        notification.userId ?: 0, null, NotificationClickType.USER, null
                    )
                }
            }

            NotificationType.ACTIVITY_MENTION -> {
                binding.notificationCover.loadImage(notification.user?.avatar?.large)
                image(true)
                binding.notificationCoverUser.setOnClickListener {
                    open(
                        notification.user?.id ?: 0, null, NotificationClickType.USER, null
                    )
                }
                binding.notificationBannerImage.setOnClickListener {
                    open(
                        notification.activityId ?: 0, null, NotificationClickType.ACTIVITY, null
                    )
                }
            }

            NotificationType.THREAD_COMMENT_MENTION -> {
                binding.notificationCover.loadImage(notification.user?.avatar?.large)
                image(true)
                binding.notificationCoverUser.setOnClickListener {
                    open(
                        notification.user?.id ?: 0, null, NotificationClickType.USER, null
                    )
                }
                binding.notificationBannerImage.setOnClickListener {
                    open(
                        notification.user?.id ?: 0, null, NotificationClickType.USER, null
                    )
                }
            }

            NotificationType.THREAD_SUBSCRIBED -> {
                binding.notificationCover.loadImage(notification.user?.avatar?.large)
                image(true)
                binding.notificationCoverUser.setOnClickListener {
                    open(
                        notification.user?.id ?: 0, null, NotificationClickType.USER, null
                    )
                }
                binding.notificationBannerImage.setOnClickListener {
                    open(
                        notification.user?.id ?: 0, null, NotificationClickType.USER, null
                    )
                }
            }

            NotificationType.THREAD_COMMENT_REPLY -> {
                binding.notificationCover.loadImage(notification.user?.avatar?.large)
                image(true)
                binding.notificationCoverUser.setOnClickListener {
                    open(
                        notification.user?.id ?: 0, null, NotificationClickType.USER, null
                    )
                }
                binding.notificationBannerImage.setOnClickListener {
                    open(
                        notification.user?.id ?: 0, null, NotificationClickType.USER, null
                    )
                }
            }

            NotificationType.AIRING -> {
                binding.notificationCover.loadImage(notification.media?.coverImage?.large)
                image()
                binding.notificationBannerImage.setOnClickListener {
                    open(
                        notification.media?.id ?: 0, null, NotificationClickType.MEDIA, binding.notificationCover
                    )
                }
            }

            NotificationType.ACTIVITY_LIKE -> {
                image(true)
                binding.notificationCover.loadImage(notification.user?.avatar?.large)
                binding.notificationCoverUser.setOnClickListener {
                    open(
                        notification.user?.id ?: 0, null, NotificationClickType.USER, null
                    )
                }
                binding.notificationBannerImage.setOnClickListener {
                    open(
                        notification.activityId ?: 0, null, NotificationClickType.ACTIVITY, null
                    )
                }
            }

            NotificationType.ACTIVITY_REPLY_LIKE -> {
                binding.notificationCover.loadImage(notification.user?.avatar?.large)
                image(true)
                binding.notificationCoverUser.setOnClickListener {
                    open(
                        notification.user?.id ?: 0, null, NotificationClickType.USER, null
                    )
                }
                binding.notificationBannerImage.setOnClickListener {
                    open(
                        notification.activityId ?: 0, null, NotificationClickType.ACTIVITY, null
                    )
                }
            }

            NotificationType.THREAD_LIKE -> {
                binding.notificationCover.loadImage(notification.user?.avatar?.large)
                image(true)
                binding.notificationCoverUser.setOnClickListener {
                    open(
                        notification.user?.id ?: 0, null, NotificationClickType.USER, null
                    )
                }
                binding.notificationBannerImage.setOnClickListener {
                    open(
                        notification.user?.id ?: 0, null, NotificationClickType.USER, null
                    )
                }
            }

            NotificationType.THREAD_COMMENT_LIKE -> {
                binding.notificationCover.loadImage(notification.user?.avatar?.large)
                image(true)
                binding.notificationCoverUser.setOnClickListener {
                    open(
                        notification.user?.id ?: 0, null, NotificationClickType.USER, null
                    )
                }
                binding.notificationBannerImage.setOnClickListener {
                    open(
                        notification.user?.id ?: 0, null, NotificationClickType.USER, null
                    )
                }
            }

            NotificationType.ACTIVITY_REPLY_SUBSCRIBED -> {
                binding.notificationCover.loadImage(notification.user?.avatar?.large)
                image(true)
                binding.notificationCoverUser.setOnClickListener {
                    open(
                        notification.user?.id ?: 0, null, NotificationClickType.USER, null
                    )
                }
                binding.notificationBannerImage.setOnClickListener {
                    open(
                        notification.activityId ?: 0, null, NotificationClickType.ACTIVITY, null
                    )
                }
            }

            NotificationType.FOLLOW_REQUEST -> {
                bindUserCard()
                if (notification.pending == true && !requestAnswered) bindFollowRequestActions()
            }

            NotificationType.FOLLOW_REQUEST_ACCEPTED -> {
                bindUserCard()
            }

            NotificationType.RELATED_MEDIA_ADDITION -> {
                binding.notificationCover.loadImage(notification.media?.coverImage?.large)
                image()
                binding.notificationBannerImage.setOnClickListener {
                    open(
                        notification.media?.id ?: 0, null, NotificationClickType.MEDIA, binding.notificationCover
                    )
                }
            }

            NotificationType.MEDIA_DATA_CHANGE -> {
                binding.notificationCover.loadImage(notification.media?.coverImage?.large)
                image()
                binding.notificationBannerImage.setOnClickListener {
                    open(
                        notification.media?.id ?: 0, null, NotificationClickType.MEDIA, binding.notificationCover
                    )
                }
            }

            NotificationType.MEDIA_MERGE -> {
                binding.notificationCover.loadImage(notification.media?.coverImage?.large)
                image()
                binding.notificationBannerImage.setOnClickListener {
                    open(
                        notification.media?.id ?: 0, null, NotificationClickType.MEDIA, binding.notificationCover
                    )
                }
            }

            NotificationType.MEDIA_DELETION -> {
                binding.notificationCover.visibility = View.GONE
            }

            NotificationType.UNREAD_CHAPTER, NotificationType.UnreadChapter, NotificationType.UnreadEpisode -> {
                // Use notification.image/banner fields directly for UnreadChapter/UnreadEpisode notifications
                val coverImage = notification.image
                if (coverImage != null) {
                    binding.notificationCover.loadImage(coverImage)
                    binding.notificationCover.visibility = View.VISIBLE
                    binding.notificationCoverUser.visibility = View.VISIBLE
                    binding.notificationCoverUserContainer.visibility = View.GONE
                } else {
                    // Use a placeholder that matches what this notification is about when no
                    // cover image is available — a book for a manga chapter, a clapperboard for
                    // an anime episode.
                    val placeholder = if (notificationType == NotificationType.UnreadEpisode) {
                        R.drawable.ic_round_movie_filter_24
                    } else {
                        R.drawable.ic_round_import_contacts_24
                    }
                    binding.notificationCover.setImageResource(placeholder)
                    binding.notificationCover.visibility = View.VISIBLE
                    binding.notificationCoverUser.visibility = View.VISIBLE
                    binding.notificationCoverUserContainer.visibility = View.GONE
                }

                // Set banner image
                blurImage(binding.notificationBannerImage, notification.banner ?: notification.image)
                val defaultHeight = 153.toPx
                binding.notificationBannerImage.layoutParams.height = defaultHeight
                binding.notificationGradiant.layoutParams.height = defaultHeight
                (binding.notificationTextContainer.layoutParams as ViewGroup.MarginLayoutParams).marginStart = 125.toPx

                binding.notificationBannerImage.setOnClickListener {
                    // A Comick title matched since this was stored opens as what it's matched to.
                    val link = notification.link?.let {
                        ani.dantotsu.connections.comick.ComickMatches.trackerLinkFor(it) ?: it
                    }
                    if (link != null && ani.dantotsu.openLinkInApp(link)) {
                        if (unread) {
                            NotificationReadState.markRead(readKey)
                            setRead()
                        }
                        return@setOnClickListener
                    }
                    open(
                        notification.mediaId ?: 0, null, NotificationClickType.MEDIA, binding.notificationCover
                    )
                }
            }

            NotificationType.COMMENT_REPLY -> {
                image(user = true, commentNotification = true)
                if (notification.commentId != null && notification.mediaId != null) {
                    binding.notificationBannerImage.setOnClickListener {
                        open(
                            notification.mediaId,
                            notification.commentId,
                            NotificationClickType.COMMENT, binding.notificationCover
                        )
                    }
                }
            }

            NotificationType.COMMENT_WARNING -> {
                image(user = true, commentNotification = true)
                if (notification.commentId != null && notification.mediaId != null) {
                    binding.notificationBannerImage.setOnClickListener {
                        open(
                            notification.mediaId,
                            notification.commentId,
                            NotificationClickType.COMMENT, binding.notificationCover
                        )
                    }
                }
            }

            NotificationType.DANTOTSU_UPDATE -> {
                image(user = true)
            }

            NotificationType.SUBSCRIPTION -> {
                image(newRelease = true)
                binding.notificationCoverUser.setOnClickListener {
                    open(
                        notification.mediaId ?: 0, null, NotificationClickType.MEDIA, binding.notificationCover
                    )
                }
                binding.notificationBannerImage.setOnClickListener {
                    open(
                        notification.mediaId ?: 0, null, NotificationClickType.MEDIA, binding.notificationCover
                    )
                }
            }
        }
    }

    /** Set once this card's follow request is answered, so a rebind doesn't offer it again. */
    private var requestAnswered = false

    /** A notification about a person: their avatar, and both tap targets open their profile. */
    private fun bindUserCard() {
        binding.notificationCover.loadImage(notification.user?.avatar?.large)
        image(true)
        val userId = notification.user?.id ?: notification.userId ?: 0
        binding.notificationCoverUser.setOnClickListener {
            open(userId, null, NotificationClickType.USER, null)
        }
        binding.notificationBannerImage.setOnClickListener {
            open(userId, null, NotificationClickType.USER, null)
        }
    }

    /** Accept / Decline under a pending request; the card grows to fit the row. */
    private fun bindFollowRequestActions() {
        val userId = notification.user?.id ?: notification.userId ?: return
        binding.notificationActions.isVisible = true
        val height = 136.toPx
        binding.notificationBannerImage.layoutParams.height = height
        binding.notificationGradiant.layoutParams.height = height
        binding.notificationAccept.isEnabled = true
        binding.notificationDecline.isEnabled = true
        binding.notificationAccept.setOnClickListener { answerFollowRequest(userId, accept = true) }
        binding.notificationDecline.setOnClickListener { answerFollowRequest(userId, accept = false) }
    }

    private fun answerFollowRequest(userId: Int, accept: Boolean) {
        val name = notification.user?.name.orEmpty()
        binding.notificationAccept.isEnabled = false
        binding.notificationDecline.isEnabled = false
        AppScope.launch {
            val result = if (accept) Anilist.mutation.approveFollowRequest(userId)
            else Anilist.mutation.declineFollowRequest(userId)
            withContext(Dispatchers.Main) {
                if (result == null) {
                    snackString(R.string.follow_request_answer_failed)
                    binding.notificationAccept.isEnabled = true
                    binding.notificationDecline.isEnabled = true
                    return@withContext
                }
                snackString(
                    getAppString(
                        if (accept) R.string.follow_request_accepted_by_you
                        else R.string.follow_request_declined_by_you,
                        name
                    )
                )
                requestAnswered = true
                if (unread) {
                    NotificationReadState.markRead(readKey)
                    setRead()
                }
                // A full rebind drops the action row and lets the card shrink back.
                notifyChanged()
            }
        }
    }

    private companion object {
        const val PAYLOAD_READ_STATE = "readState"
    }
}