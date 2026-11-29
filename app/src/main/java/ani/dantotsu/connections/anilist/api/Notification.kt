package ani.dantotsu.connections.anilist.api

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.util.Locale

enum class NotificationType(val value: String) {
    ACTIVITY_MESSAGE("ACTIVITY_MESSAGE"),
    ACTIVITY_REPLY("ACTIVITY_REPLY"),
    FOLLOWING("FOLLOWING"),
    ACTIVITY_MENTION("ACTIVITY_MENTION"),
    THREAD_COMMENT_MENTION("THREAD_COMMENT_MENTION"),
    THREAD_SUBSCRIBED("THREAD_SUBSCRIBED"),
    THREAD_COMMENT_REPLY("THREAD_COMMENT_REPLY"),
    AIRING("AIRING"),
    ACTIVITY_LIKE("ACTIVITY_LIKE"),
    ACTIVITY_REPLY_LIKE("ACTIVITY_REPLY_LIKE"),
    THREAD_LIKE("THREAD_LIKE"),
    THREAD_COMMENT_LIKE("THREAD_COMMENT_LIKE"),
    ACTIVITY_REPLY_SUBSCRIBED("ACTIVITY_REPLY_SUBSCRIBED"),
    RELATED_MEDIA_ADDITION("RELATED_MEDIA_ADDITION"),
    MEDIA_DATA_CHANGE("MEDIA_DATA_CHANGE"),
    MEDIA_MERGE("MEDIA_MERGE"),
    MEDIA_DELETION("MEDIA_DELETION"),
    FOLLOW_REQUEST("FOLLOW_REQUEST"),
    FOLLOW_REQUEST_ACCEPTED("FOLLOW_REQUEST_ACCEPTED"),
    UNREAD_CHAPTER("UNREAD_CHAPTER"),
    UnreadChapter("UnreadChapter"), // AniList sends this in PascalCase
    UnreadEpisode("UnreadEpisode"), // local-only, mirrors UnreadChapter for MALSync anime notifications

    //custom
    COMMENT_REPLY("COMMENT_REPLY"),
    COMMENT_WARNING("COMMENT_WARNING"),
    DANTOTSU_UPDATE("DANTOTSU_UPDATE"),
    SUBSCRIPTION("SUBSCRIPTION");

    fun toFormattedString(): String {
        return this.value.replace("_", " ").lowercase(Locale.ROOT)
            .replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.ROOT) else it.toString() }
    }

    companion object {
        /** The types AniList itself sends; everything from UNREAD_CHAPTER on is app-local. */
        val anilistTypes: List<NotificationType> = entries.takeWhile { it != UNREAD_CHAPTER }

        /** Null for a type this build doesn't know, e.g. one AniList added since. */
        fun of(value: String): NotificationType? = entries.firstOrNull { it.value == value }

        fun String.fromFormattedString(): String {
            return this.replace(" ", "_").uppercase(Locale.ROOT)
        }
    }
}

@Serializable
data class NotificationResponse(
    @SerialName("data")
    val data: Data,
) : java.io.Serializable {
    @Serializable
    data class Data(
        @SerialName("User")
        val user: NotificationUser,
        @SerialName("Page")
        val page: NotificationPage,
    ) : java.io.Serializable
}

@Serializable
data class NotificationUser(
    @SerialName("unreadNotificationCount")
    var unreadNotificationCount: Int,
) : java.io.Serializable

@Serializable
data class NotificationPage(
    @SerialName("pageInfo")
    val pageInfo: PageInfo,
    @SerialName("notifications")
    val notifications: List<Notification>,
) : java.io.Serializable

@Serializable
data class Notification(
    @SerialName("__typename")
    val typename: String,
    // Defaulted: a notification kind the query has no fragment for comes back as its
    // __typename alone, and must not fail the whole page. Such entries are dropped after decoding.
    @SerialName("id")
    val id: Int = 0,
    @SerialName("userId")
    val userId: Int? = null,
    @SerialName("CommentId")
    val commentId: Int? = null,
    @SerialName("type")
    val notificationType: String = "",
    @SerialName("activityId")
    val activityId: Int? = null,
    @SerialName("animeId")
    val mediaId: Int? = null,
    @SerialName("episode")
    val episode: Int? = null,
    @SerialName("contexts")
    val contexts: List<String>? = null,
    @SerialName("context")
    val context: String? = null,
    @SerialName("reason")
    val reason: String? = null,
    @SerialName("deletedMediaTitle")
    val deletedMediaTitle: String? = null,
    @SerialName("deletedMediaTitles")
    val deletedMediaTitles: List<String>? = null,
    @SerialName("createdAt")
    val createdAt: Int = 0,
    /** FOLLOW_REQUEST only: whether the request is still waiting on an answer. */
    @SerialName("pending")
    val pending: Boolean? = null,
    @SerialName("media")
    val media: Media? = null,
    @SerialName("user")
    val user: User? = null,
    @SerialName("message")
    val message: MessageActivity? = null,
    @SerialName("activity")
    val activity: ActivityUnion? = null,
    @SerialName("Thread")
    val thread: Thread? = null,
    @SerialName("comment")
    val comment: ThreadComment? = null,
    val image: String? = null,
    val banner: String? = null,
    // Local-only, like image/banner: the NotificationReadState key of the stored entry this was
    // built from. Null for real AniList notifications, whose key is derived from the id.
    val readKey: String? = null,
    // Local-only: the stored entry's [ani.dantotsu.notifications.unread.UnreadChapterStore.link].
    val link: String? = null,
) : java.io.Serializable

@Serializable
data class MessageActivity(
    @SerialName("id")
    val id: Int?,
) : java.io.Serializable

@Serializable
data class ActivityUnion(
    @SerialName("id")
    val id: Int?,
) : java.io.Serializable

@Serializable
data class Thread(
    @SerialName("id")
    val id: Int?,
) : java.io.Serializable

@Serializable
data class ThreadComment(
    @SerialName("id")
    val id: Int?,
) : java.io.Serializable
