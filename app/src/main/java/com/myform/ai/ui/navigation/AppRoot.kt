package com.myform.ai.ui.navigation

import android.net.Uri
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.navigation.NavController
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.myform.ai.R
import com.myform.ai.data.prefs.AppSettings
import com.myform.ai.ui.coach.CoachScreen
import com.myform.ai.ui.home.HomeScreen
import com.myform.ai.ui.library.DownloadsScreen
import com.myform.ai.ui.library.ExerciseDetailScreen
import com.myform.ai.ui.library.LibraryScreen
import com.myform.ai.ui.library.VideoPlayerScreen
import com.myform.ai.ui.nutrition.CustomFoodScreen
import com.myform.ai.ui.nutrition.FoodSearchScreen
import com.myform.ai.ui.nutrition.MealPlannerScreen
import com.myform.ai.ui.nutrition.NutritionScreen
import com.myform.ai.ui.nutrition.PhotoEstimateScreen
import com.myform.ai.ui.nutrition.SavedMealsScreen
import com.myform.ai.ui.onboarding.OnboardingScreen
import com.myform.ai.ui.progress.CompareScreen
import com.myform.ai.ui.progress.ExerciseStrengthScreen
import com.myform.ai.ui.progress.MeasurementEditScreen
import com.myform.ai.ui.progress.MeasurementsScreen
import com.myform.ai.ui.progress.PhotoCaptureScreen
import com.myform.ai.ui.progress.PhotosScreen
import com.myform.ai.ui.progress.ProgressScreen
import com.myform.ai.ui.progress.RecoveryScreen
import com.myform.ai.ui.progress.StrengthScreen
import com.myform.ai.ui.progress.TimelineScreen
import com.myform.ai.ui.settings.AiSettingsScreen
import com.myform.ai.ui.settings.BackupSettingsScreen
import com.myform.ai.ui.settings.GoalsSettingsScreen
import com.myform.ai.ui.settings.HealthSettingsScreen
import com.myform.ai.ui.settings.NotificationSettingsScreen
import com.myform.ai.ui.settings.PrivacyScreen
import com.myform.ai.ui.settings.ProfileSettingsScreen
import com.myform.ai.ui.settings.SettingsScreen
import com.myform.ai.ui.workout.DayDetailScreen
import com.myform.ai.ui.workout.LiveWorkoutScreen
import com.myform.ai.ui.workout.ProgramEditorScreen
import com.myform.ai.ui.workout.SessionDetailScreen
import com.myform.ai.ui.workout.WorkoutHistoryScreen
import com.myform.ai.ui.workout.WorkoutHomeScreen
import com.myform.ai.ui.workout.WorkoutSummaryScreen

/** Route strings. Arguments are path segments; optional ones are query parameters. */
object R0 {
    const val ONBOARDING = "onboarding"
    const val HOME = "home"
    const val WORKOUT = "workout"
    const val NUTRITION = "nutrition"
    const val PROGRESS = "progress"
    const val COACH = "coach"

    fun day(id: String) = "workout/day/$id"
    fun program(id: String) = "workout/program/$id"
    fun live(id: String) = "workout/live/$id"
    fun summary(id: String) = "workout/summary/$id"
    const val HISTORY = "workout/history"
    fun session(id: String) = "workout/session/$id"

    /** Library; with a pick mode it returns the chosen exercise id via the previous entry's savedStateHandle. */
    fun library(pick: String? = null) = "library" + (pick?.let { "?pick=$it" } ?: "")
    fun exercise(id: String) = "exercise/${Uri.encode(id)}"
    fun video(url: String, title: String, source: String) =
        "video?url=${Uri.encode(url)}&title=${Uri.encode(title)}&source=${Uri.encode(source)}"
    const val DOWNLOADS = "downloads"

    fun foodSearch(day: Long, meal: String) = "food/search/$day/$meal"
    fun customFood(day: Long, meal: String, foodId: String? = null, barcode: String? = null) =
        "food/custom/$day/$meal?foodId=${Uri.encode(foodId ?: "")}&barcode=${barcode ?: ""}"
    fun savedMeals(day: Long, meal: String) = "food/saved/$day/$meal"
    fun mealPlan(day: Long) = "food/plan/$day"
    fun photoEstimate(day: Long, meal: String) = "food/photo/$day/$meal"

    const val MEASUREMENTS = "measurements"
    fun measurementEdit(id: String? = null) = "measurements/edit?id=${id ?: ""}"
    const val PHOTOS = "photos"
    fun capture(pose: String, day: Long) = "photos/capture/$pose/$day"
    fun compare(a: Long? = null, b: Long? = null) = "photos/compare?a=${a ?: -1}&b=${b ?: -1}"
    const val STRENGTH = "strength"
    fun strengthExercise(id: String) = "strength/${Uri.encode(id)}"
    const val TIMELINE = "timeline"
    const val RECOVERY = "recovery"

    const val SETTINGS = "settings"
    const val SET_PROFILE = "settings/profile"
    const val SET_GOALS = "settings/goals"
    const val SET_NOTIFICATIONS = "settings/notifications"
    const val SET_BACKUP = "settings/backup"
    const val SET_AI = "settings/ai"
    const val SET_HEALTH = "settings/health"
    const val SET_PRIVACY = "settings/privacy"

    const val PICKED_EXERCISE = "picked_exercise"
}

private data class Tab(val route: String, val label: Int, val icon: ImageVector)

private val tabs = listOf(
    Tab(R0.HOME, R.string.tab_home, Icons.Default.Home),
    Tab(R0.WORKOUT, R.string.tab_workout, Icons.Default.FitnessCenter),
    Tab(R0.NUTRITION, R.string.tab_nutrition, Icons.Default.Restaurant),
    Tab(R0.PROGRESS, R.string.tab_progress, Icons.Default.Insights),
    Tab(R0.COACH, R.string.tab_coach, Icons.Default.SmartToy),
)

fun NavController.goTab(route: String) = navigate(route) {
    popUpTo(graph.findStartDestination().id) { saveState = true }
    launchSingleTop = true
    restoreState = true
}

/** Returns a picked exercise id to the screen that opened the library in pick mode. */
fun NavController.returnPickedExercise(id: String) {
    previousBackStackEntry?.savedStateHandle?.set(R0.PICKED_EXERCISE, id)
    popBackStack()
}

@Composable
fun AppRoot(settings: AppSettings, pendingDestination: MutableState<String?>) {
    val nav = rememberNavController()
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route
    // Decided once: onboarding replaces itself with Home when it completes.
    val start = androidx.compose.runtime.remember { if (settings.activeProfileId == null) R0.ONBOARDING else R0.HOME }

    LaunchedEffect(pendingDestination.value, settings.activeProfileId) {
        val target = pendingDestination.value ?: return@LaunchedEffect
        if (settings.activeProfileId == null) return@LaunchedEffect
        pendingDestination.value = null
        when (target) {
            "WORKOUT" -> nav.goTab(R0.WORKOUT)
            "MEAL_LOGGING", "PROTEIN", "WATER" -> nav.goTab(R0.NUTRITION)
            "WEIGH_IN", "MEASUREMENTS" -> nav.navigate(R0.MEASUREMENTS)
            "PROGRESS_PHOTOS" -> nav.navigate(R0.PHOTOS)
            "RECOVERY" -> nav.navigate(R0.RECOVERY)
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            if (tabs.any { it.route == route }) {
                NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                    tabs.forEach { t ->
                        NavigationBarItem(
                            selected = route == t.route,
                            onClick = { nav.goTab(t.route) },
                            icon = { Icon(t.icon, contentDescription = null) },
                            label = { Text(stringResource(t.label), maxLines = 1) },
                            colors = NavigationBarItemDefaults.colors(indicatorColor = MaterialTheme.colorScheme.primaryContainer),
                        )
                    }
                }
            }
        },
    ) { padding ->
        NavHost(nav, startDestination = start, modifier = Modifier.padding(padding)) {
            composable(R0.ONBOARDING) { OnboardingScreen(nav) }
            composable(R0.HOME) { HomeScreen(nav) }
            composable(R0.WORKOUT) { WorkoutHomeScreen(nav) }
            composable(R0.NUTRITION) { NutritionScreen(nav) }
            composable(R0.PROGRESS) { ProgressScreen(nav) }
            composable(R0.COACH) { CoachScreen(nav) }

            composable("workout/day/{dayId}") { DayDetailScreen(nav) }
            composable("workout/program/{programId}") { ProgramEditorScreen(nav) }
            composable("workout/live/{sessionId}") { LiveWorkoutScreen(nav) }
            composable("workout/summary/{sessionId}") { WorkoutSummaryScreen(nav) }
            composable(R0.HISTORY) { WorkoutHistoryScreen(nav) }
            composable("workout/session/{sessionId}") { SessionDetailScreen(nav) }

            composable(
                "library?pick={pick}",
                arguments = listOf(navArgument("pick") { type = NavType.StringType; nullable = true; defaultValue = null }),
            ) { LibraryScreen(nav) }
            composable("exercise/{exerciseId}") { ExerciseDetailScreen(nav) }
            composable(
                "video?url={url}&title={title}&source={source}",
                arguments = listOf("url", "title", "source").map { navArgument(it) { type = NavType.StringType; defaultValue = "" } },
            ) { VideoPlayerScreen(nav) }
            composable(R0.DOWNLOADS) { DownloadsScreen(nav) }

            composable("food/search/{day}/{meal}") { FoodSearchScreen(nav) }
            composable(
                "food/custom/{day}/{meal}?foodId={foodId}&barcode={barcode}",
                arguments = listOf("foodId", "barcode").map { navArgument(it) { type = NavType.StringType; defaultValue = "" } },
            ) { CustomFoodScreen(nav) }
            composable("food/saved/{day}/{meal}") { SavedMealsScreen(nav) }
            composable("food/plan/{day}") { MealPlannerScreen(nav) }
            composable("food/photo/{day}/{meal}") { PhotoEstimateScreen(nav) }

            composable(R0.MEASUREMENTS) { MeasurementsScreen(nav) }
            composable(
                "measurements/edit?id={id}",
                arguments = listOf(navArgument("id") { type = NavType.StringType; defaultValue = "" }),
            ) { MeasurementEditScreen(nav) }
            composable(R0.PHOTOS) { PhotosScreen(nav) }
            composable("photos/capture/{pose}/{day}") { PhotoCaptureScreen(nav) }
            composable(
                "photos/compare?a={a}&b={b}",
                arguments = listOf("a", "b").map { navArgument(it) { type = NavType.LongType; defaultValue = -1L } },
            ) { CompareScreen(nav) }
            composable(R0.STRENGTH) { StrengthScreen(nav) }
            composable("strength/{exerciseId}") { ExerciseStrengthScreen(nav) }
            composable(R0.TIMELINE) { TimelineScreen(nav) }
            composable(R0.RECOVERY) { RecoveryScreen(nav) }

            composable(R0.SETTINGS) { SettingsScreen(nav) }
            composable(R0.SET_PROFILE) { ProfileSettingsScreen(nav) }
            composable(R0.SET_GOALS) { GoalsSettingsScreen(nav) }
            composable(R0.SET_NOTIFICATIONS) { NotificationSettingsScreen(nav) }
            composable(R0.SET_BACKUP) { BackupSettingsScreen(nav) }
            composable(R0.SET_AI) { AiSettingsScreen(nav) }
            composable(R0.SET_HEALTH) { HealthSettingsScreen(nav) }
            composable(R0.SET_PRIVACY) { PrivacyScreen(nav) }
        }
    }
}
