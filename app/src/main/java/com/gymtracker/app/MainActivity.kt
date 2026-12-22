package com.gymtracker.app

import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.gymtracker.app.data.db.ExerciseCatalogSeeder
import com.gymtracker.app.data.health.EmrAttachmentStorage
import com.gymtracker.app.data.prefs.AppThemeMode
import com.gymtracker.app.data.prefs.OnboardingManager
import com.gymtracker.app.data.prefs.UserPreferences
import com.gymtracker.app.data.prefs.UserPreferencesRepository
import com.gymtracker.app.domain.DayClockFlow
import com.gymtracker.app.ui.navigation.GymTrackerApp
import com.gymtracker.app.ui.navigation.Routes
import com.gymtracker.app.ui.onboarding.ProfileOnboardingDialog
import com.gymtracker.app.ui.theme.GymTrackerTheme
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : AppCompatActivity() {

    @Inject
    lateinit var seeder: ExerciseCatalogSeeder

    @Inject
    lateinit var prefsRepo: UserPreferencesRepository

    @Inject
    lateinit var emrStorage: EmrAttachmentStorage

    @Inject
    lateinit var dayClockFlow: DayClockFlow

    @Inject
    lateinit var onboardingManager: OnboardingManager

    private var openRouteState by mutableStateOf<String?>(null)
    private var openStackSubTabState by mutableStateOf<Int?>(null)
    private var sharedEmrPathState by mutableStateOf<String?>(null)
    private var showOnboardingState by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        openRouteState = intent?.getStringExtra(EXTRA_OPEN_ROUTE)
        if (intent?.hasExtra(EXTRA_STACK_SUBTAB) == true) {
            openStackSubTabState = intent.getIntExtra(EXTRA_STACK_SUBTAB, -1).takeIf { it >= 0 }
        }
        handleShareIntentIfPresent(intent)
        lifecycleScope.launch {
            seeder.ensureSeeded()
            showOnboardingState = onboardingManager.shouldShowOnboarding()
        }
        setContent {
            val prefs by prefsRepo.preferences.collectAsStateWithLifecycle(initialValue = UserPreferences())
            val darkTheme = when (prefs.themeMode) {
                AppThemeMode.DARK -> true
                AppThemeMode.LIGHT -> false
                AppThemeMode.SYSTEM -> isSystemInDarkTheme()
            }
            LaunchedEffect(darkTheme) {
                enableEdgeToEdge(
                    statusBarStyle = if (darkTheme) {
                        SystemBarStyle.dark(Color.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                    },
                    navigationBarStyle = if (darkTheme) {
                        SystemBarStyle.dark(Color.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                    }
                )
            }
            GymTrackerTheme(darkTheme = darkTheme) {
                GymTrackerApp(
                    openRoute = openRouteState,
                    onOpenRouteHandled = { openRouteState = null },
                    openStackSubTab = openStackSubTabState,
                    onOpenStackSubTabHandled = { openStackSubTabState = null },
                    sharedEmrPath = sharedEmrPathState,
                    onSharedEmrPathHandled = { sharedEmrPathState = null }
                )
                if (showOnboardingState) {
                    ProfileOnboardingDialog(
                        onComplete = { isMale, birthYear, heightCm, weightKg, watchPkg, scaleMode ->
                            showOnboardingState = false
                            lifecycleScope.launch {
                                onboardingManager.completeOnboarding(
                                    isMale = isMale,
                                    birthYear = birthYear,
                                    heightCm = heightCm,
                                    weightKg = weightKg,
                                    watchSourcePackage = watchPkg,
                                    scaleSourceMode = scaleMode
                                )
                            }
                        },
                        onSkip = {
                            showOnboardingState = false
                            lifecycleScope.launch {
                                onboardingManager.skipOnboarding()
                            }
                        }
                    )
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        dayClockFlow.refresh()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        intent.getStringExtra(EXTRA_OPEN_ROUTE)?.let { openRouteState = it }
        if (intent.hasExtra(EXTRA_STACK_SUBTAB)) {
            openStackSubTabState = intent.getIntExtra(EXTRA_STACK_SUBTAB, -1).takeIf { it >= 0 }
        }
        handleShareIntentIfPresent(intent)
    }

    private fun handleShareIntentIfPresent(intent: Intent?) {
        if (intent?.action != Intent.ACTION_SEND) return
        val streamUri: Uri? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(Intent.EXTRA_STREAM)
        } ?: intent.clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.uri
        if (streamUri != null) {
            intent.action = null
            intent.removeExtra(Intent.EXTRA_STREAM)
            intent.clipData = null
            lifecycleScope.launch {
                val vaulted = emrStorage.importUriToVault(streamUri)
                if (vaulted != null) {
                    sharedEmrPathState = vaulted
                    openRouteState = Routes.HEALTH
                }
            }
        }
    }

    companion object {
        const val EXTRA_OPEN_ROUTE = "open_route"
        const val EXTRA_STACK_SUBTAB = "stack_subtab"
    }
}
