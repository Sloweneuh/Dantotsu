package ani.dantotsu.settings

import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.drawable.Animatable
import android.os.Build.BRAND
import android.os.Build.DEVICE
import android.os.Build.SUPPORTED_ABIS
import android.os.Build.VERSION.CODENAME
import android.os.Build.VERSION.RELEASE
import android.os.Build.VERSION.SDK_INT
import android.os.Bundle
import android.view.View
import android.widget.EditText
import android.widget.ImageView
import androidx.activity.addCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.widget.addTextChangedListener
import androidx.lifecycle.lifecycleScope
import ani.dantotsu.BuildConfig
import ani.dantotsu.R
import ani.dantotsu.copyToClipboard
import ani.dantotsu.initActivity
import ani.dantotsu.isOnline
import ani.dantotsu.media.MediaPanes
import ani.dantotsu.navBarHeight
import ani.dantotsu.openLinkInBrowser
import ani.dantotsu.px
import ani.dantotsu.others.AppUpdater
import ani.dantotsu.setSafeOnClickListener
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.snackString
import ani.dantotsu.startMainActivity
import ani.dantotsu.statusBarHeight
import ani.dantotsu.themes.ThemeManager
import ani.dantotsu.toast
import ani.dantotsu.ui.compose.Fonts
import ani.dantotsu.ui.compose.LocalViewColors
import ani.dantotsu.ui.compose.ViewTheme
import ani.dantotsu.ui.compose.viewText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch


class SettingsActivity : AppCompatActivity() {
    private var cursedCounter = 0

    override fun attachBaseContext(newBase: android.content.Context?) {
        super.attachBaseContext(newBase?.let { ani.dantotsu.util.LanguageHelper.applyLanguageToContext(it) })
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ThemeManager(this).applyTheme()
        initActivity(this)
        // Opened from another settings page's search button: just the search, nothing to browse.
        val searchOnly = intent.getBooleanExtra(EXTRA_SEARCH_ONLY, false)

        onBackPressedDispatcher.addCallback(this) {
            if (!searchOnly && PrefManager.getCustomVal("reload", false)) {
                startMainActivity(this@SettingsActivity)
                PrefManager.setCustomVal("reload", false)
            } else {
                finish()
            }
        }

        idle = if (searchOnly) emptyList() else sections()
        shown = idle
        setContentView(ComposeView(this).apply {
            setContent { ViewTheme { SettingsHome(searchOnly) } }
        })
    }

    /** The categories, or the search results, as tiles. */
    private var shown by mutableStateOf(emptyList<SettingsTile>())
    private var searching by mutableStateOf(false)
    /** What shows with nothing searched: the categories, or nothing for a bare search. */
    private var idle = emptyList<SettingsTile>()

    private fun sections(): List<SettingsTile> {
        val context = this
        // Accounts is entirely about logging into/out of online services (AniList, MAL,
        // MangaUpdates, etc.), so it's meaningless (and non-functional) offline.
        val offline = !isOnline(context) || PrefManager.getVal<Boolean>(PrefName.OfflineMode)
        fun page(key: String, name: Int, desc: Int, icon: Int, page: Class<*>, startsGroup: Boolean = false) =
            SettingsTile(
                key = key,
                title = getString(name),
                desc = getString(desc),
                icon = icon,
                startsGroup = startsGroup,
                onClick = { SettingsPageTransitions.open(context, it, Intent(context, page)) },
            )
        return listOfNotNull(
            if (!offline) page(
                "accounts", R.string.accounts_and_sync, R.string.accounts_and_sync_desc,
                R.drawable.ic_round_manage_accounts_outline_24, SettingsAccountActivity::class.java,
            ) else null,
            page(
                "appearance", R.string.appearance, R.string.appearance_desc,
                R.drawable.ic_round_palette_outline_24, SettingsAppearanceActivity::class.java, startsGroup = true,
            ),
            page(
                "general", R.string.general, R.string.general_desc,
                R.drawable.ic_round_settings_24, SettingsGeneralActivity::class.java,
            ),
            page(
                "player", R.string.anime_and_player, R.string.anime_and_player_desc,
                R.drawable.ic_round_movie_filter_24, PlayerSettingsActivity::class.java, startsGroup = true,
            ),
            page(
                "reader", R.string.manga_and_reader, R.string.manga_and_reader_desc,
                R.drawable.ic_round_import_contacts_24, ReaderSettingsActivity::class.java,
            ),
            page(
                "sources", R.string.sources_and_downloads, R.string.sources_and_downloads_desc,
                R.drawable.ic_extension, SettingsSourcesActivity::class.java,
            ),
            page(
                "notifications", R.string.notifications, R.string.notifications_desc,
                R.drawable.ic_round_notifications_outline_24, SettingsNotificationActivity::class.java, startsGroup = true,
            ),
            page(
                "about", R.string.about, R.string.about_desc,
                R.drawable.ic_round_info_24, SettingsAboutActivity::class.java,
            ),
            // Debug console for manually triggering/testing background notification tasks; the
            // activity itself also finishes immediately outside debug builds, so this is just
            // keeping it out of the list release users see.
            if (ani.dantotsu.notifications.firebase.FirebaseTestActivity.enabled) SettingsTile(
                key = "firebase",
                title = "Firebase Test Console",
                desc = "Debug: test notifications and background tasks",
                icon = R.drawable.ic_round_bug_report_outline_24,
                startsGroup = true,
                onClick = {
                    startActivity(Intent(context, ani.dantotsu.notifications.firebase.FirebaseTestActivity::class.java))
                },
            ) else null,
        )
    }

    /** Results for [query], grouped by the page each lives on, the pages in order of their best match. */
    private fun search(query: String): List<SettingsTile> =
        SettingsSearch.query(this, query)
            .groupBy { SettingsSearch.pageRes(it) }
            .flatMap { (page, entries) ->
                listOf(SettingsTile(key = "page:$page", title = getString(page), header = true)) +
                    entries.mapIndexed { i, entry ->
                        SettingsTile(
                            key = "$page:$i:${entry.titleRes}",
                            title = getString(entry.titleRes),
                            // The full path down from the page, for a setting nested
                            // in one of its groups; just the page for one on its surface.
                            desc = listOfNotNull(
                                SettingsSearch.parentPageRes(page), page, entry.sectionRes
                            ).distinct().joinToString(" › ") { getString(it) },
                            icon = entry.icon,
                            onClick = { SettingsRouter.open(this, entry) },
                        )
                    }
            }

    /**
     * The page: back, the title and the animated logo, the search field, then the categories (or
     * results), the GitHub link and the version. Like the XML it replaces, it's at least the window's
     * height, so the empty search state fills what's left under the field; in a wide window
     * everything but that state's pattern is held to 1200dp.
     */
    @OptIn(ExperimentalFoundationApi::class)
    @Composable
    private fun SettingsHome(searchOnly: Boolean) {
        val density = LocalDensity.current
        val colors = LocalViewColors.current
        val empty = searching && shown.isEmpty()
        val chrome = !searchOnly && !searching
        // A wide window shows the categories two to a row; search results stay one list.
        val wide = MediaPanes.isTwoPane(LocalConfiguration.current)
        val capped = Modifier.widthIn(max = 1200.dp).fillMaxWidth()
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val window = maxHeight
            Column(
                Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    // The empty state takes what's left of the window, so the column is exactly its
                    // height then; otherwise at least it.
                    .then(if (empty) Modifier.height(window) else Modifier.heightIn(min = window))
                    .padding(
                        top = with(density) { statusBarHeight.toDp() },
                        bottom = with(density) { navBarHeight.toDp() },
                    ),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(capped.padding(start = 16.dp, top = 32.dp)) {
                    HeaderButton(R.drawable.ic_round_arrow_back_ios_new_24, stringResource(R.string.back)) {
                        onBackPressedDispatcher.onBackPressed()
                    }
                }
                if (!searchOnly) TitleRow(capped)
                AndroidView(
                    factory = { context -> searchField(context, searchOnly) },
                    modifier = capped.padding(horizontal = 24.dp, vertical = 8.dp).height(56.dp),
                )
                // Weighted only while showing: in a column only held to a minimum height, a weight
                // stretches its holder to fill that minimum.
                AnimatedVisibility(
                    empty,
                    Modifier.fillMaxWidth().then(if (empty) Modifier.weight(1f) else Modifier),
                    fadeIn(),
                    fadeOut(),
                ) {
                    AndroidView(
                        factory = { View.inflate(it, R.layout.settings_home_search_empty, null) },
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                SettingsTiles(
                    shown,
                    columns = if (wide && !searching) 2 else 1,
                    modifier = capped.padding(horizontal = 24.dp),
                )
                AnimatedVisibility(chrome, capped, fadeIn(), fadeOut()) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        // An ImageView, as before: Compose scales the vector's edges a little differently.
                        val tint = colors.onBackground.toArgb()
                        AndroidView(
                            factory = {
                                ImageView(it).apply {
                                    setImageResource(R.drawable.ic_github)
                                    imageTintList = ColorStateList.valueOf(tint)
                                    6f.px.let { p -> setPadding(p, p, p, p) }
                                    alpha = 0.5f
                                    setOnClickListener { openLinkInBrowser(getString(R.string.github)) }
                                }
                            },
                            // Centred as a View rounds it, down; Compose's centring rounds up.
                            modifier = Modifier
                                .align(Alignment.Horizontal { size, space, _ -> (space - size) / 2 })
                                .padding(8.dp)
                                .size(48.dp, 64.dp),
                        )
                        Text(
                            stringResource(R.string.version_current, BuildConfig.VERSION_NAME),
                            style = viewText(Fonts.poppins, 14.sp, colors.textPrimary),
                            textAlign = TextAlign.Center,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 64.dp)
                                .alpha(0.58f)
                                .combinedClickable(
                                    indication = null,
                                    interactionSource = null,
                                    onLongClick = {
                                        copyToClipboard(getDeviceInfo(), false)
                                        toast(getString(R.string.copied_device_info))
                                    },
                                    onClick = {},
                                ),
                        )
                    }
                }
            }
        }
    }

    @Composable
    private fun TitleRow(modifier: Modifier) {
        val colors = LocalViewColors.current
        Row(modifier) {
            Text(
                stringResource(R.string.settings),
                style = viewText(Fonts.poppinsBold, 28.sp, colors.textPrimary),
                modifier = Modifier.weight(1f).align(ViewCenter).padding(horizontal = 32.dp),
            )
            AndroidView(
                factory = { logo(it) },
                modifier = Modifier.align(Alignment.Bottom).padding(end = 20.dp).size(96.dp),
            )
        }
    }

    /** The animated logo: a tip on a tap (and a curse every 16th), an update check on a long press. */
    private fun logo(context: android.content.Context) = ImageView(context).apply {
        setImageResource(R.drawable.anim_splash)
        (drawable as Animatable).start()
        val tips = resources.getStringArray(R.array.tips)
        setSafeOnClickListener {
            cursedCounter++
            (drawable as Animatable).start()
            if (cursedCounter % 16 == 0) {
                val oldVal: Boolean = PrefManager.getVal(PrefName.OC)
                toast(if (!oldVal) R.string.omega_cursed else R.string.omega_freed)
                PrefManager.setVal(PrefName.OC, !oldVal)
            } else {
                snackString(tips[(Math.random() * tips.size).toInt()], this@SettingsActivity)
            }
        }
        if (!BuildConfig.FLAVOR.contains("fdroid")) {
            setOnLongClickListener {
                lifecycleScope.launch(Dispatchers.IO) {
                    AppUpdater.check(this@SettingsActivity, true)
                }
                true
            }
        }
    }

    private fun searchField(context: android.content.Context, searchOnly: Boolean): View {
        val layout = View.inflate(context, R.layout.settings_home_search, null)
        val field = layout.findViewById<EditText>(R.id.settingsSearch)
        field.addTextChangedListener { text ->
            val query = text?.toString().orEmpty()
            searching = query.isNotBlank()
            shown = if (searching) search(query) else idle
        }
        if (searchOnly) field.post {
            field.requestFocus()
            WindowCompat.getInsetsController(window, field).show(WindowInsetsCompat.Type.ime())
        }
        return layout
    }

    companion object {
        /** Opens this screen as a bare settings search; see [SettingsSearchButton]. */
        const val EXTRA_SEARCH_ONLY = "ani.dantotsu.settings.SEARCH_ONLY"

        fun getDeviceInfo(): String {
            return """
                dantotsu Version: ${BuildConfig.VERSION_NAME}
                Device: $BRAND $DEVICE
                Architecture: ${getArch()}
                OS Version: $CODENAME $RELEASE ($SDK_INT)
            """.trimIndent()
        }

        private fun getArch(): String {
            SUPPORTED_ABIS.forEach {
                when (it) {
                    "arm64-v8a" -> return "aarch64"
                    "armeabi-v7a" -> return "arm"
                    "x86_64" -> return "x86_64"
                    "x86" -> return "i686"
                }
            }
            return System.getProperty("os.arch") ?: System.getProperty("os.product.cpu.abi")
            ?: "Unknown Architecture"
        }
    }

    override fun onResume() {
        super.onResume()
        ThemeManager(this).applyTheme()
    }
}
