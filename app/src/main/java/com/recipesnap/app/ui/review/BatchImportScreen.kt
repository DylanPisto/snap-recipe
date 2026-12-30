package com.recipesnap.app.ui.review

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.MergeType
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.recipesnap.app.data.RecipeRepository
import com.recipesnap.app.data.local.ExploreGroupStore
import com.recipesnap.app.data.model.RecipeDraft
import com.recipesnap.app.data.model.RecipeFilter
import com.recipesnap.app.data.scanner.BatchRecipeImport
import com.recipesnap.app.data.scanner.MultiRecipeDocumentParser
import java.util.Locale
import kotlinx.coroutines.launch

private const val GROUP_MODE_DETECTED = "__KEEP_DETECTED__"
private const val GROUP_MODE_UNORGANIZED = "__UNORGANIZED__"

private data class BatchCandidateItem(
    val id: Int,
    val draft: RecipeDraft,
    val selected: Boolean,
    val isDuplicate: Boolean
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BatchImportScreen(
    batch: BatchRecipeImport,
    repository: RecipeRepository,
    exploreGroupStore: ExploreGroupStore,
    onBack: () -> Unit,
    onImported: (Int) -> Unit
) {
    val scope = rememberCoroutineScope()
    val existingRecipes by repository.observeRecipes().collectAsStateWithLifecycle(emptyList())
    val groupPrefs by exploreGroupStore.state.collectAsStateWithLifecycle()

    val existingTitles = remember(existingRecipes) {
        existingRecipes.map { it.title.trim().lowercase(Locale.ROOT) }.toSet()
    }

    val availableGroups = remember(existingRecipes, groupPrefs) {
        RecipeFilter.buildGroups(
            recipes = existingRecipes,
            customGroups = groupPrefs.customGroups,
            preferredOrder = groupPrefs.groupOrder
        ).map { it.name }
    }

    val items = remember(batch) {
        mutableStateListOf<BatchCandidateItem>().apply {
            batch.drafts.forEachIndexed { idx, draft ->
                val dup = draft.title.trim().lowercase(Locale.ROOT) in existingTitles
                add(
                    BatchCandidateItem(
                        id = idx,
                        draft = draft,
                        selected = !dup,
                        isDuplicate = dup
                    )
                )
            }
        }
    }

    // Update duplicate flags once existingRecipes finishes loading from Room.
    var syncedDuplicates by remember(batch) { mutableStateOf(false) }
    LaunchedEffect(existingTitles) {
        if (!syncedDuplicates && existingTitles.isNotEmpty()) {
            syncedDuplicates = true
            for (i in items.indices) {
                val item = items[i]
                val dup = item.draft.title.trim().lowercase(Locale.ROOT) in existingTitles
                if (dup != item.isDuplicate) {
                    items[i] = item.copy(isDuplicate = dup, selected = if (dup) false else item.selected)
                }
            }
        }
    }

    val expandedIds = remember(batch) { mutableStateMapOf<Int, Boolean>() }
    var groupTarget by remember(batch) { mutableStateOf(GROUP_MODE_UNORGANIZED) }
    var showNewGroupDialog by remember { mutableStateOf(false) }
    var newGroupText by remember { mutableStateOf("") }
    var editingIndex by remember { mutableStateOf<Int?>(null) }
    var editTitleText by remember { mutableStateOf("") }
    var editCategoryText by remember { mutableStateOf("") }
    var isImporting by remember { mutableStateOf(false) }

    val selectedCount = items.count { it.selected }
    val duplicateCount = items.count { it.isDuplicate }
    val allSelected = items.isNotEmpty() && selectedCount == items.size

    if (showNewGroupDialog) {
        AlertDialog(
            onDismissRequest = {
                showNewGroupDialog = false
                newGroupText = ""
            },
            title = { Text("New Recipe Group") },
            text = {
                OutlinedTextField(
                    value = newGroupText,
                    onValueChange = { newGroupText = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Group name") },
                    placeholder = { Text("e.g. Sauces, Pastry, Mains") },
                    singleLine = true
                )
            },
            confirmButton = {
                TextButton(
                    enabled = newGroupText.trim().isNotEmpty(),
                    onClick = {
                        val clean = newGroupText.trim()
                        if (clean.isNotEmpty()) {
                            exploreGroupStore.addGroup(clean, availableGroups)
                            groupTarget = clean
                        }
                        newGroupText = ""
                        showNewGroupDialog = false
                    }
                ) {
                    Text("Create")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        newGroupText = ""
                        showNewGroupDialog = false
                    }
                ) {
                    Text("Cancel")
                }
            }
        )
    }

    val activeEditIdx = editingIndex
    if (activeEditIdx != null && activeEditIdx in items.indices) {
        AlertDialog(
            onDismissRequest = { editingIndex = null },
            title = { Text("Edit Detected Recipe") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(
                        value = editTitleText,
                        onValueChange = { editTitleText = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("Recipe title") },
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = editCategoryText,
                        onValueChange = { editCategoryText = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("Group / Category") },
                        placeholder = { Text("Optional") },
                        singleLine = true
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = editTitleText.trim().isNotEmpty(),
                    onClick = {
                        val current = items[activeEditIdx]
                        val updatedTitle = editTitleText.trim()
                        val updatedCat = editCategoryText.trim()
                        val isDup = updatedTitle.lowercase(Locale.ROOT) in existingTitles
                        items[activeEditIdx] = current.copy(
                            draft = current.draft.copy(title = updatedTitle, category = updatedCat),
                            isDuplicate = isDup
                        )
                        editingIndex = null
                    }
                ) {
                    Text("Save")
                }
            },
            dismissButton = {
                TextButton(onClick = { editingIndex = null }) {
                    Text("Cancel")
                }
            }
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "Review Multi-Recipe Import",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "${batch.sourceLabel} • ${items.size} recipes found",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack, enabled = !isImporting) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                            contentDescription = "Back"
                        )
                    }
                }
            )
        },
        bottomBar = {
            Surface(
                tonalElevation = 3.dp,
                shadowElevation = 6.dp
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    TextButton(
                        enabled = !isImporting && items.isNotEmpty(),
                        onClick = {
                            val targetState = !allSelected
                            for (i in items.indices) {
                                items[i] = items[i].copy(selected = targetState)
                            }
                        }
                    ) {
                        Text(if (allSelected) "Clear all" else "Select all")
                    }

                    Button(
                        modifier = Modifier.weight(1f),
                        enabled = !isImporting && selectedCount > 0,
                        shape = RoundedCornerShape(16.dp),
                        onClick = {
                            isImporting = true
                            scope.launch {
                                val toImport = items.filter { it.selected }
                                val targetGroupOverride = when (groupTarget) {
                                    GROUP_MODE_DETECTED -> null
                                    GROUP_MODE_UNORGANIZED -> ""
                                    else -> groupTarget
                                }

                                val groupsToRegister = mutableSetOf<String>()
                                if (!targetGroupOverride.isNullOrBlank()) {
                                    groupsToRegister.add(targetGroupOverride)
                                }

                                var imported = 0
                                for (item in toImport) {
                                    val finalCategory = targetGroupOverride ?: item.draft.category.trim()
                                    if (finalCategory.isNotBlank()) {
                                        groupsToRegister.add(finalCategory)
                                    }
                                    repository.saveRecipe(
                                        item.draft.copy(
                                            editingRecipeId = null,
                                            category = finalCategory
                                        ).toRecipe()
                                    )
                                    imported++
                                }

                                groupsToRegister.forEach { group ->
                                    exploreGroupStore.addGroup(group, availableGroups)
                                }

                                isImporting = false
                                onImported(imported)
                            }
                        }
                    ) {
                        if (isImporting) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Importing...")
                        } else {
                            Icon(
                                imageVector = Icons.Outlined.Check,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                if (selectedCount == 1) "Import 1 Recipe"
                                else "Import $selectedCount Recipes"
                            )
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item(key = "group_picker") {
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                    )
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Assign imported recipes to group",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FilterChip(
                                selected = groupTarget == GROUP_MODE_UNORGANIZED,
                                onClick = { groupTarget = GROUP_MODE_UNORGANIZED },
                                label = { Text("Unorganized") }
                            )
                            FilterChip(
                                selected = groupTarget == GROUP_MODE_DETECTED,
                                onClick = { groupTarget = GROUP_MODE_DETECTED },
                                label = { Text("Keep doc headings") }
                            )
                            if (batch.suggestedGroup.isNotBlank() &&
                                availableGroups.none { it.equals(batch.suggestedGroup, ignoreCase = true) }
                            ) {
                                FilterChip(
                                    selected = groupTarget.equals(batch.suggestedGroup, ignoreCase = true),
                                    onClick = { groupTarget = batch.suggestedGroup },
                                    label = { Text(batch.suggestedGroup) }
                                )
                            }
                            availableGroups.forEach { groupName ->
                                FilterChip(
                                    selected = groupTarget.equals(groupName, ignoreCase = true),
                                    onClick = { groupTarget = groupName },
                                    label = { Text(groupName) }
                                )
                            }
                            FilterChip(
                                selected = false,
                                onClick = { showNewGroupDialog = true },
                                label = { Text("New group") },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Outlined.Add,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            )
                        }
                        Text(
                            text = "Tap any card to inspect ingredients & method, or tap Merge up to combine a sub-recipe with the dish above it.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            if (batch.skippedHeadings.isNotEmpty() || duplicateCount > 0) {
                item(key = "safety_notice") {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            if (batch.skippedHeadings.isNotEmpty()) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Info,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                        tint = MaterialTheme.colorScheme.onSecondaryContainer
                                    )
                                    Text(
                                        text = "Skipped ${batch.skippedHeadings.size} non-recipe section${if (batch.skippedHeadings.size == 1) "" else "s"}: ${batch.skippedHeadings.joinToString(", ")}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer
                                    )
                                }
                            }
                            if (duplicateCount > 0) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.WarningAmber,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                        tint = MaterialTheme.colorScheme.onSecondaryContainer
                                    )
                                    Text(
                                        text = "$duplicateCount recipe${if (duplicateCount == 1) " is" else "s are"} already in your library (unchecked by default).",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer
                                    )
                                }
                            }
                        }
                    }
                }
            }

            itemsIndexed(
                items = items,
                key = { _, item -> item.id }
            ) { index, item ->
                val isExpanded = expandedIds[item.id] == true
                val draft = item.draft
                val effectiveGroup = when (groupTarget) {
                    GROUP_MODE_DETECTED -> draft.category.ifBlank { "Unorganised" }
                    GROUP_MODE_UNORGANIZED -> "Unorganised"
                    else -> groupTarget
                }

                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    border = if (item.selected) {
                        BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f))
                    } else {
                        BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    },
                    colors = CardDefaults.cardColors(
                        containerColor = if (item.selected) {
                            MaterialTheme.colorScheme.surface
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
                        }
                    )
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { expandedIds[item.id] = !isExpanded }
                                .padding(start = 6.dp, end = 8.dp, top = 10.dp, bottom = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = item.selected,
                                enabled = !isImporting,
                                onCheckedChange = { checked ->
                                    items[index] = item.copy(selected = checked)
                                }
                            )

                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(horizontal = 4.dp),
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Text(
                                    text = draft.title.ifBlank { "Untitled Recipe" },
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                val countsLabel = buildString {
                                    append("${draft.ingredients.size} ing")
                                    append(" • ")
                                    if (draft.steps.isEmpty()) {
                                        append("Ratios only")
                                    } else {
                                        append("${draft.steps.size} ${if (draft.steps.size == 1) "step" else "steps"}")
                                    }
                                    if (draft.servings.isNotBlank()) {
                                        append(" • ${draft.servings}")
                                    }
                                }
                                Text(
                                    text = countsLabel,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
                                    ) {
                                        Text(
                                            text = effectiveGroup,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer
                                        )
                                    }
                                    if (item.isDuplicate) {
                                        Surface(
                                            shape = RoundedCornerShape(8.dp),
                                            color = MaterialTheme.colorScheme.tertiaryContainer
                                        ) {
                                            Text(
                                                text = "Already in library",
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onTertiaryContainer
                                            )
                                        }
                                    }
                                }
                            }

                            IconButton(
                                onClick = { expandedIds[item.id] = !isExpanded }
                            ) {
                                Icon(
                                    imageVector = if (isExpanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                                    contentDescription = if (isExpanded) "Collapse preview" else "Expand preview"
                                )
                            }
                        }

                        AnimatedVisibility(visible = isExpanded) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

                                if (draft.notes.isNotBlank()) {
                                    Text(
                                        text = draft.notes,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }

                                if (draft.ingredients.isNotEmpty()) {
                                    Text(
                                        text = "Ingredients",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold
                                    )
                                    draft.ingredients.take(12).forEach { ing ->
                                        val line = listOf(ing.quantity, ing.name)
                                            .filter { it.isNotBlank() }
                                            .joinToString(" ")
                                        Text(
                                            text = "• $line",
                                            style = MaterialTheme.typography.bodySmall
                                        )
                                    }
                                    if (draft.ingredients.size > 12) {
                                        Text(
                                            text = "+ ${draft.ingredients.size - 12} more ingredients",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }

                                if (draft.steps.isNotEmpty()) {
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = "Method",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold
                                    )
                                    draft.steps.take(6).forEachIndexed { stepIdx, step ->
                                        Text(
                                            text = "${stepIdx + 1}. $step",
                                            style = MaterialTheme.typography.bodySmall
                                        )
                                    }
                                    if (draft.steps.size > 6) {
                                        Text(
                                            text = "+ ${draft.steps.size - 6} more steps",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.End,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    if (index > 0) {
                                        TextButton(
                                            enabled = !isImporting,
                                            onClick = {
                                                val prev = items[index - 1]
                                                val merged = MultiRecipeDocumentParser.mergeDrafts(
                                                    base = prev.draft,
                                                    addition = item.draft
                                                )
                                                items[index - 1] = prev.copy(draft = merged)
                                                items.removeAt(index)
                                                expandedIds[prev.id] = true
                                            }
                                        ) {
                                            Icon(
                                                imageVector = Icons.AutoMirrored.Outlined.MergeType,
                                                contentDescription = null,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text("Merge with above")
                                        }
                                    }
                                    TextButton(
                                        enabled = !isImporting,
                                        onClick = {
                                            editingIndex = index
                                            editTitleText = item.draft.title
                                            editCategoryText = item.draft.category
                                        }
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.Edit,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Edit")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
