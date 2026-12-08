package com.example.ui.components

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.example.ui.tokens.AurevaControlSize
import com.example.ui.tokens.AurevaIconSize
import com.example.ui.tokens.AurevaRadii
import com.example.ui.tokens.AurevaSpacing
import com.example.ui.tokens.LocalAurevaColors

@Composable
fun AurevaTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    placeholder: String? = null,
    helperText: String? = null,
    errorText: String? = null,
    leadingIcon: ImageVector? = null,
    trailingContent: (@Composable () -> Unit)? = null,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    singleLine: Boolean = true,
    enabled: Boolean = true,
    readOnly: Boolean = false,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    testTag: String? = null
) {
    val extended = LocalAurevaColors.current
    val isError = !errorText.isNullOrBlank()

    Column(modifier = modifier.fillMaxWidth()) {
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            label = { Text(label) },
            placeholder = placeholder?.let { { Text(it, color = extended.textMuted) } },
            leadingIcon = leadingIcon?.let {
                {
                    Icon(
                        imageVector = it,
                        contentDescription = null,
                        modifier = Modifier.size(AurevaIconSize.sm)
                    )
                }
            },
            trailingIcon = trailingContent,
            visualTransformation = visualTransformation,
            isError = isError,
            enabled = enabled,
            readOnly = readOnly,
            singleLine = singleLine,
            keyboardOptions = keyboardOptions,
            shape = RoundedCornerShape(AurevaRadii.md),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = extended.brandEmerald,
                unfocusedBorderColor = extended.subtleBorder,
                focusedLabelColor = extended.brandEmerald,
                unfocusedLabelColor = extended.textSecondary,
                focusedContainerColor = extended.cardSurface,
                unfocusedContainerColor = extended.cardSurface,
                errorBorderColor = extended.destructive,
                errorLabelColor = extended.destructive
            ),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = AurevaControlSize.inputHeight)
                .let { if (testTag != null) it.testTag(testTag) else it }
        )
        val caption = errorText ?: helperText
        if (!caption.isNullOrBlank()) {
            Text(
                text = caption,
                style = MaterialTheme.typography.bodySmall,
                color = if (isError) extended.destructive else extended.textMuted,
                modifier = Modifier.padding(start = AurevaSpacing.sm, top = AurevaSpacing.xxs)
            )
        }
    }
}

@Composable
fun AurevaSearchField(
    query: String,
    onQueryChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    testTag: String = "search_input"
) {
    val extended = LocalAurevaColors.current
    OutlinedTextField(
        value = query,
        onValueChange = onQueryChange,
        placeholder = { Text(placeholder, color = extended.textMuted) },
        leadingIcon = {
            Icon(
                imageVector = Icons.Rounded.Search,
                contentDescription = "Search",
                tint = extended.textSecondary,
                modifier = Modifier.size(AurevaIconSize.sm)
            )
        },
        trailingIcon = if (query.isNotEmpty()) {
            {
                IconButton(onClick = { onQueryChange("") }) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Clear search",
                        tint = extended.textSecondary
                    )
                }
            }
        } else {
            null
        },
        singleLine = true,
        shape = RoundedCornerShape(AurevaRadii.pill),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = extended.brandEmerald,
            unfocusedBorderColor = extended.subtleBorder,
            focusedContainerColor = extended.cardSurface,
            unfocusedContainerColor = extended.cardSurface
        ),
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = AurevaControlSize.inputHeight)
            .testTag(testTag)
    )
}

@Composable
fun AurevaFilterChips(
    options: List<String>,
    selectedOption: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val extended = LocalAurevaColors.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(AurevaSpacing.xs)
    ) {
        options.forEach { option ->
            val selected = option == selectedOption
            FilterChip(
                selected = selected,
                onClick = { onSelect(option) },
                label = { Text(option, style = MaterialTheme.typography.labelMedium) },
                shape = RoundedCornerShape(AurevaRadii.pill),
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = extended.brandEmeraldContainer,
                    selectedLabelColor = extended.brandEmerald,
                    containerColor = extended.cardSurface,
                    labelColor = extended.textSecondary
                ),
                border = FilterChipDefaults.filterChipBorder(
                    enabled = true,
                    selected = selected,
                    borderColor = extended.subtleBorder,
                    selectedBorderColor = extended.brandEmerald.copy(alpha = 0.5f)
                )
            )
        }
    }
}
