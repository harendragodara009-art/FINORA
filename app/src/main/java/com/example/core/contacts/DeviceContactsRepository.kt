package com.example.core.contacts

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.ContactsContract
import androidx.core.content.ContextCompat
import com.example.core.domain.FinoraDomainEngine
import com.example.core.firebase.WorkspaceContactDoc
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

enum class ContactAccessState {
    NOT_REQUESTED,
    GRANTED,
    DENIED,
    REVOKED
}

data class DeviceContactPhone(
    val rawNumber: String,
    val normalizedNumber: String,
    val label: String
)

data class DeviceContactRecord(
    val contactId: String,
    val displayName: String,
    val phones: List<DeviceContactPhone>
) {
    val primaryPhone: DeviceContactPhone? get() = phones.firstOrNull()
}

data class RawPhoneRow(
    val contactId: String,
    val displayName: String?,
    val rawNumber: String?,
    val phoneLabel: String
)

/**
 * Pure-Kotlin contact grouping, normalization, duplicate-party detection, and search logic.
 * - Handles contacts with multiple phone numbers & labels (Mobile, Work, Home, Custom).
 * - Handles duplicate display names safely by grouping on contactId.
 * - Drops rows with missing or invalid phone numbers.
 * - Strict privacy: operates strictly locally in memory for search and autofill.
 */
object DeviceContactParser {
    const val PERMISSION_RATIONALE: String =
        "Allow FINORA to access your contacts so you can quickly find people and automatically fill their saved names and phone numbers in Khata."

    fun buildRecords(rows: List<RawPhoneRow>): List<DeviceContactRecord> {
        if (rows.isEmpty()) return emptyList()
        val grouped = LinkedHashMap<String, MutableList<RawPhoneRow>>()
        rows.forEach { row ->
            val cleanId = row.contactId.trim()
            if (cleanId.isNotEmpty()) {
                grouped.getOrPut(cleanId) { mutableListOf() }.add(row)
            }
        }

        val results = ArrayList<DeviceContactRecord>(grouped.size)
        grouped.forEach { (contactId, groupRows) ->
            val displayName = groupRows
                .mapNotNull { it.displayName?.trim()?.takeIf(String::isNotEmpty) }
                .firstOrNull()
                ?: return@forEach

            val seenNormalized = HashSet<String>()
            val validPhones = ArrayList<DeviceContactPhone>()
            groupRows.forEach { row ->
                val raw = row.rawNumber?.trim().orEmpty()
                if (raw.isEmpty()) return@forEach
                val normalized = FinoraDomainEngine.normalizePhoneNumber(raw)
                if (FinoraDomainEngine.isValidPhoneNumber(normalized) && seenNormalized.add(normalized)) {
                    validPhones.add(
                        DeviceContactPhone(
                            rawNumber = raw,
                            normalizedNumber = normalized,
                            label = row.phoneLabel.trim().ifBlank { "Phone" }
                        )
                    )
                }
            }
            if (validPhones.isNotEmpty()) {
                results.add(
                    DeviceContactRecord(
                        contactId = contactId,
                        displayName = displayName,
                        phones = validPhones
                    )
                )
            }
        }
        return results.sortedBy { it.displayName.lowercase() }
    }

    fun searchContacts(
        contacts: List<DeviceContactRecord>,
        query: String,
        limit: Int = 50
    ): List<DeviceContactRecord> {
        val clean = query.trim()
        if (clean.isEmpty()) return contacts.take(limit)
        val digitsQuery = clean.filter { it.isDigit() }
        return contacts.asSequence()
            .filter { record ->
                record.displayName.contains(clean, ignoreCase = true) ||
                    record.phones.any { phone ->
                        phone.rawNumber.contains(clean, ignoreCase = true) ||
                            (digitsQuery.length >= 3 && phone.normalizedNumber.contains(digitsQuery))
                    }
            }
            .take(limit)
            .toList()
    }

    fun findDuplicateKhataParty(
        existingParties: List<WorkspaceContactDoc>,
        candidatePhone: String,
        ignoreContactId: String? = null
    ): WorkspaceContactDoc? {
        val normalizedCandidate = FinoraDomainEngine.normalizePhoneNumber(candidatePhone)
        if (!FinoraDomainEngine.isValidPhoneNumber(normalizedCandidate)) return null
        val candidateKey = FinoraDomainEngine.phoneDigitsMatchKey(normalizedCandidate)
        return existingParties.firstOrNull { party ->
            party.id != ignoreContactId &&
                FinoraDomainEngine.phoneDigitsMatchKey(party.phoneNumber) == candidateKey
        }
    }

    fun findMatchingDeviceContact(
        deviceContacts: List<DeviceContactRecord>,
        khataParty: WorkspaceContactDoc
    ): DeviceContactRecord? {
        val targetPhone = FinoraDomainEngine.normalizePhoneNumber(khataParty.phoneNumber)
        return deviceContacts.firstOrNull { dc ->
            dc.phones.any { it.normalizedNumber == targetPhone }
        }
    }
}

/**
 * Local-only Android Contacts loader & cache for FINORA's Khata integration.
 * - Requests READ_CONTACTS only after explicit user explanation.
 * - Never bulk-uploads contacts to Firebase; only user-selected Khata entries are saved.
 * - Runs all ContentResolver scans on Dispatchers.IO so large phonebooks never freeze the UI.
 * - Immediately clears cached entries if permission is revoked.
 */
class DeviceContactsRepository(private val context: Context) {
    private val appContext = context.applicationContext

    @Volatile
    private var cachedContacts: List<DeviceContactRecord>? = null

    @Volatile
    private var everGrantedInSession: Boolean = false

    fun hasReadContactsPermission(): Boolean {
        val granted = ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.READ_CONTACTS
        ) == PackageManager.PERMISSION_GRANTED
        if (granted) {
            everGrantedInSession = true
        } else if (everGrantedInSession) {
            clearCacheOnRevocation()
        }
        return granted
    }

    fun currentAccessState(wasDeniedExplicitly: Boolean = false): ContactAccessState {
        return when {
            hasReadContactsPermission() -> ContactAccessState.GRANTED
            everGrantedInSession -> ContactAccessState.REVOKED
            wasDeniedExplicitly -> ContactAccessState.DENIED
            else -> ContactAccessState.NOT_REQUESTED
        }
    }

    fun getCachedContactsOrEmpty(): List<DeviceContactRecord> {
        if (!hasReadContactsPermission()) {
            clearCacheOnRevocation()
            return emptyList()
        }
        return cachedContacts.orEmpty()
    }

    fun clearCacheOnRevocation() {
        cachedContacts = null
    }

    suspend fun loadContacts(forceRefresh: Boolean = false): Result<List<DeviceContactRecord>> =
        withContext(Dispatchers.IO) {
            if (!hasReadContactsPermission()) {
                clearCacheOnRevocation()
                return@withContext Result.failure(SecurityException("Contacts permission is not granted."))
            }
            val existingCache = cachedContacts
            if (!forceRefresh && existingCache != null) {
                return@withContext Result.success(existingCache)
            }

            try {
                val rows = ArrayList<RawPhoneRow>(128)
                val projection = arrayOf(
                    ContactsContract.CommonDataKinds.Phone.CONTACT_ID,
                    ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME_PRIMARY,
                    ContactsContract.CommonDataKinds.Phone.NUMBER,
                    ContactsContract.CommonDataKinds.Phone.TYPE,
                    ContactsContract.CommonDataKinds.Phone.LABEL
                )
                appContext.contentResolver.query(
                    ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                    projection,
                    null,
                    null,
                    "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME_PRIMARY} ASC"
                )?.use { cursor ->
                    val idxId = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.CONTACT_ID)
                    val idxName = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME_PRIMARY)
                    val idxNum = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
                    val idxType = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.TYPE)
                    val idxLabel = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.LABEL)

                    while (cursor.moveToNext()) {
                        val contactId = if (idxId >= 0) cursor.getString(idxId).orEmpty() else ""
                        val name = if (idxName >= 0) cursor.getString(idxName) else null
                        val num = if (idxNum >= 0) cursor.getString(idxNum) else null
                        val type = if (idxType >= 0) cursor.getInt(idxType) else ContactsContract.CommonDataKinds.Phone.TYPE_OTHER
                        val customLabel = if (idxLabel >= 0) cursor.getString(idxLabel) else null
                        val label = ContactsContract.CommonDataKinds.Phone.getTypeLabel(
                            appContext.resources,
                            type,
                            customLabel
                        )?.toString().orEmpty().ifBlank { "Phone" }

                        rows.add(
                            RawPhoneRow(
                                contactId = contactId,
                                displayName = name,
                                rawNumber = num,
                                phoneLabel = label
                            )
                        )
                    }
                }
                val parsed = DeviceContactParser.buildRecords(rows)
                cachedContacts = parsed
                Result.success(parsed)
            } catch (sec: SecurityException) {
                clearCacheOnRevocation()
                Result.failure(sec)
            } catch (e: Exception) {
                Result.failure(e)
            }
        }
}
