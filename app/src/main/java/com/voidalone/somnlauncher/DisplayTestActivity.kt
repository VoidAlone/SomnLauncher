package com.voidalone.somnlauncher

import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

class DisplayTestActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val requested = intent.getIntExtra("requested_display_id", -1)
        val actual = display?.displayId ?: -1
        Log.i("SomnDiagnostics", "event=test_activity_created requestedDisplayId=$requested actualDisplayId=$actual")
        setContent {
            Column(
                modifier = Modifier.fillMaxSize().background(Color(0xFF35134D)).padding(40.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text("TARGETED ACTIVITY LAUNCH", color = Color(0xFFFFD166), fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
                Text("requested display: $requested\nactual activity display: $actual", color = Color.White, fontFamily = FontFamily.Monospace)
                Button(onClick = { finish() }, modifier = Modifier.padding(top = 24.dp)) { Text("CLOSE [BACK]") }
            }
        }
    }
}
