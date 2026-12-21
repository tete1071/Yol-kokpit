package com.example.ui.screens

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.EvStation
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LocalCafe
import androidx.compose.material.icons.rounded.LocalGasStation
import androidx.compose.material.icons.rounded.LocalHospital
import androidx.compose.material.icons.rounded.LocalParking
import androidx.compose.material.icons.rounded.Navigation
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Work
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.NavigationHelper
import com.example.data.PoiCategory
import com.example.data.SavedShortcut
import com.example.data.YolKokpitCatalog
import com.example.ui.MainUiState
import com.example.ui.theme.LocalCockpitAccents
import com.example.ui.theme.SoftViolet

@Composable
fun PlacesScreen(
    uiState: MainUiState,
    onSaveShortcut: (id: String, label: String, address: String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val navErrorText = stringResource(R.string.car_nav_error)
    val accents = LocalCockpitAccents.current
    val scrollState = rememberScrollState()
    var editingShortcut by remember { mutableStateOf<SavedShortcut?>(null) }

    fun launchQuery(query: String) {
        val ok = NavigationHelper.launchPhoneNavigation(context, query)
        if (!ok) {
            Toast.makeText(
                context,
                navErrorText,
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 640.dp)
                .verticalScroll(scrollState)
                .padding(horizontal = 20.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Hero Banner
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(156.dp)
                    .clip(RoundedCornerShape(24.dp))
            ) {
                Image(
                    painter = painterResource(id = R.drawable.img_cockpit_banner_1797791272262),
                    contentDescription = "Gece kokpit manzarası",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    Color.Black.copy(alpha = 0.25f),
                                    Color.Black.copy(alpha = 0.82f)
                                )
                            )
                        )
                )
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(18.dp)
                ) {
                    Text(
                        text = stringResource(R.string.places_title),
                        style = MaterialTheme.typography.headlineMedium,
                        color = Color.White
                    )
                    Text(
                        text = stringResource(R.string.places_subtitle),
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White.copy(alpha = 0.85f)
                    )
                }
            }

            // Saved Shortcuts
            Text(
                text = stringResource(R.string.places_saved_header),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground
            )

            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                uiState.settings.allShortcuts.forEach { shortcut ->
                    val icon = when (shortcut.id) {
                        "home" -> Icons.Rounded.Home
                        "work" -> Icons.Rounded.Work
                        else -> Icons.Rounded.Star
                    }
                    val accent = when (shortcut.id) {
                        "home" -> MaterialTheme.colorScheme.primary
                        "work" -> accents.connectedGreen
                        else -> accents.warningAmber
                    }
                    SavedShortcutRow(
                        shortcut = shortcut,
                        icon = icon,
                        accent = accent,
                        onNavigate = {
                            if (shortcut.address.isNotBlank()) {
                                launchQuery(shortcut.address)
                            } else {
                                editingShortcut = shortcut
                            }
                        },
                        onEdit = { editingShortcut = shortcut }
                    )
                }
            }

            // POI Categories Grid (2 columns)
            Text(
                text = stringResource(R.string.places_categories_header),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground
            )

            val chunked = YolKokpitCatalog.categories.chunked(2)
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                chunked.forEach { pair ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        pair.forEach { category ->
                            PoiCategoryCard(
                                category = category,
                                onClick = { launchQuery(category.defaultQuery) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                        if (pair.size == 1) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }

    editingShortcut?.let { shortcut ->
        EditShortcutDialog(
            shortcut = shortcut,
            onDismiss = { editingShortcut = null },
            onSave = { newLabel, newAddress ->
                onSaveShortcut(shortcut.id, newLabel, newAddress)
                editingShortcut = null
            }
        )
    }
}

@Composable
private fun SavedShortcutRow(
    shortcut: SavedShortcut,
    icon: ImageVector,
    accent: Color,
    onNavigate: () -> Unit,
    onEdit: () -> Unit
) {
    val accents = LocalCockpitAccents.current
    val hasAddress = shortcut.address.isNotBlank()

    Surface(
        onClick = onNavigate,
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, accents.cardBorder),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("shortcut_row_${shortcut.id}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .background(accent.copy(alpha = 0.14f), RoundedCornerShape(14.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = shortcut.label,
                    tint = accent,
                    modifier = Modifier.size(22.dp)
                )
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = shortcut.label,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = if (hasAddress) shortcut.address else stringResource(R.string.place_add_address),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (hasAddress) {
                Icon(
                    imageVector = Icons.Rounded.Navigation,
                    contentDescription = stringResource(R.string.action_navigate),
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
            }

            IconButton(
                onClick = onEdit,
                modifier = Modifier.testTag("edit_shortcut_${shortcut.id}")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Edit,
                    contentDescription = stringResource(R.string.action_edit),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
private fun PoiCategoryCard(
    category: PoiCategory,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accents = LocalCockpitAccents.current
    val (icon, tint) = when (category.id) {
        "fuel" -> Icons.Rounded.LocalGasStation to accents.warningAmber
        "ev" -> Icons.Rounded.EvStation to accents.connectedGreen
        "parking" -> Icons.Rounded.LocalParking to MaterialTheme.colorScheme.primary
        "coffee" -> Icons.Rounded.LocalCafe to SoftViolet
        "service" -> Icons.Rounded.Build to Color(0xFFFF7A6B)
        else -> Icons.Rounded.LocalHospital to accents.alertRed
    }

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, accents.cardBorder),
        modifier = modifier.testTag("poi_card_${category.id}")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .background(tint.copy(alpha = 0.14f), RoundedCornerShape(14.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = category.title,
                    tint = tint,
                    modifier = Modifier.size(24.dp)
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = category.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = category.subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun EditShortcutDialog(
    shortcut: SavedShortcut,
    onDismiss: () -> Unit,
    onSave: (label: String, address: String) -> Unit
) {
    var label by remember(shortcut.id) { mutableStateOf(shortcut.label) }
    var address by remember(shortcut.id) { mutableStateOf(shortcut.address) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = stringResource(R.string.place_edit_dialog_title),
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = label,
                    onValueChange = { label = it },
                    label = { Text(stringResource(R.string.place_label_field)) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("shortcut_label_input")
                )
                OutlinedTextField(
                    value = address,
                    onValueChange = { address = it },
                    label = { Text(stringResource(R.string.place_address_field)) },
                    maxLines = 3,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("shortcut_address_input")
                )
                if (address.isNotBlank()) {
                    OutlinedButton(
                        onClick = { address = "" },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(stringResource(R.string.action_clear))
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(label, address) },
                modifier = Modifier.testTag("shortcut_save_button")
            ) {
                Text(stringResource(R.string.action_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}
