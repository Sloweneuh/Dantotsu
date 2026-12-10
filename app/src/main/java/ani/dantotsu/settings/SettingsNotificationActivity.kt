package ani.dantotsu.settings

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.app.AlarmManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.layout.Column
import ani.dantotsu.R
import ani.dantotsu.initActivity
import ani.dantotsu.notifications.TaskScheduler
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.themes.ThemeManager
import ani.dantotsu.util.customAlertDialog

/**
 * Every notification setting on one screen.
 *
 * Previously this was a menu of five links, each opening an Activity that held between one and six
 * settings. The sources are now collapsible groups, so the whole schedule is legible at a glance —
 * each card's header shows that source's current interval without being opened.
 *
 * The intervals themselves stay per-source. Each hits a different backend at a different cost and
 * the presets encode that (AniList allows 30 minutes, comments floor at 8 hours, subscriptions fan
 * out one request per subscribed media), so no preference changed in this merge.
 */
class SettingsNotificationActivity : AppCompatActivity() {
    private lateinit var sections: SettingsSectionsState
    private val anchors = SettingsAnchors()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ThemeManager(this).applyTheme()
        initActivity(this)
        val context = this

        // Changing one source's interval can change what another reads: MangaUpdates is folded into
        // the MALSync task whenever that one is running, so its card has to re-summarise.
        val onChanged: () -> Unit = { sections.refreshSummaries() }

        sections = SettingsSectionsState(
            listOf(
                SettingsSection(
                    key = NotificationSection.SUBSCRIPTIONS,
                    title = getString(R.string.subscription_notifications),
                    icon = R.drawable.ic_notif_subscriptions,
                    summary = { subscriptionsSummary() },
                    rows = { subscriptionRows(onChanged) },
                ),
                SettingsSection(
                    key = NotificationSection.MALSYNC,
                    title = getString(R.string.unread_chapter_notifications),
                    icon = R.drawable.ic_malsync_notifications,
                    summary = { malSyncSummary() },
                    rows = { malSyncRows(onChanged) },
                ),
                SettingsSection(
                    key = NotificationSection.ANILIST,
                    title = getString(R.string.anilist_notifications),
                    icon = R.drawable.ic_notif_anilist,
                    summary = { anilistSummary() },
                    rows = { anilistRows(onChanged) },
                ),
                SettingsSection(
                    key = NotificationSection.COMMENTS,
                    title = getString(R.string.comment_notifications),
                    icon = R.drawable.ic_notif_comments,
                    summary = { commentsSummary() },
                    rows = { commentRows(onChanged) },
                ),
                SettingsSection(
                    key = NotificationSection.MANGAUPDATES,
                    title = getString(R.string.mu_notifications),
                    icon = R.drawable.ic_notif_mangaupdates,
                    summary = { mangaUpdatesSummary() },
                    rows = { mangaUpdatesRows(onChanged) },
                ),
                SettingsSection(
                    key = NotificationSection.COMICK,
                    title = getString(R.string.comick_notifications_section),
                    icon = R.drawable.ic_comick,
                    summary = { comickSummary() },
                    rows = { comickRows(onChanged) },
                ),
                SettingsSection(
                    key = NotificationSection.APP_NOTICES,
                    title = getString(R.string.app_notices),
                    icon = R.drawable.ic_round_notifications_active_24,
                    summary = { appNoticesSummary() },
                    rows = {
                        appNoticeRows(onChanged) { sections.rebuild(NotificationSection.APP_NOTICES) }
                    },
                ),
            ),
            stateKey = SettingsSectionsState.STATE_NOTIFICATIONS,
            keepExpanded = SettingsRouter.hasAnchor(this),
        )

        val global = globalRows()
        setSettingsPage(
            PageHeader(
                getString(R.string.notifications), R.drawable.ic_round_notifications_outline_24,
                titleSize = 27.sp,
                iconMargin = PaddingValues(start = 24.dp, top = 24.dp, end = 38.dp, bottom = 44.dp),
            )
        ) {
            Column(Modifier.padding(horizontal = 24.dp)) {
                SettingsSectionCards(sections, anchors)
                SettingsRowList(global, tiled = true, afterOtherContent = true, popIn = true, anchors = anchors)
            }
        }

        SettingsRouter.handleHighlight(this, anchors)
        SettingsRouter.handleSectionAnchor(this, sections, anchors)
    }

    /** The one genuinely global control, below the per-source groups. */
    private fun globalRows(): List<Settings> {
        val context = this
        return listOf(
            Settings(
                type = 2,
                name = getString(R.string.use_alarm_manager_reliable),
                desc = getString(R.string.use_alarm_manager_reliable_desc),
                icon = R.drawable.ic_round_alarm_outline_24,
                isChecked = PrefManager.getVal(PrefName.UseAlarmManager),
                switch = { isChecked, view ->
                    if (isChecked) {
                        context.customAlertDialog().apply {
                            setTitle(R.string.use_alarm_manager)
                            setMessage(R.string.use_alarm_manager_confirm)
                            setPosButton(R.string.use) {
                                PrefManager.setVal(PrefName.UseAlarmManager, true)
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                    if (!(getSystemService(Context.ALARM_SERVICE) as AlarmManager).canScheduleExactAlarms()) {
                                        startActivity(Intent("android.settings.REQUEST_SCHEDULE_EXACT_ALARM"))
                                        view.checked = true
                                    }
                                }
                            }
                            setNegButton(R.string.cancel) {
                                view.checked = false
                                PrefManager.setVal(PrefName.UseAlarmManager, false)
                            }
                            show()
                        }
                    } else {
                        PrefManager.setVal(PrefName.UseAlarmManager, false)
                        TaskScheduler.create(context, true).cancelAllTasks()
                        TaskScheduler.create(context, false).scheduleAllTasks(context)
                    }
                },
            ),
        )
    }

    override fun onResume() {
        super.onResume()
        // MALSync's own switch lives on its Accounts card, so its group can be turned on or off
        // while this screen is in the back stack.
        if (::sections.isInitialized) sections.refreshSummaries()
    }
}
