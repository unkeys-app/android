package com.unkeys.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.unkeys.R
import com.unkeys.data.ReplacementRule
import com.unkeys.data.RuleMode
import com.unkeys.data.RuleTemplate
import com.unkeys.data.TextPostProcessor
import java.util.UUID

enum class RulesSectionKind {
    WORDS,
    REGEX,
}

private val WORD_TEMPLATES = listOf(
    RuleTemplate(
        titleRes = R.string.tpl_koroche,
        rule = ReplacementRule(pattern = "короче", replacement = "крч", mode = RuleMode.PLAIN),
    ),
    RuleTemplate(
        titleRes = R.string.tpl_etc,
        rule = ReplacementRule(pattern = "и так далее", replacement = "итд", mode = RuleMode.PLAIN),
    ),
    RuleTemplate(
        titleRes = R.string.tpl_please,
        rule = ReplacementRule(pattern = "пожалуйста", replacement = "пж", mode = RuleMode.PLAIN),
    ),
)

private val REGEX_TEMPLATES = listOf(
    RuleTemplate(
        titleRes = R.string.tpl_lowercase,
        rule = ReplacementRule(mode = RuleMode.LOWERCASE),
    ),
    RuleTemplate(
        titleRes = R.string.tpl_trailing_dot,
        rule = ReplacementRule(pattern = "\\.+$", replacement = "", mode = RuleMode.REGEX),
    ),
    RuleTemplate(
        titleRes = R.string.tpl_spaces,
        rule = ReplacementRule(pattern = "\\s{2,}", replacement = " ", mode = RuleMode.REGEX),
    ),
    RuleTemplate(
        titleRes = R.string.tpl_no_commas,
        rule = ReplacementRule(pattern = ",", replacement = "", mode = RuleMode.REGEX),
    ),
    RuleTemplate(
        titleRes = R.string.tpl_em_dash,
        rule = ReplacementRule(pattern = "\\s*[-—]\\s*", replacement = " — ", mode = RuleMode.REGEX),
    ),
    RuleTemplate(
        titleRes = R.string.tpl_alternating,
        rule = ReplacementRule(mode = RuleMode.ALTERNATING_CASE),
    ),
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TextRulesScreen(
    kind: RulesSectionKind,
    rules: List<ReplacementRule>,
    onRulesChange: (List<ReplacementRule>) -> Unit,
    onBack: () -> Unit,
) {
    val isWords = kind == RulesSectionKind.WORDS
    val titleRes = if (isWords) R.string.setting_rules_words else R.string.setting_rules_regex
    val sampleRes = if (isWords) R.string.rules_preview_sample_words else R.string.rules_preview_sample_regex
    val emptyRes = if (isWords) R.string.rules_words_empty else R.string.rules_regex_empty
    val templates = if (isWords) WORD_TEMPLATES else REGEX_TEMPLATES

    val defaultSample = stringResource(sampleRes)
    var sampleText by remember(defaultSample) { mutableStateOf(defaultSample) }
    var editingRule by remember { mutableStateOf<ReplacementRule?>(null) }
    var showAddDialog by remember { mutableStateOf(false) }
    var showTemplatesDialog by remember { mutableStateOf(false) }

    BackHandler(onBack = onBack)

    val visibleRules = remember(rules, kind) {
        if (isWords) rules.filter { it.mode == RuleMode.PLAIN }
        else rules.filter { it.mode != RuleMode.PLAIN }
    }

    val previewOutput = remember(sampleText, visibleRules) {
        TextPostProcessor.apply(sampleText, visibleRules)
    }

    val bgColor = MaterialTheme.colorScheme.surfaceContainerLow
    val cardColor = if (isSystemInDarkTheme()) {
        MaterialTheme.colorScheme.surfaceContainer
    } else {
        MaterialTheme.colorScheme.surfaceContainerLowest
    }

    Scaffold(
        containerColor = bgColor,
        topBar = {
            CenterAlignedTopAppBar(
                title = {
                    Text(
                        text = stringResource(titleRes),
                        style = MaterialTheme.typography.titleLarge,
                    )
                },
                navigationIcon = {
                    TextButton(onClick = onBack) {
                        Text(
                            text = stringResource(R.string.action_back),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = bgColor),
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // Live preview card
            Column {
                Text(
                    text = stringResource(R.string.rules_preview_label),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(bottom = 8.dp),
                )
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    color = cardColor,
                ) {
                    Column {
                        TextField(
                            value = sampleText,
                            onValueChange = { sampleText = it },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = false,
                            maxLines = 3,
                            colors = TextFieldDefaults.colors(
                                focusedContainerColor = Color.Transparent,
                                unfocusedContainerColor = Color.Transparent,
                                focusedIndicatorColor = Color.Transparent,
                                unfocusedIndicatorColor = Color.Transparent,
                            ),
                        )
                        HorizontalDivider(
                            modifier = Modifier.padding(horizontal = 16.dp),
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
                        )
                        Text(
                            text = previewOutput,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                        )
                    }
                }
            }

            // Action buttons
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Button(
                    onClick = { showAddDialog = true },
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp),
                    shape = RoundedCornerShape(16.dp),
                ) {
                    Text(stringResource(R.string.rules_add))
                }
                OutlinedButton(
                    onClick = { showTemplatesDialog = true },
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp),
                    shape = RoundedCornerShape(16.dp),
                ) {
                    Text(stringResource(R.string.rules_templates))
                }
            }

            if (visibleRules.isEmpty()) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    color = cardColor,
                ) {
                    Text(
                        text = stringResource(emptyRes),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 22.dp),
                    )
                }
            } else {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    color = cardColor,
                ) {
                    Column {
                        visibleRules.forEachIndexed { index, rule ->
                            RuleRow(
                                rule = rule,
                                onToggle = { enabled ->
                                    onRulesChange(
                                        rules.map { if (it.id == rule.id) it.copy(enabled = enabled) else it },
                                    )
                                },
                                onEdit = {
                                    if (rule.mode == RuleMode.PLAIN || rule.mode == RuleMode.REGEX) {
                                        editingRule = rule
                                    }
                                },
                                onDelete = {
                                    onRulesChange(rules.filterNot { it.id == rule.id })
                                },
                            )
                            if (index < visibleRules.lastIndex) {
                                HorizontalDivider(
                                    modifier = Modifier.padding(horizontal = 16.dp),
                                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
                                )
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(24.dp))
        }
    }

    if (showAddDialog) {
        RuleEditorDialog(
            isRegex = !isWords,
            initial = null,
            onSave = { newRule ->
                onRulesChange(rules + newRule)
                showAddDialog = false
            },
            onDismiss = { showAddDialog = false },
        )
    }

    editingRule?.let { target ->
        RuleEditorDialog(
            isRegex = target.mode == RuleMode.REGEX,
            initial = target,
            onSave = { updated ->
                onRulesChange(rules.map { if (it.id == target.id) updated else it })
                editingRule = null
            },
            onDismiss = { editingRule = null },
        )
    }

    if (showTemplatesDialog) {
        AlertDialog(
            onDismissRequest = { showTemplatesDialog = false },
            title = { Text(stringResource(R.string.rules_templates)) },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    templates.forEach { tpl ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onRulesChange(
                                        rules + tpl.rule.copy(id = UUID.randomUUID().toString(), enabled = true),
                                    )
                                    showTemplatesDialog = false
                                }
                                .padding(vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = stringResource(tpl.titleRes),
                                style = MaterialTheme.typography.bodyLarge,
                                modifier = Modifier.weight(1f),
                            )
                            if (tpl.rule.mode == RuleMode.REGEX) {
                                Text(
                                    text = stringResource(R.string.rules_mode_regex),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showTemplatesDialog = false }) {
                    Text(stringResource(R.string.action_close))
                }
            },
        )
    }
}

@Composable
private fun RuleRow(
    rule: ReplacementRule,
    onToggle: (Boolean) -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val deleteEmpty = stringResource(R.string.rules_delete_empty)
    val title = when (rule.mode) {
        RuleMode.ALTERNATING_CASE -> stringResource(R.string.rules_alternating_title)
        RuleMode.LOWERCASE -> stringResource(R.string.rules_lowercase_title)
        RuleMode.LOWERCASE_NO_DOT -> stringResource(R.string.rules_lowercase_no_dot_title)
        else -> {
            val rhs = rule.replacement.ifEmpty { deleteEmpty }
            "${rule.pattern} → $rhs"
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onEdit)
            .padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = if (rule.enabled) {
                    MaterialTheme.colorScheme.onSurface
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
            if (rule.mode == RuleMode.REGEX) {
                Text(
                    text = stringResource(R.string.rules_mode_regex),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
        Spacer(Modifier.width(8.dp))
        Switch(checked = rule.enabled, onCheckedChange = onToggle)
        IconButton(onClick = onDelete, modifier = Modifier.size(40.dp)) {
            Icon(
                painterResource(R.drawable.ic_ui_delete),
                contentDescription = stringResource(R.string.cd_delete),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
private fun RuleEditorDialog(
    isRegex: Boolean,
    initial: ReplacementRule?,
    onSave: (ReplacementRule) -> Unit,
    onDismiss: () -> Unit,
) {
    var pattern by remember { mutableStateOf(initial?.pattern.orEmpty()) }
    var replacement by remember { mutableStateOf(initial?.replacement.orEmpty()) }

    val regexError = remember(pattern, isRegex) {
        if (isRegex) TextPostProcessor.validateRegex(pattern) else null
    }
    val canSave = pattern.isNotEmpty() && regexError == null

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(stringResource(if (initial == null) R.string.rules_add else R.string.rules_edit))
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                TextField(
                    value = pattern,
                    onValueChange = { pattern = it },
                    label = {
                        Text(
                            stringResource(if (isRegex) R.string.rules_field_regex else R.string.rules_field_find),
                        )
                    },
                    isError = regexError != null,
                    supportingText = regexError?.let { err -> { Text(err) } },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                TextField(
                    value = replacement,
                    onValueChange = { replacement = it },
                    label = { Text(stringResource(R.string.rules_field_replace)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = canSave,
                onClick = {
                    val saved = (initial ?: ReplacementRule()).copy(
                        pattern = pattern,
                        replacement = replacement,
                        mode = if (isRegex) RuleMode.REGEX else RuleMode.PLAIN,
                    )
                    onSave(saved)
                },
            ) {
                Text(stringResource(R.string.rules_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        },
    )
}
