package com.recipesnap.app.ui.qr

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.QrCode2
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.recipesnap.app.data.model.Recipe
import com.recipesnap.app.data.qr.QrBitmapGenerator
import com.recipesnap.app.data.qr.RecipeDockQrCodec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ShareRecipeDockSheet(
    allRecipes: List<Recipe>,
    fixedRecipe: Recipe? = null,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    val groupOptions = remember(allRecipes, fixedRecipe) {
        if (fixedRecipe != null) {
            emptyList()
        } else {
            val distinctGroups = allRecipes
                .map { it.category.trim() }
                .filter { it.isNotEmpty() }
                .distinctBy { it.lowercase(Locale.ROOT) }
                .sorted()
            listOf("All Recipes") + distinctGroups
        }
    }

    var selectedScope by remember(fixedRecipe) { mutableStateOf("All Recipes") }
    var pageIdx by remember(selectedScope, fixedRecipe) { mutableIntStateOf(0) }

    val targetRecipes = remember(selectedScope, allRecipes, fixedRecipe) {
        when {
            fixedRecipe != null -> listOf(fixedRecipe)
            selectedScope == "All Recipes" -> allRecipes
            else -> allRecipes.filter { it.category.trim().equals(selectedScope, ignoreCase = true) }
        }
    }

    val dockName = remember(selectedScope, fixedRecipe) {
        fixedRecipe?.title ?: if (selectedScope == "All Recipes") {
            "My Recipe Dock"
        } else {
            "$selectedScope Dock"
        }
    }

    val pages = remember(targetRecipes, dockName) {
        RecipeDockQrCodec.encodeDockPages(targetRecipes, dockName)
    }

    val safePageIndex = pageIdx.coerceIn(0, (pages.size - 1).coerceAtLeast(0))
    val activePage = pages.getOrNull(safePageIndex)

    var qrBitmap by remember { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(activePage?.qrPayload) {
        val payload = activePage?.qrPayload
        qrBitmap = if (payload != null) {
            withContext(Dispatchers.Default) {
                QrBitmapGenerator.generate(payload, sizePx = 760)
            }
        } else {
            null
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Outlined.QrCode2,
                    contentDescription = null,
                    modifier = Modifier.size(22.dp),
                    tint = MaterialTheme.colorScheme.primary,
                )
                Text(
                    text = if (fixedRecipe != null) "Share Recipe QR" else "My Recipe Dock QR",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
            }

            Text(
                text = "Let another phone scan this code directly — stored on your phone, never on the cloud.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )

            if (groupOptions.size > 1) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    groupOptions.forEach { option ->
                        FilterChip(
                            selected = selectedScope == option,
                            onClick = {
                                selectedScope = option
                                pageIdx = 0
                            },
                            label = { Text(option) },
                        )
                    }
                }
            }

            val currentBitmap = qrBitmap
            if (activePage == null || currentBitmap == null) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 28.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "Save at least one recipe on your phone to generate a Recipe Dock QR code.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }
            } else {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth(0.76f)
                        .aspectRatio(1f),
                    shape = RoundedCornerShape(24.dp),
                    color = Color.White,
                    shadowElevation = 4.dp,
                ) {
                    Image(
                        bitmap = currentBitmap.asImageBitmap(),
                        contentDescription = "Scannable Recipe Dock QR code",
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp)
                            .clip(RoundedCornerShape(14.dp)),
                        contentScale = ContentScale.Fit,
                    )
                }

                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        val count = activePage.recipeTitles.size
                        val noun = if (count == 1) "recipe" else "recipes"
                        val pageSuffix = if (activePage.totalPages > 1) {
                            " • Code ${activePage.pageIndex} of ${activePage.totalPages}"
                        } else {
                            ""
                        }
                        Text(
                            text = "$count $noun in this QR$pageSuffix",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            text = activePage.recipeTitles.joinToString(" • "),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                if (activePage.totalPages > 1) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(
                            onClick = { pageIdx = (safePageIndex - 1).coerceAtLeast(0) },
                            enabled = safePageIndex > 0,
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                                contentDescription = "Previous QR code",
                            )
                        }
                        Text(
                            text = "QR ${activePage.pageIndex} / ${activePage.totalPages}",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                        )
                        IconButton(
                            onClick = { pageIdx = (safePageIndex + 1).coerceAtMost(pages.lastIndex) },
                            enabled = safePageIndex < pages.lastIndex,
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.ArrowForward,
                                contentDescription = "Next QR code",
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(2.dp))
            Button(
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
            ) {
                Text(
                    text = "Done",
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}
