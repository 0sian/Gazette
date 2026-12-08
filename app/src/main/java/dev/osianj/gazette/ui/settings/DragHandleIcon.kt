package dev.osianj.gazette.ui.settings

import androidx.compose.material.icons.materialIcon
import androidx.compose.material.icons.materialPath
import androidx.compose.ui.graphics.vector.ImageVector

/** Two-bar drag handle (the extended icon set has one, but isn't worth its size for this). */
val DragHandleIcon: ImageVector = materialIcon(name = "Gazette.DragHandle") {
    materialPath {
        moveTo(4f, 9f); lineTo(20f, 9f); lineTo(20f, 11f); lineTo(4f, 11f); close()
        moveTo(4f, 13f); lineTo(20f, 13f); lineTo(20f, 15f); lineTo(4f, 15f); close()
    }
}
