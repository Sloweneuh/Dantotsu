package ani.dantotsu.media

import android.content.Context
import android.view.ViewGroup
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import ani.dantotsu.R
import ani.dantotsu.connections.anilist.AnilistSearch.SearchType
import ani.dantotsu.ui.compose.Fonts
import ani.dantotsu.ui.compose.LocalViewColors
import ani.dantotsu.ui.compose.ViewCenterVertically
import ani.dantotsu.ui.compose.viewText
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefManager.asLiveClass
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.settings.saving.SharedPreferenceClassLiveData
import java.io.Serializable

data class SearchHistory(val search: String, val time: Long) : Serializable {
    companion object {
        private const val serialVersionUID = 1L
    }
}

class SearchHistoryAdapter(type: SearchType, private val searchClicked: (String) -> Unit) :
    ListAdapter<String, SearchHistoryAdapter.SearchHistoryViewHolder>(
        DIFF_CALLBACK_INSTALLED
    ) {
    private var searchHistoryLiveData: SharedPreferenceClassLiveData<List<SearchHistory>>? = null
    private var searchHistory: MutableList<SearchHistory>? = null
    private var historyType: PrefName = when (type) {
        SearchType.ANIME -> PrefName.SortedAnimeSH
        SearchType.MANGA -> PrefName.SortedMangaSH
        SearchType.CHARACTER -> PrefName.SortedCharacterSH
        SearchType.STAFF -> PrefName.SortedStaffSH
        SearchType.STUDIO -> PrefName.SortedStudioSH
        SearchType.USER -> PrefName.SortedUserSH
        SearchType.MANGAUPDATES -> PrefName.SortedMangaSH
        SearchType.COMICK -> PrefName.SortedMangaSH
        // Comick's anime catalogue shares the anime history, not the manga one.
        SearchType.COMICK_ANIME -> PrefName.SortedAnimeSH
        SearchType.MANGABAKA -> PrefName.SortedMangaSH
        SearchType.KITSU -> PrefName.SortedMangaSH
        // Kitsu's anime catalogue shares the anime history, not the manga one.
        SearchType.KITSU_ANIME -> PrefName.SortedAnimeSH
        SearchType.SIMKL -> PrefName.SortedAnimeSH
        SearchType.MAL -> PrefName.SortedMangaSH
        // MAL's anime catalogue shares the anime history, not the manga one.
        SearchType.MAL_ANIME -> PrefName.SortedAnimeSH
    }

    private fun MutableList<SearchHistory>?.sorted(): List<String>? =
        this?.sortedByDescending { it.time }?.map { it.search }

    init {
        searchHistoryLiveData =
            PrefManager.getLiveVal(historyType, mutableListOf<SearchHistory>()).asLiveClass()
        searchHistoryLiveData?.observeForever { data ->
            searchHistory = data.toMutableList()
            submitList(searchHistory?.sorted())
        }
    }

    fun remove(item: String) {
        searchHistory?.let { list ->
            list.removeAll { it.search == item }
        }
        PrefManager.setVal(historyType, searchHistory)
        submitList(searchHistory?.sorted())
    }

    fun add(item: String) {
        val maxSize = 25
        if (searchHistory?.any { it.search == item } == true || item.isBlank()) return
        if (PrefManager.getVal(PrefName.Incognito)) return
        searchHistory?.add(SearchHistory(item, System.currentTimeMillis()))
        if ((searchHistory?.size ?: 0) > maxSize) {
            searchHistory?.removeAt(
                searchHistory?.sorted()?.lastIndex ?: 0
            )
        }
        submitList(searchHistory?.sorted())
        PrefManager.setVal(historyType, searchHistory)
    }

    fun clearHistory() {
        searchHistory?.clear()
        PrefManager.setVal(historyType, searchHistory)
        submitList(searchHistory?.sorted())
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = SearchHistoryViewHolder(parent.context)

    override fun onBindViewHolder(holder: SearchHistoryViewHolder, position: Int) {
        holder.show(getItem(position))
    }

    /** A past search: its text (tap to search again) and a close icon that forgets it. */
    inner class SearchHistoryViewHolder(context: Context) : ComposeCardHolder(context, ViewGroup.LayoutParams.MATCH_PARENT) {
        fun show(item: String) = setRow {
            val colors = LocalViewColors.current
            Row(Modifier.fillMaxWidth().padding(10.dp), verticalAlignment = ViewCenterVertically) {
                BasicText(
                    item,
                    Modifier
                        .weight(1f)
                        .clickable(remember { MutableInteractionSource() }, null) { onCurrent(searchClicked) },
                    style = viewText(Fonts.poppinsBold, 15.sp, colors.textPrimary),
                )
                Image(
                    painterResource(R.drawable.ic_round_close_24),
                    null,
                    Modifier.clickable(remember { MutableInteractionSource() }, null) { onCurrent(::remove) },
                    colorFilter = ColorFilter.tint(colors.onBackground),
                )
            }
        }

        /** [action] on the row's item as the list now holds it, if the row is still in it. */
        private fun onCurrent(action: (String) -> Unit) {
            val position = bindingAdapterPosition
            if (position < 0 || position >= itemCount) return
            action(getItem(position))
        }
    }

    companion object {
        val DIFF_CALLBACK_INSTALLED = object : DiffUtil.ItemCallback<String>() {
            override fun areItemsTheSame(
                oldItem: String,
                newItem: String
            ): Boolean {
                return oldItem == newItem
            }

            override fun areContentsTheSame(
                oldItem: String,
                newItem: String
            ): Boolean {
                return oldItem == newItem
            }
        }
    }
}
