package com.example.core.notifications

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.core.domain.FinoraSavingsEngine
import com.example.core.firebase.DebtOrBillDoc
import com.example.core.firebase.FinancialReminderDoc
import com.example.core.firebase.RecurringPaymentDoc
import com.example.core.firebase.SavingsGoalDoc
import com.example.core.firebase.SavingsGoalStatus
import com.example.core.firebase.TransactionDoc
import com.example.core.model.FinoraRoutes
import com.example.core.preferences.PreferencesStore
import com.example.core.preferences.UserUiPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar
import java.util.TimeZone

/**
 * Persisted, restart-resilient local reminder specification.
 * Scheduled via standard non-exact AlarmManager (no Play-restricted exact alarm permissions).
 */
data class ScheduledReminderSpec(
    val id: String,
    val categoryId: String,
    val title: String,
    val detailedBody: String,
    val lockScreenSafeBody: String,
    val triggerEpochMs: Long,
    val deepLinkRoute: String,
    val workspaceId: String
)

object FinoraReminderScheduler {

    const val ACTION_FIRE_FINANCIAL_REMINDER = "com.example.finora.ACTION_FIRE_FINANCIAL_REMINDER"
    const val EXTRA_REMINDER_ID = "finora_reminder_id"

    /**
     * Derives the active set of local reminder alarms strictly excluding completed, paused,
     * archived, muted/disabled, or already-expired schedules.
     */
    fun buildEligibleSpecs(
        workspaceId: String,
        reminders: List<FinancialReminderDoc>,
        recurringPayments: List<RecurringPaymentDoc>,
        debtsAndBills: List<DebtOrBillDoc>,
        savingsGoals: List<SavingsGoalDoc>,
        prefs: UserUiPreferences,
        nowEpochMs: Long = System.currentTimeMillis(),
        transactions: List<TransactionDoc>? = null,
        smartState: SmartActivityReminderState = SmartActivityReminderState(),
        hasNotificationPermission: Boolean = true
    ): List<ScheduledReminderSpec> {
        val disabled = prefs.disabledNotificationIds
        val specs = mutableListOf<ScheduledReminderSpec>()

        // 1. User-created calendar reminders
        if (NotificationCategory.BILL_DUE_REMINDERS.id !in disabled) {
            reminders.forEach { rem ->
                if (!rem.enabled || rem.completed || rem.dueEpochMs <= 0L) return@forEach
                val triggerMs = (rem.dueEpochMs - rem.leadMinutes.coerceAtLeast(0L) * 60_000L)
                if (triggerMs < nowEpochMs - 60_000L) return@forEach
                val id = "rem_${rem.id}_${triggerMs}"
                specs.add(
                    ScheduledReminderSpec(
                        id = id,
                        categoryId = NotificationCategory.BILL_DUE_REMINDERS.id,
                        title = "Reminder: ${rem.title}",
                        detailedBody = rem.notes?.takeIf { it.isNotBlank() }
                            ?: "Scheduled financial reminder on FINORA.",
                        lockScreenSafeBody = "Scheduled financial reminder due soon.",
                        triggerEpochMs = triggerMs.coerceAtLeast(nowEpochMs + 1_000L),
                        deepLinkRoute = FinoraRoutes.PERSONAL_CALENDAR,
                        workspaceId = workspaceId
                    )
                )
            }
        }

        // 2. Active recurring payment alerts
        if (NotificationCategory.BILL_DUE_REMINDERS.id !in disabled) {
            recurringPayments.forEach { rec ->
                if (!rec.active || !rec.reminderEnabled || rec.nextDueEpochMs <= 0L) return@forEach
                val triggerMs = rec.nextDueEpochMs - 24L * 3_600_000L // 1 day lead
                if (triggerMs < nowEpochMs - 60_000L) return@forEach
                val id = "rec_${rec.id}_${rec.nextDueEpochMs}"
                specs.add(
                    ScheduledReminderSpec(
                        id = id,
                        categoryId = NotificationCategory.BILL_DUE_REMINDERS.id,
                        title = "Recurring Payment Due: ${rec.name}",
                        detailedBody = "${rec.name} (${rec.resolvedFrequency().label}) is due soon.",
                        lockScreenSafeBody = "A scheduled recurring payment is due soon.",
                        triggerEpochMs = triggerMs.coerceAtLeast(nowEpochMs + 1_000L),
                        deepLinkRoute = FinoraRoutes.PERSONAL_RECURRING,
                        workspaceId = workspaceId
                    )
                )
            }
        }

        // 3. Active unpaid bills & EMIs
        if (NotificationCategory.BILL_DUE_REMINDERS.id !in disabled) {
            debtsAndBills.forEach { bill ->
                if (bill.status.equals("PAID", ignoreCase = true) || bill.remainingMinor <= 0L) return@forEach
                val dueMs = bill.dueEpochMs?.takeIf { it > 0L } ?: return@forEach
                val triggerMs = dueMs - 24L * 3_600_000L
                if (triggerMs < nowEpochMs - 60_000L) return@forEach
                val id = "bill_${bill.id}_$dueMs"
                specs.add(
                    ScheduledReminderSpec(
                        id = id,
                        categoryId = NotificationCategory.BILL_DUE_REMINDERS.id,
                        title = "Bill Reminder: ${bill.title}",
                        detailedBody = "${bill.title} payment deadline is approaching.",
                        lockScreenSafeBody = "Upcoming bill deadline reminder.",
                        triggerEpochMs = triggerMs.coerceAtLeast(nowEpochMs + 1_000L),
                        deepLinkRoute = FinoraRoutes.PERSONAL_BILLS,
                        workspaceId = workspaceId
                    )
                )
            }
        }

        // 4. Active savings goal target deadlines (never paused, completed, or archived)
        if (NotificationCategory.SAVINGS_GOAL_UPDATES.id !in disabled) {
            val tz = TimeZone.getTimeZone(prefs.resolvedTimeZoneId())
            savingsGoals.forEach { goal ->
                if (goal.resolvedStatus() != SavingsGoalStatus.ACTIVE) return@forEach
                val targetMs = FinoraSavingsEngine.resolveGoalTargetEpochMs(goal, tz) ?: return@forEach
                val triggerMs = targetMs - 3L * 86_400_000L // 3 days before target date
                if (triggerMs < nowEpochMs - 60_000L) return@forEach
                val id = "goal_${goal.id}_$targetMs"
                specs.add(
                    ScheduledReminderSpec(
                        id = id,
                        categoryId = NotificationCategory.SAVINGS_GOAL_UPDATES.id,
                        title = "Savings Goal Target Soon: ${goal.name}",
                        detailedBody = "${goal.name} target date is approaching in 3 days.",
                        lockScreenSafeBody = "Your savings goal target date is approaching.",
                        triggerEpochMs = triggerMs.coerceAtLeast(nowEpochMs + 1_000L),
                        deepLinkRoute = FinoraRoutes.savingsGoalDetail(goal.id),
                        workspaceId = workspaceId
                    )
                )
            }
        }

        // 5. Smart, low-frequency financial activity reminders (strictly based on real recorded transactions)
        if (transactions != null) {
            SmartFinancialActivityReminderEngine.buildNextSmartReminder(
                workspaceId = workspaceId,
                transactions = transactions,
                prefs = prefs,
                state = smartState,
                hasNotificationPermission = hasNotificationPermission,
                nowEpochMs = nowEpochMs
            )?.let { smartSpec ->
                specs.add(smartSpec)
            }
        }

        return specs.distinctBy { it.id }.sortedBy { it.triggerEpochMs }.take(40)
    }

    suspend fun syncAndScheduleAll(
        context: Context,
        preferencesStore: PreferencesStore,
        workspaceId: String,
        reminders: List<FinancialReminderDoc>,
        recurringPayments: List<RecurringPaymentDoc>,
        debtsAndBills: List<DebtOrBillDoc>,
        savingsGoals: List<SavingsGoalDoc>,
        prefs: UserUiPreferences,
        nowEpochMs: Long = System.currentTimeMillis(),
        transactions: List<TransactionDoc>? = null,
        uid: String = prefs.onboardingCompletedUid.ifBlank { "local_device" },
        hasNotificationPermissionOverride: Boolean? = null
    ) {
        val previous = decodeSpecsJson(preferencesStore.getScheduledAlarmsJson())
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager
        previous.forEach { old ->
            alarmManager?.cancel(buildAlarmPendingIntent(context, old.id))
        }

        val hasPerm = hasNotificationPermissionOverride
            ?: FinoraNotificationManager.hasPostNotificationPermission(context)
        val smartState = if (transactions != null) {
            preferencesStore.getSmartActivityReminderState(uid)
        } else {
            SmartActivityReminderState()
        }

        val next = buildEligibleSpecs(
            workspaceId = workspaceId,
            reminders = reminders,
            recurringPayments = recurringPayments,
            debtsAndBills = debtsAndBills,
            savingsGoals = savingsGoals,
            prefs = prefs,
            nowEpochMs = nowEpochMs,
            transactions = transactions,
            smartState = smartState,
            hasNotificationPermission = hasPerm
        )
        preferencesStore.saveScheduledAlarmsJson(encodeSpecsJson(next))
        next.forEach { spec ->
            alarmManager?.set(
                AlarmManager.RTC_WAKEUP,
                spec.triggerEpochMs,
                buildAlarmPendingIntent(context, spec.id)
            )
        }
    }

    suspend fun reschedulePersistedAlarms(
        context: Context,
        preferencesStore: PreferencesStore,
        nowEpochMs: Long = System.currentTimeMillis()
    ) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val prefs = preferencesStore.preferencesFlow.first()
        val tz = TimeZone.getTimeZone(prefs.resolvedTimeZoneId())
        val specs = decodeSpecsJson(preferencesStore.getScheduledAlarmsJson())
            .filter { it.triggerEpochMs >= nowEpochMs - 60_000L }
            .map { spec ->
                if (SmartFinancialActivityReminderEngine.isSmartReminderSpec(spec)) {
                    val adjusted = SmartFinancialActivityReminderEngine.shiftOutOfQuietHours(
                        candidateEpochMs = spec.triggerEpochMs.coerceAtLeast(nowEpochMs + 2_000L),
                        prefs = prefs,
                        tz = tz
                    )
                    spec.copy(triggerEpochMs = adjusted)
                } else {
                    spec
                }
            }
        preferencesStore.saveScheduledAlarmsJson(encodeSpecsJson(specs))
        specs.forEach { spec ->
            alarmManager.set(
                AlarmManager.RTC_WAKEUP,
                spec.triggerEpochMs.coerceAtLeast(nowEpochMs + 2_000L),
                buildAlarmPendingIntent(context, spec.id)
            )
        }
    }

    suspend fun clearAllScheduledAlarms(
        context: Context,
        preferencesStore: PreferencesStore
    ) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager
        val specs = decodeSpecsJson(preferencesStore.getScheduledAlarmsJson())
        specs.forEach { spec ->
            alarmManager?.cancel(buildAlarmPendingIntent(context, spec.id))
        }
        preferencesStore.saveScheduledAlarmsJson("")
    }

    fun evaluateAndDispatchSpec(
        context: Context,
        spec: ScheduledReminderSpec,
        prefs: UserUiPreferences,
        seenNotificationIds: Set<String>,
        nowEpochMs: Long = System.currentTimeMillis(),
        smartState: SmartActivityReminderState = SmartActivityReminderState()
    ): ProcessedNotificationResult {
        if (SmartFinancialActivityReminderEngine.isSmartReminderSpec(spec)) {
            if (spec.id in seenNotificationIds) {
                return ProcessedNotificationResult.Suppressed("DUPLICATE_NOTIFICATION_ID", NotificationCategory.BILL_DUE_REMINDERS)
            }
            val (allowed, reason) = SmartFinancialActivityReminderEngine.canDispatchSmartReminderNow(
                spec = spec,
                prefs = prefs,
                state = smartState,
                nowEpochMs = nowEpochMs
            )
            if (!allowed) {
                return ProcessedNotificationResult.Suppressed(reason, NotificationCategory.BILL_DUE_REMINDERS)
            }
            if (!FinoraNotificationManager.hasPostNotificationPermission(context)) {
                return ProcessedNotificationResult.Suppressed("NOTIFICATION_PERMISSION_DENIED", NotificationCategory.BILL_DUE_REMINDERS)
            }
            FinoraNotificationManager.postSmartReminderIfPermitted(
                context = context,
                spec = spec,
                vibrationEnabled = prefs.notificationVibrationEnabled,
                soundEnabled = prefs.notificationSoundEnabled
            )
            return ProcessedNotificationResult.ReadyToDisplay(
                notificationId = spec.id,
                category = NotificationCategory.BILL_DUE_REMINDERS,
                title = spec.title.take(120),
                inAppBody = NotificationPayloadProcessor.redactFinancialAmounts(spec.detailedBody).take(400),
                lockScreenBody = NotificationPayloadProcessor.redactFinancialAmounts(spec.lockScreenSafeBody).take(240),
                safeDeepLinkRoute = NotificationPayloadProcessor.resolveSafeDeepLink(spec.deepLinkRoute),
                workspaceId = spec.workspaceId.takeIf { it.isNotBlank() }
            )
        }

        val tz = TimeZone.getTimeZone(prefs.resolvedTimeZoneId())
        val cal = Calendar.getInstance(tz).apply { timeInMillis = nowEpochMs }
        val minutesOfDay = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
        val payload = IncomingNotificationPayload(
            notificationId = spec.id,
            categoryId = spec.categoryId,
            title = spec.title,
            detailedBody = spec.detailedBody,
            lockScreenSafeBody = spec.lockScreenSafeBody,
            deepLinkRoute = spec.deepLinkRoute,
            workspaceId = spec.workspaceId
        )
        val result = NotificationPayloadProcessor.process(
            payload = payload,
            preferences = prefs,
            currentMinutesOfDay = minutesOfDay,
            seenNotificationIds = seenNotificationIds
        )
        if (result is ProcessedNotificationResult.ReadyToDisplay) {
            FinoraNotificationManager.postIfPermitted(
                context = context,
                processed = result,
                vibrationEnabled = prefs.notificationVibrationEnabled,
                soundEnabled = prefs.notificationSoundEnabled
            )
        }
        return result
    }

    private fun buildAlarmPendingIntent(context: Context, specId: String): PendingIntent {
        val intent = Intent(context, FinoraReminderReceiver::class.java).apply {
            action = ACTION_FIRE_FINANCIAL_REMINDER
            putExtra(EXTRA_REMINDER_ID, specId)
        }
        return PendingIntent.getBroadcast(
            context,
            specId.hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    fun encodeSpecsJson(specs: List<ScheduledReminderSpec>): String {
        val arr = JSONArray()
        specs.forEach { s ->
            arr.put(
                JSONObject().apply {
                    put("id", s.id)
                    put("categoryId", s.categoryId)
                    put("title", s.title)
                    put("detailedBody", s.detailedBody)
                    put("lockScreenSafeBody", s.lockScreenSafeBody)
                    put("triggerEpochMs", s.triggerEpochMs)
                    put("deepLinkRoute", s.deepLinkRoute)
                    put("workspaceId", s.workspaceId)
                }
            )
        }
        return arr.toString()
    }

    fun decodeSpecsJson(raw: String): List<ScheduledReminderSpec> {
        if (raw.isBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val id = o.optString("id")
                    if (id.isBlank()) continue
                    add(
                        ScheduledReminderSpec(
                            id = id,
                            categoryId = o.optString("categoryId", NotificationCategory.BILL_DUE_REMINDERS.id),
                            title = o.optString("title"),
                            detailedBody = o.optString("detailedBody"),
                            lockScreenSafeBody = o.optString("lockScreenSafeBody"),
                            triggerEpochMs = o.optLong("triggerEpochMs"),
                            deepLinkRoute = o.optString("deepLinkRoute", FinoraRoutes.PERSONAL_CALENDAR),
                            workspaceId = o.optString("workspaceId")
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }
}

/**
 * Non-exported internal BroadcastReceiver invoked strictly by FINORA's own AlarmManager PendingIntents.
 * Rejects any action other than [FinoraReminderScheduler.ACTION_FIRE_FINANCIAL_REMINDER].
 */
class FinoraReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action != FinoraReminderScheduler.ACTION_FIRE_FINANCIAL_REMINDER) return

        val pendingResult = goAsync()
        val store = PreferencesStore(context.applicationContext)
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val reminderId = intent.getStringExtra(FinoraReminderScheduler.EXTRA_REMINDER_ID)?.trim().orEmpty()
                if (reminderId.isNotEmpty()) {
                    val specs = FinoraReminderScheduler.decodeSpecsJson(store.getScheduledAlarmsJson())
                    val spec = specs.firstOrNull { it.id == reminderId }
                    if (spec != null) {
                        val prefs = store.preferencesFlow.first()
                        val uid = prefs.onboardingCompletedUid.ifBlank { "local_device" }
                        val seen = store.getSeenNotificationIdsForUser(uid)
                        val smartState = store.getSmartActivityReminderState(uid)
                        val res = FinoraReminderScheduler.evaluateAndDispatchSpec(
                            context = context.applicationContext,
                            spec = spec,
                            prefs = prefs,
                            seenNotificationIds = seen,
                            smartState = smartState
                        )
                        if (res is ProcessedNotificationResult.ReadyToDisplay) {
                            store.recordSeenNotificationId(uid, spec.id)
                            if (SmartFinancialActivityReminderEngine.isSmartReminderSpec(spec)) {
                                val tz = TimeZone.getTimeZone(prefs.resolvedTimeZoneId())
                                store.saveSmartActivityReminderState(
                                    uid,
                                    SmartFinancialActivityReminderEngine.recordDelivered(smartState, spec.id, tz)
                                )
                            }
                        }
                    }
                }
            } finally {
                pendingResult?.finish()
            }
        }
    }
}

/**
 * Exported system BroadcastReceiver strictly accepting Android BOOT_COMPLETED, MY_PACKAGE_REPLACED,
 * TIMEZONE_CHANGED, and TIME_SET to restore locally persisted reminder schedules.
 * Ignores all custom/internal actions.
 */
class FinoraBootReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (
            action != Intent.ACTION_BOOT_COMPLETED &&
            action != Intent.ACTION_MY_PACKAGE_REPLACED &&
            action != Intent.ACTION_TIMEZONE_CHANGED &&
            action != Intent.ACTION_TIME_CHANGED
        ) return

        val pendingResult = goAsync()
        val store = PreferencesStore(context.applicationContext)
        CoroutineScope(Dispatchers.IO).launch {
            try {
                FinoraReminderScheduler.reschedulePersistedAlarms(context.applicationContext, store)
            } finally {
                pendingResult?.finish()
            }
        }
    }
}
