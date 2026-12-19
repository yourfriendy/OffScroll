package io.github.yourfriendy.offscroll

import io.github.yourfriendy.offscroll.ui.viewmodel.updatePictureInPictureMode
import io.github.yourfriendy.offscroll.ui.viewmodel.setDownloaderTab
import io.github.yourfriendy.offscroll.ui.viewmodel.resumePlayback
import io.github.yourfriendy.offscroll.ui.viewmodel.refreshVideos
import io.github.yourfriendy.offscroll.ui.viewmodel.pausePlayback
import io.github.yourfriendy.offscroll.ui.viewmodel.openPerson
import io.github.yourfriendy.offscroll.ui.viewmodel.openDownloader
import io.github.yourfriendy.offscroll.ui.viewmodel.handleSharedText
import android.Manifest
import android.app.PictureInPictureParams
import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import android.provider.Settings
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.util.Rational
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import io.github.yourfriendy.offscroll.ui.components.AppUpdateDialog
import io.github.yourfriendy.offscroll.ui.components.PermissionRequestScreen
import io.github.yourfriendy.offscroll.ui.components.VideoFeedScreen
import io.github.yourfriendy.offscroll.ui.theme.MyApplicationTheme
import io.github.yourfriendy.offscroll.data.download.InstagramParser
import io.github.yourfriendy.offscroll.data.universal.LinkUtils
import io.github.yourfriendy.offscroll.ui.model.DownloaderTab
import io.github.yourfriendy.offscroll.ui.viewmodel.AppUpdateViewModel
import io.github.yourfriendy.offscroll.ui.viewmodel.UniversalDownloadViewModel
import io.github.yourfriendy.offscroll.ui.viewmodel.VideoFeedViewModel
import io.github.yourfriendy.offscroll.ui.viewmodel.VideoFeedViewModelFactory

/** How often the open app asks GitHub whether a newer build exists. */
private const val UPDATE_POLL_MS = 3 * 60 * 1000L

class MainActivity : ComponentActivity() {

    private val viewModel: VideoFeedViewModel by viewModels {
        VideoFeedViewModelFactory(applicationContext)
    }

    // Shared by the update pop-up below and the "App updates" card in Settings
    private val updateViewModel: AppUpdateViewModel by viewModels()

    // The "Any link" downloader tab; also receives links shared from YouTube, Facebook, TikTok...
    private val universalViewModel: UniversalDownloadViewModel by viewModels()

    private val requiredPermission: String
        get() = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.READ_MEDIA_VIDEO
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }

    private fun hasMediaPermission(): Boolean =
        ContextCompat.checkSelfPermission(this, requiredPermission) == PackageManager.PERMISSION_GRANTED

    private fun openAppSettings() {
        startActivity(
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null))
        )
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        // Tell the ViewModel the real permission state before the first frame (it loads videos if granted)
        viewModel.onPermissionResult(hasMediaPermission())

        // Launched from Instagram's Share sheet? (Only on a fresh start; rotation must not re-trigger it.)
        if (savedInstanceState == null) handleShareIntent(intent)

        // While the app is on screen, look for a new build every few minutes (the view model skips the network if it
        // checked a moment ago), so a fresh release shows up without having to close and reopen the app.
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                while (true) {
                    delay(UPDATE_POLL_MS)
                    updateViewModel.checkOnLaunch()
                }
            }
        }

        setContent {
            MyApplicationTheme {
                val uiState by viewModel.uiState.collectAsStateWithLifecycle()
                var hasAskedForPermission by rememberSaveable { mutableStateOf(false) }

                val permissionLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.RequestPermission()
                ) { isGranted ->
                    viewModel.onPermissionResult(isGranted)
                }

                // Nobody is asked for anything on launch. The welcome screen inside the feed asks for video access
                // when the person taps Allow, and the Downloader works without it.
                val requestVideoAccess = {
                    // After "don't ask again" the system dialog no longer appears: go to Settings
                    if (hasAskedForPermission &&
                        !ActivityCompat.shouldShowRequestPermissionRationale(this@MainActivity, requiredPermission)
                    ) {
                        openAppSettings()
                    } else {
                        hasAskedForPermission = true
                        permissionLauncher.launch(requiredPermission)
                    }
                }
                Scaffold(
                    modifier = Modifier.fillMaxSize(),
                    contentWindowInsets = androidx.compose.foundation.layout.WindowInsets(0, 0, 0, 0)
                ) { _ ->
                    androidx.compose.foundation.layout.Box(modifier = Modifier.fillMaxSize()) {
                        io.github.yourfriendy.offscroll.ui.navigation.AppNavigation(
                            uiState = uiState,
                            viewModel = viewModel,
                            updateViewModel = updateViewModel,
                            onEnterPiP = { enterSystemPiP() },
                            onRequestVideoAccess = requestVideoAccess,
                            modifier = Modifier.fillMaxSize()
                        )
                        io.github.yourfriendy.offscroll.ui.components.FeedbackLayer()
                    }
                }
                AppUpdateDialog(updateViewModel)
            }
        }
    }

    /** The app is already running and another app shared a link to it. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleShareIntent(intent)
    }

    private fun handleShareIntent(intent: Intent?) {
        // Tapped a "new story" notification
        intent?.getStringExtra(io.github.yourfriendy.offscroll.data.download.StoryAlertWorker.EXTRA_OPEN_PERSON)?.let { person ->
            intent.removeExtra(io.github.yourfriendy.offscroll.data.download.StoryAlertWorker.EXTRA_OPEN_PERSON)
            viewModel.openPerson(person, autoStories = true)
            return
        }
        // Deep link offscroll://person/<username> opens that person (offscroll://alerts is handled by the navigation host)
        intent?.data?.takeIf { it.scheme == "offscroll" && it.host == "person" }?.let { uri ->
            val name = uri.pathSegments.firstOrNull()?.takeIf { it.isNotBlank() }
            intent?.data = null
            if (name != null) {
                viewModel.openPerson(name)
                return
            }
        }
        if (intent?.action != Intent.ACTION_SEND) return
        val shared = intent.getStringExtra(Intent.EXTRA_TEXT)
        // Consume it so the same share is never handled twice
        intent.action = null
        intent.removeExtra(Intent.EXTRA_TEXT)
        val isInstagram = InstagramParser.extractInstagramUrl(shared) != null
        if (!isInstagram && LinkUtils.extractUrl(shared) != null) {
            // Any other app's link: the "Any link" tab downloads it (YouTube, Facebook, Snapchat, TikTok...)
            universalViewModel.onSharedLink(shared)
            viewModel.setDownloaderTab(DownloaderTab.ANY)
            viewModel.openDownloader()
        } else {
            viewModel.handleSharedText(shared)
        }
    }

    override fun onResume() {
        super.onResume()
        // Picks up permission granted/revoked in system Settings, and resumes playback that onPause stopped
        viewModel.onPermissionResult(hasMediaPermission())
        // The share pop-up saved a video while this app sat in the background: pick it up
        if (io.github.yourfriendy.offscroll.service.ShareDownloads.consumeLibraryDirty()) viewModel.refreshVideos()
        viewModel.resumePlayback()
        // Looks for a newer build on GitHub (skips the network if it checked in the last 2 minutes)
        updateViewModel.checkOnLaunch()
        io.github.yourfriendy.offscroll.data.download.StoryAlertScheduler.catchUp(this)
    }

    fun enterSystemPiP() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            try {
                val params = PictureInPictureParams.Builder()
                    .setAspectRatio(Rational(9, 16))
                    .build()
                enterPictureInPictureMode(params)
            } catch (e: Exception) {
                try {
                    val params = PictureInPictureParams.Builder().build()
                    enterPictureInPictureMode(params)
                } catch (e2: Exception) {
            io.github.yourfriendy.offscroll.data.Diagnostics.log("ignored", "MainActivity.kt:180 Ignore if device does not support PiP")
        }
            }
        }
    }

    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: Configuration
    ) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        viewModel.updatePictureInPictureMode(isInPictureInPictureMode)
        if (!isInPictureInPictureMode && !isChangingConfigurations) {
            // Exited PiP back to full screen or background
        }
    }

    override fun onPause() {
        super.onPause()
        val inPiP = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            isInPictureInPictureMode
        } else false
        if (!inPiP) {
            viewModel.pausePlayback()
        }
    }

    override fun onStop() {
        super.onStop()
        val inPiP = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            isInPictureInPictureMode
        } else false
        if (!inPiP) {
            viewModel.pausePlayback()
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        viewModel.pausePlayback()
    }
}
