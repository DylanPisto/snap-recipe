package com.recipesnap.app.ui.feed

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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.RestaurantMenu
import androidx.compose.material.icons.outlined.Scale
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.recipesnap.app.data.RecipeRepository
import com.recipesnap.app.data.local.ExploreGroupStore
import com.recipesnap.app.data.local.MeasurementPreferencesStore
import com.recipesnap.app.data.local.MeasurementSystem
import com.recipesnap.app.data.model.QuantityScaler
import com.recipesnap.app.data.model.Recipe
import com.recipesnap.app.data.model.RecipeFilter
import com.recipesnap.app.data.model.UnitConverter
import com.recipesnap.app.data.scanner.BackgroundScanQueue
import com.recipesnap.app.data.scanner.BackgroundScanQueueState
import com.recipesnap.app.ui.components.BackgroundScanProgressBanner
import com.recipesnap.app.ui.components.SaveToGroupSheet
import java.io.File
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

private val FALLBACK_GRADIENTS: List<List<Color>> = listOf(
    listOf(Color(0xFF5D2614), Color(0xFF2B140E), Color(0xFF140B09)),
    listOf(Color(0xFF29432B), Color(0xFF18261A), Color(0xFF0E1510)),
    listOf(Color(0xFF5C3D18), Color(0xFF2C1D0E), Color(0xFF140E08)),
    listOf(Color(0xFF4A2535), Color(0xFF26121C), Color(0xFF13090E)),
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecipeFeedScreen(
    feedTitle: String,
    category: String?,
    searchQuery: String?,
    favoritesOnly: Boolean = false,
    initialRecipeId: Long? = null,
    sortAlphabetically: Boolean = false,
    repository: RecipeRepository,
    exploreGroupStore: ExploreGroupStore,
    measurementPrefs: MeasurementPreferencesStore,
    backgroundScanQueue: BackgroundScanQueue? = null,
    onBack: () -> Unit,
    onOpenRecipeDetail: (Long) -> Unit,
    onEditRecipe: (Recipe) -> Unit,
    onScanClick: () -> Unit,
) {
    val allRecipes by repository.observeRecipes().collectAsStateWithLifecycle(
        initialValue = repository.currentRecipes,
    )
    val groupPrefs by exploreGroupStore.state.collectAsStateWithLifecycle()
    val unitSystem by measurementPrefs.unitSystem.collectAsStateWithLifecycle()
    val queueState = backgroundScanQueue?.state?.collectAsStateWithLifecycle()?.value
        ?: BackgroundScanQueueState()
    val isUnorganizedFeed = remember(category, feedTitle) {
        category.equals(RecipeFilter.UNORGANIZED_LABEL, ignoreCase = true) ||
            feedTitle.equals(RecipeFilter.UNORGANIZED_LABEL, ignoreCase = true)
    }
    val scope = rememberCoroutineScope()

    val recipes = remember(allRecipes, category, searchQuery, favoritesOnly, sortAlphabetically) {
        val filtered = RecipeFilter.filterRecipes(
            recipes = allRecipes,
            category = category,
            searchQuery = searchQuery,
            favoritesOnly = favoritesOnly,
        )
        if (sortAlphabetically) {
            filtered.sortedBy { it.title.trim().lowercase(Locale.ROOT) }
        } else {
            filtered
        }
    }

    val availableGroups = remember(allRecipes, groupPrefs) {
        RecipeFilter.buildGroups(
            recipes = allRecipes,
            customGroups = groupPrefs.customGroups,
            preferredOrder = groupPrefs.groupOrder,
            includeUncategorized = false,
        ).map { it.name }
    }

    val recipeScales = remember { mutableStateMapOf<Long, Double>() }
    var scaleSheetRecipe by remember { mutableStateOf<Recipe?>(null) }
    var saveSheetRecipe by remember { mutableStateOf<Recipe?>(null) }
    var pendingDeleteRecipe by remember { mutableStateOf<Recipe?>(null) }

    pendingDeleteRecipe?.let { target ->
        AlertDialog(
            onDismissRequest = { pendingDeleteRecipe = null },
            title = { Text("Delete \"${target.title}\"?") },
            text = { Text("This will permanently remove this recipe from your phone.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingDeleteRecipe = null
                        scope.launch {
                            repository.deleteRecipe(target.id)
                        }
                    },
                ) {
                    Text(
                        text = "Delete",
                        color = MaterialTheme.colorScheme.error,
                        fontWeight = FontWeight.Bold,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteRecipe = null }) {
                    Text("Cancel")
                }
            },
        )
    }

    saveSheetRecipe?.let { target ->
        SaveToGroupSheet(
            recipe = target,
            availableGroups = availableGroups,
            onSelectGroup = { groupName ->
                saveSheetRecipe = null
                scope.launch {
                    repository.assignCategory(target.id, groupName)
                }
            },
            onCreateAndSelectGroup = { newGroup ->
                exploreGroupStore.addGroup(newGroup, availableGroups)
                saveSheetRecipe = null
                scope.launch {
                    repository.assignCategory(target.id, newGroup)
                }
            },
            onMoveToUnorganized = {
                saveSheetRecipe = null
                scope.launch {
                    repository.assignCategory(target.id, "")
                }
            },
            onDismiss = { saveSheetRecipe = null },
        )
    }

    scaleSheetRecipe?.let { targetRecipe ->
        val currentScale = recipeScales[targetRecipe.id] ?: 1.0
        val isScaled = !QuantityScaler.isDefaultScale(currentScale)
        val scaleLabel = QuantityScaler.formatMultiplier(currentScale)
        val maxStopIndex = (QuantityScaler.SCALE_STOPS.size - 1).coerceAtLeast(1)
        val currentStopIndex = QuantityScaler.nearestStopIndex(currentScale)

        ModalBottomSheet(
            onDismissRequest = { scaleSheetRecipe = null },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 20.dp, bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Scale \"${targetRecipe.title}\"",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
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
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = if (isScaled) {
                                MaterialTheme.colorScheme.onPrimary
                            } else {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            },
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                        )
                    }
                }

                Text(
                    text = "Tap a preset or slide to scale from ¼x up to 15x.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    QuantityScaler.QUICK_PRESETS.forEach { preset ->
                        FilterChip(
                            selected = abs(currentScale - preset) < 1e-4,
                            onClick = { recipeScales[targetRecipe.id] = preset },
                            label = {
                                Text(
                                    text = QuantityScaler.formatMultiplier(preset),
                                    fontWeight = FontWeight.SemiBold,
                                )
                            },
                        )
                    }
                }

                Column(modifier = Modifier.fillMaxWidth()) {
                    Slider(
                        value = currentStopIndex.toFloat(),
                        onValueChange = { value ->
                            val idx = value.roundToInt().coerceIn(0, maxStopIndex)
                            recipeScales[targetRecipe.id] = QuantityScaler.SCALE_STOPS[idx]
                        },
                        valueRange = 0f..maxStopIndex.toFloat(),
                        steps = (maxStopIndex - 1).coerceAtLeast(0),
                        modifier = Modifier.fillMaxWidth(),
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

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (isScaled) {
                        TextButton(onClick = { recipeScales[targetRecipe.id] = 1.0 }) {
                            Text("Reset to 1x")
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                    }
                    Button(
                        onClick = { scaleSheetRecipe = null },
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Text("Done")
                    }
                }
            }
        }
    }

    if (recipes.isEmpty()) {
        EmptyFeedScreen(
            feedTitle = feedTitle,
            isUnorganizedFeed = isUnorganizedFeed,
            queueState = queueState,
            onDismissQueueStatus = { backgroundScanQueue?.dismissStatus() },
            onBack = onBack,
            onScanClick = onScanClick,
        )
        return
    }

    val initialPage = remember(recipes, initialRecipeId) {
        if (initialRecipeId == null) {
            0
        } else {
            recipes.indexOfFirst { it.id == initialRecipeId }.coerceAtLeast(0)
        }
    }

    val pagerState = rememberPagerState(initialPage = initialPage) { recipes.size }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF140E0C)),
    ) {
        VerticalPager(
            state = pagerState,
            modifier = Modifier.fillMaxSize(),
            userScrollEnabled = scaleSheetRecipe == null && saveSheetRecipe == null && pendingDeleteRecipe == null,
            key = { page -> recipes.getOrNull(page)?.id ?: page },
        ) { page ->
            val recipe = recipes.getOrNull(page) ?: return@VerticalPager
            val scale = recipeScales[recipe.id] ?: 1.0
            RecipeFeedPage(
                recipe = recipe,
                pageIndex = page,
                totalCount = recipes.size,
                scaleMultiplier = scale,
                unitSystem = unitSystem,
                onOpenFullRecipe = { onOpenRecipeDetail(recipe.id) },
                onOpenScaleSheet = { scaleSheetRecipe = recipe },
                onToggleFavorite = {
                    scope.launch {
                        repository.setFavorite(recipe.id, !recipe.isFavorite)
                    }
                },
                onOpenSaveSheet = { saveSheetRecipe = recipe },
                onEditRecipe = { onEditRecipe(recipe) },
                onDeleteRecipe = { pendingDeleteRecipe = recipe },
            )
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(
                    shape = CircleShape,
                    color = Color.Black.copy(alpha = 0.45f),
                ) {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                            contentDescription = "Back to browse",
                            tint = Color.White,
                        )
                    }
                }

                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = Color.Black.copy(alpha = 0.5f),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = feedTitle,
                            color = Color.White,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "• ${(pagerState.currentPage + 1).coerceIn(1, recipes.size)}/${recipes.size}",
                            color = Color.White.copy(alpha = 0.8f),
                            style = MaterialTheme.typography.labelMedium,
                        )
                    }
                }

                Spacer(modifier = Modifier.size(48.dp))
            }

            if (isUnorganizedFeed && queueState.hasBannerContent) {
                BackgroundScanProgressBanner(
                    state = queueState,
                    onDismiss = { backgroundScanQueue?.dismissStatus() },
                    darkOverlayStyle = true,
                )
            }
        }
    }
}

@Composable
private fun RecipeFeedPage(
    recipe: Recipe,
    pageIndex: Int,
    totalCount: Int,
    scaleMultiplier: Double,
    unitSystem: MeasurementSystem,
    onOpenFullRecipe: () -> Unit,
    onOpenScaleSheet: () -> Unit,
    onToggleFavorite: () -> Unit,
    onOpenSaveSheet: () -> Unit,
    onEditRecipe: () -> Unit,
    onDeleteRecipe: () -> Unit,
) {
    val imageFile = recipe.sourceImagePath?.let { File(it) }?.takeIf { it.exists() }
    val gradient = FALLBACK_GRADIENTS[pageIndex % FALLBACK_GRADIENTS.size]
    val isScaled = !QuantityScaler.isDefaultScale(scaleMultiplier)
    val scaleLabel = QuantityScaler.formatMultiplier(scaleMultiplier)

    Box(modifier = Modifier.fillMaxSize()) {
        if (imageFile != null) {
            AsyncImage(
                model = imageFile,
                contentDescription = recipe.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0.0f to Color.Black.copy(alpha = 0.62f),
                            0.35f to Color.Black.copy(alpha = 0.56f),
                            0.7f to Color.Black.copy(alpha = 0.68f),
                            1.0f to Color.Black.copy(alpha = 0.85f),
                        ),
                    ),
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Brush.verticalGradient(gradient)),
            ) {
                Icon(
                    imageVector = Icons.Outlined.RestaurantMenu,
                    contentDescription = null,
                    tint = Color.White.copy(alpha = 0.08f),
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(180.dp),
                )
            }
        }

        Column(
            modifier = Modifier
                .align(Alignment.Center)
                .fillMaxWidth()
                .padding(start = 24.dp, top = 28.dp, end = 24.dp, bottom = 36.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Surface(
                onClick = onOpenSaveSheet,
                shape = RoundedCornerShape(10.dp),
                color = if (recipe.category.isBlank()) {
                    Color.White.copy(alpha = 0.18f)
                } else {
                    MaterialTheme.colorScheme.primary.copy(alpha = 0.92f)
                },
            ) {
                Text(
                    text = recipe.category.ifBlank { "Unorganized • Tap to sort" },
                    color = Color.White,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                )
            }

            Text(
                text = recipe.title,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onOpenFullRecipe),
                color = Color.White,
                style = MaterialTheme.typography.headlineLarge,
                fontWeight = FontWeight.ExtraBold,
                textAlign = TextAlign.Center,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )

            Surface(
                onClick = onOpenFullRecipe,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                color = Color.Black.copy(alpha = 0.48f),
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = if (recipe.ingredients.isNotEmpty()) "Ingredients" else "Recipe Details",
                            color = Color.White,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (isScaled) {
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = MaterialTheme.colorScheme.primary,
                                ) {
                                    Text(
                                        text = scaleLabel,
                                        color = Color.White,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                    )
                                }
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = "Open",
                                    color = Color.White.copy(alpha = 0.78f),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Icon(
                                    imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                                    contentDescription = "Open recipe",
                                    tint = Color.White.copy(alpha = 0.78f),
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }

                    if (recipe.ingredients.isNotEmpty()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 320.dp)
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            recipe.ingredients.forEach { ingredient ->
                                val line = UnitConverter.formatIngredient(
                                    ingredient = ingredient,
                                    multiplier = scaleMultiplier,
                                    system = unitSystem,
                                ).displayLine()
                                Text(
                                    text = "• $line",
                                    color = Color.White.copy(alpha = 0.94f),
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                            }
                        }
                    } else {
                        Text(
                            text = if (recipe.steps.isNotEmpty()) {
                                "${recipe.steps.size} method steps — tap to open"
                            } else {
                                "Tap to open recipe details & edit"
                            },
                            color = Color.White.copy(alpha = 0.8f),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FeedActionPill(
                    icon = Icons.Outlined.Scale,
                    label = "Scale $scaleLabel",
                    highlighted = isScaled,
                    onClick = onOpenScaleSheet,
                )
                FeedIconCircle(
                    icon = if (recipe.isFavorite) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                    contentDescription = if (recipe.isFavorite) {
                        "Remove from favourites"
                    } else {
                        "Add to favourites"
                    },
                    containerColor = if (recipe.isFavorite) {
                        Color(0xFFD94356)
                    } else {
                        Color.Black.copy(alpha = 0.52f)
                    },
                    onClick = onToggleFavorite,
                )
                FeedIconCircle(
                    icon = if (recipe.category.isNotBlank()) Icons.Filled.Bookmark else Icons.Outlined.BookmarkBorder,
                    contentDescription = "Save to group",
                    containerColor = Color.Black.copy(alpha = 0.52f),
                    onClick = onOpenSaveSheet,
                )
                FeedIconCircle(
                    icon = Icons.Outlined.Edit,
                    contentDescription = "Edit recipe",
                    onClick = onEditRecipe,
                )
                FeedIconCircle(
                    icon = Icons.Outlined.DeleteOutline,
                    contentDescription = "Delete recipe",
                    containerColor = Color(0xCC9E2A2B),
                    onClick = onDeleteRecipe,
                )
            }
        }

        if (pageIndex < totalCount - 1) {
            Row(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = 18.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Outlined.KeyboardArrowUp,
                    contentDescription = null,
                    tint = Color.White.copy(alpha = 0.7f),
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = "Swipe up for next",
                    color = Color.White.copy(alpha = 0.7f),
                    style = MaterialTheme.typography.labelSmall,
                )
            }
        }
    }
}

@Composable
private fun FeedActionPill(
    icon: ImageVector,
    label: String,
    highlighted: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        color = if (highlighted) {
            MaterialTheme.colorScheme.primary
        } else {
            Color.Black.copy(alpha = 0.52f)
        },
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = "Scale recipe",
                tint = Color.White,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = label,
                color = Color.White,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}

@Composable
private fun FeedIconCircle(
    icon: ImageVector,
    contentDescription: String,
    containerColor: Color = Color.Black.copy(alpha = 0.52f),
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        modifier = Modifier.size(44.dp),
        shape = CircleShape,
        color = containerColor,
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = Color.White,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Suppress("unused")
@Composable
private fun OverlayMetaBadge(
    icon: ImageVector,
    text: String,
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = Color(0xFFFFB59D),
            modifier = Modifier.size(16.dp),
        )
        Text(
            text = text,
            color = Color.White,
            style = MaterialTheme.typography.labelLarge,
        )
    }
}

@Composable
private fun EmptyFeedScreen(
    feedTitle: String,
    isUnorganizedFeed: Boolean,
    queueState: BackgroundScanQueueState,
    onDismissQueueStatus: () -> Unit,
    onBack: () -> Unit,
    onScanClick: () -> Unit,
) {
    val showBanner = isUnorganizedFeed && queueState.hasBannerContent

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        IconButton(
            onClick = onBack,
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(12.dp),
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                contentDescription = "Back",
            )
        }

        if (showBanner) {
            BackgroundScanProgressBanner(
                state = queueState,
                onDismiss = onDismissQueueStatus,
                darkOverlayStyle = false,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(start = 16.dp, top = 62.dp, end = 16.dp),
            )
        }

        Column(
            modifier = Modifier
                .align(Alignment.Center)
                .padding(horizontal = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                imageVector = Icons.Outlined.SearchOff,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(56.dp),
            )
            Text(
                text = if (isUnorganizedFeed && queueState.isWorking) {
                    "Scanning your recipes..."
                } else {
                    "No recipes for $feedTitle"
                },
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
            )
            Text(
                text = if (isUnorganizedFeed && queueState.isWorking) {
                    "Each page pops in here automatically as background OCR finishes."
                } else {
                    "Scan a recipe or try a different group or search word."
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Spacer(modifier = Modifier.height(4.dp))
            Button(
                onClick = onScanClick,
                shape = RoundedCornerShape(14.dp),
            ) {
                Icon(
                    imageVector = Icons.Outlined.CameraAlt,
                    contentDescription = null,
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(if (isUnorganizedFeed && queueState.isWorking) "Scan More Pages" else "Scan a Recipe")
            }
            OutlinedButton(
                onClick = onBack,
                shape = RoundedCornerShape(14.dp),
            ) {
                Text("Back to Groups & Search")
            }
        }
    }
}
