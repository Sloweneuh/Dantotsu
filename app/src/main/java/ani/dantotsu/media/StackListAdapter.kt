package ani.dantotsu.media

import ani.dantotsu.ui.compose.itemPosition
import ani.dantotsu.blurImage
import ani.dantotsu.util.Logger
import android.content.Intent
import android.net.Uri
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import ani.dantotsu.R
import ani.dantotsu.connections.mangabaka.MangaBakaStacks
import ani.dantotsu.buildMarkwon
import ani.dantotsu.openLinkInAppOrBrowser
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import io.noties.markwon.Markwon
import kotlinx.coroutines.launch
import android.text.method.LinkMovementMethod
import android.text.util.Linkify
import ani.dantotsu.getThemeColor
import androidx.core.text.HtmlCompat
import android.content.Context
import android.text.SpannableString
import android.text.TextPaint
import android.text.style.ClickableSpan
import android.text.style.ForegroundColorSpan
import android.text.style.URLSpan
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView
import ani.dantotsu.media.MediaDetailsActivity

class StackListAdapter(private val items: List<InterestStack>, private val isAnime: Boolean) :
    RecyclerView.Adapter<StackLargeCardHolder>() {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = StackLargeCardHolder(parent.context)

    override fun onBindViewHolder(holder: StackLargeCardHolder, position: Int) {
        val item = items[position]
        val ctx = holder.itemView.context
        val mb = item as? MangaBakaStacks.StackSummary
        val entriesSuffix = ctx.getString(R.string.stack_entries_suffix)
        // MangaBaka rows add who made the stack and its votes, and flag drafts and spoiler stacks,
        // on the entry count's own line so the description keeps the room.
        val detail = if (mb == null) entriesSuffix else buildList {
            add(entriesSuffix.trim())
            mb.owner?.name?.takeIf { it.isNotBlank() }?.let { add(ctx.getString(R.string.stack_by_owner, it)) }
            add(ctx.resources.getQuantityString(R.plurals.stack_votes, mb.voteCount, mb.voteCount))
            if (mb.visibility == "draft") add(ctx.getString(R.string.stack_visibility_draft))
            if (mb.visibility == "unlisted") add(ctx.getString(R.string.stack_visibility_unlisted))
            if (mb.isSpoiler) add(ctx.getString(R.string.stack_spoiler))
        }.joinToString(" · ")
        holder.show(
            StackLargeCardModel(
                covers = item.covers,
                name = item.name,
                description = if (mb != null) mangaBakaDescription(ctx, mb)
                else htmlSynopsis(item.description) ?: ctx.getString(R.string.no_description_available),
                // Known links (AniList, MAL, stacks) open in the app.
                onLink = if (mb != null) { url -> openLinkInAppOrBrowser(url) } else { url -> openLink(ctx, url, isAnime) },
                primaryLinks = mb == null,
                entries = item.entries.toString(),
                detail = detail,
                detailOneLine = mb != null,
            ),
            onClick = { StackResolver.open(ctx, item, isAnime) },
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

    private var markwon: Markwon? = null

    /**
     * MangaBaka list rows carry no description, so each one is read from the stack itself the first
     * time its row is drawn (and cached, see [MangaBakaStacks.getDescription]), then rendered as
     * the Markdown it is. Blank until then.
     */
    private fun mangaBakaDescription(ctx: Context, stack: MangaBakaStacks.StackSummary): CharSequence {
        val known = stack.description ?: MangaBakaStacks.cachedDescription(stack.id)
        if (known == null) {
            (ctx as? LifecycleOwner)?.lifecycleScope?.launch {
                MangaBakaStacks.getDescription(stack.id)
                // Redraw every row of this stack that's still in the list; the holder that asked
                // may have been recycled for another stack by now.
                items.forEachIndexed { i, it ->
                    if (it is MangaBakaStacks.StackSummary && it.id == stack.id) notifyItemChanged(i)
                }
            }
            return ""
        }
        if (known.isBlank()) return ctx.getString(R.string.no_description_available)
        val md = markwon ?: buildMarkwon(ctx, userInputContent = true, linkResolver = { openLinkInAppOrBrowser(it) })
            .also { markwon = it }
        return md.toMarkdown(known)
    }

    companion object {
        private val anilistMediaRegex = Regex("""https://anilist\.co/(anime|manga)/(\d+)""")
        private val malMediaRegex = Regex("""https://myanimelist\.net/(anime|manga)/(\d+)""")
        private val malStackRegex = Regex("""https://myanimelist\.net/stacks/(\d+)""")

        /** Replaces all URLSpan instances with custom ClickableSpans that open in-app for known URLs. */
        fun interceptLinks(textView: TextView, linkColor: Int, isAnime: Boolean) {
            val spannable = SpannableString(textView.text)
            val urlSpans = spannable.getSpans(0, spannable.length, URLSpan::class.java)
            for (urlSpan in urlSpans) {
                val start = spannable.getSpanStart(urlSpan)
                val end = spannable.getSpanEnd(urlSpan)
                val flags = spannable.getSpanFlags(urlSpan)
                val url = urlSpan.url
                spannable.removeSpan(urlSpan)
                spannable.setSpan(ForegroundColorSpan(linkColor), start, end, flags)
                spannable.setSpan(object : ClickableSpan() {
                    override fun onClick(widget: View) = openLink(widget.context, url, isAnime)
                    override fun updateDrawState(ds: TextPaint) {
                        ds.color = linkColor
                        ds.isUnderlineText = true
                    }
                }, start, end, flags)
            }
            textView.text = spannable
            textView.movementMethod = LinkMovementMethod.getInstance()
        }

        fun openLink(context: Context, url: String, isAnime: Boolean = false) {
            // AniList media page
            val anilistMatch = anilistMediaRegex.find(url)
            if (anilistMatch != null) {
                val id = anilistMatch.groupValues[2].toIntOrNull()
                if (id != null) {
                    context.startActivity(
                        Intent(context, MediaDetailsActivity::class.java).putExtra("mediaId", id)
                    )
                    return
                }
            }
            // MAL media page
            val malMatch = malMediaRegex.find(url)
            if (malMatch != null) {
                val id = malMatch.groupValues[2].toIntOrNull()
                if (id != null) {
                    context.startActivity(
                        Intent(context, MediaDetailsActivity::class.java)
                            .putExtra("mediaId", id)
                            .putExtra("mal", true)
                    )
                    return
                }
            }
            // MAL interest stack page — open in-app; the list screen scrapes the stack's name,
            // description and entries itself.
            if (malStackRegex.containsMatchIn(url)) {
                StackResolver.open(context, url, isAnime, title = null, description = null)
                return
            }
            // MangaBaka stack, series and the other pages the app has screens for.
            if (ani.dantotsu.openLinkInApp(url)) return
            try {
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
            } catch (e: Exception) { Logger.log(e) }
        }
    }
}
