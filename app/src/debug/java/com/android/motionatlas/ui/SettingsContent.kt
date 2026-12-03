package com.android.motionatlas.ui

import android.content.Intent
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.android.motionatlas.R
import com.android.motionatlas.replay.ReplayActivity

@Composable
internal fun SettingsContent() {
    val context = LocalContext.current
    TextButton(
        onClick = { context.startActivity(Intent(context, ReplayActivity::class.java)) },
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Text(stringResource(R.string.replay_open))
    }
}
