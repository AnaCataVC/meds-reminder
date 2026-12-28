package com.medsreminder

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import com.medsreminder.data.update.GitHubUpdateChecker
import com.medsreminder.data.update.UpdateCheckResult
import com.medsreminder.data.update.UpdateInfo
import com.medsreminder.ui.components.UpdateAvailableDialog
import com.medsreminder.ui.main.MainViewModel
import com.medsreminder.ui.navigation.MedsAppScaffold
import com.medsreminder.ui.theme.MedsReminderTheme
import org.koin.androidx.viewmodel.ext.android.viewModel

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModel()

    private val requestNotificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {
        // A denial must surface right away as the Horarios banner, not on the next resume.
        viewModel.checkExactAlarmPermission()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        requestNotificationPermissionIfNeeded()

        setContent {
            MedsReminderTheme {
                var availableUpdate by remember { mutableStateOf<UpdateInfo?>(null) }

                LaunchedEffect(Unit) {
                    val result = GitHubUpdateChecker.checkForUpdate(
                        context = this@MainActivity,
                        owner = "AnaCataVC",
                        repo = "meds-reminder",
                        force = false
                    )
                    if (result is UpdateCheckResult.Available &&
                        !GitHubUpdateChecker.isVersionDismissed(this@MainActivity, result.info.latestVersion)
                    ) {
                        availableUpdate = result.info
                    }
                }

                availableUpdate?.let { info ->
                    UpdateAvailableDialog(
                        info = info,
                        onDismissLater = {
                            GitHubUpdateChecker.dismissVersion(this@MainActivity, info.latestVersion)
                            availableUpdate = null
                        },
                        onDownloaded = { availableUpdate = null }
                    )
                }

                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    MedsAppScaffold(
                        viewModel = viewModel,
                        onRequestAlarmPermission = {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                val intent = Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).apply {
                                    data = Uri.parse("package:$packageName")
                                }
                                try {
                                    startActivity(intent)
                                } catch (e: Exception) {
                                    startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM))
                                }
                            }
                        }
                    )
                }
            }
        }
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED
            ) {
                requestNotificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.onAppResumed()
    }
}
