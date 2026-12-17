package com.gymtracker.app.work

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.media.AudioAttributes
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.gymtracker.app.data.db.GymTrackerDatabase
import com.gymtracker.app.data.db.SupplementCategory
import com.gymtracker.app.data.db.SupplementItemEntity
import com.gymtracker.app.data.db.SupplementScheduleEntity
import com.gymtracker.app.data.db.SupplementTrigger
import com.gymtracker.app.data.db.SupplementUnit
import com.gymtracker.app.data.prefs.UserPreferencesRepository
import com.gymtracker.app.data.repo.SupplementRepository
import com.gymtracker.app.domain.ActiveReminderStatus
import com.gymtracker.app.domain.ActiveStackReminderSession
import com.gymtracker.app.domain.StackDayClock
import com.gymtracker.app.domain.StackReminderSoundPreset
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalTime
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class StackReminderReconciliationTest {

    private lateinit var context: Context
    private lateinit var db: GymTrackerDatabase
    private lateinit var prefsRepo: UserPreferencesRepository
    private lateinit var scheduler: StackReminderScheduler
    private lateinit var suppRepo: SupplementRepository

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, GymTrackerDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        prefsRepo = UserPreferencesRepository(context)
        scheduler = StackReminderScheduler(context, db.supplementDao(), prefsRepo)
        suppRepo = SupplementRepository(context, db, db.supplementDao(), db.workoutDao(), scheduler, prefsRepo)
    }

    @After
    fun teardown() {
        db.close()
    }

    @Test
    fun loggingItemsInApp_shrinksAndRemovesActiveNagSession() = runTest {
        prefsRepo.clearActiveStackReminders()
        val slotMin = 9 * 60

        val d3Id = suppRepo.saveSupplement(
            item = SupplementItemEntity(
                nameEn = "Vitamin D3",
                nameUk = "Вітамін D3",
                category = SupplementCategory.VITAMIN,
                defaultDose = 4000.0,
                unit = SupplementUnit.IU
            ),
            schedule = SupplementScheduleEntity(
                supplementId = 0L,
                triggerType = SupplementTrigger.WITH_MEAL,
                timeOfDay = LocalTime.of(9, 0)
            )
        )
        val omegaId = suppRepo.saveSupplement(
            item = SupplementItemEntity(
                nameEn = "Omega-3",
                nameUk = "Омега-3",
                category = SupplementCategory.OMEGA_3,
                defaultDose = 2.0,
                unit = SupplementUnit.CAPSULE
            ),
            schedule = SupplementScheduleEntity(
                supplementId = 0L,
                triggerType = SupplementTrigger.WITH_MEAL,
                timeOfDay = LocalTime.of(9, 0)
            )
        )

        val d3SchedId = db.supplementDao().getSchedulesForItem(d3Id).first().id
        val omegaSchedId = db.supplementDao().getSchedulesForItem(omegaId).first().id
        val todayIso = StackDayClock.logicalToday(ZoneId.systemDefault()).toString()

        prefsRepo.upsertActiveStackReminder(
            ActiveStackReminderSession(
                minuteOfDay = slotMin,
                logicalDateIso = todayIso,
                itemIds = listOf(d3Id, omegaId),
                scheduleIds = listOf(d3SchedId, omegaSchedId),
                status = ActiveReminderStatus.NAGGING,
                nagCount = 2,
                firstFiredEpochMs = System.currentTimeMillis() - 5 * 60_000L,
                nextTriggerEpochMs = System.currentTimeMillis() + 5 * 60_000L
            )
        )

        // Log first supplement -> active session shrinks to only Omega-3
        suppRepo.logIntake(itemId = d3Id, scheduleId = d3SchedId)
        val afterFirst = prefsRepo.getActiveStackRemindersOnce()[slotMin]
        assertEquals(listOf(omegaId), afterFirst?.itemIds)
        assertEquals(listOf(omegaSchedId), afterFirst?.scheduleIds)

        // Log second supplement -> active session is completely cleared
        suppRepo.logIntake(itemId = omegaId, scheduleId = omegaSchedId)
        val afterSecond = prefsRepo.getActiveStackRemindersOnce()
        assertNull(afterSecond[slotMin])
        assertTrue(afterSecond.isEmpty())
    }

    @Test
    fun reminderSoundPrefs_defaultAndRoundTrip_andNotifierCreatesImmutableChannels() = runTest {
        val defaults = prefsRepo.getOnce()
        assertEquals(StackReminderSoundPreset.WARM_MARIMBA, defaults.stackReminderSoundPreset)
        assertTrue(defaults.stackReminderUseAlarmVolume)
        assertFalse(defaults.stackReminderInsistentRing)

        prefsRepo.setStackReminderSoundPreset(StackReminderSoundPreset.URGENT_MELODY)
        prefsRepo.setStackReminderUseAlarmVolume(false)
        prefsRepo.setStackReminderInsistentRing(true)

        val updated = prefsRepo.getOnce()
        assertEquals(StackReminderSoundPreset.URGENT_MELODY, updated.stackReminderSoundPreset)
        assertFalse(updated.stackReminderUseAlarmVolume)
        assertTrue(updated.stackReminderInsistentRing)

        val nm = context.getSystemService(NotificationManager::class.java)!!
        nm.createNotificationChannel(NotificationChannel("stack_reminders_v3", "Legacy v3", NotificationManager.IMPORTANCE_HIGH))
        nm.createNotificationChannel(NotificationChannel("stack_reminders_v2", "Legacy v2", NotificationManager.IMPORTANCE_HIGH))

        val alarmChannelId = StackReminderNotifier.ensureChannel(
            context = context,
            preset = StackReminderSoundPreset.WARM_MARIMBA,
            useAlarmVolume = true
        )
        assertEquals("stack_reminders_v4_warm_alarm", alarmChannelId)
        assertNull(nm.getNotificationChannel("stack_reminders_v3"))
        assertNull(nm.getNotificationChannel("stack_reminders_v2"))

        val alarmChannel = nm.getNotificationChannel(alarmChannelId)
        assertNotNull(alarmChannel)
        assertEquals(AudioAttributes.USAGE_ALARM, alarmChannel!!.audioAttributes.usage)

        val notifChannelId = StackReminderNotifier.ensureChannel(
            context = context,
            preset = StackReminderSoundPreset.BRIGHT_CHIME,
            useAlarmVolume = false
        )
        val notifChannel = nm.getNotificationChannel(notifChannelId)
        assertNotNull(notifChannel)
        assertEquals(AudioAttributes.USAGE_NOTIFICATION_EVENT, notifChannel!!.audioAttributes.usage)
    }
}
