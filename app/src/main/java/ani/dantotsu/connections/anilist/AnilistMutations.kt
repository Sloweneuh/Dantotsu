package ani.dantotsu.connections.anilist

import ani.dantotsu.connections.anilist.Anilist.executeQuery
import ani.dantotsu.connections.anilist.api.FollowData
import ani.dantotsu.connections.anilist.api.FuzzyDate
import ani.dantotsu.connections.anilist.api.NotificationType
import ani.dantotsu.connections.anilist.api.Query
import ani.dantotsu.connections.anilist.api.ToggleLike
import ani.dantotsu.currContext
import ani.dantotsu.util.Logger
import com.google.gson.Gson
import kotlinx.serialization.json.JsonObject

class AnilistMutations {

    suspend fun updateSettings(
        timezone: String? = null,
        titleLanguage: String? = null,
        staffNameLanguage: String? = null,
        activityMergeTime: Int? = null,
        airingNotifications: Boolean? = null,
        displayAdultContent: Boolean? = null,
        restrictMessagesToFollowing: Boolean? = null,
        scoreFormat: String? = null,
        rowOrder: String? = null,
    ) {
        val query = """
            mutation (
                ${"$"}timezone: String,
                ${"$"}titleLanguage: UserTitleLanguage,
                ${"$"}staffNameLanguage: UserStaffNameLanguage,
                ${"$"}activityMergeTime: Int,
                ${"$"}airingNotifications: Boolean,
                ${"$"}displayAdultContent: Boolean,
                ${"$"}restrictMessagesToFollowing: Boolean,
                ${"$"}scoreFormat: ScoreFormat,
                ${"$"}rowOrder: String
            ) {
                UpdateUser(
                    timezone: ${"$"}timezone,
                    titleLanguage: ${"$"}titleLanguage,
                    staffNameLanguage: ${"$"}staffNameLanguage,
                    activityMergeTime: ${"$"}activityMergeTime,
                    airingNotifications: ${"$"}airingNotifications,
                    displayAdultContent: ${"$"}displayAdultContent,
                    restrictMessagesToFollowing: ${"$"}restrictMessagesToFollowing,
                    scoreFormat: ${"$"}scoreFormat,
                    rowOrder: ${"$"}rowOrder,
                ) {
                    id
                    options {
                        timezone
                        titleLanguage
                        staffNameLanguage
                        activityMergeTime
                        airingNotifications
                        displayAdultContent
                        restrictMessagesToFollowing
                    }
                    mediaListOptions {
                      scoreFormat
                      rowOrder
                    }
                }
            }
        """.trimIndent()

        val variables = """
            {
                ${timezone?.let { """"timezone":"$it"""" } ?: ""}
                ${titleLanguage?.let { """"titleLanguage":"$it"""" } ?: ""}
                ${staffNameLanguage?.let { """"staffNameLanguage":"$it"""" } ?: ""}
                ${activityMergeTime?.let { """"activityMergeTime":$it"""" } ?: ""}
                ${airingNotifications?.let { """"airingNotifications":$it"""" } ?: ""}
                ${displayAdultContent?.let { """"displayAdultContent":$it"""" } ?: ""}
                ${restrictMessagesToFollowing?.let { """"restrictMessagesToFollowing":$it"""" } ?: ""}
                ${scoreFormat?.let { """"scoreFormat":"$it"""" } ?: ""}
                ${rowOrder?.let { """"rowOrder":"$it"""" } ?: ""}
            }
        """.trimIndent().replace("\n", "").replace("""    """, "").replace(",}", "}")

        executeQuery<JsonObject>(query, variables)
    }

    /**
     * Writes the account's notification settings — which types AniList generates at all. AIRING
     * doubles as the account's `airingNotifications` option, so that is kept in step with it.
     * Returns the settings as AniList now has them, or null if the update failed.
     */
    suspend fun updateNotificationOptions(options: Map<String, Boolean>): Map<String, Boolean>? {
        val query = """
            mutation (${"$"}options: [NotificationOptionInput], ${"$"}airing: Boolean) {
                UpdateUser(notificationOptions: ${"$"}options, airingNotifications: ${"$"}airing) {
                    id
                    options {
                        airingNotifications
                        notificationOptions { type enabled }
                    }
                }
            }
        """.trimIndent()
        val optionsJson = options.entries.joinToString(",") { (type, enabled) ->
            """{"type":"$type","enabled":$enabled}"""
        }
        val airing = options[NotificationType.AIRING.name]
        val variables = buildString {
            append("""{"options":[$optionsJson]""")
            if (airing != null) append(""","airing":$airing""")
            append("}")
        }
        val result = executeQuery<Query.NotificationOptions>(query, variables)
        val updated = result?.data?.updateUser?.options ?: return null
        updated.airingNotifications?.let { Anilist.airingNotifications = it }
        return updated.notificationOptions?.associate { it.type to it.enabled }
            ?.also { Anilist.notificationOptions = it }
    }

    /**
     * Asks AniList to recompute the logged-in user's statistics now.
     *
     * AniList only recalculates stats on its own every couple of days, which is why its own site
     * keeps an "Update Stats" button on the settings page — writing to the user is what schedules
     * the recalculation. There is no mutation dedicated to it, so this sends the smallest possible
     * UpdateUser: the timezone the account already has, or nothing at all when we don't know it.
     * Either way no setting actually changes.
     *
     * Only ever affects the authenticated user, since that is all UpdateUser can touch.
     */
    suspend fun forceStatsUpdate(): Boolean {
        val query = """
            mutation (${"$"}timezone: String) {
                UpdateUser(timezone: ${"$"}timezone) {
                    id
                }
            }
        """.trimIndent()
        val variables = Anilist.timezone?.let { """{"timezone":"$it"}""" } ?: "{}"
        val result = executeQuery<JsonObject>(query, variables)
        return result?.get("errors") == null && result != null
    }

    suspend fun toggleFav(anime: Boolean = true, id: Int) {
        val query = """
            mutation (${"$"}animeId: Int, ${"$"}mangaId: Int) {
                ToggleFavourite(animeId: ${"$"}animeId, mangaId: ${"$"}mangaId) {
                    anime {
                        edges {
                            id
                        }
                    }
                    manga {
                        edges {
                            id
                        }
                    }
                }
            }
        """.trimIndent()
        val variables = if (anime) """{"animeId":"$id"}""" else """{"mangaId":"$id"}"""
        executeQuery<JsonObject>(query, variables)
    }

    suspend fun toggleFav(type: FavType, id: Int): Boolean {
        val filter = when (type) {
            FavType.ANIME -> "animeId"
            FavType.MANGA -> "mangaId"
            FavType.CHARACTER -> "characterId"
            FavType.STAFF -> "staffId"
            FavType.STUDIO -> "studioId"
        }
        val query = """
            mutation {
                ToggleFavourite($filter: $id) {
                    anime {
                        pageInfo {
                            total
                        }
                    }
                }
            }
        """.trimIndent()
        val result = executeQuery<JsonObject>(query)
        return result?.get("errors") == null && result != null
    }

    enum class FavType {
        ANIME, MANGA, CHARACTER, STAFF, STUDIO
    }

    suspend fun deleteCustomList(name: String, type: String): Boolean {
        val query = """
            mutation (${"$"}name: String, ${"$"}type: MediaType) {
                DeleteCustomList(customList: ${"$"}name, type: ${"$"}type) {
                    deleted
                }
            }
        """.trimIndent()
        val variables = """
            {
                "name": "$name",
                "type": "$type"
            }
        """.trimIndent()
        val result = executeQuery<JsonObject>(query, variables)
        return result?.get("errors") == null
    }

    suspend fun updateCustomLists(
        animeCustomLists: List<String>?,
        mangaCustomLists: List<String>?
    ): Boolean {
        val query = """
            mutation (${"$"}animeListOptions: MediaListOptionsInput, ${"$"}mangaListOptions: MediaListOptionsInput) {
                UpdateUser(animeListOptions: ${"$"}animeListOptions, mangaListOptions: ${"$"}mangaListOptions) {
                    mediaListOptions {
                        animeList {
                            customLists
                        }
                        mangaList {
                            customLists
                        }
                    }
                }
            }
        """.trimIndent()
        val variables = """
            {
                ${animeCustomLists?.let { """"animeListOptions": {"customLists": ${Gson().toJson(it)}}"""" } ?: ""}
                ${if (animeCustomLists != null && mangaCustomLists != null) "," else ""}
                ${mangaCustomLists?.let { """"mangaListOptions": {"customLists": ${Gson().toJson(it)}}"""" } ?: ""}
            }
        """.trimIndent().replace("\n", "").replace("""    """, "").replace(",}", "}")

        val result = executeQuery<JsonObject>(query, variables)
        return result?.get("errors") == null
    }

    /**
     * Lands a first-time entry on progress 1, ahead of the write that gives it its real progress.
     *
     * AniList merges consecutive progress activities on the same media inside the user's merge
     * window, so writing 1 first leaves the feed reading "read chapters 1 - 57" instead of a
     * first-ever entry that opens at 57. The status goes with it unchanged, which is what makes
     * this work for an entry marked completed outright as well as one being started: both writes
     * carry the same status, so only the progress activity is affected.
     *
     * Does nothing when the user has merging switched off, when the entry is already on the list
     * (it has a history for the real write to merge into), or when there is no jump to hide.
     */
    suspend fun primeActivity(
        mediaID: Int,
        isNewEntry: Boolean,
        progress: Int?,
        status: String? = null,
        startedAt: FuzzyDate? = null,
    ) {
        if (!isNewEntry || (progress ?: 0) <= 1) return
        if (Anilist.activityMergeTime == 0) return
        editList(mediaID, 1, status = status, startedAt = startedAt)
    }

    suspend fun editList(
        mediaID: Int,
        progress: Int? = null,
        progressVolumes: Int? = null,
        score: Int? = null,
        repeat: Int? = null,
        notes: String? = null,
        status: String? = null,
        private: Boolean? = null,
        startedAt: FuzzyDate? = null,
        completedAt: FuzzyDate? = null,
        customList: List<String>? = null
    ): Boolean {
        val query = """
            mutation (
                ${"$"}mediaID: Int,
                ${"$"}progress: Int,
                ${"$"}progressVolumes: Int,
                ${"$"}private: Boolean,
                ${"$"}repeat: Int,
                ${"$"}notes: String,
                ${"$"}customLists: [String],
                ${"$"}scoreRaw: Int,
                ${"$"}status: MediaListStatus,
                ${"$"}start: FuzzyDateInput${if (startedAt != null) "=" + startedAt.toVariableString() else ""},
                ${"$"}completed: FuzzyDateInput${if (completedAt != null) "=" + completedAt.toVariableString() else ""}
            ) {
                SaveMediaListEntry(
                    mediaId: ${"$"}mediaID,
                    progress: ${"$"}progress,
                    progressVolumes: ${"$"}progressVolumes,
                    repeat: ${"$"}repeat,
                    notes: ${"$"}notes,
                    private: ${"$"}private,
                    scoreRaw: ${"$"}scoreRaw,
                    status: ${"$"}status,
                    startedAt: ${"$"}start,
                    completedAt: ${"$"}completed,
                    customLists: ${"$"}customLists
                ) {
                    score(format: POINT_10_DECIMAL)
                    startedAt {
                        year
                        month
                        day
                    }
                    completedAt {
                        year
                        month
                        day
                    }
                }
            }
        """.trimIndent()

        val variablesMap = mutableMapOf<String, Any?>()
        variablesMap["mediaID"] = mediaID
        if (private != null) variablesMap["private"] = private
        if (progress != null) variablesMap["progress"] = progress
        if (progressVolumes != null) variablesMap["progressVolumes"] = progressVolumes
        if (score != null) variablesMap["scoreRaw"] = score
        if (repeat != null) variablesMap["repeat"] = repeat
        if (notes != null) variablesMap["notes"] = notes.replace("\n", "\\n")
        if (status != null) variablesMap["status"] = status
        if (customList != null) variablesMap["customLists"] = customList

        val variables = Gson().toJson(variablesMap)
        val result = executeQuery<JsonObject>(query, variables, show = true)
        val errors = result?.get("errors")
        return errors == null
    }

    suspend fun deleteList(listId: Int) {
        val query = """
            mutation(${"$"}id: Int) {
                DeleteMediaListEntry(id: ${"$"}id) {
                    deleted
                }
            }
        """.trimIndent()
        val variables = """{"id":"$listId"}"""
        executeQuery<JsonObject>(query, variables)
    }

    suspend fun rateReview(reviewId: Int, rating: String): Query.RateReviewResponse? {
        val query = """
            mutation {
                RateReview(reviewId: $reviewId, rating: $rating) {
                    id
                    mediaId
                    mediaType
                    summary
                    body(asHtml: true, htmlVersion: 2)
                    rating
                    ratingAmount
                    userRating
                    score
                    private
                    siteUrl
                    createdAt
                    updatedAt
                    user {
                        id
                        name
                        bannerImage
                        avatar {
                            medium
                            large
                        }
                    }
                }
            }
        """.trimIndent()
        return executeQuery<Query.RateReviewResponse>(query)
    }

    suspend fun toggleFollow(id: Int): Query.ToggleFollow? {
        return executeQuery<Query.ToggleFollow>(
            """
            mutation {
                ToggleFollow(userId: $id) {
                    id
                    isFollowing
                    isFollower
                    isFollowRequested
                }
            }
        """.trimIndent()
        )
    }

    /** Accepts [userId]'s request to follow the authenticated user. */
    suspend fun approveFollowRequest(userId: Int): FollowData? =
        followRequestAction("ApproveFollowRequest", userId)

    /** Turns down [userId]'s request; AniList tells them nothing. */
    suspend fun declineFollowRequest(userId: Int): FollowData? =
        followRequestAction("DeclineFollowRequest", userId)

    /** Withdraws the authenticated user's own pending request to follow [userId]. */
    suspend fun cancelFollowRequest(userId: Int): FollowData? =
        followRequestAction("CancelFollowRequest", userId)

    private suspend fun followRequestAction(mutation: String, userId: Int): FollowData? =
        executeQuery<Query.FollowRequestAction>(
            "mutation{result:$mutation(userId:$userId){id isFollowing isFollower isFollowRequested}}"
        )?.data?.result

    suspend fun toggleLike(id: Int, type: String): ToggleLike? {
        return executeQuery<ToggleLike>(
            """
            mutation Like {
                ToggleLikeV2(id: $id, type: $type) {
                    __typename
                }
            }
        """.trimIndent()
        )
    }

    suspend fun postActivity(text: String, edit: Int? = null): String {
        val encodedText = text.stringSanitizer()
        val query = """
            mutation {
                SaveTextActivity(${if (edit != null) "id: $edit," else ""} text: $encodedText) {
                    siteUrl
                }
            }
        """.trimIndent()
        val result = executeQuery<JsonObject>(query)
        val errors = result?.get("errors")
        return errors?.toString() ?: (currContext()?.getString(ani.dantotsu.R.string.success)
            ?: "Success")
    }

    suspend fun postMessage(
        userId: Int,
        text: String,
        edit: Int? = null,
        isPrivate: Boolean = false
    ): String {
        val encodedText = text.replace("", "").stringSanitizer()
        val query = """
            mutation {
                SaveMessageActivity(
                    ${if (edit != null) "id: $edit," else ""}
                    recipientId: $userId,
                    message: $encodedText,
                    private: $isPrivate
                ) {
                    id
                }
            }
        """.trimIndent()
        val result = executeQuery<JsonObject>(query)
        val errors = result?.get("errors")
        return errors?.toString() ?: (currContext()?.getString(ani.dantotsu.R.string.success)
            ?: "Success")
    }

    suspend fun postReply(activityId: Int, text: String, edit: Int? = null): String {
        val encodedText = text.stringSanitizer()
        val query = """
            mutation {
                SaveActivityReply(
                    ${if (edit != null) "id: $edit," else ""}
                    activityId: $activityId,
                    text: $encodedText
                ) {
                    id
                }
            }
        """.trimIndent()
        val result = executeQuery<JsonObject>(query)
        val errors = result?.get("errors")
        return errors?.toString() ?: (currContext()?.getString(ani.dantotsu.R.string.success)
            ?: "Success")
    }

    suspend fun postReview(summary: String, body: String, mediaId: Int, score: Int, isPrivate: Boolean = false): String {
        val encodedSummary = summary.stringSanitizer()
        val encodedBody = body.stringSanitizer()
        val query = """
            mutation {
                SaveReview(
                    mediaId: $mediaId,
                    summary: $encodedSummary,
                    body: $encodedBody,
                    score: $score,
                    private: $isPrivate
                ) {
                    siteUrl
                }
            }
        """.trimIndent()
        val result = executeQuery<JsonObject>(query)
        val errors = result?.get("errors")
        return errors?.toString() ?: (currContext()?.getString(ani.dantotsu.R.string.success)
            ?: "Success")
    }

    suspend fun deleteActivityReply(activityId: Int): Boolean {
        val query = """
            mutation {
                DeleteActivityReply(id: $activityId) {
                    deleted
                }
            }
        """.trimIndent()
        val result = executeQuery<JsonObject>(query)
        val errors = result?.get("errors")
        return errors == null
    }

    suspend fun deleteActivity(activityId: Int): Boolean {
        val query = """
            mutation {
                DeleteActivity(id: $activityId) {
                    deleted
                }
            }
        """.trimIndent()
        val result = executeQuery<JsonObject>(query)
        val errors = result?.get("errors")
        return errors == null
    }

    private fun String.stringSanitizer(): String {
        val sb = StringBuilder()
        var i = 0
        while (i < this.length) {
            val codePoint = this.codePointAt(i)
            if (codePoint > 0xFFFF) {
                sb.append("&#").append(codePoint).append(";")
                i += 2
            } else {
                sb.append(this[i])
                i++
            }
        }
        return Gson().toJson(sb.toString())
    }
}
