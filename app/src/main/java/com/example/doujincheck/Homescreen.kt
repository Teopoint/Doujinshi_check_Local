package com.example.doujincheck

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp

@Preview(showBackground = true)
@Composable
fun HomeScreen(onNavigateCamera: () -> Unit = {},
               onNavigatePhotoAlbum: () -> Unit = {},
               onNavigateGallery: () -> Unit = {},
               onNavigateSettings: () -> Unit = {},
               isDatabaseFull: Boolean = false) {
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val density = LocalDensity.current
        val tenPxInDp = with(density) { 10.toDp() }

        val cellWidth = maxWidth / 2
        val cellHeight = maxHeight / 2

        val buttonWidth = cellWidth - tenPxInDp
        val buttonHeight = cellHeight / 3
        val fontSize = with(density) { (buttonHeight * 0.28f).toSp() }

        val darkGrayColors = ButtonDefaults.buttonColors(
            containerColor = Color.DarkGray,
            contentColor = Color.White,
            disabledContainerColor = Color.LightGray,
            disabledContentColor = Color.Gray
        )

        val buttonLabels = listOf(
            "Camera" to onNavigateCamera,
            "Album" to onNavigatePhotoAlbum,
            "Gallery" to onNavigateGallery,
            "Settings" to onNavigateSettings
        )

        Column(modifier = Modifier.fillMaxSize()) {
            Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
                for (i in 0..1) {
                    val (label, onClick) = buttonLabels[i]
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                        contentAlignment = Alignment.Center
                    ) {
                        Button(
                            onClick = onClick,
                            enabled = !isDatabaseFull,
                            modifier = Modifier.size(width = buttonWidth, height = buttonHeight),
                            shape = RectangleShape,
                            colors = darkGrayColors,
                            contentPadding = PaddingValues(0.dp)
                        ) {
                            Text(
                                text = label,
                                fontSize = fontSize,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
            Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
                for (i in 2..3) {
                    val (label, onClick) = buttonLabels[i]
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                        contentAlignment = Alignment.Center
                    ) {
                        Button(
                            onClick = onClick,
                            modifier = Modifier.size(width = buttonWidth, height = buttonHeight),
                            shape = RectangleShape,
                            colors = darkGrayColors,
                            contentPadding = PaddingValues(0.dp)
                        ) {
                            Text(
                                text = label,
                                fontSize = fontSize,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }
    }
}