package com.unkeys.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.unkeys.R

@Composable
fun PrivacyPolicyDialog(onDismiss: () -> Unit) {
    LegalTextDialog(
        title = stringResource(R.string.setting_privacy_policy),
        body = stringResource(R.string.legal_privacy_body),
        onDismiss = onDismiss,
    )
}

@Composable
fun TermsOfUseDialog(onDismiss: () -> Unit) {
    LegalTextDialog(
        title = stringResource(R.string.setting_terms_of_use),
        body = stringResource(R.string.legal_terms_body),
        onDismiss = onDismiss,
    )
}

@Composable
fun OpenSourceLicensesDialog(onDismiss: () -> Unit) {
    val items = listOf(
        LicenseEntry("sherpa-onnx", "k2-fsa / next-gen Kaldi", "Apache License 2.0"),
        LicenseEntry("Jetpack Compose & AndroidX", "Google LLC", "Apache License 2.0"),
        LicenseEntry("Material 3 Components", "Google LLC", "Apache License 2.0"),
        LicenseEntry("Kotlin Stdlib & Coroutines", "JetBrains s.r.o.", "Apache License 2.0"),
        LicenseEntry("Geist Font Family", "Vercel Inc.", "SIL Open Font License 1.1"),
        LicenseEntry(
            "Speech Recognition Models",
            "OpenAI (Whisper), Salute (GigaAM), NVIDIA (Parakeet), FunAudioLLM (SenseVoice), Useful Sensors (Moonshine)",
            "MIT / CC-BY-4.0 / upstream model licenses",
        ),
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.setting_licenses)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items.forEachIndexed { idx, entry ->
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = entry.name,
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.Medium,
                        )
                        Text(
                            text = entry.author,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = entry.license,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    if (idx < items.lastIndex) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_close))
            }
        },
    )
}

private data class LicenseEntry(
    val name: String,
    val author: String,
    val license: String,
)

@Composable
private fun LegalTextDialog(
    title: String,
    body: String,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    text = body,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(4.dp))
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_close))
            }
        },
    )
}
