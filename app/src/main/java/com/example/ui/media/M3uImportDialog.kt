package com.example.ui.media

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.media.MediaChannelType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun M3uImportDialog(
    isImporting: Boolean,
    onDismiss: () -> Unit,
    onImportUrl: (name: String, url: String, onDone: (Boolean) -> Unit) -> Unit,
    onImportContent: (name: String, content: String, onDone: (Boolean) -> Unit) -> Unit,
    onAddManualChannel: (
        name: String,
        streamUrl: String,
        type: MediaChannelType,
        groupTitle: String,
        onDone: (Boolean) -> Unit
    ) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var selectedTab by remember { mutableIntStateOf(0) }

    var listName by remember { mutableStateOf("") }
    var m3uUrl by remember { mutableStateOf("") }
    var m3uRawText by remember { mutableStateOf("") }

    var channelName by remember { mutableStateOf("") }
    var channelUrl by remember { mutableStateOf("") }
    var channelGroup by remember { mutableStateOf("") }
    var channelType by remember { mutableStateOf(MediaChannelType.TV) }
    var fileReadError by remember { mutableStateOf<String?>(null) }

    val filePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        fileReadError = null
        scope.launch {
            val content = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                }.getOrNull()
            }
            if (!content.isNullOrBlank()) {
                val suggestedName = listName.ifBlank {
                    uri.lastPathSegment?.substringAfterLast('/')
                        ?.removeSuffix(".m3u8")?.removeSuffix(".m3u")
                        ?.take(40).orEmpty()
                }
                onImportContent(suggestedName, content) { ok ->
                    if (ok) onDismiss()
                }
            } else {
                fileReadError = "Dosya okunamadı. Geçerli bir .m3u veya .m3u8 dosyası seçin."
            }
        }
    }

    AlertDialog(
        onDismissRequest = { if (!isImporting) onDismiss() },
        title = { Text("M3U / Kanal Ekle") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                TabRow(selectedTabIndex = selectedTab) {
                    Tab(
                        selected = selectedTab == 0,
                        onClick = { selectedTab = 0 },
                        text = { Text("URL", maxLines = 1) }
                    )
                    Tab(
                        selected = selectedTab == 1,
                        onClick = { selectedTab = 1 },
                        text = { Text("Dosya", maxLines = 1) }
                    )
                    Tab(
                        selected = selectedTab == 2,
                        onClick = { selectedTab = 2 },
                        text = { Text("Kanal", maxLines = 1) }
                    )
                }

                when (selectedTab) {
                    0 -> {
                        Text(
                            text = "Çevrimiçi bir .m3u veya .m3u8 liste bağlantısı ekleyin.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        OutlinedTextField(
                            value = listName,
                            onValueChange = { listName = it },
                            label = { Text("Liste Adı (İsteğe bağlı)") },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("m3u_name_input")
                        )
                        OutlinedTextField(
                            value = m3uUrl,
                            onValueChange = { m3uUrl = it },
                            label = { Text("M3U Bağlantısı (https://...)") },
                            placeholder = { Text("https://ornek.com/liste.m3u") },
                            leadingIcon = { Icon(Icons.Rounded.Link, contentDescription = null) },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("m3u_url_input")
                        )
                    }
                    1 -> {
                        Text(
                            text = "Telefonunuzdaki .m3u / .m3u8 dosyasını seçin veya içeriği aşağıya yapıştırın.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        OutlinedTextField(
                            value = listName,
                            onValueChange = { listName = it },
                            label = { Text("Liste Adı (İsteğe bağlı)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedButton(
                            onClick = {
                                filePicker.launch(arrayOf("*/*"))
                            },
                            enabled = !isImporting,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("m3u_pick_file_button")
                        ) {
                            Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Dosyadan .m3u / .m3u8 Seç")
                        }
                        if (fileReadError != null) {
                            Text(
                                text = fileReadError.orEmpty(),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                        OutlinedTextField(
                            value = m3uRawText,
                            onValueChange = { m3uRawText = it },
                            label = { Text("veya #EXTM3U metnini yapıştır") },
                            minLines = 3,
                            maxLines = 5,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("m3u_raw_text_input")
                        )
                    }
                    else -> {
                        Text(
                            text = "Tek bir canlı TV veya radyo yayın adresi ekleyin.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(
                                selected = channelType == MediaChannelType.TV,
                                onClick = { channelType = MediaChannelType.TV },
                                leadingIcon = {
                                    Icon(Icons.Rounded.LiveTv, contentDescription = null, modifier = Modifier.size(16.dp))
                                },
                                label = { Text("Canlı TV") },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                    selectedLabelColor = MaterialTheme.colorScheme.primary
                                )
                            )
                            FilterChip(
                                selected = channelType == MediaChannelType.RADIO,
                                onClick = { channelType = MediaChannelType.RADIO },
                                leadingIcon = {
                                    Icon(Icons.Rounded.Radio, contentDescription = null, modifier = Modifier.size(16.dp))
                                },
                                label = { Text("Radyo") },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                    selectedLabelColor = MaterialTheme.colorScheme.primary
                                )
                            )
                        }
                        OutlinedTextField(
                            value = channelName,
                            onValueChange = { channelName = it },
                            label = { Text("Kanal Adı") },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("manual_channel_name_input")
                        )
                        OutlinedTextField(
                            value = channelUrl,
                            onValueChange = { channelUrl = it },
                            label = { Text("Yayın URL (m3u8, mp3, aac)") },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("manual_channel_url_input")
                        )
                        OutlinedTextField(
                            value = channelGroup,
                            onValueChange = { channelGroup = it },
                            label = { Text("Kategori (İsteğe bağlı)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                enabled = !isImporting,
                onClick = {
                    when (selectedTab) {
                        0 -> onImportUrl(listName, m3uUrl) { ok -> if (ok) onDismiss() }
                        1 -> if (m3uRawText.isNotBlank()) {
                            onImportContent(listName, m3uRawText) { ok -> if (ok) onDismiss() }
                        }
                        else -> onAddManualChannel(
                            channelName,
                            channelUrl,
                            channelType,
                            channelGroup
                        ) { ok -> if (ok) onDismiss() }
                    }
                },
                modifier = Modifier.testTag("m3u_confirm_button")
            ) {
                if (isImporting) {
                    CircularProgressIndicator(
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(18.dp),
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                } else {
                    Text(if (selectedTab == 2) "Ekle" else "İçe Aktar")
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !isImporting
            ) {
                Text("İptal")
            }
        }
    )
}
