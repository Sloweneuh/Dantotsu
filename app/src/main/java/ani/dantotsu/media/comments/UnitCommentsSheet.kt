package ani.dantotsu.media.comments

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import androidx.fragment.app.Fragment
import ani.dantotsu.BottomSheetDialogFragment
import ani.dantotsu.databinding.BottomSheetUnitCommentsBinding
import ani.dantotsu.databinding.LayoutCommentInputBinding
import ani.dantotsu.media.ComickCommentsFragment

/**
 * The comments on what's being watched or read, from the player and the reader: Dantotsu's own (the
 * series' [CommentsFragment], as on the details page) and Comick's (the chapter or episode's page
 * there, [ComickCommentsFragment]), one tab each. A tab shows only where its place is available;
 * with just one, there's no switch at all. Each loads the first time it's opened.
 *
 * Over the player, the video is left playing and in view above it.
 */
class UnitCommentsSheet : BottomSheetDialogFragment(), CommentsHost {

    private var _binding: BottomSheetUnitCommentsBinding? = null
    private val binding get() = _binding!!

    override val commentBox: LayoutCommentInputBinding get() = binding.commentBox

    override val opensExpanded = true

    private var showingComick = false

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        // In the activity's theme, not the sheet dialog's: that one makes ?android:colorBackground a
        // lighter surface, while the comments page inside (a child fragment) paints the activity's —
        // the two showed as a grey frame around the list.
        _binding = BottomSheetUnitCommentsBinding.inflate(
            LayoutInflater.from(requireActivity()), container, false
        )
        // The box's own bar colour belongs on the details page, above its tab bar; here it would
        // be another band. The field keeps its outline.
        binding.commentBox.root.background = null
        return binding.root
    }

    /**
     * As tall as the room under the video, so the episode stays in sight while reading; with no
     * room given (the reader, the player in landscape), most of the screen. Fixed from the first
     * frame: the lists only take what's left over, so a sheet left to size itself opened at one
     * height and jumped once the comments, or "no comments", came in.
     */
    private fun applyHeight() {
        val height = requireArguments().getInt(ARG_HEIGHT).takeIf { it > 0 }
            ?: (resources.displayMetrics.heightPixels * DEFAULT_HEIGHT_FRACTION).toInt()
        val params = binding.root.layoutParams
            ?: ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, height)
        if (params.height != height) {
            params.height = height
            binding.root.layoutParams = params
        }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        applyHeight()
        val args = requireArguments()
        // The keyboard pushes the comment box up rather than covering it.
        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { v, insets ->
            val ime = insets.getInsets(WindowInsetsCompat.Type.ime()).bottom
            val nav = insets.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom
            v.updatePadding(bottom = maxOf(ime, nav))
            insets
        }

        val dantotsu = args.getBoolean(ARG_DANTOTSU)
        val comick = args.getBoolean(ARG_COMICK)
        binding.unitCommentsSource.isVisible = dantotsu && comick
        binding.unitCommentsDantotsu.setOnClickListener { show(comick = false) }
        binding.unitCommentsComick.setOnClickListener { show(comick = true) }
        show(
            comick = savedInstanceState?.getBoolean(STATE_COMICK) ?: !dantotsu
        )
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(STATE_COMICK, showingComick)
    }

    private fun show(comick: Boolean) {
        showingComick = comick
        // The segments are lit through their alpha; see ChoiceToggleButton.
        binding.unitCommentsDantotsu.alpha = if (comick) 0.33f else 1f
        binding.unitCommentsComick.alpha = if (comick) 1f else 0.33f
        binding.unitCommentsDantotsuContainer.isVisible = !comick
        binding.unitCommentsComickContainer.isVisible = comick
        // Comick's are read-only: the box only writes Dantotsu comments.
        binding.commentBox.root.isVisible = !comick
        if (comick) addOnce(binding.unitCommentsComickContainer.id, TAG_COMICK) { comickFragment() }
        else addOnce(binding.unitCommentsDantotsuContainer.id, TAG_DANTOTSU) { dantotsuFragment() }
    }

    private fun addOnce(containerId: Int, tag: String, make: () -> Fragment) {
        if (childFragmentManager.findFragmentByTag(tag) != null) return
        childFragmentManager.beginTransaction().add(containerId, make(), tag).commit()
    }

    private fun dantotsuFragment(): Fragment {
        val args = requireArguments()
        return CommentsFragment().apply {
            arguments = Bundle().apply {
                putInt("mediaId", args.getInt(ARG_MEDIA_ID))
                putString("mediaName", args.getString(ARG_MEDIA_NAME))
                // Named by the tabs above, or alone the sheet's only content: the page's own
                // title would repeat one or the other.
                putBoolean(CommentsFragment.ARG_SHOW_TITLE, !args.getBoolean(ARG_COMICK))
                args.getInt(ARG_TAG, -1).takeIf { it >= 0 }?.let {
                    putInt(CommentsFragment.ARG_POST_TAG, it)
                    if (args.getBoolean(ARG_FILTER)) putInt(CommentsFragment.ARG_FILTER_TAG, it)
                }
            }
        }
    }

    private fun comickFragment(): Fragment {
        val args = requireArguments()
        return ComickCommentsFragment.forUnit(
            anilistId = args.getInt(ARG_MEDIA_ID),
            malId = args.getInt(ARG_MAL_ID, -1).takeIf { it >= 0 },
            titles = args.getStringArrayList(ARG_TITLES).orEmpty(),
            isAnime = args.getBoolean(ARG_IS_ANIME),
            number = args.getString(ARG_NUMBER).orEmpty(),
            heading = args.getString(ARG_HEADING).orEmpty(),
        )
    }

    /**
     * No dim at all: over the player the video stays as it is, being still what's watched. Taken
     * off the window as the dialog is made — lowering the amount once it was showing left the
     * video washed out behind the sheet.
     */
    override fun onCreateDialog(savedInstanceState: Bundle?): android.app.Dialog =
        super.onCreateDialog(savedInstanceState).apply {
            window?.clearFlags(android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            window?.setDimAmount(0f)
        }

    override fun onStart() {
        super.onStart()
        dialog?.window?.apply {
            clearFlags(android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            setDimAmount(0f)
        }
        // The sheet's own surface would show as a band in another colour above the page: the
        // layout draws the sheet, rounded corners and all.
        (requireView().parent as? View)?.background = null
        // Again here: the sheet's container hands the view fresh layout params when it takes it in.
        applyHeight()
    }

    override fun onDestroyView() {
        _binding = null
        super.onDestroyView()
    }

    companion object {
        const val TAG = "unit_comments"
        private const val TAG_DANTOTSU = "dantotsu"
        private const val TAG_COMICK = "comick"
        private const val STATE_COMICK = "showingComick"
        private const val DEFAULT_HEIGHT_FRACTION = 0.75f

        private const val ARG_MEDIA_ID = "mediaId"
        private const val ARG_MEDIA_NAME = "mediaName"
        private const val ARG_MAL_ID = "malId"
        private const val ARG_TITLES = "titles"
        private const val ARG_IS_ANIME = "isAnime"
        private const val ARG_NUMBER = "number"
        private const val ARG_HEADING = "heading"
        private const val ARG_TAG = "tag"
        private const val ARG_FILTER = "filterToUnit"
        private const val ARG_HEIGHT = "height"
        private const val ARG_DANTOTSU = "dantotsu"
        private const val ARG_COMICK = "comick"

        /** See [UnitComments.show], which fills these in from the media. */
        internal fun newInstance(
            mediaId: Int,
            mediaName: String,
            malId: Int?,
            titles: List<String>,
            isAnime: Boolean,
            number: String?,
            heading: String,
            tag: Int?,
            filterToUnit: Boolean,
            height: Int,
            dantotsu: Boolean,
            comick: Boolean,
        ) = UnitCommentsSheet().apply {
            arguments = Bundle().apply {
                putInt(ARG_MEDIA_ID, mediaId)
                putString(ARG_MEDIA_NAME, mediaName)
                putInt(ARG_MAL_ID, malId ?: -1)
                putStringArrayList(ARG_TITLES, ArrayList(titles))
                putBoolean(ARG_IS_ANIME, isAnime)
                putString(ARG_NUMBER, number)
                putString(ARG_HEADING, heading)
                putInt(ARG_TAG, tag ?: -1)
                putBoolean(ARG_FILTER, filterToUnit)
                putInt(ARG_HEIGHT, height)
                putBoolean(ARG_DANTOTSU, dantotsu)
                putBoolean(ARG_COMICK, comick)
            }
        }
    }
}
