package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SaveCalculationSheet(
    calculatorTitle: String,
    defaultName: String,
    onDismiss: () -> Unit,
    onConfirmSave: (String) -> Unit
) {
    val colors = LocalDexColors.current
    var nameInput by remember { mutableStateOf(defaultName) }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = colors.surface,
        tonalElevation = 0.dp,
        shape = RoundedCornerShape(topStart = DexRadii.large, topEnd = DexRadii.large)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = DexSpacing.standardPadding)
                .padding(top = 8.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Header
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "Save calculation",
                    style = DexTypography.h2.copy(color = colors.primaryText)
                )
                Text(
                    text = "Keep this calculation in your workspace library",
                    style = DexTypography.meta.copy(color = colors.secondaryText)
                )
            }

            // Name (Line-based input)
            DexLineInput(
                label = "Name",
                value = nameInput,
                onValueChange = { nameInput = it },
                placeholder = defaultName
            )

            // Calculator Type info caption
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "Calculator",
                    style = DexTypography.meta.copy(color = colors.mutedText)
                )
                Text(
                    text = calculatorTitle,
                    style = DexTypography.body.copy(
                        color = colors.secondaryText,
                        fontWeight = FontWeight.Medium
                    )
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Actions: Cancel & Save
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(DexSpacing.cardGap)
            ) {
                DexSecondaryAction(
                    text = "Cancel",
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f)
                )

                DexPrimaryButton(
                    text = "Save",
                    onClick = {
                        val finalTitle = nameInput.ifBlank { defaultName }
                        onConfirmSave(finalTitle)
                    },
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}
