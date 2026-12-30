package com.recipesnap.app.ui.detail

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.StickyNote2
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.QrCode2
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.recipesnap.app.data.RecipeRepository
import com.recipesnap.app.data.local.ExploreGroupStore
import com.recipesnap.app.data.local.MeasurementPreferencesStore
import com.recipesnap.app.data.model.QuantityScaler
import com.recipesnap.app.data.model.Recipe
import com.recipesnap.app.data.model.RecipeFilter
import com.recipesnap.app.data.model.UnitConverter
import com.recipesnap.app.ui.components.SaveToGroupSheet
import com.recipesnap.app.ui.qr.ShareRecipeDockSheet
import java.io.File
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecipeDetailScreen(
    recipeId: Long,
    repository: RecipeRepository,
    exploreGroupStore: ExploreGroupStore,
    measurementPrefs: MeasurementPreferencesStore,
    onBack: () -> Unit,
    onEdit: (Recipe) -> Unit,
) {
    val recipeFlow = remember(recipeId) { repository.observeRecipe(recipeId) }
    val initialRecipe = remember(recipeId) {
        repository.currentRecipes.firstOrNull { it.id == recipeId }
    }
    val recipe by recipeFlow.collectAsStateWithLifecycle(initialValue = initialRecipe)
    val allRecipes by repository.observeRecipes().collectAsStateWithLifecycle(initialValue = emptyList())
    val groupPrefs by exploreGroupStore.state.collectAsStateWithLifecycle()
    val unitSystem by measurementPrefs.unitSystem.collectAsStateWithLifecycle()

    val availableGroups = remember(allRecipes, groupPrefs) {
        RecipeFilter.buildGroups(
            recipes = allRecipes,
            customGroups = groupPrefs.customGroups,
            preferredOrder = groupPrefs.groupOrder,
            includeUncategorized = false,
        ).map { it.name }
    }

    val scope = rememberCoroutineScope()
    var showDeleteDialog by rememberSaveable { mutableStateOf(false) }
    var showSaveSheet by rememberSaveable { mutableStateOf(false) }
    var showShareQrSheet by rememberSaveable { mutableStateOf(false) }
    var scaleMultiplier by rememberSaveable { mutableDoubleStateOf(1.0) }
    var cookingModeEnabled by rememberSaveable { mutableStateOf(false) }
    var completedSteps by rememberSaveable { mutableStateOf(emptySet<Int>()) }

    val view = LocalView.current
    DisposableEffect(view, cookingModeEnabled) {
        if (cookingModeEnabled) {
            view.keepScreenOn = true
        }
        onDispose {
            view.keepScreenOn = false
        }
    }

    val isScaled = !QuantityScaler.isDefaultScale(scaleMultiplier)
    val scaleLabel = QuantityScaler.formatMultiplier(scaleMultiplier)

    val currentForQr = recipe
    if (showShareQrSheet && currentForQr != null) {
        ShareRecipeDockSheet(
            allRecipes = allRecipes,
            fixedRecipe = currentForQr,
            onDismiss = { showShareQrSheet = false },
        )
    }

    val currentForSave = recipe
    if (showSaveSheet && currentForSave != null) {
        SaveToGroupSheet(
            recipe = currentForSave,
            availableGroups = availableGroups,
            onSelectGroup = { groupName ->
                scope.launch {
                    repository.assignCategory(currentForSave.id, groupName)
                }
            },
            onCreateAndSelectGroup = { newGroup ->
                exploreGroupStore.addGroup(newGroup, availableGroups)
                scope.launch {
                    repository.assignCategory(currentForSave.id, newGroup)
                }
            },
            onMoveToUnorganized = {
                scope.launch {
                    repository.assignCategory(currentForSave.id, "")
                }
            },
            onDismiss = { showSaveSheet = false },
        )
    }

    if (showDeleteDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            title = { Text("Are you sure?") },
            text = {
                Text("Delete \"${recipe?.title.orEmpty()}\" from your phone? This can't be undone.")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeleteDialog = false
                        scope.launch {
                            repository.deleteRecipe(recipeId)
                            onBack()
                        }
                    },
                ) {
                    Text(
                        text = "Yes, delete",
                        color = MaterialTheme.colorScheme.error,
                        fontWeight = FontWeight.Bold,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteDialog = false }) {
                    Text("Cancel")
                }
            },
        )
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text("Recipe") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                            contentDescription = "Back",
                        )
                    }
                },
                actions = {
                    val current = recipe
                    if (current != null) {
                        IconButton(
                            onClick = {
                                scope.launch {
                                    repository.setFavorite(current.id, !current.isFavorite)
                                }
                            },
                        ) {
                            Icon(
                                imageVector = if (current.isFavorite) {
                                    Icons.Filled.Favorite
                                } else {
                                    Icons.Outlined.FavoriteBorder
                                },
                                contentDescription = if (current.isFavorite) {
                                    "Remove from favorites"
                                } else {
                                    "Add to favorites"
                                },
                                tint = if (current.isFavorite) {
                                    Color(0xFFD94356)
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                },
                            )
                        }
                        IconButton(onClick = { showShareQrSheet = true }) {
                            Icon(
                                imageVector = Icons.Outlined.QrCode2,
                                contentDescription = "Share recipe QR",
                            )
                        }
                        IconButton(onClick = { showSaveSheet = true }) {
                            Icon(
                                imageVector = if (current.category.isNotBlank()) {
                                    Icons.Filled.Bookmark
                                } else {
                                    Icons.Outlined.BookmarkBorder
                                },
                                contentDescription = "Save to group",
                                tint = if (current.category.isNotBlank()) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                },
                            )
                        }
                        IconButton(onClick = { onEdit(current) }) {
                            Icon(
                                imageVector = Icons.Outlined.Edit,
                                contentDescription = "Edit recipe",
                            )
                        }
                        IconButton(onClick = { showDeleteDialog = true }) {
                            Icon(
                                imageVector = Icons.Outlined.DeleteOutline,
                                contentDescription = "Delete recipe",
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
            )
        },
    ) { innerPadding ->
        val current = recipe
        if (current == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "Recipe not found.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            return@Scaffold
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            val imageFile = current.sourceImagePath?.let { File(it) }?.takeIf { it.exists() }
            if (imageFile != null) {
                AsyncImage(
                    model = imageFile,
                    contentDescription = current.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(220.dp)
                        .clip(RoundedCornerShape(22.dp)),
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val categoryText = current.category.ifBlank { "Unorganized • Add to group" }
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (current.category.isNotBlank()) {
                            MaterialTheme.colorScheme.secondaryContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant
                        },
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .clickable { showSaveSheet = true },
                    ) {
                        Text(
                            text = categoryText,
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            color = if (current.category.isNotBlank()) {
                                MaterialTheme.colorScheme.onSecondaryContainer
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        )
                    }

                    Spacer(modifier = Modifier.width(8.dp))

                    Surface(
                        onClick = { cookingModeEnabled = !cookingModeEnabled },
                        shape = RoundedCornerShape(12.dp),
                        color = if (cookingModeEnabled) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant
                        },
                        border = if (cookingModeEnabled) {
                            null
                        } else {
                            BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        },
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            Icon(
                                imageVector = if (cookingModeEnabled) {
                                    Icons.Filled.LightMode
                                } else {
                                    Icons.Outlined.LightMode
                                },
                                contentDescription = if (cookingModeEnabled) {
                                    "Disable cooking mode screen lock"
                                } else {
                                    "Enable cooking mode keep screen on"
                                },
                                modifier = Modifier.size(15.dp),
                                tint = if (cookingModeEnabled) {
                                    MaterialTheme.colorScheme.onPrimary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                            )
                            Text(
                                text = if (cookingModeEnabled) "Screen awake" else "Cooking mode",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = if (cookingModeEnabled) {
                                    MaterialTheme.colorScheme.onPrimary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                            )
                        }
                    }
                }

                Text(
                    text = current.title,
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                )
            }

            if (current.ingredients.isNotEmpty()) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surface,
                    ),
                    elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 14.dp),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "Ingredients",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.weight(1f),
                            )
                            if (isScaled) {
                                TextButton(onClick = { scaleMultiplier = 1.0 }) {
                                    Text("Reset")
                                }
                            }
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = if (isScaled) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.primaryContainer
                                },
                            ) {
                                Text(
                                    text = scaleLabel,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isScaled) {
                                        MaterialTheme.colorScheme.onPrimary
                                    } else {
                                        MaterialTheme.colorScheme.onPrimaryContainer
                                    },
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                )
                            }
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .padding(horizontal = 16.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            QuantityScaler.QUICK_PRESETS.forEach { preset ->
                                val selected = abs(scaleMultiplier - preset) < 0.005
                                FilterChip(
                                    selected = selected,
                                    onClick = { scaleMultiplier = preset },
                                    label = {
                                        Text(
                                            text = QuantityScaler.formatMultiplier(preset),
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                        )
                                    },
                                )
                            }
                        }

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 2.dp),
                        ) {
                            val stopIndex = QuantityScaler.nearestStopIndex(scaleMultiplier)
                            val maxIdx = QuantityScaler.SCALE_STOPS.lastIndex
                            Slider(
                                value = stopIndex.toFloat(),
                                onValueChange = { value ->
                                    val idx = value.roundToInt().coerceIn(0, maxIdx)
                                    scaleMultiplier = QuantityScaler.SCALE_STOPS[idx]
                                },
                                valueRange = 0f..maxIdx.toFloat(),
                                steps = (maxIdx - 1).coerceAtLeast(0),
                                colors = SliderDefaults.colors(
                                    thumbColor = MaterialTheme.colorScheme.primary,
                                    activeTrackColor = MaterialTheme.colorScheme.primary,
                                    inactiveTrackColor = MaterialTheme.colorScheme.surfaceVariant,
                                ),
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                listOf("¼x", "1x", "5x", "10x", "15x").forEach { tick ->
                                    Text(
                                        text = tick,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(6.dp))

                        current.ingredients.forEachIndexed { index, ingredient ->
                            val formatted = UnitConverter.formatIngredient(
                                ingredient = ingredient,
                                multiplier = scaleMultiplier,
                                system = unitSystem,
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.Top,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .padding(top = 8.dp)
                                        .size(7.dp)
                                        .background(
                                            color = MaterialTheme.colorScheme.primary,
                                            shape = CircleShape,
                                        ),
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                if (formatted.quantity.isNotBlank()) {
                                    Text(
                                        text = formatted.quantity,
                                        style = MaterialTheme.typography.bodyLarge,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (isScaled) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.onSurface
                                        },
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                }
                                Text(
                                    text = formatted.name,
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            if (index < current.ingredients.lastIndex) {
                                HorizontalDivider(
                                    modifier = Modifier.padding(horizontal = 16.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant,
                                )
                            }
                        }
                    }
                }
            }

            if (current.steps.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Method",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                    )

                    current.steps.forEachIndexed { index, step ->
                        val isDone = index in completedSteps
                        val formattedStep = UnitConverter.convertTemperaturesInText(
                            text = step,
                            system = unitSystem,
                        )
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    completedSteps = if (isDone) {
                                        completedSteps - index
                                    } else {
                                        completedSteps + index
                                    }
                                },
                            shape = RoundedCornerShape(18.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = if (isDone) {
                                    MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)
                                } else {
                                    MaterialTheme.colorScheme.surface
                                },
                            ),
                            elevation = CardDefaults.cardElevation(
                                defaultElevation = if (isDone) 0.dp else 1.dp,
                            ),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                verticalAlignment = Alignment.Top,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(30.dp)
                                        .background(
                                            color = if (isDone) {
                                                MaterialTheme.colorScheme.secondary
                                            } else {
                                                MaterialTheme.colorScheme.primaryContainer
                                            },
                                            shape = CircleShape,
                                        ),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    if (isDone) {
                                        Icon(
                                            imageVector = Icons.Outlined.Check,
                                            contentDescription = "Done",
                                            tint = MaterialTheme.colorScheme.onSecondary,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    } else {
                                        Text(
                                            text = "${index + 1}",
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.width(12.dp))
                                Text(
                                    text = formattedStep,
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = if (isDone) {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }
                }
            }

            if (current.notes.isNotBlank()) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                    ),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.StickyNote2,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp),
                            )
                            Text(
                                text = "Notes",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                        Text(
                            text = current.notes,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}
