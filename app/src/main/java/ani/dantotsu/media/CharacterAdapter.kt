package ani.dantotsu.media

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.view.ViewGroup
import android.widget.ImageView
import androidx.core.app.ActivityOptionsCompat
import androidx.core.content.ContextCompat
import androidx.core.util.Pair
import androidx.core.view.ViewCompat
import androidx.recyclerview.widget.RecyclerView
import ani.dantotsu.copyToClipboard
import java.io.Serializable

class CharacterAdapter(
    private val characterList: MutableList<Character>
) : RecyclerView.Adapter<PersonCardHolder>() {
    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = PersonCardHolder(parent.context)

    override fun onBindViewHolder(holder: PersonCardHolder, position: Int) {
        val character = characterList.getOrNull(position) ?: return
        val context = holder.itemView.context
        holder.show(
            title = character.name ?: "",
            // Two spaces after it, as the View card had, so the italic's last letter isn't cut.
            caption = "${if (character.role.lowercase() == "null") "" else character.role}  ",
            cover = character.image,
            onClick = { cover ->
                openWithCover(
                    context,
                    Intent(context, CharacterDetailsActivity::class.java).putExtra("character", character as Serializable),
                    cover,
                )
            },
            onLongClick = { copyToClipboard(character.name ?: "") },
        )
    }

    override fun getItemCount(): Int = characterList.size
}

/** Starts [intent] with [cover] flying to the page it opens, when there is a cover to fly. */
fun openWithCover(context: Context, intent: Intent, cover: ImageView?) {
    val name = cover?.let { ViewCompat.getTransitionName(it) }
    val options = if (cover != null && name != null && context is Activity) {
        ActivityOptionsCompat.makeSceneTransitionAnimation(context, Pair.create(cover, name)).toBundle()
    } else null
    ContextCompat.startActivity(context, intent, options)
}
