package ani.dantotsu.media

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import ani.dantotsu.R
import ani.dantotsu.connections.comick.ComickApi
import ani.dantotsu.connections.comick.ComickComment
import ani.dantotsu.databinding.FragmentComickCommentsBinding
import ani.dantotsu.databinding.ItemComickCommentBinding
import ani.dantotsu.media.comments.UnitComments
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The comments on a Comick entry or one of its chapters/episodes: in [ComickCommentsBottomSheet],
 * or as a tab of [ani.dantotsu.media.comments.UnitCommentsSheet].
 *
 * Read-only: posting, voting and replying all need a Comick account, which the app doesn't carry,
 * so what's here is what the site shows to a signed-out reader. Replies arrive nested in their
 * parent and are laid out under it rather than fetched separately.
 *
 * Given a HID it loads straight away; given a series and a chapter or episode number instead, it
 * first finds that chapter on Comick ([UnitComments.findComickUnit]).
 */
class ComickCommentsFragment : Fragment() {

    private var _binding: FragmentComickCommentsBinding? = null
    private val binding get() = _binding!!

    private val adapter = CommentAdapter()
    private var sort = ComickApi.COMMENT_SORT_TOP

    /** Known from the start, or once the lookup has found it. */
    private var hid: String? = null
    private val isChapter get() = requireArguments().getBoolean(ARG_IS_CHAPTER)

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?,
    ): View {
        _binding = FragmentComickCommentsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val args = requireArguments()
        val heading = args.getString(ARG_HEADING).orEmpty()
        binding.comickCommentsTitle.text = heading.ifBlank { getString(R.string.comick_comments) }
        binding.comickCommentsList.layoutManager = LinearLayoutManager(requireContext())
        binding.comickCommentsList.adapter = adapter

        binding.comickCommentsSort.setOnClickListener {
            sort = if (sort == ComickApi.COMMENT_SORT_TOP) ComickApi.COMMENT_SORT_NEWEST
            else ComickApi.COMMENT_SORT_TOP
            binding.comickCommentsSort.setText(
                if (sort == ComickApi.COMMENT_SORT_TOP) R.string.comick_comments_sort_top
                else R.string.comick_comments_sort_newest
            )
            if (hid != null) load()
        }

        // One height throughout: the spinner, the list and "no comments" all show in the same
        // area, so the sheet doesn't grow and shrink as the answer lands. Wrapping its content,
        // a long thread opened as a full-screen wall and an empty chapter as a sliver. In a host
        // that sizes it, it takes the room the host gives.
        if (args.getBoolean(ARG_FILL)) {
            binding.root.updateLayoutParams<ViewGroup.LayoutParams> {
                height = ViewGroup.LayoutParams.MATCH_PARENT
            }
            binding.comickCommentsBody.updateLayoutParams<LinearLayout.LayoutParams> {
                height = 0
                weight = 1f
            }
        } else {
            binding.comickCommentsBody.updateLayoutParams<ViewGroup.LayoutParams> {
                height = (resources.displayMetrics.heightPixels * 0.6f).toInt()
            }
        }

        hid = args.getString(ARG_HID)
        if (hid != null) load() else lookUp()
    }

    /** The series' chapter (or episode) on Comick first; then its comments. */
    private fun lookUp() {
        val args = requireArguments()
        showLoading()
        viewLifecycleOwner.lifecycleScope.launch {
            val (seriesFound, unitHid) = withContext(Dispatchers.IO) {
                UnitComments.findComickUnit(
                    anilistId = args.getInt(ARG_ANILIST_ID),
                    malId = args.getInt(ARG_MAL_ID, -1).takeIf { it >= 0 },
                    titles = args.getStringArrayList(ARG_TITLES).orEmpty(),
                    isAnime = args.getBoolean(ARG_IS_ANIME),
                    number = args.getString(ARG_NUMBER).orEmpty(),
                )
            }
            if (_binding == null) return@launch
            if (unitHid == null) {
                showEmpty(
                    if (seriesFound) R.string.comick_unit_not_found
                    else R.string.comick_series_not_found
                )
                return@launch
            }
            hid = unitHid
            load()
        }
    }

    private fun load() {
        val hid = hid ?: return
        showLoading()
        viewLifecycleOwner.lifecycleScope.launch {
            val page = withContext(Dispatchers.IO) {
                if (isChapter) ComickApi.getChapterComments(hid, sort)
                else ComickApi.getComicComments(hid, sort)
            }
            if (_binding == null) return@launch
            val comments = page?.comments.orEmpty()
            binding.comickCommentsProgress.isVisible = false
            adapter.submit(comments)
            if (comments.isEmpty()) showEmpty(R.string.comick_no_comments)
            binding.comickCommentsList.isVisible = comments.isNotEmpty()
            binding.comickCommentsSubtitle.text = resources.getQuantityString(
                R.plurals.comick_comment_count, page?.total ?: comments.size, page?.total ?: comments.size
            )
        }
    }

    private fun showLoading() {
        binding.comickCommentsProgress.isVisible = true
        binding.comickCommentsEmptyContainer.isVisible = false
        binding.comickCommentsList.isVisible = false
    }

    private fun showEmpty(message: Int) {
        binding.comickCommentsProgress.isVisible = false
        binding.comickCommentsList.isVisible = false
        binding.comickCommentsEmpty.setText(message)
        binding.comickCommentsEmptyContainer.isVisible = true
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    /** A comment and how deep it sits, so replies can be indented under what they answer. */
    private data class Row(val comment: ComickComment, val depth: Int)

    private inner class CommentAdapter : RecyclerView.Adapter<CommentHolder>() {
        private var rows: List<Row> = emptyList()

        fun submit(comments: List<ComickComment>) {
            rows = comments.flatMap { comment ->
                listOf(Row(comment, 0)) +
                    comment.other_comments.orEmpty().map { Row(it, 1) }
            }
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = CommentHolder(
            ItemComickCommentBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        )

        override fun getItemCount() = rows.size

        override fun onBindViewHolder(holder: CommentHolder, position: Int) =
            holder.bind(rows[position])
    }

    private inner class CommentHolder(private val bind: ItemComickCommentBinding) :
        RecyclerView.ViewHolder(bind.root) {
        fun bind(row: Row) = ComickCommentViews.bind(bind, row.comment, row.depth)
    }

    companion object {
        private const val ARG_HID = "hid"
        private const val ARG_IS_CHAPTER = "isChapter"
        private const val ARG_HEADING = "heading"
        private const val ARG_FILL = "fill"
        private const val ARG_ANILIST_ID = "anilistId"
        private const val ARG_MAL_ID = "malId"
        private const val ARG_TITLES = "titles"
        private const val ARG_IS_ANIME = "isAnime"
        private const val ARG_NUMBER = "number"

        /** The comments on [hid]: the entry itself, or with [isChapter] one chapter or episode. */
        fun forHid(hid: String, isChapter: Boolean, heading: String) = ComickCommentsFragment().apply {
            arguments = Bundle().apply {
                putString(ARG_HID, hid)
                putBoolean(ARG_IS_CHAPTER, isChapter)
                putString(ARG_HEADING, heading)
            }
        }

        /**
         * The comments on chapter (or episode) [number] of an AniList series, found on Comick
         * first. Fills the height its host gives it.
         */
        fun forUnit(
            anilistId: Int,
            malId: Int?,
            titles: List<String>,
            isAnime: Boolean,
            number: String,
            heading: String,
        ) = ComickCommentsFragment().apply {
            arguments = Bundle().apply {
                putBoolean(ARG_IS_CHAPTER, true)
                putString(ARG_HEADING, heading)
                putBoolean(ARG_FILL, true)
                putInt(ARG_ANILIST_ID, anilistId)
                putInt(ARG_MAL_ID, malId ?: -1)
                putStringArrayList(ARG_TITLES, ArrayList(titles))
                putBoolean(ARG_IS_ANIME, isAnime)
                putString(ARG_NUMBER, number)
            }
        }
    }
}
