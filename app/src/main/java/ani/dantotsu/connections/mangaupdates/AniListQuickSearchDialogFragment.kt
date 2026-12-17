package ani.dantotsu.connections.mangaupdates

import android.content.Context
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.ArrayAdapter
import androidx.appcompat.widget.ListPopupWindow
import androidx.core.content.ContextCompat
import androidx.core.math.MathUtils.clamp
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.GridLayoutManager
import ani.dantotsu.BottomSheetDialogFragment
import ani.dantotsu.R
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.databinding.BottomSheetSourceSearchBinding
import ani.dantotsu.loadImage
import ani.dantotsu.media.Media
import ani.dantotsu.media.MediaDetailsActivity
import ani.dantotsu.px
import ani.dantotsu.parsers.ShowResponse
import ani.dantotsu.settings.ExtensionMediaLinker
import ani.dantotsu.stripSpansOnPaste
import ani.dantotsu.util.hideEmptyState
import ani.dantotsu.util.showError
import ani.dantotsu.util.showNoResults
import eu.kanade.tachiyomi.animesource.model.SAnime
import eu.kanade.tachiyomi.source.model.SManga
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import androidx.recyclerview.widget.RecyclerView
import android.content.Intent
import ani.dantotsu.media.withPressFeedback

class AniListQuickSearchDialogFragment : BottomSheetDialogFragment() {

    private var _binding: BottomSheetSourceSearchBinding? = null
    private val binding get() = _binding!!

    private var searched = false
    private var searchJob: Job? = null
    private var searchWatchdog: Runnable? = null
    private var titleOptions: List<String> = emptyList()

    companion object {
        private const val ARG_TITLES = "titles"
        private const val ARG_REQUEST_KEY = "request_key"
        private const val ARG_TYPE = "type"
        private const val ARG_EXT_PKG = "ext_pkg"
        private const val ARG_EXT_LANG = "ext_lang"
        private const val ARG_EXT_MANGA = "ext_manga"
        private const val ARG_EXT_ANIME = "ext_anime"
        private const val ARG_EXT_NOVEL = "ext_novel"
        const val TYPE_MANGA = "MANGA"
        const val TYPE_ANIME = "ANIME"

        /**
         * Novels are manga on AniList — there is no separate media type, only `format: NOVEL`.
         * So this queries MANGA and keeps the novel formats, which is what a light novel source
         * is looking for; the manga volumes of the same series are noise here.
         */
        const val TYPE_NOVEL = "NOVEL"

        fun newInstance(
            titles: ArrayList<String>,
            requestKey: String? = null,
            type: String = TYPE_MANGA,
            extensionPkg: String? = null,
            extensionLangIndex: Int = 0,
            sManga: SManga? = null,
            sAnime: SAnime? = null,
            novel: ShowResponse? = null,
        ): AniListQuickSearchDialogFragment {
            return AniListQuickSearchDialogFragment().apply {
                arguments = Bundle().apply {
                    putStringArrayList(ARG_TITLES, titles)
                    if (!requestKey.isNullOrBlank()) putString(ARG_REQUEST_KEY, requestKey)
                    putString(ARG_TYPE, type)
                    if (extensionPkg != null) {
                        putString(ARG_EXT_PKG, extensionPkg)
                        putInt(ARG_EXT_LANG, extensionLangIndex)
                        if (sManga != null) putSerializable(ARG_EXT_MANGA, sManga)
                        if (sAnime != null) putSerializable(ARG_EXT_ANIME, sAnime)
                        if (novel != null) putSerializable(ARG_EXT_NOVEL, novel)
                    }
                }
            }
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = BottomSheetSourceSearchBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val imm = requireActivity().getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager

        binding.mediaListProgressBar.visibility = View.GONE
        binding.mediaListLayout.visibility = View.VISIBLE
        binding.searchRecyclerView.visibility = View.GONE
        binding.searchProgress.visibility = View.GONE
        binding.searchSourceTitle.text = getString(R.string.anilist)

        titleOptions = (arguments?.getStringArrayList(ARG_TITLES) ?: arrayListOf())
            .mapNotNull { it.trim().takeIf(String::isNotBlank) }
            .distinctBy { it.lowercase(Locale.ROOT) }

        val firstTitle = titleOptions.firstOrNull().orEmpty()
        binding.searchBarText.setText(firstTitle)

        val requestKey = arguments?.getString(ARG_REQUEST_KEY)
        val requestedType = arguments?.getString(ARG_TYPE) ?: TYPE_MANGA
        val isAnime = requestedType == TYPE_ANIME
        val isNovel = requestedType == TYPE_NOVEL
        // AniList only knows ANIME and MANGA; NOVEL is a format within MANGA.
        val searchType = if (isNovel) TYPE_MANGA else requestedType

        fun search(queryOverride: String? = null) {
            if (searchJob?.isActive == true) return
            binding.searchBarText.clearFocus()
            binding.searchBarText.windowToken?.let { token ->
                imm.hideSoftInputFromWindow(token, 0)
            }
            searchJob = viewLifecycleOwner.lifecycleScope.launch {
                val query = queryOverride ?: binding.searchBarText.text?.toString().orEmpty()
                if (query.isBlank()) return@launch

                binding.searchProgressContainer.visibility = View.VISIBLE
                binding.searchRecyclerView.visibility = View.GONE
                binding.searchEmptyState.hideEmptyState()

                searchWatchdog?.let { _binding?.searchProgress?.removeCallbacks(it) }
                searchWatchdog = Runnable {
                    val b = _binding ?: return@Runnable
                    b.searchProgressContainer.visibility = View.GONE
                    b.searchRecyclerView.visibility = View.VISIBLE
                    b.searchRecyclerView.adapter = null
                    searchJob?.cancel()
                }
                _binding?.searchProgress?.postDelayed(searchWatchdog, 12_000L)

                var results: List<Media>? = null
                var timedOut = false
                var lastError: Throwable? = null
                try {
                    results = withContext(Dispatchers.IO) {
                        val response = kotlinx.coroutines.withTimeoutOrNull(10_000L) {
                            Anilist.query.searchAniManga(
                                type = searchType,
                                page = 1,
                                perPage = 25,
                                search = query
                            )
                        }
                        if (response == null) {
                            timedOut = true
                            emptyList()
                        } else if (isAnime) {
                            response.results.filter { media ->
                                val format = media.format?.uppercase(Locale.ROOT)
                                val isAnimeLike = media.anime != null || format == "TV" || format == "MOVIE" ||
                                        format == "OVA" || format == "ONA" || format == "SPECIAL" || format == "MUSIC"
                                isAnimeLike && media.manga == null
                            }
                        } else if (isNovel) {
                            response.results.filter { media ->
                                val format = media.format?.uppercase(Locale.ROOT)
                                (format == "NOVEL" || format == "LIGHT_NOVEL") && media.anime == null
                            }
                        } else {
                            // Novels share AniList's MANGA type: only their format sets them apart.
                            response.results.filter { media ->
                                val format = media.format?.uppercase(Locale.ROOT)
                                val isMangaLike = media.manga != null || format == "MANGA" || format == "ONE_SHOT"
                                isMangaLike && media.anime == null && format != "NOVEL" && format != "LIGHT_NOVEL"
                            }
                        }
                    }
                } catch (e: Throwable) {
                    lastError = e
                    results = null
                } finally {
                    val b = _binding
                    searchWatchdog?.let { b?.searchProgress?.removeCallbacks(it) }
                    searchWatchdog = null
                    searchJob = null
                    if (b != null) {
                        b.searchProgressContainer.visibility = View.GONE

                        if (!results.isNullOrEmpty()) {
                            val mutableResults = ArrayList(results)
                            b.searchRecyclerView.visibility = View.VISIBLE
                            b.searchRecyclerView.adapter = QuickResultsAdapter(mutableResults) { media ->
                                if (!requestKey.isNullOrBlank()) {
                                    parentFragmentManager.setFragmentResult(
                                        requestKey,
                                        Bundle().apply {
                                            putInt("mediaId", media.id)
                                            putString("title", media.userPreferredName.ifBlank { media.mainName() })
                                            putString("cover", media.cover)
                                        }
                                    )
                                    dismiss()
                                } else {
                                    applyExtensionLink(media.id)
                                    startActivity(
                                        Intent(requireContext(), MediaDetailsActivity::class.java)
                                            .putExtra("mediaId", media.id)
                                    )
                                }
                            }
                            b.searchRecyclerView.layoutManager = GridLayoutManager(
                                requireActivity(),
                                clamp(requireActivity().resources.displayMetrics.widthPixels / 124f.px, 1, 4)
                            )
                            b.searchEmptyState.hideEmptyState()
                        } else {
                            b.searchRecyclerView.visibility = View.GONE
                            b.searchRecyclerView.adapter = null
                            when {
                                timedOut -> b.searchEmptyState.showError(getString(R.string.search_timeout))
                                results == null -> b.searchEmptyState.showError(lastError)
                                else -> b.searchEmptyState.showNoResults()
                            }
                        }
                    }
                }
            }
        }

        binding.searchBar.setEndIconOnClickListener {
            if (titleOptions.size <= 1) return@setEndIconOnClickListener

            val adapter = ArrayAdapter(requireContext(), R.layout.item_titles_dropdown, titleOptions)
            val popup = ListPopupWindow(requireContext())
            popup.anchorView = binding.searchBarText
            popup.setAdapter(adapter)
            popup.isModal = true

            binding.searchBar.post {
                popup.width = binding.searchBar.width
                popup.verticalOffset = binding.searchBar.height
                popup.setBackgroundDrawable(
                    ContextCompat.getDrawable(requireContext(), R.drawable.dropdown_background)
                )
                popup.show()
            }

            popup.setOnItemClickListener { _, _, position, _ ->
                val selected = titleOptions[position]
                binding.searchBarText.setText(selected)
                popup.dismiss()
                search(selected)
            }
        }

        binding.searchBarText.stripSpansOnPaste()
        binding.searchBarText.setOnEditorActionListener { _, actionId, _ ->
            when (actionId) {
                EditorInfo.IME_ACTION_SEARCH -> {
                    search()
                    true
                }
                else -> false
            }
        }

        binding.searchCancelButton.setOnClickListener {
            searchJob?.cancel()
            searchWatchdog?.let { binding.searchProgress.removeCallbacks(it) }
            searchWatchdog = null
            searchJob = null
            binding.searchProgressContainer.visibility = View.GONE
            binding.searchRecyclerView.visibility = View.VISIBLE
            binding.searchRecyclerView.adapter = null
        }

        if (!searched) {
            searched = true
            val first = titleOptions.firstOrNull()
            if (!first.isNullOrBlank()) search(first)
        }
    }

    @Suppress("DEPRECATION")
    private fun applyExtensionLink(mediaId: Int) {
        val args = arguments ?: return
        val pkg = args.getString(ARG_EXT_PKG) ?: return
        val lang = args.getInt(ARG_EXT_LANG, 0)
        val sManga = args.getSerializable(ARG_EXT_MANGA) as? SManga
        val sAnime = args.getSerializable(ARG_EXT_ANIME) as? SAnime
        val novel = args.getSerializable(ARG_EXT_NOVEL) as? ShowResponse
        when {
            sManga != null -> ExtensionMediaLinker.linkMangaMedia(mediaId, pkg, lang, sManga)
            sAnime != null -> ExtensionMediaLinker.linkAnimeMedia(mediaId, pkg, lang, sAnime)
            novel != null -> ExtensionMediaLinker.linkNovelMedia(mediaId, pkg, novel)
        }
    }

    override fun onDestroyView() {
        try {
            searchJob?.cancel()
            searchWatchdog?.let { _binding?.searchProgress?.removeCallbacks(it) }
        } catch (_: Throwable) {
        }
        searchWatchdog = null
        _binding = null
        super.onDestroyView()
    }

    private inner class QuickResultsAdapter(
        private val list: List<Media>,
        private val onClick: (Media) -> Unit
    ) : RecyclerView.Adapter<ani.dantotsu.media.MediaCardHolder>() {

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
            ani.dantotsu.media.MediaCardHolder(parent.context)

        override fun onBindViewHolder(holder: ani.dantotsu.media.MediaCardHolder, position: Int) {
            val media = list[position]
            val novel = media.format.equals("NOVEL", ignoreCase = true)
            holder.show(
                ani.dantotsu.media.MediaCardModel(
                    cover = media.cover,
                    coverTransition = null,
                    title = media.userPreferredName.ifBlank { media.mainName() },
                    score = ((media.meanScore ?: 0) / 10.0).toString(),
                    progress = null,
                    total = "",
                    typeLabel = if (novel) getString(R.string.novel) else null,
                    typeIcon = R.drawable.ic_round_book_24,
                    // The View card never set its dot, so every result showed one; now only those
                    // still coming out do.
                    airing = when {
                        ani.dantotsu.connections.anilist.api.isHiatusStatus(media.status) -> ani.dantotsu.media.Airing.HIATUS
                        ani.dantotsu.connections.anilist.api.isReleasingStatus(media.status) -> ani.dantotsu.media.Airing.ONGOING
                        else -> null
                    },
                ),
                onClick = { onClick(media) },
            )
        }

        override fun getItemCount(): Int = list.size
    }
}
