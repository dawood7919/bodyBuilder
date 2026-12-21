package com.myform.ai.notifications

import com.myform.ai.domain.i18n.tr
import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.myform.ai.MainActivity
import com.myform.ai.R
import com.myform.ai.data.local.BodyDao
import com.myform.ai.data.local.DailyDao
import com.myform.ai.data.local.NutritionDao
import com.myform.ai.data.local.ProfileDao
import com.myform.ai.data.local.ReminderEntity
import com.myform.ai.data.local.ReminderType
import com.myform.ai.data.local.SessionDao
import com.myform.ai.data.local.SystemDao
import com.myform.ai.data.prefs.SettingsRepository
import com.myform.ai.service.ProgramService
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

object Channels {
    const val REMINDERS = "reminders"
    const val BACKUP = "backup"
    const val WORKOUT = "workout"

    fun create(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannels(
            listOf(
                NotificationChannel(REMINDERS, context.getString(R.string.notif_channel_reminders), NotificationManager.IMPORTANCE_DEFAULT),
                NotificationChannel(BACKUP, context.getString(R.string.notif_channel_backup), NotificationManager.IMPORTANCE_LOW),
                NotificationChannel(WORKOUT, context.getString(R.string.notif_channel_workout), NotificationManager.IMPORTANCE_HIGH),
            ),
        )
    }

    fun canPost(context: Context): Boolean =
        (Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) &&
            NotificationManagerCompat.from(context).areNotificationsEnabled()
}

/** Next time a reminder should fire, strictly after [now]. Null when no weekday is selected. */
fun nextFireTime(r: ReminderEntity, now: LocalDateTime): LocalDateTime? {
    if (r.daysMask and 0x7F == 0) return null
    for (offset in 0..7) {
        val date = now.toLocalDate().plusDays(offset.toLong())
        val bit = 1 shl (date.dayOfWeek.value - 1)
        if (r.daysMask and bit == 0) continue
        val at = date.atTime(r.hour, r.minute)
        if (at.isAfter(now)) return at
    }
    return null
}

/** Facts used to skip reminders that are already satisfied, so the app never nags needlessly. */
data class ReminderFacts(
    val workoutScheduledToday: Boolean,
    val workoutDoneToday: Boolean,
    val mealsLoggedToday: Int,
    val proteinToday: Double,
    val proteinTarget: Int?,
    val waterToday: Int,
    val waterTarget: Int?,
    val weighedInToday: Boolean,
    val measuredThisWeek: Boolean,
    val photosThisWeek: Boolean,
    val recoveryLoggedToday: Boolean,
)

data class ReminderMessage(val title: String, val text: String)

fun reminderMessage(type: ReminderType, f: ReminderFacts): ReminderMessage? = when (type) {
    ReminderType.WORKOUT -> if (f.workoutScheduledToday && !f.workoutDoneToday) ReminderMessage(tr("Workout today", "تمرين اليوم"), tr("Your session is ready — open MyForm to see today's weights.", "جلستك جاهزة — افتح MyForm لترى أوزان اليوم.")) else null
    ReminderType.MEAL_LOGGING -> if (f.mealsLoggedToday < 3) ReminderMessage(tr("Log your meals", "سجّل وجباتك"), tr("A quick log keeps your calorie trend accurate.", "تسجيل سريع يحافظ على دقة اتجاه سعراتك.")) else null
    ReminderType.PROTEIN -> f.proteinTarget?.let { t ->
        val left = t - f.proteinToday
        if (left > t * 0.3) ReminderMessage(tr("Protein check", "تذكير البروتين"), tr("About ${left.toInt()} g of protein to go today.", "باقي حوالي ${left.toInt()} جم بروتين اليوم.")) else null
    }
    ReminderType.WATER -> f.waterTarget?.let { t -> if (f.waterToday < t * 0.5) ReminderMessage(tr("Drink water", "اشرب ماء"), tr("${f.waterToday} of $t ml so far.", "${f.waterToday} من $t مل حتى الآن.")) else null }
    ReminderType.WEIGH_IN -> if (!f.weighedInToday) ReminderMessage(tr("Morning weigh-in", "وزن الصباح"), tr("Weigh in after the bathroom, before eating — same conditions each week.", "زِن نفسك بعد الحمّام وقبل الأكل — بنفس الظروف كل أسبوع.")) else null
    ReminderType.MEASUREMENTS -> if (!f.measuredThisWeek) ReminderMessage(tr("Weekly measurements", "القياسات الأسبوعية"), tr("Waist, chest, arms and thighs take two minutes.", "الخصر والصدر والذراعان والفخذان تأخذ دقيقتين.")) else null
    ReminderType.PROGRESS_PHOTOS -> if (!f.photosThisWeek) ReminderMessage(tr("Progress photos", "صور التقدّم"), tr("Front, side and back — same spot and lighting as last time.", "أمام وجانب وخلف — نفس المكان والإضاءة كالمرة السابقة.")) else null
    ReminderType.RECOVERY -> if (!f.recoveryLoggedToday) ReminderMessage(tr("Recovery check-in", "تسجيل التعافي"), tr("How did you sleep, and how do you feel?", "كيف كان نومك، وكيف تشعر؟")) else null
}

@Singleton
class ReminderScheduler @Inject constructor(
    @ApplicationContext private val context: Context,
    private val systemDao: SystemDao,
) {
    private fun wm() = WorkManager.getInstance(context)

    /** (Re)schedules every reminder. Called at start-up, after edits and after a restore. */
    suspend fun rescheduleAll() {
        systemDao.reminders().forEach { schedule(it) }
    }

    fun schedule(r: ReminderEntity) {
        val name = "reminder-${r.id}"
        val next = if (r.enabled) nextFireTime(r, LocalDateTime.now()) else null
        if (next == null) { wm().cancelUniqueWork(name); return }
        val delay = Duration.between(LocalDateTime.now(), next).toMillis().coerceAtLeast(0)
        val req = OneTimeWorkRequestBuilder<ReminderWorker>()
            .setInitialDelay(delay, TimeUnit.MILLISECONDS)
            .setInputData(Data.Builder().putString(ReminderWorker.KEY_ID, r.id).build())
            .addTag("reminder")
            .build()
        wm().enqueueUniqueWork(name, ExistingWorkPolicy.REPLACE, req)
    }
}

@HiltWorker
class ReminderWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val systemDao: SystemDao,
    private val settings: SettingsRepository,
    private val profileDao: ProfileDao,
    private val sessionDao: SessionDao,
    private val nutritionDao: NutritionDao,
    private val dailyDao: DailyDao,
    private val bodyDao: BodyDao,
    private val programs: ProgramService,
    private val scheduler: ReminderScheduler,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val id = inputData.getString(KEY_ID) ?: return Result.success()
        val r = systemDao.reminder(id) ?: return Result.success()
        try {
            if (r.enabled && Channels.canPost(applicationContext)) {
                val pid = settings.current().activeProfileId
                if (pid != null) {
                    reminderMessage(r.type, facts(pid))?.let { post(r, it) }
                }
            }
        } finally {
            scheduler.schedule(r)
        }
        return Result.success()
    }

    private suspend fun facts(pid: String): ReminderFacts {
        val today = LocalDate.now(ZoneId.systemDefault()).toEpochDay()
        val monday = LocalDate.ofEpochDay(today).with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).toEpochDay()
        val totals = nutritionDao.totalsBetween(pid, today, today).firstOrNull()
        val target = profileDao.target(pid, today)
        return ReminderFacts(
            workoutScheduledToday = programs.dayFor(today) != null,
            workoutDoneToday = sessionDao.completedBetween(pid, today, today).isNotEmpty(),
            mealsLoggedToday = totals?.mealsLogged ?: 0,
            proteinToday = totals?.proteinG ?: 0.0,
            proteinTarget = target?.proteinG,
            waterToday = dailyDao.water(pid, today),
            waterTarget = target?.waterMl,
            weighedInToday = bodyDao.weightsSince(pid, today).isNotEmpty(),
            measuredThisWeek = bodyDao.measurements(pid).any { it.epochDay >= monday },
            photosThisWeek = bodyDao.photos(pid).any { it.epochDay >= monday },
            recoveryLoggedToday = dailyDao.recovery(pid, today) != null,
        )
    }

    private fun post(r: ReminderEntity, m: ReminderMessage) {
        val intent = Intent(applicationContext, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(MainActivity.EXTRA_DESTINATION, r.type.name)
        }
        val pi = PendingIntent.getActivity(applicationContext, r.type.ordinal, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = NotificationCompat.Builder(applicationContext, Channels.REMINDERS)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(m.title)
            .setContentText(m.text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(m.text))
            .setContentIntent(pi)
            .setAutoCancel(true)
            .build()
        try {
            NotificationManagerCompat.from(applicationContext).notify(1000 + r.type.ordinal, n)
        } catch (_: SecurityException) {
            // Permission revoked between the check and the post; nothing to do.
        }
    }

    companion object {
        const val KEY_ID = "id"
    }
}
