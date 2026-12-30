package com.example

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.lifecycle.lifecycleScope
import com.example.share.TrackShareHelper
import com.example.ui.PureDsfApp
import com.example.ui.PureDsfViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private val viewModel: PureDsfViewModel by viewModels {
        PureDsfViewModel.factory((application as PureDsfApplication).container)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) {
            val appCtx = applicationContext
            lifecycleScope.launch(Dispatchers.IO) {
                TrackShareHelper.cleanupAllSharedAudio(appCtx)
            }
        }
        handleIncomingIntent(intent)
        setContent {
            PureDsfApp(viewModel = viewModel)
        }
    }

    override fun onResume() {
        super.onResume()
        (application as PureDsfApplication).container.appUpdateManager.refreshInstallPermissionAndResumePending()
        val appCtx = applicationContext
        lifecycleScope.launch(Dispatchers.IO) {
            TrackShareHelper.consumeAndDeletePendingShares(appCtx)
        }
    }

    override fun onPause() {
        super.onPause()
        TrackShareHelper.onHostPaused()
        com.example.player.AppleMusicWebViewConfig.flushCookiesIfInitialized()
        (application as PureDsfApplication).container.playerEngine.persistQueueNow()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent?.action == Intent.ACTION_VIEW) {
            val uri = intent.data ?: return
            viewModel.importFiles(listOf(uri), autoPlayFirst = true)
        }
    }
}
