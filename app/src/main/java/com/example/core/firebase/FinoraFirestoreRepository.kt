package com.example.core.firebase

import android.content.Context
import com.example.R
import com.example.core.config.BrandConfig
import com.example.core.domain.FinoraDomainEngine
import com.example.core.localization.AppLanguage
import com.example.core.model.WorkspaceType
import com.example.core.preferences.ThemeMode
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.SetOptions
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.util.UUID

/**
 * Authenticated Firestore Repository for FINORA user profile, onboarding, notifications,
 * device sessions, workspaces, memberships, and contacts.
 * Always targets the provisioned named Firestore database (R.string.firestore_database_id).
 */
class FinoraFirestoreRepository(
    val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        db = FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        ),
        auth = Firebase.auth
    )

    internal fun requireUserId(): String {
        return auth.currentUser?.uid?.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("User must be signed in before accessing Firestore.")
    }

    // --- 1. User Profile (/users/{userId}) ---

    fun observeUserProfile(userId: String): Flow<UserProfileDoc?> = flow {
        require(userId.isNotBlank()) { "User ID must not be blank" }
        val path = "users/$userId"
        emitAll(
            db.collection("users").document(userId)
                .snapshots()
                .map { snapshot ->
                    if (!snapshot.exists()) null
                    else snapshot.toObject(UserProfileDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { error ->
                    handleFlowError(error, OperationType.GET, path, userId)
                    throw error
                }
        )
    }

    suspend fun ensureUserProfile(
        user: FirebaseUser,
        preferredLanguage: AppLanguage,
        themeMode: ThemeMode,
        preferredCurrency: String = BrandConfig.PRIMARY_REPORTING_CURRENCY
    ): Result<Unit> {
        val uid = user.uid
        val path = "users/$uid"
        return try {
            require(uid == requireUserId()) { "Authenticated user mismatch" }
            val docRef = db.collection("users").document(uid)
            val existing = docRef.get().await()
            val safeDisplayName = user.displayName
                ?.trim()
                ?.takeIf { it.isNotEmpty() }
                ?.take(100)
                ?: user.email?.substringBefore("@")?.take(100)
                ?: "FINORA Member"

            if (!existing.exists()) {
                val payload = mapOf(
                    "uid" to uid,
                    "displayName" to safeDisplayName,
                    "email" to user.email?.take(254),
                    "photoUrl" to user.photoUrl?.toString()?.take(1024),
                    "preferredLanguage" to preferredLanguage.code,
                    "preferredCurrency" to preferredCurrency.uppercase().take(3),
                    "themePreference" to themeMode.key,
                    "accountStatus" to "ACTIVE",
                    "onboardingCompleted" to false,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null }
                docRef.set(payload).await()
            } else {
                val updates = mapOf(
                    "email" to user.email?.take(254),
                    "photoUrl" to user.photoUrl?.toString()?.take(1024),
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null }
                docRef.update(updates).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun updateUserPreferences(
        userId: String,
        preferredLanguage: AppLanguage? = null,
        preferredCurrency: String? = null,
        themeMode: ThemeMode? = null,
        themeFamily: String? = null,
        reducedMotion: Boolean? = null,
        soundEffectsEnabled: Boolean? = null,
        soundVolume: Float? = null,
        hapticFeedbackEnabled: Boolean? = null,
        hideBalanceOnDashboard: Boolean? = null,
        hideKhataBalances: Boolean? = null,
        activeWorkspaceType: String? = null,
        preferencesUpdatedAtMs: Long? = null,
        displayName: String? = null,
        countryRegion: String? = null,
        ageRange: String? = null,
        preferredCategories: List<String>? = null,
        onboardingCompleted: Boolean? = null
    ): Result<Unit> {
        val path = "users/$userId"
        return try {
            require(userId == requireUserId()) { "Authenticated user mismatch" }
            val coreUpdates = mutableMapOf<String, Any>(
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (preferredLanguage != null && preferredLanguage.code in setOf("en", "hi", "hi-Latn")) {
                coreUpdates["preferredLanguage"] = preferredLanguage.code
            }
            val cleanCurrency = preferredCurrency?.trim()?.uppercase()
            if (!cleanCurrency.isNullOrEmpty() && cleanCurrency.length == 3) {
                coreUpdates["preferredCurrency"] = cleanCurrency
            }
            if (themeMode != null) coreUpdates["themePreference"] = themeMode.key
            val cleanName = displayName?.trim()?.take(100)
            if (!cleanName.isNullOrEmpty()) coreUpdates["displayName"] = cleanName
            val cleanCountry = countryRegion?.trim()?.take(80)
            if (!cleanCountry.isNullOrEmpty()) coreUpdates["countryRegion"] = cleanCountry
            val cleanAge = ageRange?.trim()?.take(40)
            if (!cleanAge.isNullOrEmpty()) coreUpdates["ageRange"] = cleanAge
            if (preferredCategories != null) {
                coreUpdates["preferredCategories"] = preferredCategories.take(20)
            }
            if (onboardingCompleted != null) coreUpdates["onboardingCompleted"] = onboardingCompleted

            val extendedUpdates = coreUpdates.toMutableMap()
            if (preferredLanguage != null && preferredLanguage.code !in setOf("en", "hi", "hi-Latn")) {
                extendedUpdates["preferredLanguage"] = preferredLanguage.code
            }
            val cleanThemeFamily = themeFamily?.trim()?.take(40)
            if (!cleanThemeFamily.isNullOrEmpty()) extendedUpdates["themeFamily"] = cleanThemeFamily
            if (reducedMotion != null) extendedUpdates["reducedMotion"] = reducedMotion
            if (soundEffectsEnabled != null) extendedUpdates["soundEffectsEnabled"] = soundEffectsEnabled
            if (soundVolume != null) extendedUpdates["soundVolume"] = soundVolume.coerceIn(0.1f, 1.0f).toDouble()
            if (hapticFeedbackEnabled != null) extendedUpdates["hapticFeedbackEnabled"] = hapticFeedbackEnabled
            if (hideBalanceOnDashboard != null) extendedUpdates["hideBalanceOnDashboard"] = hideBalanceOnDashboard
            if (hideKhataBalances != null) extendedUpdates["hideKhataBalances"] = hideKhataBalances
            if (!activeWorkspaceType.isNullOrBlank()) extendedUpdates["activeWorkspaceType"] = activeWorkspaceType
            if (preferencesUpdatedAtMs != null && preferencesUpdatedAtMs >= 0L) {
                extendedUpdates["preferencesUpdatedAtMs"] = preferencesUpdatedAtMs
            }

            try {
                db.collection("users").document(userId).update(extendedUpdates).await()
            } catch (err: FirebaseFirestoreException) {
                // Graceful fallback if deployed rules on a project haven't yet enabled the extended optional keys
                if (err.code == FirebaseFirestoreException.Code.PERMISSION_DENIED && extendedUpdates.size > coreUpdates.size && coreUpdates.size > 1) {
                    db.collection("users").document(userId).update(coreUpdates).await()
                } else {
                    throw err
                }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    // --- 2. Optional Financial Profile Onboarding (/users/{userId}/onboarding/financialProfile) ---

    fun observeFinancialProfile(userId: String): Flow<FinancialProfileOnboardingDoc?> = flow {
        require(userId.isNotBlank()) { "User ID must not be blank" }
        val path = "users/$userId/onboarding/financialProfile"
        emitAll(
            db.collection("users").document(userId)
                .collection("onboarding").document("financialProfile")
                .snapshots()
                .map { snap ->
                    if (!snap.exists()) null
                    else snap.toObject(FinancialProfileOnboardingDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { error ->
                    handleFlowError(error, OperationType.GET, path, userId)
                    throw error
                }
        )
    }

    suspend fun saveFinancialProfileOnboarding(
        userId: String,
        profile: FinancialProfileOnboardingDoc
    ): Result<Unit> {
        val path = "users/$userId/onboarding/financialProfile"
        return try {
            require(userId == requireUserId()) { "Authenticated user mismatch" }
            val payload = mapOf(
                "userId" to userId,
                "incomeSources" to profile.incomeSources.take(10),
                "incomeRange" to profile.incomeRange?.trim()?.take(60),
                "incomeFrequency" to profile.incomeFrequency?.trim()?.take(40),
                "spendingRange" to profile.spendingRange?.trim()?.take(60),
                "mainSpendingCategories" to profile.mainSpendingCategories.take(15),
                "fixedExpensesSummary" to profile.fixedExpensesSummary?.trim()?.take(200),
                "estimatedMonthlyBudgetTarget" to profile.estimatedMonthlyBudgetTarget?.trim()?.take(60),
                "selectedGoals" to profile.selectedGoals.take(10),
                "plannedAccountTypes" to profile.plannedAccountTypes.take(10),
                "reportingCurrency" to profile.reportingCurrency.trim().uppercase().take(3).ifBlank { "INR" },
                "monthlyReportDay" to profile.monthlyReportDay.coerceIn(1L, 28L),
                "budgetAlertsEnabled" to profile.budgetAlertsEnabled,
                "remindersEnabled" to profile.remindersEnabled,
                "skippedQuestionnaire" to profile.skippedQuestionnaire,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }

            db.collection("users").document(userId)
                .collection("onboarding").document("financialProfile")
                .set(payload, SetOptions.merge())
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    // --- 3. User Notification Center (/users/{userId}/notifications/{notificationId}) ---

    fun observeNotifications(userId: String): Flow<List<NotificationDoc>> = flow {
        require(userId.isNotBlank()) { "User ID must not be blank" }
        val path = "users/$userId/notifications"
        emitAll(
            db.collection("users").document(userId).collection("notifications")
                .limit(100L)
                .snapshots()
                .map { snap ->
                    snap.toObjects(NotificationDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt?.seconds ?: 0L }
                }
                .catch { error ->
                    handleFlowError(error, OperationType.LIST, path, userId)
                    throw error
                }
        )
    }

    suspend fun createNotification(
        userId: String,
        categoryId: String,
        title: String,
        message: String
    ): Result<String> {
        if (categoryId == "notif_security" || categoryId == "notif_sync_status") {
            return Result.failure(SecurityException("Privileged security and sync notifications are server-generated only."))
        }
        val cleanTitle = title.trim().take(120)
        val cleanMessage = message.trim().take(400)
        if (cleanTitle.isEmpty() || cleanMessage.isEmpty()) {
            return Result.failure(IllegalArgumentException("Notification title and message are required."))
        }
        val notifId = "ntf_${UUID.randomUUID().toString().replace("-", "").take(14)}"
        val path = "users/$userId/notifications/$notifId"
        return try {
            require(userId == requireUserId()) { "Authenticated user mismatch" }
            val payload = mapOf(
                "userId" to userId,
                "categoryId" to categoryId,
                "title" to cleanTitle,
                "message" to cleanMessage,
                "readState" to false,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            db.collection("users").document(userId)
                .collection("notifications").document(notifId)
                .set(payload).await()
            Result.success(notifId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    fun observeNotificationSettings(userId: String): Flow<NotificationSettingsDoc?> = flow {
        require(userId.isNotBlank()) { "User ID must not be blank" }
        val path = "users/$userId/notificationSettings/default"
        emitAll(
            db.collection("users").document(userId)
                .collection("notificationSettings").document("default")
                .snapshots()
                .map { snap ->
                    if (!snap.exists()) null
                    else snap.toObject(NotificationSettingsDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { error ->
                    handleFlowError(error, OperationType.GET, path, userId)
                    throw error
                }
        )
    }

    suspend fun syncNotificationSettings(
        userId: String,
        categoryEnabled: Map<String, Boolean>,
        quietHoursEnabled: Boolean,
        quietHoursStart: String = "22:00",
        quietHoursEnd: String = "07:00",
        timeZone: String = java.util.TimeZone.getDefault().id,
        hideSensitiveAmountsOnLockScreen: Boolean = true,
        promotionalOptIn: Boolean = false
    ): Result<Unit> {
        val path = "users/$userId/notificationSettings/default"
        return try {
            require(userId == requireUserId()) { "Authenticated user mismatch" }
            val safeTz = timeZone.trim().take(64).ifBlank { "Asia/Kolkata" }
            val hhMmRegex = Regex("^([01][0-9]|2[0-3]):[0-5][0-9]$")
            val safeStart = if (hhMmRegex.matches(quietHoursStart)) quietHoursStart else "22:00"
            val safeEnd = if (hhMmRegex.matches(quietHoursEnd)) quietHoursEnd else "07:00"

            val payload = mapOf(
                "userId" to userId,
                "categoryEnabled" to categoryEnabled,
                "quietHoursEnabled" to quietHoursEnabled,
                "quietHoursStart" to safeStart,
                "quietHoursEnd" to safeEnd,
                "timeZone" to safeTz,
                "hideSensitiveAmountsOnLockScreen" to hideSensitiveAmountsOnLockScreen,
                "promotionalOptIn" to promotionalOptIn,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            db.collection("users").document(userId)
                .collection("notificationSettings").document("default")
                .set(payload)
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun markNotificationRead(userId: String, notificationId: String, read: Boolean): Result<Unit> {
        val path = "users/$userId/notifications/$notificationId"
        return try {
            require(userId == requireUserId()) { "Authenticated user mismatch" }
            db.collection("users").document(userId)
                .collection("notifications").document(notificationId)
                .update(
                    mapOf(
                        "readState" to read,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteNotification(userId: String, notificationId: String): Result<Unit> {
        val path = "users/$userId/notifications/$notificationId"
        return try {
            require(userId == requireUserId()) { "Authenticated user mismatch" }
            db.collection("users").document(userId)
                .collection("notifications").document(notificationId)
                .delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    // --- 4. Device Registry (/users/{userId}/devices/{deviceId}) - Read-Only Client ---

    fun observeDeviceSessions(userId: String): Flow<List<DeviceSessionDoc>> = flow {
        require(userId.isNotBlank()) { "User ID must not be blank" }
        val path = "users/$userId/devices"
        emitAll(
            db.collection("users").document(userId).collection("devices")
                .limit(25L)
                .snapshots()
                .map { snap ->
                    snap.toObjects(DeviceSessionDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { error ->
                    handleFlowError(error, OperationType.LIST, path, userId)
                    throw error
                }
        )
    }

    // --- 5. Workspaces (/workspaces) & Memberships (/memberships) ---

    fun observeWorkspaces(userId: String): Flow<List<WorkspaceDoc>> = flow {
        require(userId.isNotBlank()) { "User ID must not be blank" }
        val path = "workspaces"
        emitAll(
            db.collection("workspaces")
                .whereArrayContains("memberUids", userId)
                .limit(50L)
                .snapshots()
                .map { snap ->
                    snap.toObjects(WorkspaceDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedBy { it.createdAt?.seconds ?: 0L }
                }
                .catch { error ->
                    handleFlowError(error, OperationType.LIST, path, userId)
                    throw error
                }
        )
    }

    fun observeMemberships(userId: String): Flow<List<WorkspaceMembershipDoc>> = flow {
        require(userId.isNotBlank()) { "User ID must not be blank" }
        val path = "memberships"
        emitAll(
            db.collection("memberships")
                .whereEqualTo("userId", userId)
                .limit(100L)
                .snapshots()
                .map { snap ->
                    snap.toObjects(WorkspaceMembershipDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { error ->
                    handleFlowError(error, OperationType.LIST, path, userId)
                    throw error
                }
        )
    }

    fun observeWorkspaceMembers(workspaceId: String, currentUid: String): Flow<List<WorkspaceMembershipDoc>> = flow {
        require(workspaceId.isNotBlank() && currentUid.isNotBlank()) { "Workspace ID and User ID required" }
        val path = "memberships"
        emitAll(
            db.collection("memberships")
                .whereEqualTo("workspaceId", workspaceId)
                .limit(50L)
                .snapshots()
                .map { snap ->
                    snap.toObjects(WorkspaceMembershipDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedWith(
                            compareBy<WorkspaceMembershipDoc> {
                                when (it.resolvedRole()) {
                                    WorkspaceRole.OWNER -> 0
                                    WorkspaceRole.ADMIN -> 1
                                    WorkspaceRole.MEMBER -> 2
                                    WorkspaceRole.VIEWER -> 3
                                }
                            }.thenBy { it.memberDisplayName ?: it.userId }
                        )
                }
                .catch { error ->
                    val fe = error as? FirebaseFirestoreException
                    if (fe?.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
                        emit(emptyList())
                    } else {
                        handleFlowError(error, OperationType.LIST, path, currentUid)
                        throw error
                    }
                }
        )
    }

    fun observeWorkspaceInvitations(workspaceId: String, currentUid: String): Flow<List<WorkspaceInvitationDoc>> = flow {
        require(workspaceId.isNotBlank() && currentUid.isNotBlank()) { "Workspace ID and User ID required" }
        val path = "workspaceInvitations"
        emitAll(
            db.collection("workspaceInvitations")
                .whereEqualTo("workspaceId", workspaceId)
                .limit(50L)
                .snapshots()
                .map { snap ->
                    snap.toObjects(WorkspaceInvitationDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt?.seconds ?: 0L }
                }
                .catch { error ->
                    val fe = error as? FirebaseFirestoreException
                    if (fe?.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
                        emit(emptyList())
                    } else {
                        handleFlowError(error, OperationType.LIST, path, currentUid)
                        throw error
                    }
                }
        )
    }

    suspend fun ensureDefaultWorkspace(userId: String, currency: String = BrandConfig.PRIMARY_REPORTING_CURRENCY): Result<String> {
        val path = "workspaces"
        return try {
            require(userId == requireUserId()) { "Authenticated user mismatch" }
            val existing = db.collection("workspaces")
                .whereArrayContains("memberUids", userId)
                .limit(1L)
                .get()
                .await()
            if (!existing.isEmpty) {
                return Result.success(existing.documents.first().id)
            }
            createWorkspace(
                userId = userId,
                name = "Personal Finance",
                type = WorkspaceType.PERSONAL,
                currency = currency
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, path)
            Result.failure(e)
        }
    }

    suspend fun createWorkspace(
        userId: String,
        name: String,
        type: WorkspaceType,
        currency: String = BrandConfig.PRIMARY_REPORTING_CURRENCY,
        businessType: String? = null,
        countryCode: String? = null,
        timeZoneId: String? = null,
        dateFormatPattern: String? = null,
        businessAddress: String? = null,
        taxRegistrationNumber: String? = null,
        taxSystemLabel: String? = null,
        defaultTaxPercent: Double? = null,
        ownerDisplayName: String? = null,
        ownerEmailMasked: String? = null
    ): Result<String> {
        val cleanName = name.trim()
        val cleanCurrency = currency.trim().uppercase()
        if (cleanName.isEmpty() || cleanName.length > 80) {
            return Result.failure(IllegalArgumentException("Workspace name must be between 1 and 80 characters."))
        }
        if (cleanCurrency.length != 3) {
            return Result.failure(IllegalArgumentException("Currency must be a 3-letter ISO code."))
        }

        val workspaceId = "ws_${type.name.lowercase()}_${UUID.randomUUID().toString().replace("-", "").take(12)}"
        val membershipId = "${workspaceId}_${userId}"
        val docPath = "workspaces/$workspaceId"
        return try {
            require(userId == requireUserId()) { "Authenticated user mismatch" }
            val workspaceRef = db.collection("workspaces").document(workspaceId)
            val membershipRef = db.collection("memberships").document(membershipId)

            val coreWorkspacePayload = mapOf(
                "name" to cleanName,
                "type" to type.name,
                "ownerId" to userId,
                "memberUids" to listOf(userId),
                "currency" to cleanCurrency,
                "revision" to 1L,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            val extendedWorkspacePayload = (coreWorkspacePayload + mapOf(
                "businessType" to businessType?.trim()?.takeIf { it.isNotEmpty() }?.take(60),
                "countryCode" to countryCode?.trim()?.uppercase()?.takeIf { it.length == 2 },
                "timeZoneId" to timeZoneId?.trim()?.takeIf { it.isNotEmpty() }?.take(64),
                "dateFormatPattern" to dateFormatPattern?.trim()?.takeIf { it.isNotEmpty() }?.take(24),
                "businessAddress" to businessAddress?.trim()?.takeIf { it.isNotEmpty() }?.take(240),
                "taxRegistrationNumber" to taxRegistrationNumber?.trim()?.uppercase()?.takeIf { it.isNotEmpty() }?.take(40),
                "taxSystemLabel" to taxSystemLabel?.trim()?.takeIf { it.isNotEmpty() }?.take(30),
                "defaultTaxPercent" to defaultTaxPercent?.coerceIn(0.0, 100.0)
            )).filterValues { it != null }

            val coreMembershipPayload = mapOf(
                "workspaceId" to workspaceId,
                "userId" to userId,
                "role" to WorkspaceRole.OWNER.wireValue,
                "status" to MembershipStatus.ACTIVE.wireValue,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            val extendedMembershipPayload = (coreMembershipPayload + mapOf(
                "memberDisplayName" to ownerDisplayName?.trim()?.takeIf { it.isNotEmpty() }?.take(100),
                "memberEmailMasked" to ownerEmailMasked?.trim()?.takeIf { it.isNotEmpty() }?.take(254),
                "joinedEpochMs" to System.currentTimeMillis()
            )).filterValues { it != null }

            try {
                db.batch()
                    .set(workspaceRef, extendedWorkspacePayload)
                    .set(membershipRef, extendedMembershipPayload)
                    .commit()
                    .await()
            } catch (fe: FirebaseFirestoreException) {
                if (fe.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
                    db.batch()
                        .set(workspaceRef, coreWorkspacePayload)
                        .set(membershipRef, coreMembershipPayload)
                        .commit()
                        .await()
                } else {
                    throw fe
                }
            }

            Result.success(workspaceId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun renameWorkspace(
        workspace: WorkspaceDoc,
        newName: String
    ): Result<Unit> = updateWorkspaceProfile(workspace = workspace, name = newName)

    suspend fun updateWorkspaceProfile(
        workspace: WorkspaceDoc,
        name: String = workspace.name,
        currency: String = workspace.currency,
        businessType: String? = workspace.businessType,
        countryCode: String? = workspace.countryCode,
        timeZoneId: String? = workspace.timeZoneId,
        dateFormatPattern: String? = workspace.dateFormatPattern,
        businessAddress: String? = workspace.businessAddress,
        taxRegistrationNumber: String? = workspace.taxRegistrationNumber,
        taxSystemLabel: String? = workspace.taxSystemLabel,
        defaultTaxPercent: Double? = workspace.defaultTaxPercent
    ): Result<Unit> {
        val cleanName = name.trim()
        val cleanCurrency = currency.trim().uppercase()
        if (cleanName.isEmpty() || cleanName.length > 80) {
            return Result.failure(IllegalArgumentException("Workspace name must be between 1 and 80 characters."))
        }
        if (cleanCurrency.length != 3) {
            return Result.failure(IllegalArgumentException("Currency must be a 3-letter ISO code."))
        }
        val docPath = "workspaces/${workspace.id}"
        return try {
            requireUserId()
            require(workspace.id.isNotBlank()) { "Workspace ID must not be blank" }
            val coreUpdates = mapOf(
                "name" to cleanName,
                "currency" to cleanCurrency,
                "revision" to (workspace.revision + 1L),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            val extendedUpdates = coreUpdates + mapOf(
                "businessType" to businessType?.trim()?.takeIf { it.isNotEmpty() }?.take(60),
                "countryCode" to countryCode?.trim()?.uppercase()?.takeIf { it.length == 2 },
                "timeZoneId" to timeZoneId?.trim()?.takeIf { it.isNotEmpty() }?.take(64),
                "dateFormatPattern" to dateFormatPattern?.trim()?.takeIf { it.isNotEmpty() }?.take(24),
                "businessAddress" to businessAddress?.trim()?.takeIf { it.isNotEmpty() }?.take(240),
                "taxRegistrationNumber" to taxRegistrationNumber?.trim()?.uppercase()?.takeIf { it.isNotEmpty() }?.take(40),
                "taxSystemLabel" to taxSystemLabel?.trim()?.takeIf { it.isNotEmpty() }?.take(30),
                "defaultTaxPercent" to defaultTaxPercent?.coerceIn(0.0, 100.0)
            )
            try {
                db.collection("workspaces").document(workspace.id).update(extendedUpdates).await()
            } catch (fe: FirebaseFirestoreException) {
                if (fe.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
                    db.collection("workspaces").document(workspace.id).update(coreUpdates).await()
                } else {
                    throw fe
                }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateWorkspaceMemberRole(
        workspaceId: String,
        targetUserId: String,
        newRole: WorkspaceRole
    ): Result<Unit> {
        if (newRole == WorkspaceRole.OWNER) {
            return Result.failure(IllegalArgumentException("Owner role cannot be assigned via role change."))
        }
        val membershipId = "${workspaceId}_${targetUserId}"
        val path = "memberships/$membershipId"
        return try {
            requireUserId()
            db.collection("memberships").document(membershipId)
                .update(
                    mapOf(
                        "role" to newRole.wireValue,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun removeWorkspaceMember(
        workspace: WorkspaceDoc,
        targetMembership: WorkspaceMembershipDoc,
        actorRole: WorkspaceRole
    ): Result<Unit> {
        val membershipId = targetMembership.id.ifBlank { "${workspace.id}_${targetMembership.userId}" }
        val path = "memberships/$membershipId"
        return try {
            val actorUid = requireUserId()
            if (!com.example.core.domain.WorkspaceAccessGuard.canRemoveMember(
                    actorRole = actorRole,
                    targetRole = targetMembership.resolvedRole(),
                    isSelf = targetMembership.userId == actorUid
                )
            ) {
                return Result.failure(SecurityException("Insufficient permissions to remove this member."))
            }
            val membershipRef = db.collection("memberships").document(membershipId)
            if (actorRole == WorkspaceRole.OWNER) {
                val nextMembers = workspace.memberUids.filter { it != targetMembership.userId }
                val wsRef = db.collection("workspaces").document(workspace.id)
                val batch = db.batch()
                batch.update(
                    membershipRef,
                    mapOf(
                        "status" to MembershipStatus.REVOKED.wireValue,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                if (nextMembers.isNotEmpty() && nextMembers.size < workspace.memberUids.size) {
                    batch.update(
                        wsRef,
                        mapOf(
                            "memberUids" to nextMembers,
                            "revision" to (workspace.revision + 1L),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                }
                batch.commit().await()
            } else {
                membershipRef.update(
                    mapOf(
                        "status" to MembershipStatus.REVOKED.wireValue,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    // --- 6. Workspace Contacts (/workspaces/{workspaceId}/contacts/{contactId}) ---

    fun observeWorkspaceContacts(workspaceId: String, userId: String): Flow<List<WorkspaceContactDoc>> = flow {
        require(workspaceId.isNotBlank() && userId.isNotBlank()) { "Workspace ID and User ID are required" }
        val path = "workspaces/$workspaceId/contacts"
        emitAll(
            db.collection("workspaces")
                .document(workspaceId)
                .collection("contacts")
                .whereArrayContains("memberUids", userId)
                .limit(250L)
                .snapshots()
                .map { snap ->
                    snap.toObjects(WorkspaceContactDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt?.seconds ?: 0L }
                }
                .catch { error ->
                    handleFlowError(error, OperationType.LIST, path, userId)
                    throw error
                }
        )
    }

    suspend fun addWorkspaceContact(
        workspace: WorkspaceDoc,
        fullName: String,
        phoneNumber: String,
        notes: String?,
        relationship: ContactRelationship,
        importSource: ContactImportSource,
        idempotencyKey: String
    ): Result<String> {
        val cleanName = fullName.trim()
        val normalizedPhone = FinoraDomainEngine.normalizePhoneNumber(phoneNumber)
        val cleanNotes = notes?.trim()?.takeIf { it.isNotEmpty() }?.take(300)

        if (cleanName.isEmpty() || cleanName.length > 100) {
            return Result.failure(IllegalArgumentException("Contact name must be 1–100 characters."))
        }
        if (!FinoraDomainEngine.isValidPhoneNumber(normalizedPhone)) {
            return Result.failure(IllegalArgumentException("Please enter a valid phone number (7–15 digits)."))
        }
        if (idempotencyKey.length !in 8..128) {
            return Result.failure(IllegalArgumentException("Invalid idempotency key."))
        }

        val contactId = FinoraLedgerRepository.stableDocId("ct", idempotencyKey)
        val docPath = "workspaces/${workspace.id}/contacts/$contactId"
        return try {
            val uid = requireUserId()
            require(workspace.id.isNotBlank()) { "Workspace ID must not be blank" }
            val memberUids = workspace.memberUids.ifEmpty { listOf(uid) }

            val payload = mapOf(
                "workspaceId" to workspace.id,
                "createdByUid" to uid,
                "memberUids" to memberUids,
                "fullName" to cleanName,
                "phoneNumber" to normalizedPhone,
                "notes" to cleanNotes,
                "relationshipType" to relationship.wireValue,
                "importSource" to importSource.wireValue,
                "idempotencyKey" to idempotencyKey,
                "revision" to 1L,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }

            db.collection("workspaces")
                .document(workspace.id)
                .collection("contacts")
                .document(contactId)
                .set(payload)
                .await()

            Result.success(contactId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateWorkspaceContact(
        contact: WorkspaceContactDoc,
        fullName: String,
        phoneNumber: String,
        notes: String?,
        relationship: ContactRelationship,
        idempotencyKey: String
    ): Result<Unit> {
        val cleanName = fullName.trim()
        val normalizedPhone = FinoraDomainEngine.normalizePhoneNumber(phoneNumber)
        val cleanNotes = notes?.trim()?.takeIf { it.isNotEmpty() }?.take(300)
        if (cleanName.isEmpty() || cleanName.length > 100) {
            return Result.failure(IllegalArgumentException("Contact name must be 1–100 characters."))
        }
        if (!FinoraDomainEngine.isValidPhoneNumber(normalizedPhone)) {
            return Result.failure(IllegalArgumentException("Please enter a valid phone number (7–15 digits)."))
        }
        val docPath = "workspaces/${contact.workspaceId}/contacts/${contact.id}"
        return try {
            requireUserId()
            val updates = mutableMapOf<String, Any>(
                "fullName" to cleanName,
                "phoneNumber" to normalizedPhone,
                "relationshipType" to relationship.wireValue,
                "idempotencyKey" to idempotencyKey,
                "revision" to (contact.revision + 1L),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (cleanNotes != null) updates["notes"] = cleanNotes
            db.collection("workspaces")
                .document(contact.workspaceId)
                .collection("contacts")
                .document(contact.id)
                .update(updates)
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteWorkspaceContact(workspaceId: String, contactId: String): Result<Unit> {
        val docPath = "workspaces/$workspaceId/contacts/$contactId"
        return try {
            requireUserId()
            require(workspaceId.isNotBlank() && contactId.isNotBlank()) { "Workspace ID and Contact ID required" }
            db.collection("workspaces")
                .document(workspaceId)
                .collection("contacts")
                .document(contactId)
                .delete()
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    internal fun handleFlowError(
        error: Throwable,
        operationType: OperationType,
        path: String,
        expectedUid: String
    ) {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) {
            return
        }
        val exceptionToLog = firestoreError ?: (error as? Exception)
        if (exceptionToLog != null && auth.currentUser?.uid == expectedUid) {
            handleFirestoreError(exceptionToLog, operationType, path)
        }
    }
}
