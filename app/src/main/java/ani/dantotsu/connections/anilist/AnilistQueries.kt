package ani.dantotsu.connections.anilist

import android.util.Base64
import ani.dantotsu.R
import ani.dantotsu.checkGenreTime
import ani.dantotsu.checkId
import ani.dantotsu.connections.anilist.Anilist.authorRoles
import ani.dantotsu.connections.anilist.Anilist.executeQuery
import ani.dantotsu.connections.anilist.api.ExternalLinkType
import ani.dantotsu.connections.anilist.api.FeedResponse
import ani.dantotsu.connections.anilist.api.FuzzyDate
import ani.dantotsu.connections.anilist.api.MediaEdge
import ani.dantotsu.connections.anilist.api.MediaExternalLink
import ani.dantotsu.connections.anilist.api.MediaRelation
import ani.dantotsu.connections.anilist.api.MediaType
import ani.dantotsu.connections.anilist.api.MediaList
import ani.dantotsu.connections.anilist.api.NotificationResponse
import ani.dantotsu.connections.anilist.api.NotificationType
import ani.dantotsu.connections.anilist.api.Page
import ani.dantotsu.connections.anilist.api.Query
import ani.dantotsu.connections.anilist.api.ReplyResponse
import ani.dantotsu.currContext
import ani.dantotsu.isOnline
import ani.dantotsu.logError
import ani.dantotsu.media.Author
import ani.dantotsu.media.Character
import ani.dantotsu.media.Media
import ani.dantotsu.media.Studio
import ani.dantotsu.others.MalScraper
import ani.dantotsu.profile.User
import ani.dantotsu.notifications.NotificationReadState
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.settings.saving.containsMediaId
import ani.dantotsu.snackString
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.ObjectInputStream
import java.io.ObjectOutputStream
import java.io.Serializable
import java.util.Calendar
import kotlin.system.measureTimeMillis
import ani.dantotsu.Mapper
import ani.dantotsu.util.Logger

/** Pages of 50 titles per request in [AnilistQueries.getRelatedNotOnList]; see there. */
private const val PAGES_PER_REQUEST = 4

/** Pages of 50 [AnilistQueries.followingIds] reads at most: 2,500 accounts. */
private const val MAX_FOLLOWING_PAGES = 50

class AnilistQueries {

    /**
     * Just the AniList tag list for one media — used to enrich tracker pages (Simkl, …) that map to
     * an AniList id but have no rich tag data of their own.
     */
    suspend fun getMediaTags(anilistId: Int): List<ani.dantotsu.connections.anilist.api.MediaTag>? {
        val response = executeQuery<Query.Media>(
            """{Media(id:$anilistId){tags{id name description category rank isMediaSpoiler isGeneralSpoiler}}}""",
            force = true,
        )
        return response?.data?.media?.tags
    }

    /**
     * Batch fetch AniList media by a list of AniList IDs (for recommendations, etc.)
     */
    /**
     * Batch fetch AniList media by a list of AniList or MAL IDs (for recommendations, etc.)
     * @param ids List of IDs
     * @param mal If true, treat IDs as MAL IDs, otherwise AniList IDs
     * @param extraFields GraphQL fields to fetch beyond [standardMediaInformation] (e.g. synonyms)
     */
    suspend fun getMediaBatch(
        ids: List<Int>,
        mal: Boolean = false,
        mediaType: String? = null,
        extraFields: String = "",
    ): List<Media> {
        if (ids.isEmpty()) return emptyList()
        val idsString = ids.joinToString(",")
        val idField = if (mal) "idMal" else "id"
        val fieldClause = "${idField}_in: [$idsString]"
        val typeClause = if (mediaType != null) "type: $mediaType, " else ""

        // Do not force a media type filter here (MANGA/ANIME) — stacks can contain anime or manga.
        val query = """
            {
                Page(perPage: ${ids.size}) {
                    media(${typeClause}${fieldClause}) {
                        ${standardMediaInformation()}
                        $extraFields
                    }
                }
            }
        """.trimIndent()

        val response = executeQuery<Query.Page>(query, force = true)?.data?.page
        val fetched = response?.media?.map { Media(it) } ?: emptyList()


        // Preserve ordering according to requested ids: map by id or idMal and then iterate input ids
        return if (mal) {
            val byMal = fetched.filter { it.idMAL != null }.associateBy { it.idMAL!! }
            val ordered = ids.mapNotNull { byMal[it] }
            ordered
        } else {
            val byId = fetched.associateBy { it.id }
            val ordered = ids.mapNotNull { byId[it] }
            ordered
        }
    }

    /**
     * A title AniList relates to one of the user's: [related] is what it relates to [source] as —
     * its sequel, its anime adaptation.
     */
    data class RelatedTitle(val source: Media, val related: Media)

    /**
     * The titles related to [sourceIds] by [relation] — of [type] only, when given — that aren't on
     * the user's list, each with the source it was found from. AniList's own `mediaListEntry` on
     * each related title says whether it's listed, so the other list needn't be fetched; anything
     * in [excludedIds] is left out too. A title reached from two sources is listed once, from the
     * first.
     *
     * The ids go [PAGES_PER_REQUEST] pages of 50 to a request: one page per alias, each with every
     * title's relations, makes a request heavy, and a whole library in one blew past AniList's
     * limits. Null when any request fails, so a partial answer is never shown as the whole one.
     */
    suspend fun getRelatedNotOnList(
        sourceIds: List<Int>,
        relation: MediaRelation,
        type: MediaType? = null,
        excludedIds: Set<Int> = emptySet(),
    ): List<RelatedTitle>? {
        val uniqueIds = sourceIds.distinct()
        if (uniqueIds.isEmpty()) return emptyList()
        val sources = HashMap<Int, ani.dantotsu.connections.anilist.api.Media>()
        for (pages in uniqueIds.chunked(50).chunked(PAGES_PER_REQUEST)) {
            val queryBody = pages.mapIndexed { index, chunk ->
                """
                    page${index}: Page(perPage: ${chunk.size}) {
                        media(id_in: [${chunk.joinToString(",")}]) {
                            ${standardMediaInformation()}
                            relations {
                                edges {
                                    relationType(version: 2)
                                    node {
                                        ${standardMediaInformation()}
                                    }
                                }
                            }
                        }
                    }
                """.trimIndent()
            }.joinToString("\n")
            val response = executeQuery<Query.BatchedPageResponse>("{\n$queryBody\n}", force = true)
                ?.data ?: return null
            response.values.forEach { page -> page.media.orEmpty().forEach { sources[it.id] = it } }
        }

        val added = HashSet<Int>()
        return uniqueIds.mapNotNull { sources[it] }.flatMap { source ->
            source.relations?.edges.orEmpty().mapNotNull { edge ->
                val node = edge.node ?: return@mapNotNull null
                if (edge.relationType != relation) return@mapNotNull null
                if (type != null && node.type != type) return@mapNotNull null
                if (node.mediaListEntry != null || node.id in excludedIds) return@mapNotNull null
                if (!added.add(node.id)) return@mapNotNull null
                RelatedTitle(Media(source), Media(node))
            }
        }
    }

    suspend fun getUserData(): Boolean {
        val response: Query.Viewer?
        measureTimeMillis {
            response = executeQuery(
                """{Viewer{name options{timezone titleLanguage staffNameLanguage activityMergeTime airingNotifications displayAdultContent restrictMessagesToFollowing notificationOptions{type enabled}} avatar{medium} bannerImage id mediaListOptions{scoreFormat rowOrder animeList{customLists} mangaList{customLists}} statistics{anime{count meanScore minutesWatched episodesWatched} manga{count meanScore chaptersRead volumesRead}} unreadNotificationCount}}"""
            )
        }.also { println("time : $it") }
        val user = response?.data?.user ?: return false

        PrefManager.setVal(PrefName.AnilistUserName, user.name)
        Anilist.userid = user.id
        PrefManager.setVal(PrefName.AnilistUserId, user.id.toString())
        Anilist.username = user.name
        Anilist.bg = user.bannerImage
        Anilist.avatar = user.avatar?.medium
        PrefManager.setVal(PrefName.AnilistAvatar, user.avatar?.medium ?: "")
        Anilist.episodesWatched = user.statistics?.anime?.episodesWatched
        Anilist.chapterRead = user.statistics?.manga?.chaptersRead
        Anilist.animeCount = user.statistics?.anime?.count
        Anilist.minutesWatched = user.statistics?.anime?.minutesWatched
        Anilist.mangaCount = user.statistics?.manga?.count
        Anilist.volumesRead = user.statistics?.manga?.volumesRead
        Anilist.animeMeanScore = user.statistics?.anime?.meanScore
        Anilist.mangaMeanScore = user.statistics?.manga?.meanScore
        Anilist.adult = user.options?.displayAdultContent ?: false
        // The count alone can't say *which* notifications are new; one page fetch files them
        // as unread (see NotificationReadState). Skipped when AniList has nothing new.
        if ((user.unreadNotificationCount ?: 0) > 0 && ani.dantotsu.App.context?.let { ani.dantotsu.tv.TvMode.isOn(it) } != true) {
            getNotifications(user.id, resetNotification = false)
        }
        Anilist.initialized = true

        user.options?.let {
            Anilist.titleLanguage = it.titleLanguage.toString()
            Anilist.staffNameLanguage = it.staffNameLanguage.toString()
            Anilist.airingNotifications = it.airingNotifications ?: false
            Anilist.restrictMessagesToFollowing = it.restrictMessagesToFollowing ?: false
            Anilist.timezone = it.timezone
            Anilist.activityMergeTime = it.activityMergeTime
            it.notificationOptions?.let { options ->
                Anilist.notificationOptions = options.associate { o -> o.type to o.enabled }
            }
        }
        user.mediaListOptions?.let {
            Anilist.scoreFormat = it.scoreFormat.toString()
            Anilist.rowOrder = it.rowOrder

            it.animeList?.let { animeList ->
                Anilist.animeCustomLists = animeList.customLists
            }

            it.mangaList?.let { mangaList ->
                Anilist.mangaCustomLists = mangaList.customLists
            }
        }
        return true
    }

    suspend fun getMedia(id: Int, mal: Boolean = false, type: String? = null): Media? {
	    val typeArg = if (type != null) "type: $type," else ""
        val response = executeQuery<Query.Media>(
            """{Media($typeArg${if (!mal) "id:" else "idMal:"}$id){id idMal status chapters volumes episodes nextAiringEpisode{episode}type meanScore isAdult isFavourite format bannerImage coverImage{large}title{english romaji userPreferred}mediaListEntry{progress progressVolumes private score(format:POINT_100)status}}}""",
            force = true
        )
        val fetchedMedia = response?.data?.media ?: return null
        return Media(fetchedMedia)
    }

    /**
     * The account's notification settings, fetched fresh (the viewer query is cached, so it can be
     * behind an edit made on the site). Also refreshes [Anilist.notificationOptions].
     */
    suspend fun getNotificationOptions(): Map<String, Boolean>? {
        val response = executeQuery<Query.NotificationOptions>(
            """{Viewer{options{notificationOptions{type enabled}}}}""",
            cache = 0
        )
        val options = response?.data?.viewer?.options?.notificationOptions ?: return null
        return options.associate { it.type to it.enabled }.also { Anilist.notificationOptions = it }
    }

    suspend fun mediaDetails(media: Media): Media {
        media.cameFromContinue = false
        coroutineScope {
            val anilist = async {
                var response =
                    executeQuery<Query.Media>(fullMediaInformation(media.id), force = true)
                if (response != null) {
                    fun parse() {
                        val fetchedMedia = response?.data?.media ?: return
                        val user = response?.data?.page
                        media.source = fetchedMedia.source?.toString()
                        media.countryOfOrigin = fetchedMedia.countryOfOrigin
                        media.format = fetchedMedia.format?.toString()
                        media.favourites = fetchedMedia.favourites
                        media.popularity = fetchedMedia.popularity
                        media.startDate = fetchedMedia.startDate
                        media.endDate = fetchedMedia.endDate
                        media.streamingEpisodes = fetchedMedia.streamingEpisodes
                        // Backfill the volume count here too: the Media handed to this screen was
                        // built by whichever list/search query the user arrived from, and not all
                        // of those ask for `volumes`.
                        media.manga?.totalVolumes = fetchedMedia.volumes
                        if (fetchedMedia.genres != null) {
                            media.genres = arrayListOf()
                            fetchedMedia.genres?.forEach { i ->
                                media.genres.add(i)
                            }
                        }

                        media.trailer = fetchedMedia.trailer?.let { i ->
	                        if (i.site != null && i.site.toString() == "youtube")
	                            i.id.toString().trim('"')
	                        else null
	                    }

                        fetchedMedia.synonyms?.apply {
                            media.synonyms = arrayListOf()
                            this.forEach { i ->
                                media.synonyms.add(
                                    i
                                )
                            }
                        }

                        fetchedMedia.tags?.apply {
                            // Spoiler tags stay out of the flat list - that one feeds filters and
                            // anything else that only wants tag names. The media page renders
                            // [Media.tagsInfo] instead, where a spoiler is masked, not dropped.
                            media.tags = arrayListOf()
                            this.forEach { i ->
                                if (i.isMediaSpoiler != true && i.isGeneralSpoiler != true)
                                    media.tags.add("${i.name} : ${i.rank.toString()}%")
                            }
                            media.tagsInfo = ArrayList(this)
                        }

                        media.description = fetchedMedia.description.toString()

                        if (fetchedMedia.characters != null) {
                            media.characters = arrayListOf()
                            fetchedMedia.characters?.edges?.forEach { i ->
                                i.node?.apply {
                                    media.characters?.add(
                                        Character(
                                            id = id,
                                            name = i.node?.name?.userPreferred,
                                            image = i.node?.image?.medium,
                                            banner = media.banner ?: media.cover,
                                            isFav = i.node?.isFavourite ?: false,
                                            role = when (i.role.toString()) {
                                                "MAIN" -> currContext()?.getString(R.string.main_role)
                                                    ?: "MAIN"

                                                "SUPPORTING" -> currContext()?.getString(R.string.supporting_role)
                                                    ?: "SUPPORTING"

                                                else -> i.role.toString()
                                            },
                                            voiceActor = i.voiceActors?.map {
                                                Author(
                                                    id = it.id,
                                                    name = it.name?.userPreferred,
                                                    image = it.image?.large,
                                                    role = it.languageV2
                                                )
                                            } as ArrayList<Author>
                                        )
                                    )
                                }
                            }
                        }
                        if (fetchedMedia.staff != null) {
                            media.staff = arrayListOf()
                            fetchedMedia.staff?.edges?.forEach { i ->
                                i.node?.apply {
                                    media.staff?.add(
                                        Author(
                                            id = id,
                                            name = i.node?.name?.userPreferred,
                                            image = i.node?.image?.large,
                                            role = when (i.role.toString()) {
                                                "MAIN" -> currContext()?.getString(R.string.main_role)
                                                    ?: "MAIN"

                                                "SUPPORTING" -> currContext()?.getString(R.string.supporting_role)
                                                    ?: "SUPPORTING"

                                                else -> i.role.toString()
                                            }
                                        )
                                    )
                                }
                            }
                        }
                        if (fetchedMedia.relations != null) {
                            media.relations = arrayListOf()
                            fetchedMedia.relations?.edges?.forEach { mediaEdge ->
                                val m = Media(mediaEdge)
                                media.relations?.add(m)
                                if (m.relation == "SEQUEL") {
                                    media.sequel =
                                        if ((media.sequel?.popularity ?: 0) < (m.popularity
                                                ?: 0)
                                        ) m else media.sequel

                                } else if (m.relation == "PREQUEL") {
                                    media.prequel =
                                        if ((media.prequel?.popularity ?: 0) < (m.popularity
                                                ?: 0)
                                        ) m else media.prequel
                                }
                            }
                            media.relations?.sortByDescending { it.popularity }
                            media.relations?.sortByDescending { it.startDate?.year }
                            media.relations?.sortBy { it.relation }
                        }
                        if (fetchedMedia.recommendations != null) {
                            media.recommendations = arrayListOf()
                            fetchedMedia.recommendations?.nodes?.forEach { i ->
                                i.mediaRecommendation?.apply {
                                    media.recommendations?.add(
                                        Media(this)
                                    )
                                }
                            }
                        }
                        if (fetchedMedia.reviews?.nodes != null) {
                            media.review = fetchedMedia.reviews!!.nodes as ArrayList<Query.Review>
                        }
                        if (user?.mediaList?.isNotEmpty() == true) {
                            media.users = user.mediaList?.mapNotNull {
                                it.user?.let { user ->
                                    if (user.id != Anilist.userid) {
                                        User(
                                            user.id,
                                            user.name ?: "Unknown",
                                            user.avatar?.large,
                                            "",
                                            it.status?.toString(),
                                            it.score,
                                            it.progress,
                                            fetchedMedia.episodes ?: fetchedMedia.chapters,
                                        )
                                    } else null
                                }
                            }?.toCollection(arrayListOf()) ?: arrayListOf()
                        }
                        if (fetchedMedia.mediaListEntry != null) {
                            fetchedMedia.mediaListEntry?.apply {
                                media.userProgress = progress
                                media.userVolume = progressVolumes
                                media.isListPrivate = private ?: false
                                media.notes = notes
                                media.userListId = id
                                media.userScore = score?.toInt() ?: 0
                                media.userStatus = status?.toString()
                                media.inCustomListsOf = customLists?.toMutableMap()
                                media.userRepeat = repeat ?: 0
                                media.userUpdatedAt = updatedAt?.toString()?.toLong()?.times(1000)
                                media.userCompletedAt = completedAt ?: FuzzyDate()
                                media.userStartedAt = startedAt ?: FuzzyDate()
                            }
                        } else {
                            media.isListPrivate = false
                            media.userStatus = null
                            media.userListId = null
                            media.userProgress = null
                            media.userVolume = null
                            media.userScore = 0
                            media.userRepeat = 0
                            media.userUpdatedAt = null
                            media.userCompletedAt = FuzzyDate()
                            media.userStartedAt = FuzzyDate()
                        }

                        if (media.anime != null) {
                            media.anime.episodeDuration = fetchedMedia.duration
                            media.anime.season = fetchedMedia.season?.toString()
                            media.anime.seasonYear = fetchedMedia.seasonYear

                            fetchedMedia.studios?.nodes?.apply {
                                if (isNotEmpty()) {
                                    val firstStudio = get(0)
                                    media.anime.mainStudio = Studio(
                                        firstStudio.id.toString(),
                                        firstStudio.name ?: "N/A",
                                        firstStudio.isFavourite ?: false,
                                        firstStudio.favourites ?: 0,
                                        null
                                    )
                                }
                            }

                            fetchedMedia.staff?.edges?.find { authorRoles.contains(it.role?.trim()) }?.node?.let {
                                media.anime.author = Author(
                                    it.id,
                                    it.name?.userPreferred ?: "N/A",
                                    it.image?.medium,
                                    "AUTHOR"
                                )
                            }

                            media.anime.nextAiringEpisodeTime =
                                fetchedMedia.nextAiringEpisode?.airingAt?.toLong()

                            fetchedMedia.externalLinks?.forEach { i ->
                                when (i.site.lowercase()) {
                                    "youtube" -> media.anime.youtube = i.url
                                    "crunchyroll" -> media.crunchySlug =
                                        i.url?.split("/")?.getOrNull(3)

                                    "vrv" -> media.vrvId = i.url?.split("/")?.getOrNull(4)
                                }
                            }
                        } else if (media.manga != null) {
                            fetchedMedia.staff?.edges?.find { authorRoles.contains(it.role?.trim()) }?.node?.let {
                                media.manga.author = Author(
                                    it.id,
                                    it.name?.userPreferred ?: "N/A",
                                    it.image?.medium,
                                    "AUTHOR"
                                )
                            }
                        }

                        val streamingLinks = arrayListOf<ArrayList<String?>>()
                        val otherLinks = arrayListOf<ArrayList<String?>>()
                        // put all external links in the media object (include all languages for Comick validation)
                        // Structure: [site, url, language, type] (type, as ExternalLinkType names it, for
                        // TV mode's streaming sites; entries saved before it have only the first three)
                        fetchedMedia.externalLinks?.forEach { i ->
                            if (i.isDisabled == false) {
                                when (i.type) {
                                    ExternalLinkType.STREAMING -> streamingLinks.add(arrayListOf(i.site, i.url, i.language, i.type?.name))
                                    else -> otherLinks.add(arrayListOf(i.site, i.url, i.language, i.type?.name))
                                }
                            }
                        }

                        // Sort links: English/null language first, then others alphabetically by language
                        fun sortLinks(links: ArrayList<ArrayList<String?>>) {
                            links.sortWith(compareBy(
                                { link ->
                                    val lang = link.getOrNull(2)
                                    when {
                                        lang == null || lang.isBlank() -> 0
                                        lang.equals("English", ignoreCase = true) -> 0
                                        else -> 1
                                    }
                                },
                                { link -> link.getOrNull(2) ?: "" }
                            ))
                        }
                        sortLinks(streamingLinks)
                        sortLinks(otherLinks)

                        media.externalLinks = (streamingLinks + otherLinks) as ArrayList<ArrayList<String?>>

                        media.shareLink = fetchedMedia.siteUrl
                    }

                    if (response.data?.media != null) parse()
                    else {
                        snackString(currContext()?.getString(R.string.adult_stuff))
                        response = executeQuery(
                            fullMediaInformation(media.id),
                            force = true,
                            useToken = false
                        )
                        if (response?.data?.media != null) parse()
                        else snackString(currContext()?.getString(R.string.what_did_you_open))
                    }
                } else {
                    if (currContext()?.let { isOnline(it) } == true) {
                        snackString(currContext()?.getString(R.string.error_getting_data))
                    } else {
                    }
                }
            }
            val mal = async {
                if (media.idMAL != null) {
                    MalScraper.loadMedia(media)
                }
            }
            // Theme songs are not fetched here: see MediaDetailsViewModel.loadThemes. Waiting on
            // them held the whole details screen for as long as AnimeThemes took to answer.
            awaitAll(anilist, mal)
        }
        return media
    }

    suspend fun userMediaDetails(media: Media): Media {
        val query =
            """{Media(id:${media.id}){id mediaListEntry{id status progress progressVolumes private repeat customLists updatedAt startedAt{year month day}completedAt{year month day}}isFavourite idMal}}"""
        coroutineScope {
            val anilist = async {
                var response = executeQuery<Query.Media>(query, force = true, show = true)
                if (response != null) {
                    fun parse() {
                        val fetchedMedia = response?.data?.media ?: return
                        // The query asks for it, so keep it: a media that reached this screen from a
                        // list/search query that didn't fetch `idMal` otherwise stays without one,
                        // and everything keyed on it — MAL list sync included — silently no-ops.
                        fetchedMedia.idMal?.let { media.idMAL = it }

                        if (fetchedMedia.mediaListEntry != null) {
                            fetchedMedia.mediaListEntry?.apply {
                                media.userProgress = progress
                                media.userVolume = progressVolumes
                                media.isListPrivate = private ?: false
                                media.userListId = id
                                media.userStatus = status?.toString()
                                media.inCustomListsOf = customLists?.toMutableMap()
                                media.userRepeat = repeat ?: 0
                                media.userUpdatedAt = updatedAt?.toString()?.toLong()?.times(1000)
                                media.userCompletedAt = completedAt ?: FuzzyDate()
                                media.userStartedAt = startedAt ?: FuzzyDate()
                            }
                        } else {
                            media.isListPrivate = false
                            media.userStatus = null
                            media.userListId = null
                            media.userProgress = null
                            media.userVolume = null
                            media.userRepeat = 0
                            media.userUpdatedAt = null
                            media.userCompletedAt = FuzzyDate()
                            media.userStartedAt = FuzzyDate()
                        }
                    }

                    if (response.data?.media != null) parse()
                    else {
                        response = executeQuery(query, force = true, useToken = false)
                        if (response?.data?.media != null) parse()
                    }
                }
            }
            awaitAll(anilist)
        }
        return media
    }

    internal suspend fun favMedia(anime: Boolean, id: Int? = Anilist.userid): ArrayList<Media> {
        val firstResponse = executeQuery<Query.User>("""{${favMediaQuery(anime, 1, id)}}""")
        val firstFavs = firstResponse?.data?.user?.favourites
        val firstList = if (anime) firstFavs?.anime else firstFavs?.manga

        val results = arrayListOf<Media>()
        firstList?.edges?.mapNotNull { it.node?.let { node -> Media(node).apply { isFav = true } } }
            ?.let { results.addAll(it) }

        val lastPage = firstList?.pageInfo?.lastPage ?: 1
        if (lastPage > 1) {
            coroutineScope {
                (2..lastPage).map { page ->
                    async {
                        val r = executeQuery<Query.User>("""{${favMediaQuery(anime, page, id)}}""")
                        val favs = r?.data?.user?.favourites
                        (if (anime) favs?.anime else favs?.manga)
                            ?.edges?.mapNotNull { it.node?.let { node -> Media(node).apply { isFav = true } } }
                            ?: emptyList()
                    }
                }.awaitAll().forEach { results.addAll(it) }
            }
        }
        return results
    }

    suspend fun getUserStatus(): ArrayList<User>? {
        val toShow: List<Boolean> =
            PrefManager.getVal(PrefName.HomeLayout)
        if (toShow.getOrNull(8) != true) return null
        val query = """{Page1:${status(1)}Page2:${status(2)}}"""
        // Fresh for the same reason as [initHomePage]: a progress update posts an activity, and the
        // reload it triggers should show it.
        val response = executeQuery<Query.HomePageMedia>(query, cache = 0)
        val list = mutableListOf<User>()
        val threeDaysAgo = Calendar.getInstance().apply {
            add(Calendar.DAY_OF_MONTH, -3)
        }.timeInMillis
        if (response?.data?.page1 != null && response.data.page2 != null) {
            val activities = listOf(
                response.data.page1.activities,
                response.data.page2.activities
            ).asSequence().flatten()
                .filter { it.typename != "MessageActivity" }
                .filter { if (Anilist.adult) true else it.media?.isAdult != true }
                .filter { it.createdAt * 1000L > threeDaysAgo }.toList()
                .sortedByDescending { it.createdAt }
            val anilistActivities = mutableListOf<User>()
            val groupedActivities = activities.groupBy { it.userId }

            groupedActivities.forEach { (_, userActivities) ->
                val user = userActivities.firstOrNull()?.user
                if (user != null) {
                    val userToAdd = User(
                        user.id,
                        user.name ?: "",
                        user.avatar?.medium,
                        user.bannerImage,
                        activity = userActivities.sortedBy { it.createdAt }.toList()
                    )
                    if (user.id == Anilist.userid) {
                        anilistActivities.add(0, userToAdd)

                    } else {
                        list.add(userToAdd)
                    }
                }
            }

            if (anilistActivities.isEmpty() && Anilist.token != null) {
                anilistActivities.add(
                    0,
                    User(
                        Anilist.userid!!,
                        Anilist.username ?: "",
                        Anilist.avatar,
                        Anilist.bg,
                        activity = listOf()
                    )
                )
            }
            list.addAll(0, anilistActivities)
            return list.toCollection(ArrayList())
        } else return null
    }

    private fun favMediaQuery(anime: Boolean, page: Int, id: Int? = Anilist.userid): String {
        return """User(id:${id}){id favourites{${if (anime) "anime" else "manga"}(page:$page){$standardPageInformation edges{favouriteOrder node{id idMal isAdult mediaListEntry{ progress private score(format:POINT_100) status } chapters isFavourite format episodes nextAiringEpisode{episode}meanScore isFavourite format startDate{year month day} title{english romaji userPreferred} description type status(version:2)bannerImage coverImage{large}}}}}}"""
    }

    private fun recommendationQuery(): String {
        return """ Page(page: 1, perPage:30) { $standardPageInformation recommendations(sort: RATING_DESC, onList: true) { rating userRating mediaRecommendation { id idMal isAdult mediaListEntry { progress private score(format:POINT_100) status } chapters isFavourite format episodes nextAiringEpisode {episode} popularity meanScore isFavourite format title {english romaji userPreferred } description type status(version: 2) bannerImage coverImage { large } } } } """
    }

    /**
     * The user's CURRENT, REPEATING and PLANNING lists of one [type], in a single root field.
     *
     * Since AniList's 2026-11-23 change every root field of a request is charged against the
     * per-minute limit on its own, and that limit is 30 while AniList runs degraded. The home
     * request used to ask for CURRENT, REPEATING and PLANNING as three aliased collections per
     * type — six of its nine units — and it reloads after every progress edit. `status_in` returns
     * the same lists, grouped by status, for one unit per type; [homeEntries] splits them back out.
     *
     * The field set is the union of what the rows read: entry `progress`/`updatedAt` for row
     * ordering, `popularity` and `status(version: 2)` for [mergeRecommendations]. Version 2 is what
     * lets a row tell a hiatus series from a releasing one.
     */
    private fun homeListsQuery(type: String, statuses: String = "CURRENT, REPEATING, PLANNING"): String {
        return """ MediaListCollection(userId: ${Anilist.userid}, type: $type, status_in: [$statuses], sort: UPDATED_TIME ) { lists { status isCustomList entries { progress private score(format:POINT_100) status updatedAt media { id idMal type isAdult popularity status(version: 2) chapters episodes nextAiringEpisode {episode} meanScore isFavourite format bannerImage coverImage{large} title { english romaji userPreferred } description } } } } """
    }

    /**
     * The entries of [collection] with one of [statuses], newest update last as the rows expect.
     * Custom lists are skipped: they repeat entries the status lists already hold.
     */
    private fun homeEntries(
        collection: ani.dantotsu.connections.anilist.api.MediaListCollection?,
        vararg statuses: String
    ): List<MediaList>? = collection?.lists
        ?.filter { it.isCustomList != true && it.status?.toString() in statuses }
        ?.flatMap { it.entries ?: emptyList() }
        ?.reversed()

    /**
     * Every title on the user's [type] list, by AniList id, with its list state — the whole list for
     * one rate-limit unit, where looking the same titles up by id costs one unit per 50. Custom
     * lists are skipped: they repeat entries the status lists already hold. Null when AniList
     * doesn't answer.
     */
    suspend fun getUserListMedia(type: String, userId: Int? = Anilist.userid): Map<Int, Media>? {
        userId ?: return null
        val query = """{ MediaListCollection(userId: $userId, type: $type) { lists { isCustomList entries { progress private score(format:POINT_100) status updatedAt media { id idMal type isAdult status(version: 2) chapters episodes meanScore isFavourite format bannerImage coverImage{large} title { english romaji userPreferred } } } } } }"""
        val lists = executeQuery<Query.MediaListCollection>(query, force = true, show = false)
            ?.data?.mediaListCollection?.lists ?: return null
        return lists.filter { it.isCustomList != true }
            .flatMap { it.entries.orEmpty() }
            .filter { it.media != null }
            .associate { it.media!!.id to Media(it) }
    }

    /**
     * The Continue row of one type on its own, filtered the same way the home screen filters it —
     * for the background unread check, which used to run the whole [initHomePage] request (nine
     * root fields, planning lists and favourites included) once per type just to read this row.
     * One root field, no planning list.
     */
    suspend fun getContinueMedia(anime: Boolean): List<Media> {
        val alias = if (anime) "animeLists" else "mangaLists"
        val query = "{$alias: ${homeListsQuery(if (anime) "ANIME" else "MANGA", "CURRENT, REPEATING")}}"
        val response = executeQuery<Query.HomePageMedia>(query, show = false, cache = 0)
        if (response?.data == null) throw IllegalStateException("AniList continue request failed")
        val row = if (anime) 0 else 4
        return buildHomePage(response, List(row + 1) { it == row })[if (anime) "currentAnime" else "currentManga"].orEmpty()
    }

    /**
     * [layout] stands in for the user's home layout, for a home with rows of its own to fill (TV
     * mode's): its answer isn't stored as the phone home's, which builds its rows from its layout.
     */
    suspend fun initHomePage(layout: List<Boolean>? = null): Map<String, ArrayList<Media>> {
        val toShow: List<Boolean> =
            layout ?: PrefManager.getVal(PrefName.HomeLayout) // list of booleans for what to show

        val viewsCount = ani.dantotsu.currContext()?.resources?.getStringArray(ani.dantotsu.R.array.home_layouts)?.size ?: 9
        val savedOrder = PrefManager.getVal<List<Int>>(PrefName.HomeLayoutOrder)
        val order = if (savedOrder.isNullOrEmpty() || savedOrder.size != viewsCount) (0 until viewsCount).toList() else savedOrder

        // One collection per type feeds the Continue row, the Planned row and the recommendations
        // row alike, so each type is asked for at most once whichever of them are on. It always
        // carries all three statuses: the cost is one unit either way, and a stored body then holds
        // every status any later layout could want (see [cachedHomePage]).
        val wantRecommendations = toShow.getOrNull(7) == true
        val wantAnimeLists = toShow.getOrNull(0) == true || toShow.getOrNull(2) == true || wantRecommendations
        val wantMangaLists = toShow.getOrNull(4) == true || toShow.getOrNull(6) == true || wantRecommendations
        val animeLists = homeListsQuery("ANIME")
        val mangaLists = homeListsQuery("MANGA")

        val queries = mutableListOf<String>()
        val added = mutableSetOf<String>()
        fun addOnce(alias: String, body: String) {
            if (added.add(alias)) queries.add("""$alias: $body""")
        }
        for (idx in order) {
            when (idx) {
                0, 2 -> if (wantAnimeLists) addOnce("animeLists", animeLists)
                1 -> if (toShow.getOrNull(1) == true) addOnce("favoriteAnime", favMediaQuery(true, 1))
                4, 6 -> if (wantMangaLists) addOnce("mangaLists", mangaLists)
                5 -> if (toShow.getOrNull(5) == true) addOnce("favoriteManga", favMediaQuery(false, 1))
                7 -> if (wantRecommendations) {
                    addOnce("recommendationQuery", recommendationQuery())
                    // Recommendations may be the only reason the lists are wanted, in which case
                    // the rows' own `order` cases did nothing.
                    addOnce("animeLists", animeLists)
                    addOnce("mangaLists", mangaLists)
                }
            }
        }

        val query = "{${queries.joinToString(",")}}"
        // cache = 0: the home screen reloads after every progress or list edit (Refresh.all), and
        // the client's default 10-minute response cache handed that reload the pre-edit answer.
        // The instant first paint comes from the stored body ([cachedHomePage]), not this cache.
        val response = executeQuery<Query.HomePageMedia>(
            query, show = false, cache = 0,
            onRawResponse = { body ->
                if (layout == null) Anilist.userid?.let { MediaListCache.write(MediaListCache.homeKey(it), body) }
            }
        )
        // executeQuery reports a failure as null. Built into rows, that read as every list being
        // empty — "All caught up" on Continue Watching while AniList was simply down — and it
        // replaced the rows already drawn from the stored copy.
        if (response?.data == null) throw IllegalStateException("AniList home request failed")
        return buildHomePage(response, toShow)
    }

    /**
     * The home screen's rows as last stored by [initHomePage], or null if there is nothing usable.
     *
     * Unusable includes stored-but-incomplete. The home query is assembled from whichever sections
     * are switched on, so a response fetched under one layout can simply not contain a row that is
     * wanted now — and a row built from an absent alias is an empty row, which reads as "you have
     * nothing here" rather than "this hasn't loaded". The check below is what keeps that from being
     * shown: an alias the query never asked for parses back as null, while one that was asked for
     * and had nothing to return is present and empty, so the two are distinguishable.
     */
    fun cachedHomePage(): Map<String, ArrayList<Media>>? {
        val userId = Anilist.userid ?: return null
        val body = MediaListCache.read(MediaListCache.homeKey(userId)) ?: return null
        val response = try {
            Mapper.parse<Query.HomePageMedia>(body)
        } catch (e: Exception) {
            Logger.log("cachedHomePage: failed to parse stored response: ${e.message}")
            return null
        }
        val data = response.data ?: return null
        val toShow: List<Boolean> = PrefManager.getVal(PrefName.HomeLayout)
        val covers = when {
            toShow.getOrNull(0) == true && data.animeLists == null -> false
            toShow.getOrNull(1) == true && data.favoriteAnime == null -> false
            toShow.getOrNull(2) == true && data.animeLists == null -> false
            toShow.getOrNull(4) == true && data.mangaLists == null -> false
            toShow.getOrNull(5) == true && data.favoriteManga == null -> false
            toShow.getOrNull(6) == true && data.mangaLists == null -> false
            toShow.getOrNull(7) == true &&
                (data.recommendationQuery == null || data.animeLists == null || data.mangaLists == null) -> false
            else -> true
        }
        if (!covers) {
            Logger.log("cachedHomePage: stored response predates the current home layout; ignoring")
            return null
        }
        return buildHomePage(response, toShow)
    }

    /** Turns a home response — live or stored — into the screen's rows. */
    private fun buildHomePage(
        response: Query.HomePageMedia?,
        toShow: List<Boolean>
    ): Map<String, ArrayList<Media>> {
        val removeList = PrefManager.getVal<Set<String>>(PrefName.HiddenFromLists)
        val hidePrivate = PrefManager.getVal<Boolean>(PrefName.HidePrivate)
        val removedMedia = ArrayList<Media>()
        val returnMap = mutableMapOf<String, ArrayList<Media>>()

        fun processMedia(
            type: String,
            currentMedia: List<MediaList>?,
            repeatingMedia: List<MediaList>?
        ) {
            val subMap = mutableMapOf<Int, Media>()
            val returnArray = arrayListOf<Media>()

            (currentMedia ?: emptyList()).forEach { entry ->
                val media = Media(entry)
                if (!removeList.containsMediaId(media.id.toString()) && (!hidePrivate || !media.isListPrivate)) {
                    media.cameFromContinue = true
                    subMap[media.id] = media
                } else {
                    removedMedia.add(media)
                }
            }

            (repeatingMedia ?: emptyList()).forEach { entry ->
                val media = Media(entry)
                if (!removeList.containsMediaId(media.id.toString()) && (!hidePrivate || !media.isListPrivate)) {
                    media.cameFromContinue = true
                    subMap[media.id] = media
                } else {
                    removedMedia.add(media)
                }
            }
            @Suppress("UNCHECKED_CAST")
            val list = PrefManager.getNullableCustomVal(
                "continue${type}List",
                listOf<Int>(),
                List::class.java
            ) as List<Int>
            if (list.isNotEmpty()) {
                // Tracked by id rather than by `returnArray.contains(it)`: Media is a data class
                // whose generated equals compares every constructor property, descriptions and tag
                // lists included, so the old membership test was a linear scan of deep string
                // comparisons per candidate. On a planning list of any size that was the most
                // expensive thing on the home path, for a check that only ever meant "same entry".
                val seen = HashSet<Int>(subMap.size * 2)
                list.reversed().forEach { id ->
                    subMap[id]?.let { if (seen.add(it.id)) returnArray.add(it) }
                }
                subMap.values.forEach {
                    if (seen.add(it.id)) returnArray.add(it)
                }
            } else {
                returnArray.addAll(subMap.values)
            }
            returnMap["current$type"] = returnArray
        }

        if (toShow.getOrNull(0) == true) processMedia(
            "Anime",
            homeEntries(response?.data?.animeLists, "CURRENT"),
            homeEntries(response?.data?.animeLists, "REPEATING")
        )
        if (toShow.getOrNull(2) == true) processMedia(
            "AnimePlanned",
            homeEntries(response?.data?.animeLists, "PLANNING"),
            null
        )
        if (toShow.getOrNull(4) == true) processMedia(
            "Manga",
            homeEntries(response?.data?.mangaLists, "CURRENT"),
            homeEntries(response?.data?.mangaLists, "REPEATING")
        )
        if (toShow.getOrNull(6) == true) processMedia(
            "MangaPlanned",
            homeEntries(response?.data?.mangaLists, "PLANNING"),
            null
        )

        fun processFavorites(type: String, favorites: List<MediaEdge>?) {
            val returnArray = arrayListOf<Media>()
            favorites?.forEach { edge ->
                edge.node?.let {
                    val media = Media(it).apply { isFav = true }
                    if (!removeList.containsMediaId(media.id.toString()) && (!hidePrivate || !media.isListPrivate)) {
                        returnArray.add(media)
                    } else {
                        removedMedia.add(media)
                    }
                }
            }
            returnMap["favorite$type"] = returnArray
        }

        if (toShow.getOrNull(1) == true) processFavorites(
            "Anime",
            response?.data?.favoriteAnime?.favourites?.anime?.edges
        )
        if (toShow.getOrNull(5) == true) processFavorites(
            "Manga",
            response?.data?.favoriteManga?.favourites?.manga?.edges
        )

        if (toShow.getOrNull(7) == true) {
            returnMap["recommendations"] = ArrayList(mergeRecommendations(response))
        }

        returnMap["hidden"] = removedMedia.distinctBy { it.id }.toCollection(arrayListOf())
        return returnMap
    }

    /**
     * The recommendations row's own on-list picks plus the user's planned titles, merged and ranked —
     * shared by [initHomePage] and [getRecommendations] so a widget reading the same row can't drift
     * from what the home screen shows.
     */
    private fun mergeRecommendations(response: Query.HomePageMedia?): List<Media> {
        val subMap = mutableMapOf<Int, Media>()
        response?.data?.recommendationQuery?.recommendations?.forEach {
            it.mediaRecommendation?.let { json ->
                val media = Media(json)
                media.relation = json.type?.toString()
                subMap[media.id] = media
            }
        }
        homeEntries(response?.data?.animeLists, "PLANNING")?.forEach {
            val media = Media(it)
            if (media.status in listOf("RELEASING", "FINISHED")) {
                media.relation = it.media?.type?.toString()
                subMap[media.id] = media
            }
        }
        homeEntries(response?.data?.mangaLists, "PLANNING")?.forEach {
            val media = Media(it)
            if (media.status in listOf("RELEASING", "FINISHED")) {
                media.relation = it.media?.type?.toString()
                subMap[media.id] = media
            }
        }
        return subMap.values.sortedByDescending { it.meanScore }
    }

    /**
     * The recommendations row's data on its own, for a caller with no home-layout toggles to consult —
     * a widget background refresh, not a screen. See [mergeRecommendations].
     */
    suspend fun getRecommendations(): List<Media> {
        val query = """{
recommendationQuery: ${recommendationQuery()}
animeLists: ${homeListsQuery("ANIME")}
mangaLists: ${homeListsQuery("MANGA")}
}""".prepare()
        val response = executeQuery<Query.HomePageMedia>(query, force = true)
        return mergeRecommendations(response)
    }


    private suspend fun bannerImage(type: String): String? {
        val image = BannerImage(
            PrefManager.getCustomVal("banner_${type}_url", ""),
            PrefManager.getCustomVal("banner_${type}_time", 0L)
        )
        if (image.url.isNullOrEmpty() || image.checkTime()) {
            val response =
                executeQuery<Query.MediaListCollection>("""{ MediaListCollection(userId: ${Anilist.userid}, type: $type, chunk:1,perChunk:25, sort: [SCORE_DESC,UPDATED_TIME_DESC]) { lists { entries{ media { id bannerImage isAdult } } } } } """)
            val random = response?.data?.mediaListCollection?.lists?.mapNotNull {
                it.entries?.filter {i -> i.media?.isAdult != true  }?.mapNotNull { entry ->
                    val imageUrl = entry.media?.bannerImage
                    if (imageUrl != null && imageUrl != "null") imageUrl
                    else null
                }
            }?.flatten()?.randomOrNull() ?: return null
            PrefManager.setCustomVal("banner_${type}_url", random)
            PrefManager.setCustomVal("banner_${type}_time", System.currentTimeMillis())
            return random
        } else return image.url
    }

    suspend fun getBannerImages(): ArrayList<String?> {
        val default = arrayListOf<String?>(null, null)
        default[0] = bannerImage("ANIME")
        default[1] = bannerImage("MANGA")
        return default
    }

    /**
     * The user's lists as last stored by [getMediaLists], or null if nothing is stored.
     *
     * Built through the same [buildMediaLists] as a live response, so a cached open and a fresh one
     * cannot disagree about anything except how old the data is. The sort is applied here rather
     * than having been baked in when it was stored, so changing the sort order and reopening still
     * shows the right order out of the cache. See [MediaListCache].
     */
    fun cachedMediaLists(
        anime: Boolean,
        userId: Int,
        sortOrder: String? = null
    ): MutableMap<String, ArrayList<Media>>? {
        if (userId != Anilist.userid) return null
        val body = MediaListCache.read(MediaListCache.listKey(userId, anime)) ?: return null
        val response = try {
            Mapper.parse<Query.MediaListCollection>(body)
        } catch (e: Exception) {
            Logger.log("cachedMediaLists: failed to parse stored response: ${e.message}")
            return null
        }
        if (response.data?.mediaListCollection?.lists.isNullOrEmpty()) return null
        return buildMediaLists(response, anime, sortOrder)
    }

    suspend fun getMediaLists(
        anime: Boolean,
        userId: Int,
        sortOrder: String? = null
    ): MutableMap<String, ArrayList<Media>> =
        buildMediaLists(fetchMediaListCollection(anime, userId), anime, sortOrder)

    /**
     * Like [getMediaLists], but null when the collection didn't come back at all — an outage,
     * maintenance, a rate limit or an error body — instead of the empty lists [getMediaLists] builds
     * from that. Anything that acts on the *absence* of an entry (the list sync's removals) has to
     * use this: an empty "All" from a failed fetch reads exactly like "the user removed everything".
     */
    suspend fun getMediaListsOrNull(
        anime: Boolean,
        userId: Int,
    ): MutableMap<String, ArrayList<Media>>? {
        val response = fetchMediaListCollection(anime, userId)
        if (response?.data?.mediaListCollection?.lists == null) return null
        return buildMediaLists(response, anime, null)
    }

    private suspend fun fetchMediaListCollection(anime: Boolean, userId: Int): Query.MediaListCollection? =
        executeQuery<Query.MediaListCollection>(
            onRawResponse = { body ->
                // Only the signed-in user's own lists; another profile's is a one-off visit.
                if (userId == Anilist.userid) MediaListCache.write(MediaListCache.listKey(userId, anime), body)
            },
            query = """{ MediaListCollection(userId: $userId, type: ${if (anime) "ANIME" else "MANGA"}) { lists { name isCustomList entries { status progress progressVolumes private score(format:POINT_100) updatedAt startedAt{year month day} completedAt{year month day} media { id idMal isAdult type status(version: 2) chapters volumes episodes nextAiringEpisode {episode} bannerImage genres meanScore isFavourite format coverImage{large} description startDate{year month day} title {english romaji userPreferred } synonyms tags { name } countryOfOrigin source } } } user { id mediaListOptions { rowOrder animeList { sectionOrder } mangaList { sectionOrder } } } } }"""
        )

    /** Turns a list-collection response — live or stored — into the screen's per-list buckets. */
    private fun buildMediaLists(
        response: Query.MediaListCollection?,
        anime: Boolean,
        sortOrder: String?
    ): MutableMap<String, ArrayList<Media>> {
        val sorted = mutableMapOf<String, ArrayList<Media>>()
        val unsorted = mutableMapOf<String, ArrayList<Media>>()
        val all = arrayListOf<Media>()
        // A set, not a list: this is checked once per entry across every list, so a linear scan made
        // building "All" quadratic in the size of the library.
        val allIds = HashSet<Int>()

        response?.data?.mediaListCollection?.lists?.forEach { i ->
            val name = i.name.toString().trim('"')
            unsorted[name] = arrayListOf()
            i.entries?.forEach {
                val a = Media(it)
                unsorted[name]?.add(a)
                if (allIds.add(a.id)) all.add(a)
            }
        }

        val options = response?.data?.mediaListCollection?.user?.mediaListOptions
        val mediaList = if (anime) options?.animeList else options?.mangaList
        mediaList?.sectionOrder?.forEach {
            if (unsorted.containsKey(it)) sorted[it] = unsorted[it]!!
        }
        unsorted.forEach {
            if (!sorted.containsKey(it.key)) sorted[it.key] = it.value
        }

        sorted["All"] = all
        val listSort: String? = if (anime) PrefManager.getVal(PrefName.AnimeListSortOrder)
        else PrefManager.getVal(PrefName.MangaListSortOrder)
        val sort = listSort ?: sortOrder ?: options?.rowOrder
        for (i in sorted.keys) {
            when (sort) {
                "score", "score_desc" -> sorted[i]?.sortWith { b, a ->
                    compareValuesBy(
                        a,
                        b,
                        { it.userScore },
                        { it.meanScore })
                }

                "score_asc" -> sorted[i]?.sortWith { a, b ->
                    compareValuesBy(
                        a,
                        b,
                        { it.userScore },
                        { it.meanScore })
                }

                "title", "title_asc" -> sorted[i]?.sortWith(compareBy { it.userPreferredName })
                "title_desc" -> sorted[i]?.sortWith(compareByDescending { it.userPreferredName })
                "updatedAt", "updatedAt_desc" -> sorted[i]?.sortWith(compareByDescending { it.userUpdatedAt })
                "updatedAt_asc" -> sorted[i]?.sortWith(compareBy { it.userUpdatedAt })
                "release", "release_desc" -> sorted[i]?.sortWith(compareByDescending { it.startDate })
                "release_asc" -> sorted[i]?.sortWith(compareBy { it.startDate })
                "id" -> sorted[i]?.sortWith(compareBy { it.id })
            }
        }
        return sorted
    }


    suspend fun getGenresAndTags(): Boolean {
        var genres: ArrayList<String>? = PrefManager.getVal<Set<String>>(PrefName.GenresList)
            .toMutableList() as ArrayList<String>?
        val adultTags = PrefManager.getVal<Set<String>>(PrefName.TagsListIsAdult).toMutableList()
        val nonAdultTags =
            PrefManager.getVal<Set<String>>(PrefName.TagsListNonAdult).toMutableList()
        var tags = if (adultTags.isEmpty() || nonAdultTags.isEmpty()) null else
            mapOf(
                true to adultTags.sortedBy { it },
                false to nonAdultTags.sortedBy { it }
            )

        if (genres.isNullOrEmpty()) {
            executeQuery<Query.GenreCollection>(
                """{GenreCollection}""",
                force = true,
                useToken = false
            )?.data?.genreCollection?.apply {
                genres = arrayListOf()
                forEach {
                    genres?.add(it)
                }
                PrefManager.setVal(PrefName.GenresList, genres?.toSet())
            }
        }
        if (tags == null) {
            executeQuery<Query.MediaTagCollection>(
                """{ MediaTagCollection { name isAdult } }""",
                force = true
            )?.data?.mediaTagCollection?.apply {
                val adult = mutableListOf<String>()
                val good = mutableListOf<String>()
                forEach { node ->
                    if (node.isAdult == true) adult.add(node.name)
                    else good.add(node.name)
                }
                tags = mapOf(
                    true to adult,
                    false to good
                )
                PrefManager.setVal(PrefName.TagsListIsAdult, adult.toSet())
                PrefManager.setVal(PrefName.TagsListNonAdult, good.toSet())
            }
        }
        return if (!genres.isNullOrEmpty() && tags != null) {
            Anilist.genres = genres?.sortedBy { it }?.toMutableList() as ArrayList<String>
            Anilist.tags = tags
            true
        } else false
    }

    suspend fun getGenres(genres: ArrayList<String>, listener: ((Pair<String, String>) -> Unit)) {
        genres.forEach {
            getGenreThumbnail(it).apply {
                if (this != null) {
                    listener.invoke(it to this.thumbnail)
                }
            }
        }
    }

    /**
     * Each genre's picture, as [getGenres] picks them (the first trending Japanese anime with a
     * banner not already another genre's), from the same weekly store — but every stale one fetched
     * in a single aliased request. [getGenres] asks once a genre: eighteen requests in a burst, which
     * alone can use up AniList's per-minute allowance. Genres it found nothing for are left out.
     */
    suspend fun getGenreThumbnails(genres: List<String>): Map<String, String> {
        val stored: MutableMap<String, Genre> =
            loadSerializableMap<String, Genre>("genre_thumb")?.toMutableMap() ?: mutableMapOf()
        val stale = genres.filter { stored.checkGenreTime(it) }
        if (stale.isNotEmpty()) {
            val body = stale.mapIndexed { i, genre ->
                "g$i: Page(perPage: 10) { media(genre: \"$genre\", sort: TRENDING_DESC, type: ANIME, countryOfOrigin: \"JP\") { id bannerImage } }"
            }.joinToString("\n")
            val pages = try {
                executeQuery<Query.BatchedPageResponse>("{\n$body\n}", force = true)?.data
            } catch (e: Exception) {
                logError(e)
                null
            }
            if (pages != null) {
                stale.forEachIndexed { i, genre ->
                    val pick = pages["g$i"]?.media.orEmpty()
                        .firstOrNull { it.bannerImage != null && stored.checkId(it.id) }
                    if (pick != null) {
                        stored[genre] = Genre(genre, pick.id, pick.bannerImage!!, System.currentTimeMillis())
                    }
                }
                saveSerializableMap("genre_thumb", stored)
            }
        }
        return genres.mapNotNull { genre -> stored[genre]?.let { genre to it.thumbnail } }.toMap()
    }

    private fun <K, V : Serializable> saveSerializableMap(prefKey: String, map: Map<K, V>) {
        val byteStream = ByteArrayOutputStream()

        ObjectOutputStream(byteStream).use { outputStream ->
            outputStream.writeObject(map)
        }
        val serializedMap = Base64.encodeToString(byteStream.toByteArray(), Base64.DEFAULT)
        PrefManager.setCustomVal(prefKey, serializedMap)
    }

    @Suppress("UNCHECKED_CAST")
    private fun <K, V : Serializable> loadSerializableMap(prefKey: String): Map<K, V>? {
        try {
            val serializedMap = PrefManager.getCustomVal(prefKey, "")
            if (serializedMap.isEmpty()) return null

            val bytes = Base64.decode(serializedMap, Base64.DEFAULT)
            val byteArrayStream = ByteArrayInputStream(bytes)

            return ObjectInputStream(byteArrayStream).use { inputStream ->
                inputStream.readObject() as? Map<K, V>
            }
        } catch (e: Exception) {
            return null
        }
    }

    private suspend fun getGenreThumbnail(genre: String): Genre? {
        val genres: MutableMap<String, Genre> =
            loadSerializableMap<String, Genre>("genre_thumb")?.toMutableMap()
                ?: mutableMapOf()
        if (genres.checkGenreTime(genre)) {
            try {
                val genreQuery =
                    """{ Page(perPage: 10){media(genre:"$genre", sort: TRENDING_DESC, type: ANIME, countryOfOrigin:"JP") {id bannerImage title{english romaji userPreferred} } } }"""
                executeQuery<Query.Page>(genreQuery, force = true)?.data?.page?.media?.forEach {
                    if (genres.checkId(it.id) && it.bannerImage != null) {
                        genres[genre] = Genre(
                            genre,
                            it.id,
                            it.bannerImage!!,
                            System.currentTimeMillis()
                        )
                        saveSerializableMap("genre_thumb", genres)
                        return genres[genre]
                    }
                }
            } catch (e: Exception) {
                logError(e)
            }
        } else {
            return genres[genre]
        }
        return null
    }

    suspend fun searchAniManga(
        type: String,
        page: Int? = null,
        perPage: Int? = null,
        search: String? = null,
        sort: String? = null,
        genres: MutableList<String>? = null,
        tags: MutableList<String>? = null,
        status: String? = null,
        source: String? = null,
        format: String? = null,
        countryOfOrigin: String? = null,
        isAdult: Boolean = false,
        onList: Boolean? = null,
        excludedGenres: MutableList<String>? = null,
        excludedTags: MutableList<String>? = null,
        startYear: Int? = null,
        seasonYear: Int? = null,
        season: String? = null,
        id: Int? = null,
        hd: Boolean = false,
        adultOnly: Boolean = false,
        yearRangeStart: Int? = null,
        yearRangeEnd: Int? = null,
    ): AniMangaSearchResults? {
        val normalizedRangeStart =
            if (yearRangeStart != null && yearRangeEnd != null) minOf(yearRangeStart, yearRangeEnd) else null
        val normalizedRangeEnd =
            if (yearRangeStart != null && yearRangeEnd != null) maxOf(yearRangeStart, yearRangeEnd) else null

        val variables = """{"type":"$type","isAdult":$isAdult
            ${if (adultOnly) ""","isAdult":true""" else ""}
            ${if (onList != null) ""","onList":$onList""" else ""}
            ${if (page != null) ""","page":"$page"""" else ""}
            ${if (id != null) ""","id":"$id"""" else ""}
            ${if (type == "ANIME" && seasonYear != null) ""","seasonYear":"$seasonYear"""" else ""}
            ${
            if (normalizedRangeStart != null && normalizedRangeEnd != null)
                ""","yearGreater":${normalizedRangeStart}0000,"yearLesser":${normalizedRangeEnd + 1}0000"""
            else if (type == "MANGA" && startYear != null)
                ""","yearGreater":${startYear}0000,"yearLesser":${startYear + 1}0000"""
            else ""
        }
            ${if (season != null) ""","season":"$season"""" else ""}
            ${if (search != null) ""","search":"$search"""" else ""}
            ${if (source != null) ""","source":"$source"""" else ""}
            ${if (sort != null) ""","sort":"$sort"""" else ""}
            ${if (status != null) ""","status":"$status"""" else ""}
            ${if (format != null) ""","format":"${format.replace(" ", "_")}"""" else ""}
            ${if (countryOfOrigin != null) ""","countryOfOrigin":"$countryOfOrigin"""" else ""}
            ${if (genres?.isNotEmpty() == true) ""","genres":[${genres.joinToString { "\"$it\"" }}]""" else ""}
            ${
            if (excludedGenres?.isNotEmpty() == true)
                ""","excludedGenres":[${
                    excludedGenres.joinToString {
                        "\"${
                            it.replace(
                                "Not ",
                                ""
                            )
                        }\""
                    }
                }]"""
            else ""
        }
            ${if (tags?.isNotEmpty() == true) ""","tags":[${tags.joinToString { "\"$it\"" }}]""" else ""}
            ${
            if (excludedTags?.isNotEmpty() == true)
                ""","excludedTags":[${
                    excludedTags.joinToString {
                        "\"${
                            it.replace(
                                "Not ",
                                ""
                            )
                        }\""
                    }
                }]"""
            else ""
        }
            }""".prepare()
        val response =
            executeQuery<Query.Page>(aniMangaSearch(perPage), variables, true)?.data?.page
        if (response?.media != null) {
            val responseArray = arrayListOf<Media>()
            response.media?.forEach { i ->
                val userStatus = i.mediaListEntry?.status.toString()
                val genresArr = arrayListOf<String>()
                if (i.genres != null) {
                    i.genres?.forEach { genre ->
                        genresArr.add(genre)
                    }
                }
                val media = Media(i)
                if (!hd) media.cover = i.coverImage?.large
                media.relation = if (onList == true) userStatus else null
                media.genres = genresArr
                responseArray.add(media)
            }

            val pageInfo = response.pageInfo ?: return null

            return AniMangaSearchResults(
                type = type,
                perPage = perPage,
                search = search,
                sort = sort,
                isAdult = isAdult,
                onList = onList,
                genres = genres,
                excludedGenres = excludedGenres,
                tags = tags,
                excludedTags = excludedTags,
                status = status,
                source = source,
                format = format,
                countryOfOrigin = countryOfOrigin,
                startYear = startYear,
                seasonYear = seasonYear,
                yearRangeStart = normalizedRangeStart,
                yearRangeEnd = normalizedRangeEnd,
                season = season,
                results = responseArray,
                page = pageInfo.currentPage.toString().toIntOrNull() ?: 0,
                hasNextPage = pageInfo.hasNextPage == true,
            )
        }
        return null
    }

    suspend fun searchCharacters(page: Int, search: String?): CharacterSearchResults? {
        if (search.isNullOrBlank()) return null
        val query = """
           {
             Page(page: $page, perPage: $ITEMS_PER_PAGE) {
               $standardPageInformation
               characters(search: "$search") {
                  ${characterInformation(false)}
               }
             }
           }
        """.prepare()

        val response = executeQuery<Query.Page>(query, force = true)?.data?.page

        if (response?.characters != null) {
            val responseArray = arrayListOf<Character>()
            response.characters?.forEach { i ->
                responseArray.add(
                    Character(
                        i.id,
                        i.name?.full,
                        i.image?.medium ?: i.image?.large,
                        null,
                        null.toString(),
                        i.isFavourite ?: false,
                        i.description,
                        i.age,
                        i.gender,
                        i.dateOfBirth,
                    )
                )
            }

            val pageInfo = response.pageInfo ?: return null

            return CharacterSearchResults(
                search = search,
                results = responseArray,
                page = pageInfo.currentPage ?: 0,
                hasNextPage = pageInfo.hasNextPage == true
            )
        }
        return null
    }

    suspend fun searchStudios(page: Int, search: String?): StudioSearchResults? {
        if (search.isNullOrBlank()) return null
        val query = """
           {
             Page(page: $page, perPage: $ITEMS_PER_PAGE) {
               $standardPageInformation
               studios(search: "$search") {
                  ${studioInformation(1, 1)}
               }
             }
           }
        """.prepare()

        val response = executeQuery<Query.Page>(query, force = true)?.data?.page

        if (response?.studios != null) {
            val responseArray = arrayListOf<Studio>()
            response.studios?.forEach { i ->
                responseArray.add(
                    Studio(
                        i.id.toString(),
                        i.name ?: return null,
                        i.isFavourite ?: false,
                        i.favourites,
                        i.media?.edges?.firstOrNull()?.node?.let { it.coverImage?.large }
                    )
                )
            }

            val pageInfo = response.pageInfo ?: return null

            return StudioSearchResults(
                search = search,
                results = responseArray,
                page = pageInfo.currentPage ?: 0,
                hasNextPage = pageInfo.hasNextPage == true
            )
        }
        return null
    }

    suspend fun searchStaff(page: Int, search: String?): StaffSearchResults? {
        if (search.isNullOrBlank()) return null
        val query = """
           {
             Page(page: $page, perPage: $ITEMS_PER_PAGE) {
               $standardPageInformation
               staff(search: "$search") {
                  ${staffInformation(1, 1)}
               }
             }
           }
        """.prepare()

        val response = executeQuery<Query.Page>(query, force = true)?.data?.page

        if (response?.staff != null) {
            val responseArray = arrayListOf<Author>()
            response.staff?.forEach { i ->
                responseArray.add(
                    Author(
                        i.id,
                        i.name?.userPreferred ?: return null,
                        i.image?.large,
                        null,
                        null,
                        null
                    )
                )
            }

            val pageInfo = response.pageInfo ?: return null

            return StaffSearchResults(
                search = search,
                results = responseArray,
                page = pageInfo.currentPage ?: 0,
                hasNextPage = pageInfo.hasNextPage == true
            )
        }
        return null
    }

    suspend fun searchUsers(page: Int, search: String?): UserSearchResults? {
        val query = """
           {
             Page(page: $page, perPage: $ITEMS_PER_PAGE) {
               $standardPageInformation
               users(search: "$search") {
                  ${userInformation()}
               }
             }
           }
        """.prepare()

        val response = executeQuery<Query.Page>(query, force = true)?.data?.page

        if (response?.users != null) {
            val users = response.users?.map { user ->
                User(
                    user.id,
                    user.name ?: return null,
                    user.avatar?.medium,
                    user.bannerImage
                )
            } ?: return null

            return UserSearchResults(
                search = search,
                results = users.toMutableList(),
                page = response.pageInfo?.currentPage ?: 0,
                hasNextPage = response.pageInfo?.hasNextPage == true
            )
        }
        return null
    }

    private fun mediaList(media1: Page?): ArrayList<Media> {
        val combinedList = arrayListOf<Media>()
        media1?.media?.mapTo(combinedList) { Media(it) }
        return combinedList
    }

    private fun getPreference(pref: PrefName): Boolean = PrefManager.getVal(pref)

    private fun buildQueryString(
        sort: String,
        type: String,
        format: String? = null,
        country: String? = null
    ): String {
        val includeList = when {
            type == "ANIME" && !getPreference(PrefName.IncludeAnimeList) -> "onList:false"
            type == "MANGA" && !getPreference(PrefName.IncludeMangaList) -> "onList:false"
            else -> ""
        }
        val isAdult = if (getPreference(PrefName.AdultOnly)) "isAdult:true" else ""
        val formatFilter = format?.let { "format:$it, " } ?: ""
        val countryFilter = country?.let { "countryOfOrigin:$it, " } ?: ""

        return buildString {
            append("""Page(page:1,perPage:50){$standardPageInformation media(sort:$sort, type:$type, $formatFilter $countryFilter $includeList $isAdult){id idMal status chapters episodes nextAiringEpisode{episode} isAdult type meanScore isFavourite format bannerImage countryOfOrigin coverImage{large} title{english romaji userPreferred} mediaListEntry{progress private score(format:POINT_100) status}}}""")
        }
    }

    private fun recentAnimeUpdates(page: Int): String {
        val currentTime = System.currentTimeMillis() / 1000
        return buildString {
            append("""Page(page:$page,perPage:50){$standardPageInformation airingSchedules(airingAt_greater:0 airingAt_lesser:${currentTime - 10000} sort:TIME_DESC){episode airingAt media{id idMal status chapters episodes nextAiringEpisode{episode} isAdult type meanScore isFavourite format bannerImage countryOfOrigin coverImage{large} title{english romaji userPreferred} mediaListEntry{progress private score(format:POINT_100) status}}}}""")
        }
    }

    private fun queryAnimeList(): String {
        return buildString {
            append(
                """{recentUpdates:${recentAnimeUpdates(1)} recentUpdates2:${recentAnimeUpdates(2)} trendingMovies:${
                    buildQueryString(
                        "POPULARITY_DESC",
                        "ANIME",
                        "MOVIE"
                    )
                } topRated:${
                    buildQueryString(
                        "SCORE_DESC",
                        "ANIME"
                    )
                } mostFav:${buildQueryString("FAVOURITES_DESC", "ANIME")}}"""
            )
        }
    }

    private fun queryMangaList(): String {
        return buildString {
            append(
                """{trendingManga:${
                    buildQueryString(
                        "POPULARITY_DESC",
                        "MANGA",
                        country = "JP"
                    )
                } trendingManhwa:${
                    buildQueryString(
                        "POPULARITY_DESC",
                        "MANGA",
                        country = "KR"
                    )
                } trendingNovel:${
                    buildQueryString(
                        "POPULARITY_DESC",
                        "MANGA",
                        format = "NOVEL",
                        country = "JP"
                    )
                } topRated:${
                    buildQueryString(
                        "SCORE_DESC",
                        "MANGA"
                    )
                } mostFav:${buildQueryString("FAVOURITES_DESC", "MANGA")}}"""
            )
        }
    }

    suspend fun loadAnimeList(): Map<String, ArrayList<Media>> = coroutineScope {
        val list = mutableMapOf<String, ArrayList<Media>>()

        fun filterRecentUpdates(page: Page?): ArrayList<Media> {
            val listOnly = getPreference(PrefName.RecentlyListOnly)
            val adultOnly = getPreference(PrefName.AdultOnly)
            val idArr = mutableSetOf<Int>()
            return page?.airingSchedules?.mapNotNull { i ->
                i.media?.takeIf { !idArr.contains(it.id) }?.let {
                    val shouldAdd = when {
                        !listOnly && adultOnly && it.isAdult == true -> true
                        !listOnly && !adultOnly && it.countryOfOrigin == "JP" && it.isAdult == false -> true
                        listOnly && it.mediaListEntry != null -> true
                        else -> false
                    }
                    if (shouldAdd) {
                        idArr.add(it.id)
                        Media(it)
                    } else null
                }
            }?.toCollection(ArrayList()) ?: arrayListOf()
        }

        val animeList = async { executeQuery<Query.AnimeList>(queryAnimeList(), force = true) }

        animeList.await()?.data?.apply {
            list["recentUpdates"] = filterRecentUpdates(recentUpdates)
            list["trendingMovies"] = mediaList(trendingMovies)
            list["topRated"] = mediaList(topRated)
            list["mostFav"] = mediaList(mostFav)
        }

        list
    }

    suspend fun loadMangaList(): Map<String, ArrayList<Media>> = coroutineScope {
        val list = mutableMapOf<String, ArrayList<Media>>()

        val mangaList = async { executeQuery<Query.MangaList>(queryMangaList(), force = true) }

        mangaList.await()?.data?.apply {
            list["trendingManga"] = mediaList(trendingManga)
            list["trendingManhwa"] = mediaList(trendingManhwa)
            list["trendingNovel"] = mediaList(trendingNovel)
            list["topRated"] = mediaList(topRated)
            list["mostFav"] = mediaList(mostFav)
        }

        list
    }

    suspend fun recentlyUpdated(
        greater: Long = 0,
        lesser: Long = System.currentTimeMillis() / 1000 - 10000
    ): MutableList<Media> {
        suspend fun execute(page: Int = 1): Page? {
            val query = """{
Page(page:$page,perPage:50) {
    $standardPageInformation
    airingSchedules(
        airingAt_greater: $greater
        airingAt_lesser: $lesser
        sort:TIME_DESC
    ) {
        episode
        airingAt
        media {
            ${standardMediaInformation()}
            tags { name }
            source
            startDate { year month day }
        }
    }
}
        }""".prepare()
            return executeQuery<Query.Page>(query, force = true)?.data?.page
        }

        var i = 1
        val list = mutableListOf<Media>()
        var res: Page? = null
        suspend fun next() {
            res = execute(i)
            list.addAll(res?.airingSchedules?.mapNotNull { j ->
                j.media?.let {
                    if (it.countryOfOrigin == "JP" && (if (!Anilist.adult) it.isAdult == false else true)) {
                        Media(it).apply { relation = "${j.episode},${j.airingAt}" }
                    } else null
                }
            } ?: listOf())
        }
        next()
        while (res?.pageInfo?.hasNextPage == true) {
            i++
            next()
        }
        return list.reversed().toMutableList()
    }

    suspend fun getCharacterDetails(character: Character): Character {
        val query = """ {
  Character(id: ${character.id}) {
    ${characterInformation(true)}
  }
}""".prepare()
        executeQuery<Query.Character>(query, force = true)?.data?.character?.let { i ->
            return Character(
                i.id,
                i.name?.full,
                i.image?.large ?: i.image?.medium,
                null,
                null.toString(),
                i.isFavourite ?: false,
                i.description,
                i.age,
                i.gender,
                i.dateOfBirth,
                i.media?.edges?.map {
                    val m = Media(it)
                    m.relation = it.characterRole.toString()
                    m
                }?.let { ArrayList(it) },
                i.media?.edges?.flatMap { edge ->
                    edge.voiceActors?.map { va ->
                        Author(
                            va.id,
                            va.name?.userPreferred,
                            va.image?.large ?: va.image?.medium,
                            va.languageV2
                        )
                    } ?: emptyList()
                } as ArrayList<Author>?,
                height = i.height?.format(),
            )
        }
        return character
    }

    suspend fun getStudioDetails(studio: Studio): Studio {
        fun query(page: Int = 0) = """ {
  Studio(id: ${studio.id}) {
    ${studioInformation(page, ITEMS_PER_PAGE)}
  }
}""".prepare()

        var hasNextPage = true
        val yearMedia = mutableMapOf<String, ArrayList<Media>>()
        var page = 0
        while (hasNextPage) {
            page++
            hasNextPage =
                executeQuery<Query.Studio>(query(page), force = true)?.data?.studio?.media?.let {
                    it.edges?.forEach { i ->
                        i.node?.apply {
                            val status = status.toString()
                            val year = startDate?.year?.toString() ?: "TBA"
                            val title = if (status != "CANCELLED") year else status
                            if (!yearMedia.containsKey(title))
                                yearMedia[title] = arrayListOf()
                            yearMedia[title]?.add(Media(this))
                        }
                    }
                    it.pageInfo?.hasNextPage == true
                } ?: false
        }
        if (yearMedia.contains("CANCELLED")) {
            val a = yearMedia["CANCELLED"]!!
            yearMedia.remove("CANCELLED")
            yearMedia["CANCELLED"] = a
        }
        studio.yearMedia = yearMedia
        return studio
    }


    suspend fun getAuthorDetails(author: Author): Author {
        fun query(page: Int = 0) = """ {
  Staff(id: ${author.id}) {
    ${staffInformation(page, ITEMS_PER_PAGE)}
    characters(page: $page,sort:FAVOURITES_DESC) {
      $standardPageInformation
      nodes{
        ${characterInformation(false)}
      }
    }
  }
}""".prepare()

        var hasNextPage = true
        val yearMedia = mutableMapOf<String, ArrayList<Media>>()
        var page = 0
        val characters = arrayListOf<Character>()
        while (hasNextPage) {
            page++
            val query = executeQuery<Query.Author>(
                query(page), force = true
            )?.data?.author
            author.age = query?.age
            author.yearsActive =
                if (query?.yearsActive?.isEmpty() == true) null else query?.yearsActive
            author.homeTown = if (query?.homeTown?.isBlank() == true) null else query?.homeTown
            author.height = query?.height?.format()
            if (page == 1) author.description = query?.description?.takeIf { it.isNotBlank() }
            author.dateOfDeath = if (query?.dateOfDeath?.toStringOrEmpty()
                    ?.isBlank() == true
            ) null else query?.dateOfDeath?.toStringOrEmpty()
            author.dateOfBirth = if (query?.dateOfBirth?.toStringOrEmpty()
                    ?.isBlank() == true
            ) null else query?.dateOfBirth?.toStringOrEmpty()
            hasNextPage = query?.staffMedia?.let {
                it.edges?.forEach { i ->
                    i.node?.apply {
                        val status = status.toString()
                        val year = startDate?.year?.toString() ?: "TBA"
                        val title = if (status != "CANCELLED") year else status
                        if (!yearMedia.containsKey(title))
                            yearMedia[title] = arrayListOf()
                        val media = Media(this)
                        media.relation = i.staffRole
                        yearMedia[title]?.add(media)
                    }
                }
                it.pageInfo?.hasNextPage == true
            } ?: false
            query?.characters?.let {
                it.nodes?.forEach { i ->
                    characters.add(
                        Character(
                            i.id,
                            i.name?.userPreferred,
                            i.image?.large,
                            i.image?.medium,
                            "",
                            false
                        )
                    )
                }
            }
        }

        if (yearMedia.contains("CANCELLED")) {
            val a = yearMedia["CANCELLED"]!!
            yearMedia.remove("CANCELLED")
            yearMedia["CANCELLED"] = a
        }
        author.character = characters
        author.yearMedia = yearMedia
        return author
    }

    suspend fun getReviews(
        mediaId: Int,
        page: Int = 1,
        sort: String = "SCORE_DESC"
    ): Query.ReviewsResponse? {
        return executeQuery<Query.ReviewsResponse>(
            """{Page(page:$page,perPage:10){$standardPageInformation reviews(mediaId:$mediaId,sort:$sort){id,mediaId,mediaType,summary,body(asHtml:true htmlVersion:2)rating,ratingAmount,userRating,score,private,siteUrl,createdAt,updatedAt,user{id,name,bannerImage avatar{medium,large}}}}}""",
            force = true
        )
    }

    suspend fun getUserProfile(id: Int): Query.UserProfileResponse? {
        return executeQuery<Query.UserProfileResponse>(
            """{followerPage:Page{followers(userId:$id){id}$standardPageInformation}followingPage:Page{following(userId:$id){id}$standardPageInformation}user:User(id:$id){id name about(asHtml:true htmlVersion:2)avatar{medium large}bannerImage isFollowing isFollower isFollowRequested privacy isBlocked favourites{anime{nodes{id coverImage{extraLarge large medium color}}}manga{nodes{id coverImage{extraLarge large medium color}}}characters{nodes{id name{first middle last full native alternative userPreferred}image{large medium}isFavourite}}staff{nodes{id name{first middle last full native alternative userPreferred}image{large medium}isFavourite}}studios{nodes{id name isFavourite}}}statistics{anime{count meanScore standardDeviation minutesWatched episodesWatched chaptersRead volumesRead}manga{count meanScore standardDeviation minutesWatched episodesWatched chaptersRead volumesRead}}siteUrl}}""",
            force = true
        )
    }

    suspend fun getUserProfile(username: String): Query.UserProfileResponse? {
        val id = getUserId(username) ?: return null
        return getUserProfile(id)
    }

    private suspend fun getUserId(username: String): Int? {
        return executeQuery<Query.User>(
            """{User(name:"$username"){id}}""",
            force = true
        )?.data?.user?.id
    }

    suspend fun getUserStatistics(id: Int, sort: String = "ID"): Query.StatisticsResponse? {
        return executeQuery<Query.StatisticsResponse>(
            """{User(id:$id){id name mediaListOptions{scoreFormat}statistics{anime{...UserStatistics}manga{...UserStatistics}}}}fragment UserStatistics on UserStatistics{count meanScore standardDeviation minutesWatched episodesWatched chaptersRead volumesRead formats(sort:$sort){count meanScore minutesWatched chaptersRead mediaIds format}statuses(sort:$sort){count meanScore minutesWatched chaptersRead mediaIds status}scores(sort:$sort){count meanScore minutesWatched chaptersRead mediaIds score}lengths(sort:$sort){count meanScore minutesWatched chaptersRead mediaIds length}releaseYears(sort:$sort){count meanScore minutesWatched chaptersRead mediaIds releaseYear}startYears(sort:$sort){count meanScore minutesWatched chaptersRead mediaIds startYear}genres(sort:$sort){count meanScore minutesWatched chaptersRead mediaIds genre}tags(sort:$sort){count meanScore minutesWatched chaptersRead mediaIds tag{id name}}countries(sort:$sort){count meanScore minutesWatched chaptersRead mediaIds country}voiceActors(sort:$sort){count meanScore minutesWatched chaptersRead mediaIds voiceActor{id name{first middle last full native alternative userPreferred}}characterIds}staff(sort:$sort){count meanScore minutesWatched chaptersRead mediaIds staff{id name{first middle last full native alternative userPreferred}}}studios(sort:$sort){count meanScore minutesWatched chaptersRead mediaIds studio{id name isAnimationStudio}}}""",
            force = true,
            show = true
        )
    }

    private fun userFavMediaQuery(anime: Boolean, id: Int): String {
        return """User(id:${id}){id favourites{${if (anime) "anime" else "manga"}(page:1){$standardPageInformation edges{favouriteOrder node{id idMal isAdult mediaListEntry{ progress private score(format:POINT_100) status } chapters isFavourite format episodes nextAiringEpisode{episode}meanScore isFavourite format startDate{year month day} title{english romaji userPreferred}type status(version:2)bannerImage coverImage{large}}}}}}"""
    }

    suspend fun userFollowing(id: Int): Query.Following? {
        return executeQuery<Query.Following>(
            """{Page {following(userId:${id},sort:[USERNAME]){id name avatar{large medium}bannerImage}}}""",
            force = true
        )
    }

    /**
     * The ids of everyone [id] follows, every page of them — [userFollowing] stops at the first 50.
     * Null when a page fails, so a partial list is never taken for the whole.
     */
    suspend fun followingIds(id: Int): Set<Int>? {
        val ids = HashSet<Int>()
        for (page in 1..MAX_FOLLOWING_PAGES) {
            val users = executeQuery<Query.Following>(
                """{Page(page:$page,perPage:50){following(userId:$id){id}}}""",
                force = true
            )?.data?.page?.following ?: return null
            users.mapTo(ids) { it.id }
            if (users.size < 50) break
        }
        return ids
    }

    suspend fun userFollowers(id: Int): Query.Follower? {
        return executeQuery<Query.Follower>(
            """{Page {followers(userId:${id},sort:[USERNAME]){id name avatar{large medium}bannerImage}}}""",
            force = true
        )
    }

    /**
     * The authenticated user's pending follow requests: the ones sent to them, or with [sent]
     * the ones they sent. AniList's paginated variants take no filters, only the page.
     */
    suspend fun followRequests(sent: Boolean, page: Int = 1): Query.FollowRequests? {
        val field = if (sent) "sentFollowRequests" else "followRequests"
        return executeQuery<Query.FollowRequests>(
            """{Page(page:$page,perPage:50){$standardPageInformation users:$field{id name avatar{large medium}bannerImage}}}""",
            force = true
        )
    }

    suspend fun initProfilePage(id: Int): Query.ProfilePageMedia? {
        return executeQuery<Query.ProfilePageMedia>(
            """{
            favoriteAnime:${userFavMediaQuery(true, id)}
            favoriteManga:${userFavMediaQuery(false, id)}
            }""".prepare(), force = true
        )
    }


    suspend fun getNotifications(
        id: Int,
        page: Int = 1,
        resetNotification: Boolean = true,
        type: Boolean? = null
    ): NotificationResponse? {
        // Every type that carries a media — the Media tab's badge counts those (see
        // NotificationReadState.anilistKey), so leaving one out strands its unread count.
        val typeIn =
            "type_in:[AIRING,RELATED_MEDIA_ADDITION,MEDIA_MERGE,MEDIA_DELETION,MEDIA_DATA_CHANGE]"
        val reset = if (resetNotification) "true" else "false"
        val res = executeQuery<NotificationResponse>(
            """{User(id:$id){unreadNotificationCount}Page(page:$page,perPage:$ITEMS_PER_PAGE){$standardPageInformation notifications(resetNotificationCount:$reset , ${if (type == true) typeIn else ""}){__typename...on AiringNotification{id,type,animeId,episode,contexts,createdAt,media{id,title{romaji,english,native,userPreferred}bannerImage,coverImage{medium,large}},}...on FollowingNotification{id,userId,type,context,createdAt,user{id,name,bannerImage,avatar{medium,large,}}}...on ActivityMessageNotification{id,userId,type,activityId,context,createdAt,message{id}user{id,name,bannerImage,avatar{medium,large,}}}...on ActivityMentionNotification{id,userId,type,activityId,context,createdAt,activity{__typename}user{id,name,bannerImage,avatar{medium,large,}}}...on ActivityReplyNotification{id,userId,type,activityId,context,createdAt,activity{__typename}user{id,name,bannerImage,avatar{medium,large,}}}...on ActivityReplySubscribedNotification{id,userId,type,activityId,context,createdAt,activity{__typename}user{id,name,bannerImage,avatar{medium,large,}}}...on ActivityLikeNotification{id,userId,type,activityId,context,createdAt,activity{__typename}user{id,name,bannerImage,avatar{medium,large,}}}...on ActivityReplyLikeNotification{id,userId,type,activityId,context,createdAt,activity{__typename}user{id,name,bannerImage,avatar{medium,large,}}}...on ThreadCommentMentionNotification{id,userId,type,commentId,context,createdAt,thread{id}comment{id}user{id,name,bannerImage,avatar{medium,large,}}}...on ThreadCommentReplyNotification{id,userId,type,commentId,context,createdAt,thread{id}comment{id}user{id,name,bannerImage,avatar{medium,large,}}}...on ThreadCommentSubscribedNotification{id,userId,type,commentId,context,createdAt,thread{id}comment{id}user{id,name,bannerImage,avatar{medium,large,}}}...on ThreadCommentLikeNotification{id,userId,type,commentId,context,createdAt,thread{id}comment{id}user{id,name,bannerImage,avatar{medium,large,}}}...on ThreadLikeNotification{id,userId,type,threadId,context,createdAt,thread{id}comment{id}user{id,name,bannerImage,avatar{medium,large,}}}...on RelatedMediaAdditionNotification{id,type,context,createdAt,media{id,title{romaji,english,native,userPreferred}bannerImage,coverImage{medium,large}}}...on MediaDataChangeNotification{id,type,mediaId,context,reason,createdAt,media{id,title{romaji,english,native,userPreferred}bannerImage,coverImage{medium,large}}}...on MediaMergeNotification{id,type,mediaId,deletedMediaTitles,context,reason,createdAt,media{id,title{romaji,english,native,userPreferred}bannerImage,coverImage{medium,large}}}...on MediaDeletionNotification{id,type,deletedMediaTitle,context,reason,createdAt,}...on FollowRequestNotification{id,userId,type,context,pending,createdAt,user{id,name,bannerImage,avatar{medium,large,}}}...on FollowRequestAcceptedNotification{id,userId,type,context,createdAt,user{id,name,bannerImage,avatar{medium,large,}}}}}}""",
            force = true
        )?.let { response ->
            // A kind this build has no fragment or card for (AniList adds them now and then)
            // arrives with its type unread; showing it would mean a blank card.
            val page = response.data.page
            val known = page.notifications.filter { NotificationType.of(it.notificationType) != null }
            if (known.size == page.notifications.size) response
            else response.copy(data = response.data.copy(page = page.copy(notifications = known)))
        }
        // The first unfiltered page is the only view that lines up with the server's unread
        // count (the newest N of *all* notifications), so it's where they get filed as unread.
        // The count is read before the reset above applies: AniList resolves the query's fields
        // in order, User before Page.
        if (res != null && page == 1 && type != true) {
            NotificationReadState.trackAnilist(
                res.data.page.notifications,
                res.data.user.unreadNotificationCount
            )
        }
        return res
    }

    suspend fun getFeed(
        userId: Int?,
        global: Boolean = false,
        page: Int = 1,
        activityId: Int? = null,
        /** Excludes one user's own posts from an `isFollowing` feed — see [WidgetData.fetchActivity]. */
        excludeUserId: Int? = null
    ): FeedResponse? {
        val filter = if (activityId != null) "id:$activityId,"
        else if (userId != null) "userId:$userId,"
        else if (global) "isFollowing:false,hasRepliesOrTypeText:true,"
        else "isFollowing:true,"
        val exclude = if (excludeUserId != null) "userId_not:$excludeUserId," else ""
        val typeIn =
            if (filter == "isFollowing:true,") "type_in:[TEXT,ANIME_LIST,MANGA_LIST,MEDIA_LIST]," else ""
        return executeQuery<FeedResponse>(
            """{Page(page:$page,perPage:$ITEMS_PER_PAGE){activities(${filter}${exclude}${typeIn}sort:ID_DESC){__typename ... on TextActivity{id userId type replyCount text(asHtml:true htmlVersion:2)siteUrl isLocked isSubscribed likeCount isLiked isPinned createdAt user{id name bannerImage avatar{medium large}}replies{id userId activityId text(asHtml:true htmlVersion:2)likeCount isLiked createdAt user{id name bannerImage avatar{medium large}}likes{id name bannerImage avatar{medium large}}}likes{id name bannerImage avatar{medium large}}}... on ListActivity{id userId type replyCount status progress siteUrl isLocked isSubscribed likeCount isLiked isPinned createdAt user{id name bannerImage avatar{medium large}}media{id title{english romaji native userPreferred}bannerImage coverImage{medium large}isAdult}replies{id userId activityId text(asHtml:true htmlVersion:2)likeCount isLiked createdAt user{id name bannerImage avatar{medium large}}likes{id name bannerImage avatar{medium large}}}likes{id name bannerImage avatar{medium large}}}... on MessageActivity{id recipientId messengerId type replyCount likeCount message(asHtml:true htmlVersion:2)isLocked isSubscribed isLiked isPrivate siteUrl createdAt recipient{id name bannerImage avatar{medium large}}messenger{id name bannerImage avatar{medium large}}replies{id userId activityId text(asHtml:true htmlVersion:2)likeCount isLiked createdAt user{id name bannerImage avatar{medium large}}likes{id name bannerImage avatar{medium large}}}likes{id name bannerImage avatar{medium large}}}}}}""",
            force = true
        )
    }

    suspend fun getReplies(
        activityId: Int,
        page: Int = 1
    ): ReplyResponse? {
        val query =
            """{Page(page:$page,perPage:50){activityReplies(activityId:$activityId){id userId activityId text(asHtml:true htmlVersion:2)likeCount isLiked createdAt user{id name bannerImage avatar{medium large}}likes{id name bannerImage avatar{medium large}}}}}"""
        return executeQuery(query, force = true)
    }

    private fun status(page: Int = 1): String {
        return """Page(page:$page,perPage:50){activities(isFollowing: true,type_in:[TEXT,ANIME_LIST,MANGA_LIST,MEDIA_LIST],sort:ID_DESC){__typename ... on TextActivity{id userId type replyCount text(asHtml:true htmlVersion:2)siteUrl isLocked isSubscribed replyCount likeCount isLiked createdAt user{id name bannerImage avatar{medium large}}likes{id name bannerImage avatar{medium large}}}... on ListActivity{id userId type replyCount status progress siteUrl isLocked isSubscribed replyCount likeCount isLiked isPinned createdAt user{id name bannerImage avatar{medium large}}media{id isAdult title{english romaji native userPreferred}bannerImage coverImage{extraLarge medium large}}likes{id name bannerImage avatar{medium large}}}... on MessageActivity{id type createdAt}}}"""
    }

    /**
     * The user's anime that have a next episode scheduled, soonest first.
     *
     * Carries the absolute airing time on [ani.dantotsu.media.anime.Anime.nextAiringEpisodeTime] as
     * well as the countdown. Widgets cache this, and a cached *remaining duration* is stale the moment
     * it is written — which is how the upcoming widget ended up counting down into negative days.
     *
     * Completed and dropped entries are left out: a finished show that starts re-airing is not what
     * anyone wants filling an upcoming list.
     */
    suspend fun getUpcomingAnime(id: String): List<Media> {
        val res = executeQuery<Query.MediaListCollection>(
            """{MediaListCollection(userId:$id,type:ANIME,status_in:[CURRENT,REPEATING,PLANNING,PAUSED]){lists{name entries{progress media{id,idMal,isAdult,isFavourite,status(version:2),type,episodes,title{userPreferred,romaji,english}coverImage{medium,large}nextAiringEpisode{episode,airingAt,timeUntilAiring}mediaListEntry{progress}}}}}}""",
            force = true
        )
        val list = mutableListOf<Media>()
        res?.data?.mediaListCollection?.lists?.forEach { listEntry ->
            listEntry.entries?.forEach { entry ->
                val apiMedia = entry.media ?: return@forEach
                val airing = apiMedia.nextAiringEpisode ?: return@forEach
                if (airing.timeUntilAiring == null) return@forEach
                runCatching {
                    Media(apiMedia).apply { anime?.nextAiringEpisodeTime = airing.airingAt?.toLong() }
                }.onSuccess { list.add(it) }
                    .onFailure { Logger.log("getUpcomingAnime: skipped ${apiMedia.id}: $it") }
            }
        }
        return list.distinctBy { it.id }.sortedBy { it.timeUntilAiring }
    }

    /**
     * The anime the user is currently watching or rewatching, with progress and MAL id.
     *
     * Feeds the waiting widget, which asks MALSync how many episodes are actually out for each of
     * these — AniList's own `nextAiringEpisode` only knows about broadcast schedules, so it says
     * nothing for anything already finished airing or streaming ahead of schedule.
     */
    suspend fun getWatchingAnime(id: String): List<Media> {
        val res = executeQuery<Query.MediaListCollection>(
            // isFavourite and status are not optional: Media's ApiMedia constructor reads isFavourite
            // with !! (Media.kt:123), so a query that leaves it out throws NPE per entry, and status
            // would otherwise be stringified from null into the literal "null".
            """{MediaListCollection(userId:$id,type:ANIME,status_in:[CURRENT,REPEATING]){lists{name entries{progress media{id,idMal,isAdult,isFavourite,status(version:2),type,episodes,title{userPreferred,romaji,english}coverImage{medium,large}nextAiringEpisode{episode,airingAt}mediaListEntry{progress}}}}}}""",
            force = true
        )
        val list = mutableListOf<Media>()
        res?.data?.mediaListCollection?.lists?.forEach { listEntry ->
            listEntry.entries?.forEach { entry ->
                val apiMedia = entry.media ?: return@forEach
                // Per entry, so one unexpected shape can't cost the whole list — a widget reading this
                // has nothing to fall back on but an error message.
                runCatching {
                    Media(apiMedia).apply {
                        anime?.nextAiringEpisodeTime = apiMedia.nextAiringEpisode?.airingAt?.toLong()
                        if (userProgress == null) userProgress = entry.progress
                    }
                }.onSuccess { list.add(it) }
                    .onFailure { Logger.log("getWatchingAnime: skipped ${apiMedia.id}: $it") }
            }
        }
        return list.distinctBy { it.id }
    }

    suspend fun isUserFav(
        favType: AnilistMutations.FavType,
        id: Int
    ): Boolean {   //anilist isFavourite is broken, so we need to check it manually
        val res = getUserProfile(Anilist.userid ?: return false)
        return when (favType) {
            AnilistMutations.FavType.ANIME -> res?.data?.user?.favourites?.anime?.nodes?.any { it.id == id }
                ?: false

            AnilistMutations.FavType.MANGA -> res?.data?.user?.favourites?.manga?.nodes?.any { it.id == id }
                ?: false

            AnilistMutations.FavType.CHARACTER -> res?.data?.user?.favourites?.characters?.nodes?.any { it.id == id }
                ?: false

            AnilistMutations.FavType.STAFF -> res?.data?.user?.favourites?.staff?.nodes?.any { it.id == id }
                ?: false

            AnilistMutations.FavType.STUDIO -> res?.data?.user?.favourites?.studios?.nodes?.any { it.id == id }
                ?: false
        }
    }

    companion object {
        const val ITEMS_PER_PAGE = 25
    }
}
