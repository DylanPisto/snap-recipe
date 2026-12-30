package com.recipesnap.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.BookmarkRemove
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.recipesnap.app.data.model.Recipe
import java.util.Locale

private data class PastelRowPalette(
    val left: Color,
    val mid: Color,
    val right: Color,
)

private val FLOWING_PASTEL_ROWS = listOf(
    PastelRowPalette(
        left = Color(0xFFFADBE4),
        mid = Color(0xFFFCE3D2),
        right = Color(0xFFFAF0CC),
    ),
    PastelRowPalette(
        left = Color(0xFFF8E5D4),
        mid = Color(0xFFE4EED9),
        right = Color(0xFFD5EDE6),
    ),
    PastelRowPalette(
        left = Color(0xFFDCEEEB),
        mid = Color(0xFFDCE8F8),
        right = Color(0xFFE7DDF8),
    ),
    PastelRowPalette(
        left = Color(0xFFEBE0F6),
        mid = Color(0xFFF6DCE9),
        right = Color(0xFFFCE5D6),
    ),
)

fun flowingPastelBrushForGrid(index: Int, columns: Int = 2): Brush {
    val safeIndex = index.coerceAtLeast(0)
    val cols = columns.coerceIn(1, 3)
    if (cols == 1) {
        return flowingPastelBrushForList(safeIndex)
    }
    val row = safeIndex / cols
    val col = safeIndex % cols
    val current = FLOWING_PASTEL_ROWS[row % FLOWING_PASTEL_ROWS.size]
    val next = FLOWING_PASTEL_ROWS[(row + 1) % FLOWING_PASTEL_ROWS.size]
    val colors = when {
        cols == 2 && col == 0 -> listOf(current.left, current.mid, next.left)
        cols == 2 -> listOf(current.mid, current.right, next.right)
        col == 0 -> listOf(current.left, current.mid, next.left)
        col == 1 -> listOf(current.mid, current.right, next.mid)
        else -> listOf(current.right, next.mid, next.right)
    }
    return Brush.linearGradient(
        colors = colors,
        start = Offset(0f, 0f),
        end = Offset(Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY),
    )
}

fun flowingPastelBrushForList(index: Int): Brush {
    val safeIndex = index.coerceAtLeast(0)
    val current = FLOWING_PASTEL_ROWS[safeIndex % FLOWING_PASTEL_ROWS.size]
    val next = FLOWING_PASTEL_ROWS[(safeIndex + 1) % FLOWING_PASTEL_ROWS.size]
    return Brush.linearGradient(
        colors = listOf(current.left, current.mid, next.left),
        start = Offset(0f, 0f),
        end = Offset(Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY),
    )
}

fun flowingQuickPillBrush(isLeft: Boolean): Brush {
    val colors = if (isLeft) {
        listOf(Color(0xFFFAD8E2), Color(0xFFFBE0DA), Color(0xFFFCE4D6))
    } else {
        listOf(Color(0xFFFCE4D6), Color(0xFFFCEBD2), Color(0xFFFAF1CE))
    }
    return Brush.linearGradient(
        colors = colors,
        start = Offset(0f, 0f),
        end = Offset(Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY),
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SaveToGroupSheet(
    recipe: Recipe,
    availableGroups: List<String>,
    onSelectGroup: (String) -> Unit,
    onCreateAndSelectGroup: (String) -> Unit,
    onMoveToUnorganized: () -> Unit,
    onDismiss: () -> Unit,
) {
    var isCreatingGroup by remember { mutableStateOf(false) }
    var newGroupName by remember { mutableStateOf("") }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 20.dp, end = 20.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Save to Group",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = recipe.title,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                TextButton(onClick = { isCreatingGroup = !isCreatingGroup }) {
                    Icon(
                        imageVector = Icons.Outlined.Add,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(if (isCreatingGroup) "Close" else "New group")
                }
            }

            if (isCreatingGroup) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedTextField(
                        value = newGroupName,
                        onValueChange = { newGroupName = it },
                        modifier = Modifier.weight(1f),
                        placeholder = { Text("e.g. Pastry, Sauces") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                    )
                    Button(
                        onClick = {
                            val clean = newGroupName.trim()
                            if (clean.isNotEmpty()) {
                                onCreateAndSelectGroup(clean)
                            }
                        },
                        modifier = Modifier.height(54.dp),
                        enabled = newGroupName.trim().isNotEmpty(),
                        shape = RoundedCornerShape(14.dp),
                    ) {
                        Text("Save")
                    }
                }
            }

            if (availableGroups.isEmpty()) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                ) {
                    Text(
                        text = "No groups yet. Tap \"New group\" above to create your first group.",
                        modifier = Modifier.padding(16.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 260.dp),
                    contentPadding = PaddingValues(vertical = 2.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    itemsIndexed(
                        items = availableGroups,
                        key = { _, name -> name.lowercase(Locale.ROOT) },
                    ) { index, groupName ->
                        val isCurrentGroup = recipe.category.trim().equals(groupName, ignoreCase = true)
                        val brush = remember(index) { flowingPastelBrushForGrid(index) }
                        val shape = RoundedCornerShape(20.dp)
                        val border = if (isCurrentGroup) {
                            BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
                        } else {
                            BorderStroke(1.dp, Color.White.copy(alpha = 0.7f))
                        }
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(68.dp)
                                .clip(shape)
                                .background(brush)
                                .clickable { onSelectGroup(groupName) },
                            shape = shape,
                            color = Color.Transparent,
                            border = border,
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = groupName,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = Color(0xFF261D1A),
                                    textAlign = TextAlign.Center,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (isCurrentGroup) {
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.CenterEnd)
                                            .size(22.dp)
                                            .clip(CircleShape)
                                            .background(MaterialTheme.colorScheme.primary),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.Check,
                                            contentDescription = "Current group",
                                            modifier = Modifier.size(14.dp),
                                            tint = Color.White,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (recipe.category.isNotBlank()) {
                Surface(
                    onClick = onMoveToUnorganized,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.BookmarkRemove,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Move back to Unorganized",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}
