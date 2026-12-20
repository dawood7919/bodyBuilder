package com.myform.ai.ui.navigation

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import com.myform.ai.data.prefs.AppSettings

@Composable
fun AppRoot(settings: AppSettings, pendingDestination: MutableState<String?>) {
    Text("MyForm AI")
}
