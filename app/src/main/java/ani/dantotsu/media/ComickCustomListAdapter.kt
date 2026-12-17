package ani.dantotsu.media

import android.content.Context
import android.content.Intent
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import ani.dantotsu.R
import ani.dantotsu.connections.comick.ComickCustomList

/** A Comick list as a stack card, on a page that shows it among other sources' stacks. */
class ComickListStack(private val list: ComickCustomList) : InterestStack {
    // The app knows no web address for a list, so a long press on this card does nothing.
    override val url = ""
    override val name = list.title ?: list.slug.orEmpty()
    override val covers = listOfNotNull(list.cover?.let { "https://meo.comick.pictures/$it" })
    override val entries = list.follows_count ?: 0
    override val description = list.description

    fun open(context: Context) {
        context.startActivity(
            Intent(context, ComickListActivity::class.java)
                .putExtra(ComickListActivity.EXTRA_USER_ID, list.user_id)
                .putExtra(ComickListActivity.EXTRA_LIST_SLUG, list.slug)
                .putExtra(ComickListActivity.EXTRA_LIST_TITLE, list.title ?: list.slug)
        )
    }
}

/**
 * Comick lists as stack cards, the same card MangaBaka and MAL stacks use: the one cover the list
 * has (Comick names no other titles for a list), its size as a pill.
 */
class ComickCustomListAdapter(
    private val lists: List<ComickCustomList>,
    private val onItemClick: (ComickCustomList) -> Unit
) : RecyclerView.Adapter<StackCardHolder>() {

    override fun getItemCount() = lists.size

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = StackCardHolder(parent.context)

    override fun onBindViewHolder(holder: StackCardHolder, position: Int) {
        val list = lists[position]
        val stack = ComickListStack(list)
        var lastClick = 0L
        holder.show(
            StackCardModel(
                covers = stack.covers,
                name = list.title ?: list.slug ?: holder.itemView.context.getString(R.string.unknown),
            ),
            onClick = {
                // Once a second at most, as the safe click listener allowed.
                val now = android.os.SystemClock.elapsedRealtime()
                if (now - lastClick >= 1000) {
                    lastClick = now
                    onItemClick(list)
                }
            },
        )
    }
}
