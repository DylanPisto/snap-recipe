package com.recipesnap.app.ui.unorganized

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.BookmarkAdd
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.RestaurantMenu
import androidx.compose.material.icons.outlined.SwipeVertical
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.recipesnap.app.data.RecipeRepository
import com.recipesnap.app.data.local.ExploreGroupStore
import com.recipesnap.app.data.model.Recipe
import com.recipesnap.app.data.model.RecipeFilter
import com.recipesnap.app.data.scanner.BackgroundScanQueue
import com.recipesnap.app.data.scanner.BackgroundScanQueueState
import com.recipesnap.app.ui.components.BackgroundScanProgressBanner
import com.recipesnap.app.ui.components.SaveToGroupSheet
import kotlinx.coroutines.launch
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UnorganizedScreen(
    repository: RecipeRepository,
    exploreGroupStore: ExploreGroupStore,
    backgroundScanQueue: BackgroundScanQueue? = null,
    onBack: () -> Unit,
    onOpenRecipeDetail: (Long) -> Unit,
    onOpenUnorganizedFeed: () -> Unit,
) {
    val allRecipes by repository.observeRecipes()
        .collectAsStateWithLifecycle(initialValue = repository.currentRecipes)
    val groupPrefs by exploreGroupStore.state.collectAsStateWithLifecycle()
    val queueState = backgroundScanQueue?.state?.collectAsStateWithLifecycle()?.value
        ?: BackgroundScanQueueState()

    val unorganizedRecipes = remember(allRecipes) {
        allRecipes.filter { it.category.isBlank() }
    }

    val availableGroups = remember(allRecipes, groupPrefs) {
        RecipeFilter.buildGroups(
            recipes = allRecipes,
            customGroups = groupPrefs.customGroups,
            preferredOrder = groupPrefs.groupOrder,
            includeUncategorized = false,
        ).map { it.name }
    }

    var saveSheetRecipe by remember { mutableStateOf<Recipe?>(null) }
    var pendingDeleteRecipe by remember { mutableStateOf<Recipe?>(null) }
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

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
                            snackbarHostState.showSnackbar("Deleted \"${target.title}\"")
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
                    val result = snackbarHostState.showSnackbar(
                        message = "Saved \"${target.title}\" to $groupName",
                        actionLabel = "Undo",
                        duration = SnackbarDuration.Short,
                    )
                    if (result == SnackbarResult.ActionPerformed) {
                        repository.assignCategory(target.id, "")
                    }
                }
            },
            onCreateAndSelectGroup = { newGroup ->
                exploreGroupStore.addGroup(newGroup, availableGroups)
                saveSheetRecipe = null
                scope.launch {
                    repository.assignCategory(target.id, newGroup)
                    val result = snackbarHostState.showSnackbar(
                        message = "Saved \"${target.title}\" to $newGroup",
                        actionLabel = "Undo",
                        duration = SnackbarDuration.Short,
                    )
                    if (result == SnackbarResult.ActionPerformed) {
                        repository.assignCategory(target.id, "")
                    }
                }
            },
            onMoveToUnorganized = { saveSheetRecipe = null },
            onDismiss = { saveSheetRecipe = null },
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = RecipeFilter.UNORGANIZED_LABEL,
                        fontWeight = FontWeight.Bold,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                            contentDescription = "Back",
                        )
                    }
                },
                actions = {
                    if (unorganizedRecipes.isNotEmpty()) {
                        TextButton(onClick = onOpenUnorganizedFeed) {
                            Icon(
                                imageVector = Icons.Outlined.SwipeVertical,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Feed")
                        }
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { innerPadding ->
        if (unorganizedRecipes.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(horizontal = 24.dp),
            ) {
                if (queueState.hasBannerContent) {
                    BackgroundScanProgressBanner(
                        state = queueState,
                        onDismiss = { backgroundScanQueue?.dismissStatus() },
                        darkOverlayStyle = false,
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = 12.dp),
                    )
                }

                Column(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(horizontal = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.CheckCircle,
                        contentDescription = null,
                        modifier = Modifier.size(48.dp),
                        tint = MaterialTheme.colorScheme.secondary,
                    )
                    Text(
                        text = if (queueState.isWorking) "Recipes arriving..." else "All caught up",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = if (queueState.isWorking) {
                            "Your scanned pages are finishing in the background and will pop in here automatically."
                        } else {
                            "Recipes saved without a group appear here so you can file them into groups anytime."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }
            }
            return@Scaffold
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (queueState.hasBannerContent) {
                item(key = "__background_scan_banner__") {
                    BackgroundScanProgressBanner(
                        state = queueState,
                        onDismiss = { backgroundScanQueue?.dismissStatus() },
                        darkOverlayStyle = false,
                    )
                }
            }

            item {
                Text(
                    text = "Tap the save icon to file into a group, or trash to delete bad scans.",
                    modifier = Modifier.padding(bottom = 4.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            items(
                items = unorganizedRecipes,
                key = { it.id },
            ) { recipe ->
                UnorganizedRecipeRow(
                    recipe = recipe,
                    onClick = { onOpenRecipeDetail(recipe.id) },
                    onToggleFavorite = {
                        scope.launch {
                            repository.setFavorite(recipe.id, !recipe.isFavorite)
                        }
                    },
                    onSaveToGroup = { saveSheetRecipe = recipe },
                    onDelete = { pendingDeleteRecipe = recipe },
                )
            }

            item {
                Spacer(modifier = Modifier.height(24.dp))
            }
        }
    }
}

@Composable
private fun UnorganizedRecipeRow(
    recipe: Recipe,
    onClick: () -> Unit,
    onToggleFavorite: () -> Unit,
    onSaveToGroup: () -> Unit,
    onDelete: () -> Unit,
) {
    val imageFile = recipe.sourceImagePath?.let { path ->
        File(path).takeIf { it.exists() }
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (imageFile != null) {
                AsyncImage(
                    model = imageFile,
                    contentDescription = recipe.title,
                    modifier = Modifier
                        .size(62.dp)
                        .clip(RoundedCornerShape(14.dp)),
                    contentScale = ContentScale.Crop,
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(62.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color(0xFFEFE4D6)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.RestaurantMenu,
                        contentDescription = null,
                        modifier = Modifier.size(24.dp),
                        tint = Color(0xFF7B675E),
                    )
                }
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 4.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(
                    text = recipe.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "${recipe.ingredients.size} ingredients • ${recipe.steps.size} steps",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            IconButton(onClick = onToggleFavorite) {
                Icon(
                    imageVector = if (recipe.isFavorite) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                    contentDescription = if (recipe.isFavorite) "Remove from favourites" else "Add to favourites",
                    modifier = Modifier.size(20.dp),
                    tint = if (recipe.isFavorite) {
                        Color(0xFFD94356)
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
            }

            IconButton(onClick = onDelete) {
                Icon(
                    imageVector = Icons.Outlined.DeleteOutline,
                    contentDescription = "Delete recipe",
                    modifier = Modifier.size(20.dp),
                    tint = MaterialTheme.colorScheme.error,
                )
            }

            Surface(
                onClick = onSaveToGroup,
                modifier = Modifier.size(38.dp),
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primaryContainer,
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Outlined.BookmarkAdd,
                        contentDescription = "Save to group",
                        modifier = Modifier.size(19.dp),
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                }
            }
        }
    }
}
