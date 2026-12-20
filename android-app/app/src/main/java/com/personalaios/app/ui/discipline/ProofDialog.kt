package com.personalaios.app.ui.discipline

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.personalaios.app.data.remote.ProofSubmitRequest
import com.personalaios.app.data.remote.QuotaKeys
import com.personalaios.app.ui.OsViewModel
import com.personalaios.app.ui.theme.OsColors
import com.personalaios.app.util.ImageCompressor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** Proof-of-Work: a count log, an optional note and an optional camera photo (JPEG < 500 KB). */
@Composable
fun ProofDialog(vm: OsViewModel, onDismiss: () -> Unit) {
    val dashboard by vm.dashboard.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val block = dashboard?.activeBlock

    var quotaKey by rememberSaveable { mutableStateOf(block?.quotaKey?.takeIf { it in QuotaKeys.all } ?: QuotaKeys.SNAP) }
    var count by rememberSaveable { mutableIntStateOf(1) }
    var note by rememberSaveable { mutableStateOf("") }
    var photoPath by rememberSaveable { mutableStateOf<String?>(null) }
    var image by remember { mutableStateOf<String?>(null) }
    var imageKb by rememberSaveable { mutableIntStateOf(0) }
    var photoError by rememberSaveable { mutableStateOf<String?>(null) }

    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { taken ->
        val path = photoPath
        if (taken && path != null) {
            scope.launch {
                val bytes = withContext(Dispatchers.Default) {
                    val file = File(path)
                    val result = runCatching { ImageCompressor.toJpegBytes(file) }.getOrNull()
                    file.delete()
                    result
                }
                if (bytes == null) {
                    photoError = "Could not read that photo. Try again."
                } else {
                    image = ImageCompressor.toBase64(bytes)
                    imageKb = bytes.size / 1000
                    photoError = null
                }
            }
        }
    }

    AlertDialog(
        onDismissRequest = { if (busy != "proof") onDismiss() },
        containerColor = OsColors.Panel,
        title = { Text("Submit Proof") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (block != null) Text("Block: ${block.title}", color = OsColors.TextDim, style = MaterialTheme.typography.bodySmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    QuotaKeys.all.forEach { key ->
                        FilterChip(selected = quotaKey == key, onClick = { quotaKey = key }, label = { Text(QuotaKeys.label(key)) })
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Completed now", modifier = Modifier.weight(1f))
                    OutlinedButton(onClick = { if (count > 0) count-- }, contentPadding = PaddingValues(0.dp), modifier = Modifier.size(44.dp)) { Text("−") }
                    Text("$count", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(horizontal = 16.dp))
                    OutlinedButton(onClick = { if (count < 60) count++ }, contentPadding = PaddingValues(0.dp), modifier = Modifier.size(44.dp)) { Text("+") }
                }
                OutlinedTextField(
                    value = note, onValueChange = { note = it.take(280) }, modifier = Modifier.fillMaxWidth(),
                    label = { Text("Note (optional)") }, minLines = 2,
                )
                OutlinedButton(
                    onClick = {
                        runCatching {
                            val dir = File(context.cacheDir, "proof").apply { mkdirs() }
                            val file = File(dir, "proof_${System.currentTimeMillis()}.jpg")
                            photoPath = file.path
                            camera.launch(FileProvider.getUriForFile(context, "${context.packageName}.files", file))
                        }.onFailure { photoError = "No camera app available." }
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(if (image != null) "Photo attached · $imageKb KB · retake" else "Add camera photo") }
                photoError?.let { Text(it, color = OsColors.Bad, style = MaterialTheme.typography.bodySmall) }
            }
        },
        confirmButton = {
            Button(
                enabled = busy == null && (count > 0 || image != null || note.isNotBlank()),
                onClick = {
                    vm.submitProof(
                        ProofSubmitRequest(
                            blockId = block?.id.orEmpty(), quotaKey = quotaKey, incrementBy = count,
                            note = note.trim(), imageBase64Optional = image,
                        ),
                        onDone = onDismiss,
                    )
                },
            ) { Text(if (busy == "proof") "Verifying…" else "Submit") }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = busy != "proof") { Text("Cancel") } },
    )
}
