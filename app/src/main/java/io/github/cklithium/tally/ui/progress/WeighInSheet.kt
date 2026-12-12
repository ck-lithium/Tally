package io.github.cklithium.tally.ui.progress

import android.content.ActivityNotFoundException
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import io.github.cklithium.tally.ui.components.sheetWindowInsets
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import io.github.cklithium.tally.data.FoodRepository
import io.github.cklithium.tally.data.db.WeighIn
import io.github.cklithium.tally.domain.parseDecimal
import io.github.cklithium.tally.ui.components.NumberField
import io.github.cklithium.tally.ui.components.toFieldText
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Add or edit a weigh-in: date, weight, optional measurements, optional photo, note. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WeighInSheet(
    vm: ProgressViewModel,
    editing: WeighIn?,
    lastWeight: Double?,
    onDismiss: () -> Unit,
    onDelete: (WeighIn) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var date by remember { mutableStateOf(editing?.let { LocalDate.parse(it.date) } ?: LocalDate.now()) }
    var weight by remember { mutableStateOf((editing?.weightKg ?: lastWeight).toFieldText()) }
    var waist by remember { mutableStateOf(editing?.waistCm.toFieldText()) }
    var chest by remember { mutableStateOf(editing?.chestCm.toFieldText()) }
    var arm by remember { mutableStateOf(editing?.armCm.toFieldText()) }
    var thigh by remember { mutableStateOf(editing?.thighCm.toFieldText()) }
    var note by remember { mutableStateOf(editing?.note.orEmpty()) }
    var photo by remember { mutableStateOf(editing?.photoFile) }
    var thumb by remember { mutableStateOf(editing?.thumbFile) }
    var measurements by remember { mutableStateOf(listOf(waist, chest, arm, thigh).any { it.isNotEmpty() }) }
    var pickDate by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val newFiles = remember { mutableListOf<String>() } // imported during this sheet; removed if not saved

    fun onImage(uri: Uri?) {
        if (uri == null) return
        busy = true; error = null
        scope.launch {
            runCatching { vm.importPhoto(uri) }
                .onSuccess { s ->
                    if (photo != null && photo in newFiles) vm.photos.delete(photo, thumb)
                    photo = s.photo; thumb = s.thumb
                    newFiles += listOf(s.photo, s.thumb)
                }
                .onFailure { error = "Couldn't read that photo." }
            busy = false
        }
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { onImage(it) }
    var cameraUri by remember { mutableStateOf<Uri?>(null) }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok -> if (ok) onImage(cameraUri) }

    fun close(saved: Boolean) {
        val keep = setOf(photo, thumb)
        if (!saved) newFiles.forEach { vm.photos.delete(it) } else newFiles.filter { it !in keep }.forEach { vm.photos.delete(it) }
        onDismiss()
    }

    val weightValue = parseDecimal(weight)
    ModalBottomSheet(onDismissRequest = { close(false) }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), contentWindowInsets = { sheetWindowInsets() }) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(if (editing == null) "Add weigh-in" else "Edit weigh-in", style = MaterialTheme.typography.titleMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedButton(onClick = { pickDate = true }, modifier = Modifier.heightIn(min = 56.dp)) {
                    Icon(Icons.Outlined.CalendarMonth, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp))
                    Text(date.format(DateTimeFormatter.ofPattern("EEE d MMM yyyy", Locale.UK)))
                }
                NumberField(weight, { weight = it }, "Weight", Modifier.weight(1f), suffix = "kg")
            }
            TextButton(onClick = { measurements = !measurements }, modifier = Modifier.heightIn(min = 48.dp)) {
                Text("Measurements (optional)")
                Icon(if (measurements) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore, null)
            }
            if (measurements) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NumberField(waist, { waist = it }, "Waist", Modifier.weight(1f), suffix = "cm")
                    NumberField(chest, { chest = it }, "Chest", Modifier.weight(1f), suffix = "cm")
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NumberField(arm, { arm = it }, "Arm", Modifier.weight(1f), suffix = "cm")
                    NumberField(thigh, { thigh = it }, "Thigh", Modifier.weight(1f), suffix = "cm")
                }
            }
            Text("Photo (optional)", style = MaterialTheme.typography.titleSmall)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                if (busy) CircularProgressIndicator(Modifier.size(32.dp))
                photo?.let {
                    AsyncImage(
                        model = vm.photos.file(it),
                        contentDescription = "Progress photo preview",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.size(96.dp).clip(RoundedCornerShape(12.dp)),
                    )
                }
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    OutlinedButton(
                        onClick = {
                            try {
                                vm.newCameraUri().also { cameraUri = it; camera.launch(it) }
                            } catch (_: ActivityNotFoundException) {
                                error = "No camera app found. Choose a photo instead."
                            }
                        },
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                        Icon(Icons.Outlined.PhotoCamera, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp))
                        Text(if (photo == null) "Take photo" else "Retake")
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        OutlinedButton(
                            onClick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) {
                            Icon(Icons.Outlined.PhotoLibrary, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("Choose")
                        }
                        if (photo != null) TextButton(onClick = {
                            if (photo in newFiles) vm.photos.delete(photo, thumb)
                            photo = null; thumb = null
                        }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Remove") }
                    }
                }
            }
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            OutlinedTextField(note, { note = it }, label = { Text("Note") }, modifier = Modifier.fillMaxWidth())
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (editing != null) {
                    TextButton(onClick = { onDelete(editing); close(saved = false) }, modifier = Modifier.heightIn(min = 48.dp)) {
                        Text("Delete", color = MaterialTheme.colorScheme.error)
                    }
                }
                Spacer(Modifier.weight(1f))
                Button(
                    enabled = weightValue != null && weightValue > 0 && !busy,
                    onClick = {
                        vm.save(
                            WeighIn(
                                id = editing?.id ?: FoodRepository.newId(),
                                date = date.toString(),
                                weightKg = weightValue!!,
                                waistCm = parseDecimal(waist), chestCm = parseDecimal(chest),
                                armCm = parseDecimal(arm), thighCm = parseDecimal(thigh),
                                note = note.trim().ifEmpty { null },
                                photoFile = photo, thumbFile = thumb,
                            )
                        )
                        close(saved = true)
                    },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) { Text("Save") }
            }
        }
    }

    if (pickDate) {
        val state = rememberDatePickerState(initialSelectedDateMillis = date.atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli())
        DatePickerDialog(
            onDismissRequest = { pickDate = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let { date = Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate() }
                    pickDate = false
                }) { Text("OK") }
            },
        ) { DatePicker(state) }
    }
}
