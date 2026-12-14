package ani.dantotsu.settings

import android.content.Context
import android.os.Bundle
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.FrameLayout
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.rememberNestedScrollInteropConnection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import ani.dantotsu.BottomSheetDialogFragment
import ani.dantotsu.R
import ani.dantotsu.copyToClipboard
import ani.dantotsu.databinding.AddRepositoryFormBinding
import ani.dantotsu.databinding.ItemRepoActionsBinding
import ani.dantotsu.media.MediaType
import ani.dantotsu.parsers.novel.NovelExtensionManager
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.ui.compose.Fonts
import ani.dantotsu.ui.compose.LocalViewColors
import ani.dantotsu.ui.compose.ViewTheme
import ani.dantotsu.ui.compose.viewItemAnimation
import ani.dantotsu.ui.compose.viewText
import ani.dantotsu.util.customAlertDialog
import eu.kanade.tachiyomi.extension.anime.AnimeExtensionManager
import eu.kanade.tachiyomi.extension.manga.MangaExtensionManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

/**
 * A repository as the lists show it: its GitHub owner, repository and branch, without the raw
 * content host and the index file name ("keiyoushi/extensions/repo"), or what's left of any
 * other address once that file name is off it. TV mode's list shows them the same way.
 */
fun shownRepoName(url: String): String = url
    .removePrefix("https://raw.githubusercontent.com/")
    .replace("index.min.json", "")
    .replace("index.json", "")
    .replace("index.pb", "")
    .removeSuffix("/")

/**
 * Adding an extension repository: the link to add, on a card like the other forms, then the ones
 * already added, each with its remove and copy-link buttons.
 */
class AddRepositoryBottomSheet : BottomSheetDialogFragment() {
    private var mediaType: MediaType = MediaType.ANIME
    private var onRepositoryAdded: ((String, MediaType) -> Unit)? = null
    private val repositories = mutableStateListOf<String>()
    private var onRepositoryRemoved: ((String, MediaType) -> Unit)? = null

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View = ComposeView(layoutInflater.context).apply {
        setBackgroundResource(R.drawable.bottom_sheet_background)
        setContent { ViewTheme { Sheet() } }
    }

    @androidx.compose.runtime.Composable
    private fun Sheet() {
        val colors = LocalViewColors.current
        LazyColumn(
            Modifier.nestedScroll(rememberNestedScrollInteropConnection()),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 20.dp),
            horizontalAlignment = ViewCenterHorizontally,
        ) {
            item {
                Box(
                    Modifier
                        .padding(vertical = 14.dp)
                        .size(32.dp, 4.dp)
                        .alpha(0.4f)
                        .background(colors.onSurfaceVariant, RoundedCornerShape(2.dp)),
                )
            }
            item {
                FormCard(
                    R.drawable.ic_round_add_circle_outline_24,
                    stringResource(R.string.add_repository),
                    stringResource(R.string.add_repository_desc),
                ) {
                    AndroidView(
                        factory = { context ->
                            FrameLayout(context).also { frame ->
                                bindForm(AddRepositoryFormBinding.inflate(LayoutInflater.from(context), frame, true))
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            item {
                Text(
                    stringResource(R.string.current_repositories),
                    style = viewText(Fonts.poppinsBold, 16.sp, colors.onSurface),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 20.dp, bottom = 8.dp)
                        .padding(start = 4.dp),
                )
            }
            items(repositories, key = { it }) { url ->
                Row(
                    viewItemAnimation().fillMaxWidth().padding(vertical = 10.dp),
                    verticalAlignment = ViewCenter,
                ) {
                    Text(
                        shownRepoName(url),
                        style = viewText(Fonts.poppinsSemiBold, 15.sp, colors.textPrimary),
                        modifier = Modifier.weight(1f).padding(start = 10.dp),
                    )
                    AndroidView(
                        factory = { context ->
                            FrameLayout(context).also { frame ->
                                ItemRepoActionsBinding.inflate(LayoutInflater.from(context), frame, true)
                            }
                        },
                        update = { frame -> bindActions(ItemRepoActionsBinding.bind(frame.getChildAt(0)), url) },
                    )
                }
            }
        }
    }

    private fun bindActions(actions: ItemRepoActionsBinding, url: String) {
        actions.repoDeleteImageView.setOnClickListener { removeRepository(url) }
        actions.repoCopyImageView.setOnClickListener {
            actions.repoCopyImageView.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            copyToClipboard(url, true)
        }
    }

    private fun bindForm(form: AddRepositoryFormBinding) {
        form.repositoryInput.hint = when (mediaType) {
            MediaType.ANIME -> getString(R.string.anime_add_repository)
            MediaType.MANGA -> getString(R.string.manga_add_repository)
            MediaType.NOVEL -> getString(R.string.novel_add_repository)
        }

        form.addButton.setOnClickListener {
            val input = form.repositoryInput.text.toString()
            val error = isValidUrl(input)
            if (error == null) {
                acceptUrl(input)
            } else {
                form.repositoryInput.error = error
            }
        }

        form.cancelButton.setOnClickListener {
            dismiss()
        }

        form.repositoryInput.setOnEditorActionListener { textView, action, keyEvent ->
            if (action == EditorInfo.IME_ACTION_DONE ||
                (keyEvent?.action == KeyEvent.ACTION_UP && keyEvent.keyCode == KeyEvent.KEYCODE_ENTER)
            ) {
                val url = textView.text.toString()
                if (url.isNotBlank()) {
                    val error = isValidUrl(url)
                    if (error == null) {
                        acceptUrl(url)
                        return@setOnEditorActionListener true
                    } else {
                        form.repositoryInput.error = error
                    }
                }
            }
            false
        }
    }

    private fun acceptUrl(url: String) {
        val finalUrl = getRepoUrl(url)
        context?.let { context ->
            addRepoWarning(context) {
                onRepositoryAdded?.invoke(finalUrl, mediaType)
                dismiss()
            }
        }
    }

    private fun isValidUrl(input: String): String? {
        // Any index file name is accepted: the repository advertises its own index through
        // repo.json, and a bare directory url resolves through that too.
        if (input.startsWith("http://") || input.startsWith("https://")) {
            return null
        }

        val parts = input.split("/")
        if (parts.size !in 2..3) {
            return "Must be a full URL or in format: username/repo[/branch]"
        }

        val username = parts[0]
        val repo = parts[1]
        val branch = if (parts.size == 3) parts[2] else "repo"

        if (username.isBlank() || repo.isBlank()) {
            return "Username and repository name cannot be empty"
        }
        if (parts.size == 3 && branch.isBlank()) {
            return "Branch name cannot be empty"
        }

        return null
    }

    private fun getRepoUrl(input: String): String {
        if (input.startsWith("http://") || input.startsWith("https://")) {
            return normalizeRepoUrl(input)
        }

        val parts = input.split("/")
        val username = parts[0]
        val repo = parts[1]
        val branch = if (parts.size == 3) parts[2] else "repo"

        // No index file name: it gets resolved from the repository's repo.json.
        return "https://raw.githubusercontent.com/$username/$repo/$branch"
    }

    private fun removeRepository(url: String) {
        onRepositoryRemoved?.invoke(url, mediaType)
        repositories.remove(url)
    }

    companion object {
        fun addRepoWarning(context: Context, onRepositoryAdded: () -> Unit) {
            context.customAlertDialog()
                .setTitle(R.string.warning)
                .setMessage(R.string.add_repository_warning)
                .setPosButton(R.string.ok) {
                    onRepositoryAdded.invoke()
                }
                .setNegButton(R.string.cancel) { }
                .show()
        }

        /**
         * Turns a GitHub web url into its raw equivalent, covering both the `/blob/` form and
         * the `/raw/` form that repositories publish their index url as.
         */
        fun normalizeRepoUrl(input: String): String {
            if (!input.contains("github.com")) return input
            if (!input.contains("/blob/") && !input.contains("/raw/")) return input
            return input.replace("github.com", "raw.githubusercontent.com")
                .replace("/blob/", "/")
                .replace("/raw/", "/")
        }

        fun addRepo(input: String, mediaType: MediaType) {
            val validLink = normalizeRepoUrl(input)

            when (mediaType) {
                MediaType.ANIME -> {
                    val anime =
                        PrefManager.getVal<Set<String>>(PrefName.AnimeExtensionRepos)
                            .plus(validLink)
                    PrefManager.setVal(PrefName.AnimeExtensionRepos, anime)
                    CoroutineScope(Dispatchers.IO).launch {
                        Injekt.get<AnimeExtensionManager>().findAvailableExtensions()
                    }
                }

                MediaType.MANGA -> {
                    val manga =
                        PrefManager.getVal<Set<String>>(PrefName.MangaExtensionRepos)
                            .plus(validLink)
                    PrefManager.setVal(PrefName.MangaExtensionRepos, manga)
                    CoroutineScope(Dispatchers.IO).launch {
                        Injekt.get<MangaExtensionManager>().findAvailableExtensions()
                    }
                }

                MediaType.NOVEL -> {
                    val novel =
                        PrefManager.getVal<Set<String>>(PrefName.NovelExtensionRepos)
                            .plus(validLink)
                    PrefManager.setVal(PrefName.NovelExtensionRepos, novel)
                    CoroutineScope(Dispatchers.IO).launch {
                        Injekt.get<NovelExtensionManager>().findAvailableExtensions()
                    }
                }
            }
        }

        fun removeRepo(input: String, mediaType: MediaType) {
            when (mediaType) {
                MediaType.ANIME -> {
                    val anime =
                        PrefManager.getVal<Set<String>>(PrefName.AnimeExtensionRepos)
                            .minus(input)
                    PrefManager.setVal(PrefName.AnimeExtensionRepos, anime)
                    CoroutineScope(Dispatchers.IO).launch {
                        Injekt.get<AnimeExtensionManager>().findAvailableExtensions()
                    }
                }

                MediaType.MANGA -> {
                    val manga =
                        PrefManager.getVal<Set<String>>(PrefName.MangaExtensionRepos)
                            .minus(input)
                    PrefManager.setVal(PrefName.MangaExtensionRepos, manga)
                    CoroutineScope(Dispatchers.IO).launch {
                        Injekt.get<MangaExtensionManager>().findAvailableExtensions()
                    }
                }

                MediaType.NOVEL -> {
                    val novel =
                        PrefManager.getVal<Set<String>>(PrefName.NovelExtensionRepos)
                            .minus(input)
                    PrefManager.setVal(PrefName.NovelExtensionRepos, novel)
                    CoroutineScope(Dispatchers.IO).launch {
                        Injekt.get<NovelExtensionManager>().findAvailableExtensions()
                    }
                }
            }
        }

        fun newInstance(
            mediaType: MediaType,
            repositories: List<String>,
            onRepositoryAdded: (String, MediaType) -> Unit,
            onRepositoryRemoved: (String, MediaType) -> Unit
        ): AddRepositoryBottomSheet {
            return AddRepositoryBottomSheet().apply {
                this.mediaType = mediaType
                this.repositories.addAll(repositories)
                this.onRepositoryAdded = onRepositoryAdded
                this.onRepositoryRemoved = onRepositoryRemoved
            }
        }
    }
}