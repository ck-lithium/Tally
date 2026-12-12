package io.github.cklithium.tally.ui.progress

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil3.compose.AsyncImage
import io.github.cklithium.tally.data.PhotoStore
import io.github.cklithium.tally.data.db.WeighIn
import io.github.cklithium.tally.domain.formatNumber
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private val longDate = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.UK)
fun WeighIn.caption() = "${LocalDate.parse(date).format(longDate)} · ${formatNumber(weightKg)} kg"

/** Full-screen photo; swipe between all progress photos. */
@Composable
fun PhotoViewer(entries: List<WeighIn>, startId: String, photos: PhotoStore, onDismiss: () -> Unit) {
    val start = entries.indexOfFirst { it.id == startId }.coerceAtLeast(0)
    val pager = rememberPagerState(initialPage = start) { entries.size }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            HorizontalPager(pager, Modifier.fillMaxSize()) { page ->
                val w = entries[page]
                Box(Modifier.fillMaxSize()) {
                    AsyncImage(
                        model = photos.file(w.photoFile!!),
                        contentDescription = "Progress photo, ${w.caption()}",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize(),
                    )
                    Text(
                        w.caption(),
                        color = Color.White,
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.align(Alignment.BottomCenter).systemBarsPadding().padding(24.dp),
                    )
                }
            }
            IconButton(onClick = onDismiss, modifier = Modifier.systemBarsPadding().padding(8.dp)) {
                Icon(Icons.Outlined.Close, "Close", tint = Color.White)
            }
        }
    }
}

/** Two photos side by side with dates and weights. */
@Composable
fun CompareDialog(entries: List<WeighIn>, photos: PhotoStore, onDismiss: () -> Unit) {
    var a by remember { mutableStateOf(entries.first().id) }
    var b by remember { mutableStateOf(entries.last().id) }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().systemBarsPadding().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Compare photos", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                    IconButton(onClick = onDismiss) { Icon(Icons.Outlined.Close, "Close") }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(a, b).forEach { id ->
                        val w = entries.first { it.id == id }
                        Column(Modifier.weight(1f)) {
                            AsyncImage(
                                model = photos.file(w.photoFile!!),
                                contentDescription = "Photo ${w.caption()}",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxWidth().aspectRatio(3f / 4f).clip(RoundedCornerShape(12.dp)),
                            )
                            Text(w.caption(), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 4.dp))
                        }
                    }
                }
                Text("Left photo", style = MaterialTheme.typography.labelLarge)
                PhotoChips(entries, a) { a = it }
                Text("Right photo", style = MaterialTheme.typography.labelLarge)
                PhotoChips(entries, b) { b = it }
            }
        }
    }
}

@Composable
private fun PhotoChips(entries: List<WeighIn>, selected: String, onPick: (String) -> Unit) {
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(entries, key = { it.id }) { w ->
            FilterChip(
                selected = w.id == selected,
                onClick = { onPick(w.id) },
                label = { Text(LocalDate.parse(w.date).format(DateTimeFormatter.ofPattern("d MMM yy", Locale.UK))) },
                modifier = Modifier.heightIn(min = 48.dp),
            )
        }
    }
}

