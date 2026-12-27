package com.example.doujincheck

import android.app.Activity
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp

private data class HomeButtonData(
    val label: String,
    val icon: ImageVector,
    val onClick: () -> Unit,
    val enabled: Boolean = true
)

@Preview(showBackground = true)
@Composable
fun HomeScreen(
    onNavigateCamera: () -> Unit = {},
    onNavigatePhotoAlbum: () -> Unit = {},
    onNavigateGallery: () -> Unit = {},
    onNavigateSettings: () -> Unit = {},
    isDatabaseFull: Boolean = false
) {
    val context = LocalContext.current
    var lastBackTime by remember { mutableLongStateOf(0L) }

    BackHandler {
        val currentTime = System.currentTimeMillis()
        if (currentTime - lastBackTime <= 2000) {
            (context as? Activity)?.finish()
        } else {
            lastBackTime = currentTime
            Toast.makeText(context, "Press back again to exit", Toast.LENGTH_SHORT).show()
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val density = LocalDensity.current
        val tenPxInDp = with(density) { 10.toDp() }

        val cellWidth = maxWidth / 2
        val cellHeight = maxHeight / 2

        val buttonWidth = cellWidth - tenPxInDp
        val buttonHeight = cellHeight / 2.2f
        val fontSize = with(density) { (buttonHeight * 0.18f).toSp() }
        val iconSize = buttonHeight * 0.42f

        val darkGrayColors = ButtonDefaults.buttonColors(
            containerColor = Color.DarkGray,
            contentColor = Color.White,
            disabledContainerColor = Color.LightGray,
            disabledContentColor = Color.Gray
        )

        val topRowButtons = listOf(
            HomeButtonData("Camera", Icons.Default.CameraAlt, onNavigateCamera, enabled = !isDatabaseFull),
            HomeButtonData("Album", Icons.Default.FolderOpen, onNavigatePhotoAlbum, enabled = !isDatabaseFull)
        )

        val bottomRowButtons = listOf(
            HomeButtonData("Gallery", Icons.Default.PhotoLibrary, onNavigateGallery),
            HomeButtonData("Settings", Icons.Default.Settings, onNavigateSettings)
        )

        Column(modifier = Modifier.fillMaxSize()) {
            Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
                for (btn in topRowButtons) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                        contentAlignment = Alignment.Center
                    ) {
                        Button(
                            onClick = btn.onClick,
                            enabled = btn.enabled,
                            modifier = Modifier.size(width = buttonWidth, height = buttonHeight),
                            shape = RectangleShape,
                            colors = darkGrayColors,
                            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp)
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                Icon(
                                    imageVector = btn.icon,
                                    contentDescription = null,
                                    modifier = Modifier.size(iconSize)
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = btn.label,
                                    fontSize = fontSize,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }
            Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
                for (btn in bottomRowButtons) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                        contentAlignment = Alignment.Center
                    ) {
                        Button(
                            onClick = btn.onClick,
                            enabled = btn.enabled,
                            modifier = Modifier.size(width = buttonWidth, height = buttonHeight),
                            shape = RectangleShape,
                            colors = darkGrayColors,
                            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp)
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                Icon(
                                    imageVector = btn.icon,
                                    contentDescription = null,
                                    modifier = Modifier.size(iconSize)
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = btn.label,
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
}
