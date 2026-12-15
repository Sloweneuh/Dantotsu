package ani.dantotsu.media

import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import ani.dantotsu.R
import ani.dantotsu.loadImage
import ani.dantotsu.others.MALReview
import ani.dantotsu.profile.activity.ActivityItemBuilder
import ani.dantotsu.themes.ThemeManager

class MALReviewViewActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ThemeManager(this).applyTheme()
        val page = ReviewViewPage(this)
        val binding = page.header

        val review = intent.getSerializableExtra("mal_review") as MALReview

        binding.userName.text = review.username ?: getString(R.string.unknown)
        binding.userAvatar.loadImage(review.avatarUrl ?: "")
        binding.userTime.text = review.dateUnix?.let { ActivityItemBuilder.getDateTime(it) } ?: ""

        binding.userContainer.setOnClickListener { }

        page.loadBody(review.review ?: "")

        page.hideVotes()

        page.show()
    }
}
