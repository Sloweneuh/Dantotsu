package ani.dantotsu.media

import android.content.Intent
import android.net.Uri
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import ani.dantotsu.R

class StackAdapter(private val items: List<InterestStack>, private val isAnime: Boolean) :
    RecyclerView.Adapter<StackCardHolder>() {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = StackCardHolder(parent.context)

    override fun onBindViewHolder(holder: StackCardHolder, position: Int) {
        val item = items[position]
        val ctx = holder.itemView.context
        holder.show(
            StackCardModel(
                covers = item.covers,
                name = item.name,
                // The count is on the covers now, as a pill; the line under the name says who made it.
                subtitle = item.ownerName?.let { ctx.getString(R.string.stack_by_owner, it) },
            ),
            // The internal list view, which resolves the stack's entries itself.
            onClick = { StackResolver.open(ctx, item, isAnime) },
            // The stack on its site.
            onLongClick = {
                try {
                    ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(item.url)))
                } catch (e: Exception) {
                    // ignore
                }
            },
        )
    }

    override fun getItemCount(): Int = items.size
}
