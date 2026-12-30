package com.recipesnap.app.ui.legal

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Gavel
import androidx.compose.material.icons.outlined.HealthAndSafety
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.recipesnap.app.data.legal.LegalDocumentType
import com.recipesnap.app.data.legal.LegalDocuments

/**
 * Scrollable offline viewer for EULA, Privacy Policy, and Open-Source & AI Licenses.
 */
@Composable
fun LegalDocumentDialog(
    documentType: LegalDocumentType,
    onDismiss: () -> Unit,
) {
    val content = remember(documentType) { LegalDocuments.contentFor(documentType) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = documentType.title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                Text(
                    text = content,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Close", fontWeight = FontWeight.Bold)
            }
        },
    )
}

/**
 * Friendly, one-tap first-launch EULA, Privacy Promise, and Food/OCR Safety screen.
 * Appears once per EULA version with zero accounts required.
 */
@Composable
fun LegalConsentScreen(
    onAccept: () -> Unit,
) {
    var openDocument by remember { mutableStateOf<LegalDocumentType?>(null) }

    openDocument?.let { doc ->
        LegalDocumentDialog(
            documentType = doc,
            onDismiss = { openDocument = null },
        )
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
                    ),
                ),
            )
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Spacer(modifier = Modifier.height(8.dp))

            Box(
                modifier = Modifier
                    .size(64.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Outlined.VerifiedUser,
                    contentDescription = null,
                    modifier = Modifier.size(34.dp),
                    tint = MaterialTheme.colorScheme.primary,
                )
            }

            Text(
                text = "Welcome to SnapRecipe",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.ExtraBold,
                color = Color(0xFF261D1A),
                textAlign = TextAlign.Center,
            )

            Text(
                text = "Before you start scanning, here's our privacy promise and a quick kitchen safety note.",
                style = MaterialTheme.typography.bodyMedium,
                color = Color(0xFF5D4B43),
                textAlign = TextAlign.Center,
            )

            SafetyHighlightCard(
                icon = Icons.Outlined.Lock,
                title = "100% Private & Zero Accounts",
                body = "Your recipes, scanned photos, and groups stay on your device. No sign-ups, no ads, no tracking, and no developer servers.",
            )

            SafetyHighlightCard(
                icon = Icons.Outlined.HealthAndSafety,
                title = "Verify Scanned Ingredients & Allergens",
                body = "On-device OCR can occasionally misread quantities, units, or ingredients. Always double-check scanned recipes against the original page before cooking, especially for food allergies and cooking temperatures.",
            )

            SafetyHighlightCard(
                icon = Icons.Outlined.Gavel,
                title = "Personal Use & Safe Connections",
                body = "Scanning cookbooks is for your personal use. Any optional downloads enforce encrypted HTTPS and block private network addresses. You can wipe all data anytime in Settings.",
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = { openDocument = LegalDocumentType.EULA }) {
                    Text("Read EULA")
                }
                TextButton(onClick = { openDocument = LegalDocumentType.PRIVACY_POLICY }) {
                    Text("Privacy Policy")
                }
                TextButton(onClick = { openDocument = LegalDocumentType.OPEN_SOURCE_LICENSES }) {
                    Text("Licenses")
                }
            }

            Spacer(modifier = Modifier.weight(1f, fill = false))

            Button(
                onClick = onAccept,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp),
                shape = RoundedCornerShape(18.dp),
            ) {
                Text(
                    text = "I Understand & Accept",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                )
            }

            Text(
                text = "By continuing, you agree to the SnapRecipe EULA and acknowledge the Privacy Policy.",
                style = MaterialTheme.typography.labelSmall,
                color = Color(0xFF5D4B43),
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun SafetyHighlightCard(
    icon: ImageVector,
    title: String,
    body: String,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = Color.White.copy(alpha = 0.78f),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.92f)),
        shadowElevation = 1.dp,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.75f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    modifier = Modifier.size(19.dp),
                    tint = MaterialTheme.colorScheme.primary,
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFF261D1A),
                )
                Text(
                    text = body,
                    style = MaterialTheme.typography.bodySmall,
                    color = Color(0xFF5D4B43),
                )
            }
        }
    }
}
