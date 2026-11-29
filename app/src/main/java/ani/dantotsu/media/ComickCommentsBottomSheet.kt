package ani.dantotsu.media

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import ani.dantotsu.BottomSheetDialogFragment
import ani.dantotsu.databinding.BottomSheetComickCommentsBinding

/**
 * The comments on a Comick entry or one of its chapters/episodes, as a sheet of their own: the
 * media page's comments section and the chapter rows open it. The list is [ComickCommentsFragment].
 */
class ComickCommentsBottomSheet : BottomSheetDialogFragment() {

    private var _binding: BottomSheetComickCommentsBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?,
    ): View {
        _binding = BottomSheetComickCommentsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        if (savedInstanceState != null) return
        val args = requireArguments()
        childFragmentManager.beginTransaction()
            .replace(
                binding.comickCommentsContainer.id,
                ComickCommentsFragment.forHid(
                    args.getString(EXTRA_HID).orEmpty(),
                    args.getBoolean(EXTRA_IS_CHAPTER),
                    args.getString(EXTRA_HEADING).orEmpty(),
                )
            )
            .commit()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    companion object {
        private const val EXTRA_HID = "hid"
        private const val EXTRA_IS_CHAPTER = "isChapter"
        private const val EXTRA_HEADING = "heading"

        /** Comments on the entry itself. [heading] is the entry's title. */
        fun forComic(hid: String, heading: String) = newInstance(hid, false, heading)

        /** Comments on one chapter or episode. [heading] names it, e.g. "Ch.232". */
        fun forChapter(hid: String, heading: String) = newInstance(hid, true, heading)

        private fun newInstance(hid: String, isChapter: Boolean, heading: String) =
            ComickCommentsBottomSheet().apply {
                arguments = Bundle().apply {
                    putString(EXTRA_HID, hid)
                    putBoolean(EXTRA_IS_CHAPTER, isChapter)
                    putString(EXTRA_HEADING, heading)
                }
            }
    }
}
