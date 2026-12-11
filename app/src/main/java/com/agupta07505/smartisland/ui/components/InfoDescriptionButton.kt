/*
 * Smart Island (2026)
 * © Animesh Gupta — github.com/agupta07505
 * Licensed under the GNU GPL v3 License
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package com.agupta07505.smartisland.ui.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import com.agupta07505.smartisland.R

@Composable
internal fun InfoDescriptionButton(
    title: String,
    description: String
) {
    var showDescription by rememberSaveable { mutableStateOf(false) }

    IconButton(onClick = { showDescription = true }) {
        Icon(
            imageVector = Icons.Outlined.Info,
            contentDescription = stringResource(R.string.info_button_content_description, title),
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }

    if (showDescription) {
        AlertDialog(
            onDismissRequest = { showDescription = false },
            title = { Text(title) },
            text = { Text(description) },
            confirmButton = {
                TextButton(onClick = { showDescription = false }) {
                    Text(stringResource(R.string.info_dialog_close))
                }
            }
        )
    }
}
