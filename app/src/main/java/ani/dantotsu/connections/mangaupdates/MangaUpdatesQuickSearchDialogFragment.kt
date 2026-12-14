package ani.dantotsu.connections.mangaupdates

import android.content.Context
import android.content.Intent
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
import ani.dantotsu.databinding.BottomSheetSourceSearchBinding
import ani.dantotsu.media.MangaUpdatesSearchAdapter
import ani.dantotsu.parsers.ShowResponse
import ani.dantotsu.px
import ani.dantotsu.stripSpansOnPaste
import ani.dantotsu.util.hideEmptyState
import ani.dantotsu.util.showError
import ani.dantotsu.util.showNoResults
import eu.kanade.tachiyomi.source.model.SManga
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.Serializable
import java.util.Locale

class MangaUpdatesQuickSearchDialogFragment : BottomSheetDialogFragment() {

    private var _binding: BottomSheetSourceSearchBinding? = null
    private val binding get() = _binding!!

    private var searched = false
    private var searchJob: Job? = null
    private var searchWatchdog: Runnable? = null
    private var titleOptions: List<String> = emptyList()

    companion object {
        private const val ARG_TITLES = "titles"
        private const val ARG_EXT_PKG = "ext_pkg"
        private const val ARG_EXT_LANG = "ext_lang"
        private const val ARG_EXT_MANGA = "ext_manga"
        private const val ARG_EXT_NOVEL = "ext_novel"
        private const val ARG_NOVELS = "novels"

        /**
         * [novels]: whether the series looked for is a novel, so only novels are listed, or
         * comics, so novels are left out. Unsaid, it's a novel when [novel] is given.
         */
        fun newInstance(
            titles: ArrayList<String>,
            extensionPkg: String? = null,
            extensionLangIndex: Int = 0,
            sManga: SManga? = null,
            novel: ShowResponse? = null,
            novels: Boolean = novel != null,
        ): MangaUpdatesQuickSearchDialogFragment {
            return MangaUpdatesQuickSearchDialogFragment().apply {
                arguments = Bundle().apply {
                    putStringArrayList(ARG_TITLES, titles)
                    putBoolean(ARG_NOVELS, novels)
                    if (extensionPkg != null) {
                        putString(ARG_EXT_PKG, extensionPkg)
                        putInt(ARG_EXT_LANG, extensionLangIndex)
                        if (sManga != null) putSerializable(ARG_EXT_MANGA, sManga)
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
        binding.searchSourceTitle.text = getString(R.string.mu_series_search)

        titleOptions = (arguments?.getStringArrayList(ARG_TITLES) ?: arrayListOf())
            .mapNotNull { it.trim().takeIf(String::isNotBlank) }
            .distinctBy { it.lowercase(Locale.ROOT) }

        val firstTitle = titleOptions.firstOrNull().orEmpty()
        binding.searchBarText.setText(firstTitle)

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

                searchWatchdog?.let { binding.searchProgress.removeCallbacks(it) }
                searchWatchdog = Runnable {
                    val b = _binding ?: return@Runnable
                    b.searchProgressContainer.visibility = View.GONE
                    b.searchRecyclerView.visibility = View.VISIBLE
                    b.searchRecyclerView.adapter = null
                    searchJob?.cancel()
                }
                binding.searchProgress.postDelayed(searchWatchdog, 12_000L)

                var response: MUSearchResponse? = null
                var timedOut = false
                var lastError: Throwable? = null
                try {
                    response = withContext(Dispatchers.IO) {
                        kotlinx.coroutines.withTimeoutOrNull(10_000L) {
                            MangaUpdates.searchSeries(query)
                        }
                    }
                    if (response == null) timedOut = true
                } catch (e: Throwable) {
                    lastError = e
                    response = null
                } finally {
                    val b = _binding
                    searchWatchdog?.let { b?.searchProgress?.removeCallbacks(it) }
                    searchWatchdog = null
                    searchJob = null
                    if (b == null) return@launch
                    b.searchProgressContainer.visibility = View.GONE

                    // MangaUpdates lists novels and comics together: keep the kind looked for.
                    val novels = arguments?.getBoolean(ARG_NOVELS) == true
                    val results = response?.results.orEmpty()
                        .filter { isMuNovelType(it.record?.type) == novels }
                    if (results.isNotEmpty()) {
                        b.searchRecyclerView.visibility = View.VISIBLE
                        b.searchRecyclerView.adapter = MangaUpdatesSearchAdapter(results) { selected ->
                            val muMedia = selected.toMUMedia()
                            if (muMedia != null) {
                                val intent = Intent(requireContext(), MUMediaDetailsActivity::class.java)
                                    .putExtra("muMedia", muMedia as Serializable)
                                val args = arguments
                                val pkg = args?.getString(ARG_EXT_PKG)
                                if (pkg != null) {
                                    intent.putExtra(MUMediaDetailsActivity.EXTRA_EXT_PKG, pkg)
                                    intent.putExtra(MUMediaDetailsActivity.EXTRA_EXT_LANG, args.getInt(ARG_EXT_LANG, 0))
                                    @Suppress("DEPRECATION")
                                    val sManga = args.getSerializable(ARG_EXT_MANGA) as? SManga
                                    if (sManga != null) intent.putExtra(MUMediaDetailsActivity.EXTRA_EXT_MANGA, sManga as Serializable)
                                    @Suppress("DEPRECATION")
                                    val novel = args.getSerializable(ARG_EXT_NOVEL) as? ShowResponse
                                    if (novel != null) intent.putExtra(MUMediaDetailsActivity.EXTRA_EXT_NOVEL, novel as Serializable)
                                }
                                startActivity(intent)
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
                            response == null -> b.searchEmptyState.showError(lastError)
                            else -> b.searchEmptyState.showNoResults()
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

    override fun onDestroyView() {
        searchJob?.cancel()
        searchWatchdog?.let { _binding?.searchProgress?.removeCallbacks(it) }
        searchWatchdog = null
        _binding = null
        super.onDestroyView()
    }
}
