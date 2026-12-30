package com.recipesnap.app.ui.group

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.recipesnap.app.data.RecipeRepository
import com.recipesnap.app.data.local.BoxSize
import com.recipesnap.app.data.local.MeasurementPreferencesStore
import com.recipesnap.app.data.model.Recipe
import com.recipesnap.app.data.model.RecipeFilter
import com.recipesnap.app.ui.components.flowingPastelBrushForList
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GroupRecipesScreen(
    groupName: String,
    favoritesOnly: Boolean = false,
    repository: RecipeRepository,
    measurementPrefs: MeasurementPreferencesStore,
    onBack: () -> Unit,
    onOpenRecipeDetail: (Long) -> Unit,
    onScanClick: () -> Unit,
) {
    val allRecipes by repository.observeRecipes()
        .collectAsStateWithLifecycle(initialValue = repository.currentRecipes)
    val boxSize by measurementPrefs.boxSize.collectAsStateWithLifecycle()

    val sortedGroupRecipes = remember(allRecipes, groupName, favoritesOnly) {
        RecipeFilter.filterRecipes(
            recipes = allRecipes,
            category = if (favoritesOnly) null else groupName,
            favoritesOnly = favoritesOnly,
        ).sortedBy { it.title.trim().lowercase(Locale.ROOT) }
    }

    val indexedByLetter = remember(sortedGroupRecipes) {
        sortedGroupRecipes.withIndex().groupBy { (_, recipe) ->
            val first = recipe.title.trim().firstOrNull()?.uppercaseChar()
            if (first != null && first.isLetter()) first.toString() else "#"
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(
                        Color(0xFFFCF4F2),
                        Color(0xFFFAF5EC),
                        Color(0xFFF3F6F2),
                    )
                )
            ),
    ) {
        Scaffold(
            containerColor = Color.Transparent,
            topBar = {
                TopAppBar(
                    title = {
                        Column {
                            Text(
                                text = groupName,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (sortedGroupRecipes.isNotEmpty()) {
                                val noun = if (sortedGroupRecipes.size == 1) "recipe" else "recipes"
                                Text(
                                    text = "${sortedGroupRecipes.size} $noun • A–Z",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    },
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                                contentDescription = "Back",
                            )
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = Color.Transparent,
                    ),
                )
            },
        ) { innerPadding ->
            if (sortedGroupRecipes.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                        .padding(horizontal = 32.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(
                            text = if (favoritesOnly) "No favourites yet" else "No recipes in $groupName yet",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center,
                        )
                        Text(
                            text = if (favoritesOnly) {
                                "Tap the heart on any recipe to save it to Favourites."
                            } else {
                                "Scan a recipe or move one from Unorganized into $groupName."
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                        if (!favoritesOnly) {
                            Spacer(modifier = Modifier.height(4.dp))
                            Button(
                                onClick = onScanClick,
                                shape = RoundedCornerShape(16.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.CameraAlt,
                                    contentDescription = null,
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Scan a Recipe")
                            }
                        }
                    }
                }
                return@Scaffold
            }

            val spacing = when (boxSize) {
                BoxSize.SMALL -> 6.dp
                BoxSize.MEDIUM -> 8.dp
                BoxSize.LARGE -> 10.dp
            }

            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentPadding = PaddingValues(start = 16.dp, top = 6.dp, end = 16.dp, bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(spacing),
            ) {
                indexedByLetter.forEach { (letter, indexedRecipes) ->
                    item(key = "header_$letter") {
                        Text(
                            text = letter,
                            modifier = Modifier.padding(start = 6.dp, top = 8.dp, bottom = 2.dp),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    items(
                        items = indexedRecipes,
                        key = { (_, recipe) -> recipe.id },
                    ) { (listIndex, recipe) ->
                        GroupRecipeTitleCard(
                            recipe = recipe,
                            listIndex = listIndex,
                            boxSize = boxSize,
                            onClick = { onOpenRecipeDetail(recipe.id) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun GroupRecipeTitleCard(
    recipe: Recipe,
    listIndex: Int,
    boxSize: BoxSize,
    onClick: () -> Unit,
) {
    val cardBrush = remember(listIndex) { flowingPastelBrushForList(listIndex) }
    val cornerRadius = when (boxSize) {
        BoxSize.SMALL -> 16.dp
        BoxSize.MEDIUM -> 20.dp
        BoxSize.LARGE -> 24.dp
    }
    val verticalPadding = when (boxSize) {
        BoxSize.SMALL -> 12.dp
        BoxSize.MEDIUM -> 16.dp
        BoxSize.LARGE -> 22.dp
    }
    val horizontalPadding = when (boxSize) {
        BoxSize.SMALL -> 14.dp
        BoxSize.MEDIUM -> 18.dp
        BoxSize.LARGE -> 20.dp
    }
    val textStyle = when (boxSize) {
        BoxSize.SMALL -> MaterialTheme.typography.titleSmall
        BoxSize.MEDIUM -> MaterialTheme.typography.titleMedium
        BoxSize.LARGE -> MaterialTheme.typography.titleLarge
    }
    val shape = RoundedCornerShape(cornerRadius)

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(cardBrush)
            .clickable(onClick = onClick),
        shape = shape,
        colors = CardDefaults.cardColors(containerColor = Color.Transparent),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.72f)),
    ) {
        Text(
            text = recipe.title,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = horizontalPadding, vertical = verticalPadding),
            style = textStyle,
            fontWeight = FontWeight.Bold,
            color = Color(0xFF261D1A),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
