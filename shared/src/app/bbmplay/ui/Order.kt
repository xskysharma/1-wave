package app.bbmplay.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.unit.*
import app.bbmplay.*
import app.bbmplay.data.*

// One way to put songs in order, for every list of the user's own. The library keeps what was chosen for each list.

/** The orders a list of songs can stand in. The names are kept in the library file. */
internal enum class Order(val label: String) { Own(word("List order")), Added(word("Newest")), Title(word("Title")), Artist(word("Artist")), Album(word("Album")), Length(word("Longest")), Plays(word("Most played")) }

/** For lists that stand with the newest song first, and for playlists, which have an order of their own. */
internal val datedOrders = Order.entries - Order.Own
internal val listOrders = Order.entries.toList()
/** A playlist from elsewhere doesn't say when a song joined it. */
internal val foreignOrders = Order.entries - Order.Added

/** [songs] stand as they are kept: a playlist with the newest at its end, every other list with the newest first. Songs that are alike in what is asked keep their places. */
internal fun ordered(songs: List<Track>, by: Order, plays: Map<String, Int> = emptyMap(), newestLast: Boolean = false): List<Track> {
    fun <K : Comparable<K>> on(key: (Track) -> K): List<Track> { val keys = songs.map(key); return songs.indices.sortedBy { keys[it] }.map { songs[it] } }
    fun place(t: Track) = "%06d".format(java.util.Locale.ROOT, if (t.number > 0) t.number else 999_999)
    // What has no singer or album comes last, not first.
    fun late(s: String) = if (s.isBlank()) "\uFFFF" else s.lowercase()
    return when (by) {
        Order.Own -> songs
        Order.Added -> if (newestLast) songs.asReversed().toList() else songs
        Order.Title -> on { late(it.title) }
        Order.Artist -> on { late(it.artist) + "\u0000" + late(it.album?.name.orEmpty()) + "\u0000" + place(it) }
        Order.Album -> on { late(it.album?.name.orEmpty()) + "\u0000" + place(it) }
        Order.Length -> on { -it.seconds }
        Order.Plays -> on { -(plays[it.id] ?: 0) }
    }
}
internal fun playCounts(l: List<Play>): Map<String, Int> = l.groupingBy { it.i }.eachCount()
/** How often each song was heard, counted only while a list asks for it. */
@Composable internal fun playsFor(by: Order): Map<String, Int> { val app = LocalApp.current; return if (by != Order.Plays) emptyMap() else { val h by app.library.history.collectAsState(); remember(h.size) { playCounts(h) } } }

/** The order the list called [key] stands in. */
internal fun orderOf(d: LibraryData, key: String, orders: List<Order>): Order = d.orders[key]?.let { n -> orders.firstOrNull { it.name == n } } ?: orders[0]

/** Says how a list is sorted, and changes it. It looks and works the same everywhere. */
@Composable internal fun SortKey(orders: List<String>, order: Int, modifier: Modifier = Modifier, onOrder: (Int) -> Unit) { val menu = LocalMenu.current
    // On a television nothing lies beside it: Right stays here, instead of on to another row.
    Box(if (LocalForm.current == Form.Tv) modifier.lane().focusGroup() else modifier) { Row(Modifier.height(44.dp).tap(CircleShape, label = tr("Sorted by {0}. Change the order", orders[order])) { menu(Menu.Pick(tr("Sort by"), orders, order, run = onOrder)) }.padding(start = 14.dp, end = 10.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
        T(orders[order], Type.item.copy(fontSize = 14.5.sp), color = paint.soft); Ic(Icons.Rounded.UnfoldMore, 18.dp, paint.soft) } } }
/** The same for a list of songs whose order is remembered under [key]. */
@Composable internal fun SongSort(key: String, orders: List<Order>, order: Order, modifier: Modifier = Modifier) { val app = LocalApp.current
    SortKey(orders.map { tr(it.label) }, orders.indexOf(order).coerceAtLeast(0), modifier) { app.library.order(key, orders[it].name.takeIf { n -> n != orders[0].name }) } }
