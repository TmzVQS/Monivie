package app.monivie.ui

import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.util.Size
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddAPhoto
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Photos d'une sortie : vignettes, ajout depuis la galerie (sans permission), ouverture dans la galerie. */
@Composable
fun PhotosRow(photos: List<String>, onChange: (List<String>) -> Unit) {
    val c = Palette.colors
    val context = LocalContext.current
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(10)) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        // Garder l'accès après redémarrage (sélecteur de photos d'Android)
        uris.forEach { runCatching { context.contentResolver.takePersistableUriPermission(it, Intent.FLAG_GRANT_READ_URI_PERMISSION) } }
        onChange(photos + uris.map { it.toString() })
    }
    var removing by remember { mutableStateOf<String?>(null) }
    Row(Modifier.padding(top = 12.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        photos.forEach { u ->
            Box {
                Thumb(u, Modifier.size(96.dp).clip(RoundedCornerShape(12.dp)).clickable {
                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(u)).setDataAndType(Uri.parse(u), "image/*").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)) }
                })
                Box(Modifier.align(Alignment.TopEnd).padding(4.dp).size(24.dp).clip(RoundedCornerShape(12.dp)).background(c.background.copy(alpha = 0.7f))
                    .clickable { removing = u }, contentAlignment = Alignment.Center) {
                    Icon(Icons.Default.Close, "Retirer la photo", tint = c.text, modifier = Modifier.size(16.dp))
                }
            }
        }
        Column(Modifier.size(96.dp).clip(RoundedCornerShape(12.dp)).background(c.field.copy(alpha = 0.6f))
            .clickable { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Icon(Icons.Default.AddAPhoto, null, tint = c.accent)
            Text(if (photos.isEmpty()) "Photos" else "Ajouter", style = MaterialTheme.typography.labelMedium, color = c.textSecondary)
        }
    }
    removing?.let { u ->
        AlertDialog(onDismissRequest = { removing = null },
            title = { Text("Retirer cette photo de la sortie ?") },
            text = { Text("Elle reste dans votre galerie.") },
            confirmButton = { TextButton(onClick = { onChange(photos - u); removing = null }) { Text("Retirer") } },
            dismissButton = { TextButton(onClick = { removing = null }) { Text("Annuler") } })
    }
}

/** Vignette chargée hors du fil principal (miniature du système, légère). */
@Composable
private fun Thumb(uri: String, modifier: Modifier) {
    val c = Palette.colors
    val context = LocalContext.current
    val bmp by produceState<Bitmap?>(null, uri) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                val u = Uri.parse(uri)
                if (Build.VERSION.SDK_INT >= 29) context.contentResolver.loadThumbnail(u, Size(256, 256), null)
                else context.contentResolver.openInputStream(u)?.use { s ->
                    android.graphics.BitmapFactory.decodeStream(s, null, android.graphics.BitmapFactory.Options().apply { inSampleSize = 8 })
                }
            }.getOrNull()
        }
    }
    val b = bmp
    if (b != null) Image(b.asImageBitmap(), null, modifier, contentScale = ContentScale.Crop)
    else Box(modifier.background(c.card))
}
