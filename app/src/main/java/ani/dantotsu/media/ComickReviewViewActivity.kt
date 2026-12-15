package ani.dantotsu.media

import android.content.Intent
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import ani.dantotsu.R
import ani.dantotsu.loadImage
import ani.dantotsu.profile.ProfileActivity
import ani.dantotsu.profile.activity.ActivityItemBuilder
import ani.dantotsu.themes.ThemeManager

class ComickReviewViewActivity : AppCompatActivity() {
    private lateinit var review: ani.dantotsu.connections.comick.ComickReview

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ThemeManager(this).applyTheme()
        val page = ReviewViewPage(this)
        val binding = page.header

        review = intent.getSerializableExtra("comick_review") as ani.dantotsu.connections.comick.ComickReview

        binding.userName.text = review.username ?: getString(R.string.unknown)
        binding.userAvatar.loadImage(review.email?.let { hashEmailToGravatar(it) } ?: "")
        binding.userTime.text = review.createdAt?.let { ActivityItemBuilder.getDateTime(it) } ?: ""

        binding.userContainer.setOnClickListener {
            // Comick users are not linked to local profiles; nothing to open.
            if (!review.username.isNullOrBlank()) {
                // No local profile id — open a search or ignore
            }
        }

        page.loadBody(review.content ?: "")

        // Hide vote controls for Comick reviews
        page.hideVotes()

        // Close/back button
        page.show()
    }

    private fun hashEmailToGravatar(email: String): String {
        val e = email.trim().lowercase()
        val hash = try { eu.kanade.tachiyomi.util.lang.Hash.md5(e) } catch (_: Exception) { "" }
        return if (hash.isBlank()) "https://www.gravatar.com/avatar/?d=identicon" else "https://www.gravatar.com/avatar/$hash?s=200&d=identicon"
    }
}
