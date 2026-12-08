package dev.osianj.gazette

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.text.BasicText
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.sp

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            // Placeholder until the paper UI lands (milestone c).
            Box(
                modifier = Modifier.fillMaxSize().background(Color(0xFFF4EFE3)),
                contentAlignment = Alignment.Center,
            ) {
                BasicText("The Gazette", style = TextStyle(fontFamily = FontFamily.Serif, fontSize = 36.sp))
            }
        }
    }
}
