package ani.dantotsu.profile.notification

/**
 * Gmail-style swipes on notification cards: right marks read (or unread again), left deletes.
 *
 * Only the card moves; the row's backdrop stays put and shows the action, its icon growing once
 * the swipe has gone far enough to count. Left is only offered on cards that can be deleted. The
 * gesture is the list row's (NotificationTab); the card draws it ([NotificationItem.Card]).
 */
object NotificationSwipe {
    /** Fraction of the list's width a swipe has to travel to go through. */
    const val THRESHOLD = 0.35f
}
