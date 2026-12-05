package com.android.motionatlas.ui

import android.content.Intent
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.android.motionatlas.R
import com.android.motionatlas.replay.ReplayActivity

@Composable
internal fun SettingsReplayLink() {
    val context = LocalContext.current
    TextButton(
        onClick = { context.startActivity(Intent(context, ReplayActivity::class.java)) },
    ) {
        Text(stringResource(R.string.replay_open))
    }
}
