package com.wolfberserkr.huginn.health

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.wolfberserkr.huginn.ui.theme.Black
import com.wolfberserkr.huginn.ui.theme.HuginnTheme

/** Shown by Health Connect when the user asks why Huginn wants access. */
class PermissionsRationaleActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            HuginnTheme {
                Column(Modifier.fillMaxSize().background(Black).padding(24.dp)) {
                    Text("Huginn reads your weight from Health Connect, only to log your weigh-ins to your own account.")
                    Text("Nothing else is read, and nothing is shared with anyone else.", Modifier.padding(top = 12.dp))
                }
            }
        }
    }
}
