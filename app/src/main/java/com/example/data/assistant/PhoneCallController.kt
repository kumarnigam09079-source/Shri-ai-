package com.example.data.assistant

import android.Manifest
import android.annotation.SuppressLint
import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.CallLog
import android.provider.ContactsContract
import android.provider.Settings
import android.telecom.PhoneAccountHandle
import android.telecom.TelecomManager
import android.telephony.PhoneNumberUtils
import android.telephony.ServiceState
import android.telephony.SubscriptionManager
import android.telephony.TelephonyManager
import android.util.Log
import androidx.core.content.ContextCompat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val TAG = "PhoneCallController"

data class RecentCallEntry(
    val name: String,
    val number: String,
    val typeLabel: String,
    val timestampMillis: Long
) {
    fun formattedTime(): String =
        SimpleDateFormat("dd MMM · hh:mm a", Locale.getDefault()).format(Date(timestampMillis))
}

data class ContactMatch(
    val displayName: String,
    val phoneNumber: String,
    val phoneTypeLabel: String = ""
) {
    val labelWithType: String
        get() = if (phoneTypeLabel.isNotBlank()) "$displayName ($phoneTypeLabel)" else displayName
}

data class SimAccountOption(
    val slotNumber: Int,
    val displayLabel: String,
    val carrierName: String,
    val phoneAccountHandle: PhoneAccountHandle?,
    val subscriptionId: Int
)

data class SimNetworkStatus(
    val hasTelephonyHardware: Boolean = true,
    val isAirplaneModeOn: Boolean = false,
    val hasSimCard: Boolean = false,
    val hasCellularService: Boolean = false,
    val simAccounts: List<SimAccountOption> = emptyList(),
    val statusMessage: String = "Checking SIM status...",
    val canPlaceSimCall: Boolean = false
)

sealed interface CallLookupResult {
    data class Found(
        val match: ContactMatch,
        val allMatches: List<ContactMatch> = listOf(match)
    ) : CallLookupResult
    data class NotFound(val query: String) : CallLookupResult
    data object MissingPermission : CallLookupResult
    data class BlockedEmergency(val number: String) : CallLookupResult
}

data class CallActionOutcome(
    val succeeded: Boolean,
    val usedDirectCall: Boolean,
    val openedDialerFallback: Boolean = false,
    val needsCallPhonePermission: Boolean = false,
    val message: String
)

class PhoneCallController(context: Context) {
    private val appContext = context.applicationContext

    private val emergencyNumbers = setOf(
        "911", "112", "100", "101", "102", "108", "999", "000", "181", "1090", "1091", "1098"
    )

    fun hasReadContactsPermission(): Boolean =
        ContextCompat.checkSelfPermission(appContext, Manifest.permission.READ_CONTACTS) ==
            PackageManager.PERMISSION_GRANTED

    fun hasReadCallLogPermission(): Boolean =
        ContextCompat.checkSelfPermission(appContext, Manifest.permission.READ_CALL_LOG) ==
            PackageManager.PERMISSION_GRANTED

    fun hasCallPhonePermission(): Boolean =
        ContextCompat.checkSelfPermission(appContext, Manifest.permission.CALL_PHONE) ==
            PackageManager.PERMISSION_GRANTED

    fun hasAnswerCallsPermission(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.O ||
            ContextCompat.checkSelfPermission(appContext, Manifest.permission.ANSWER_PHONE_CALLS) ==
            PackageManager.PERMISSION_GRANTED

    fun hasPhoneStatePermission(): Boolean =
        ContextCompat.checkSelfPermission(appContext, Manifest.permission.READ_PHONE_STATE) ==
            PackageManager.PERMISSION_GRANTED

    fun openAppPermissionSettings(): Boolean {
        return try {
            val intent = Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.fromParts("package", appContext.packageName, null)
            ).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            appContext.startActivity(intent)
            true
        } catch (e: Exception) {
            Log.e(TAG, "Could not open app settings", e)
            false
        }
    }

    fun isDefaultDialer(): Boolean {
        return try {
            val tm = appContext.getSystemService(Context.TELECOM_SERVICE) as TelecomManager
            tm.defaultDialerPackage == appContext.packageName
        } catch (_: Exception) {
            false
        }
    }

    fun hasTelephonyHardware(): Boolean =
        appContext.packageManager.hasSystemFeature(PackageManager.FEATURE_TELEPHONY)

    fun isAirplaneModeOn(): Boolean {
        return try {
            Settings.Global.getInt(appContext.contentResolver, Settings.Global.AIRPLANE_MODE_ON, 0) != 0
        } catch (_: Exception) {
            false
        }
    }

    @SuppressLint("MissingPermission")
    fun getSimNetworkStatus(): SimNetworkStatus {
        val hasHardware = hasTelephonyHardware()
        val airplane = isAirplaneModeOn()
        if (!hasHardware) {
            return SimNetworkStatus(
                hasTelephonyHardware = false,
                isAirplaneModeOn = airplane,
                statusMessage = "No cellular calling hardware on this device.",
                canPlaceSimCall = false
            )
        }
        if (airplane) {
            return SimNetworkStatus(
                hasTelephonyHardware = true,
                isAirplaneModeOn = true,
                simAccounts = getSimAccountOptions(),
                statusMessage = "Airplane mode is ON. Turn it off to make SIM calls.",
                canPlaceSimCall = false
            )
        }

        val telephony = appContext.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
        val simAccounts = getSimAccountOptions()
        val simReadyFromTelephony = try {
            telephony?.simState == TelephonyManager.SIM_STATE_READY
        } catch (_: Exception) {
            false
        }
        val hasSim = simReadyFromTelephony || simAccounts.isNotEmpty()

        if (!hasSim) {
            val stateHint = try {
                when (telephony?.simState) {
                    TelephonyManager.SIM_STATE_PIN_REQUIRED,
                    TelephonyManager.SIM_STATE_PUK_REQUIRED -> "SIM card is locked. Unlock your SIM first."
                    TelephonyManager.SIM_STATE_NETWORK_LOCKED -> "SIM card is network-locked."
                    else -> "No SIM card detected. Insert a SIM to make cellular calls."
                }
            } catch (_: Exception) {
                "No SIM card detected."
            }
            return SimNetworkStatus(
                hasTelephonyHardware = true,
                isAirplaneModeOn = false,
                hasSimCard = false,
                hasCellularService = false,
                simAccounts = emptyList(),
                statusMessage = stateHint,
                canPlaceSimCall = false
            )
        }

        val serviceState = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && hasPhoneStatePermission()) {
            try {
                telephony?.serviceState?.state
            } catch (_: Exception) {
                null
            }
        } else {
            null
        }
        val hasService = when (serviceState) {
            ServiceState.STATE_OUT_OF_SERVICE,
            ServiceState.STATE_POWER_OFF -> false
            else -> true
        }

        val message = when {
            !hasService -> "No cellular network signal. Move to an area with coverage."
            simAccounts.size >= 2 -> "Ready · ${simAccounts.joinToString(", ") { it.displayLabel }}"
            simAccounts.size == 1 -> "Ready · ${simAccounts.first().displayLabel}"
            else -> "Ready · SIM cellular network available"
        }

        return SimNetworkStatus(
            hasTelephonyHardware = true,
            isAirplaneModeOn = false,
            hasSimCard = true,
            hasCellularService = hasService,
            simAccounts = simAccounts,
            statusMessage = message,
            canPlaceSimCall = hasService
        )
    }

    @SuppressLint("MissingPermission")
    fun getSimAccountOptions(): List<SimAccountOption> {
        if (!hasPhoneStatePermission()) return emptyList()
        val results = mutableListOf<SimAccountOption>()
        val activeSubs = try {
            val subMgr = appContext.getSystemService(Context.TELEPHONY_SUBSCRIPTION_SERVICE) as? SubscriptionManager
            subMgr?.activeSubscriptionInfoList.orEmpty()
                .sortedBy { it.simSlotIndex }
        } catch (e: Exception) {
            Log.w(TAG, "Unable to query activeSubscriptionInfoList", e)
            emptyList()
        }

        val phoneAccounts = try {
            val tm = appContext.getSystemService(Context.TELECOM_SERVICE) as? TelecomManager
            tm?.callCapablePhoneAccounts.orEmpty()
        } catch (e: Exception) {
            Log.w(TAG, "Unable to query callCapablePhoneAccounts", e)
            emptyList()
        }

        if (activeSubs.isNotEmpty()) {
            activeSubs.forEachIndexed { idx, info ->
                val slotNum = (info.simSlotIndex + 1).coerceAtLeast(idx + 1)
                val carrier = info.carrierName?.toString()?.trim().orEmpty()
                    .ifBlank { info.displayName?.toString()?.trim().orEmpty() }
                    .ifBlank { "Carrier" }
                val matchedHandle = phoneAccounts.firstOrNull { handle ->
                    handle.id == info.subscriptionId.toString() ||
                        handle.id.contains(info.iccId.orEmpty().takeLast(6).ifBlank { "__none__" })
                } ?: phoneAccounts.getOrNull(idx)

                results.add(
                    SimAccountOption(
                        slotNumber = slotNum,
                        displayLabel = "SIM $slotNum ($carrier)",
                        carrierName = carrier,
                        phoneAccountHandle = matchedHandle,
                        subscriptionId = info.subscriptionId
                    )
                )
            }
        } else if (phoneAccounts.isNotEmpty()) {
            val tm = appContext.getSystemService(Context.TELECOM_SERVICE) as? TelecomManager
            phoneAccounts.forEachIndexed { idx, handle ->
                val label = try {
                    tm?.getPhoneAccount(handle)?.label?.toString()?.trim()
                } catch (_: Exception) {
                    null
                }.orEmpty().ifBlank { "SIM ${idx + 1}" }
                results.add(
                    SimAccountOption(
                        slotNumber = idx + 1,
                        displayLabel = if (label.startsWith("SIM", ignoreCase = true)) label else "SIM ${idx + 1} ($label)",
                        carrierName = label,
                        phoneAccountHandle = handle,
                        subscriptionId = -1
                    )
                )
            }
        }
        return results
    }

    fun createDefaultDialerRoleIntent(): Intent? {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val roleManager = appContext.getSystemService(Context.ROLE_SERVICE) as RoleManager
                if (roleManager.isRoleAvailable(RoleManager.ROLE_DIALER) &&
                    !roleManager.isRoleHeld(RoleManager.ROLE_DIALER)
                ) {
                    roleManager.createRequestRoleIntent(RoleManager.ROLE_DIALER)
                } else {
                    null
                }
            } else {
                Intent(TelecomManager.ACTION_CHANGE_DEFAULT_DIALER).apply {
                    putExtra(TelecomManager.EXTRA_CHANGE_DEFAULT_DIALER_PACKAGE_NAME, appContext.packageName)
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Default dialer role intent unavailable", e)
            null
        }
    }

    fun isEmergencyNumber(rawNumber: String): Boolean {
        val digits = rawNumber.filter { it.isDigit() }
        if (digits.isEmpty()) return false
        if (digits in emergencyNumbers) return true
        return try {
            @Suppress("DEPRECATION")
            PhoneNumberUtils.isEmergencyNumber(rawNumber)
        } catch (_: Exception) {
            false
        }
    }

    fun findContactByName(nameQuery: String): CallLookupResult = findContactsByName(nameQuery)

    fun findContactsByName(nameQuery: String, maxResults: Int = 6): CallLookupResult {
        val query = nameQuery.trim()
        if (query.isEmpty()) return CallLookupResult.NotFound(nameQuery)
        if (query.any { it.isDigit() } && query.count { it.isDigit() } >= 3) {
            val num = query.filter { it.isDigit() || it == '+' }
            if (isEmergencyNumber(num)) return CallLookupResult.BlockedEmergency(num)
            val direct = ContactMatch(displayName = num, phoneNumber = num)
            return CallLookupResult.Found(direct, listOf(direct))
        }
        if (!hasReadContactsPermission()) {
            return CallLookupResult.MissingPermission
        }
        return try {
            val uri = ContactsContract.CommonDataKinds.Phone.CONTENT_URI
            val projection = arrayOf(
                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                ContactsContract.CommonDataKinds.Phone.NUMBER,
                ContactsContract.CommonDataKinds.Phone.TYPE,
                ContactsContract.CommonDataKinds.Phone.LABEL
            )
            val selection = "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} LIKE ?"
            val args = arrayOf("%$query%")
            val matches = mutableListOf<ContactMatch>()
            val seenNumbers = mutableSetOf<String>()
            appContext.contentResolver.query(uri, projection, selection, args, null)?.use { cursor ->
                val nameIdx = cursor.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
                val numIdx = cursor.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Phone.NUMBER)
                val typeIdx = cursor.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Phone.TYPE)
                val labelIdx = cursor.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Phone.LABEL)
                while (cursor.moveToNext()) {
                    val name = cursor.getString(nameIdx)?.trim().orEmpty()
                    val number = cursor.getString(numIdx)?.trim().orEmpty()
                    val normalized = number.filter { it.isDigit() || it == '+' }.takeLast(10)
                    if (name.isNotBlank() && number.isNotBlank() && seenNumbers.add("$name|$normalized")) {
                        val typeInt = cursor.getInt(typeIdx)
                        val customLabel = cursor.getString(labelIdx)
                        val typeLabel = ContactsContract.CommonDataKinds.Phone
                            .getTypeLabel(appContext.resources, typeInt, customLabel)
                            ?.toString()
                            .orEmpty()
                        matches.add(ContactMatch(name, number, typeLabel))
                    }
                }
            }
            if (matches.isEmpty()) return CallLookupResult.NotFound(query)

            val sorted = matches.sortedWith(
                compareBy<ContactMatch>(
                    {
                        when {
                            it.displayName.equals(query, ignoreCase = true) -> 0
                            it.displayName.startsWith(query, ignoreCase = true) -> 1
                            else -> 2
                        }
                    },
                    { it.displayName.lowercase(Locale.ROOT) }
                )
            ).take(maxResults)

            val best = sorted.first()
            if (isEmergencyNumber(best.phoneNumber)) {
                CallLookupResult.BlockedEmergency(best.phoneNumber)
            } else {
                CallLookupResult.Found(best, sorted.filterNot { isEmergencyNumber(it.phoneNumber) })
            }
        } catch (e: Exception) {
            Log.e(TAG, "Contact lookup failed for $query", e)
            CallLookupResult.NotFound(query)
        }
    }

    fun getRecentCalls(limit: Int = 10): List<RecentCallEntry> {
        if (!hasReadCallLogPermission()) return emptyList()
        return try {
            val entries = mutableListOf<RecentCallEntry>()
            val projection = arrayOf(
                CallLog.Calls.CACHED_NAME,
                CallLog.Calls.NUMBER,
                CallLog.Calls.TYPE,
                CallLog.Calls.DATE
            )
            val sortOrder = "${CallLog.Calls.DATE} DESC"
            appContext.contentResolver.query(
                CallLog.Calls.CONTENT_URI,
                projection,
                null,
                null,
                sortOrder
            )?.use { cursor ->
                val nameIdx = cursor.getColumnIndexOrThrow(CallLog.Calls.CACHED_NAME)
                val numIdx = cursor.getColumnIndexOrThrow(CallLog.Calls.NUMBER)
                val typeIdx = cursor.getColumnIndexOrThrow(CallLog.Calls.TYPE)
                val dateIdx = cursor.getColumnIndexOrThrow(CallLog.Calls.DATE)
                while (cursor.moveToNext() && entries.size < limit) {
                    val number = cursor.getString(numIdx)?.trim().orEmpty()
                    val name = cursor.getString(nameIdx)?.trim().orEmpty().ifBlank { number }
                    val typeLabel = when (cursor.getInt(typeIdx)) {
                        CallLog.Calls.INCOMING_TYPE -> "Incoming"
                        CallLog.Calls.OUTGOING_TYPE -> "Outgoing"
                        CallLog.Calls.MISSED_TYPE -> "Missed"
                        CallLog.Calls.REJECTED_TYPE -> "Rejected"
                        else -> "Call"
                    }
                    val dateMs = cursor.getLong(dateIdx)
                    if (number.isNotBlank()) {
                        entries.add(RecentCallEntry(name, number, typeLabel, dateMs))
                    }
                }
            }
            entries
        } catch (e: Exception) {
            Log.e(TAG, "Failed to read call log", e)
            emptyList()
        }
    }

    fun getLastCallMatch(): CallLookupResult {
        if (!hasReadCallLogPermission()) return CallLookupResult.MissingPermission
        val recent = getRecentCalls(limit = 20)
        // Prefer the last outgoing (called) number, falling back to the latest call entry
        val target = recent.firstOrNull { it.typeLabel == "Outgoing" && it.number.isNotBlank() }
            ?: recent.firstOrNull { it.number.isNotBlank() }
            ?: return CallLookupResult.NotFound("last called number")
        if (isEmergencyNumber(target.number)) {
            return CallLookupResult.BlockedEmergency(target.number)
        }
        val match = ContactMatch(target.name, target.number, target.typeLabel)
        return CallLookupResult.Found(match, listOf(match))
    }

    fun openDialerWithNumber(
        rawNumber: String,
        phoneAccountHandle: PhoneAccountHandle? = null
    ): CallActionOutcome {
        if (isEmergencyNumber(rawNumber)) {
            return CallActionOutcome(
                succeeded = false,
                usedDirectCall = false,
                message = "Emergency numbers cannot be automated. Please dial $rawNumber directly using your phone dialer."
            )
        }
        val sanitized = rawNumber.filter { it.isDigit() || it == '+' || it == '*' || it == '#' }
        if (sanitized.isBlank()) {
            return CallActionOutcome(false, usedDirectCall = false, message = "Invalid phone number.")
        }
        return try {
            val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:$sanitized")).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                if (phoneAccountHandle != null) {
                    putExtra(TelecomManager.EXTRA_PHONE_ACCOUNT_HANDLE, phoneAccountHandle)
                }
            }
            appContext.startActivity(intent)
            CallActionOutcome(
                succeeded = true,
                usedDirectCall = false,
                openedDialerFallback = true,
                message = "Opened phone dialer for $sanitized."
            )
        } catch (e: Exception) {
            Log.e(TAG, "Failed to open dialer", e)
            CallActionOutcome(false, usedDirectCall = false, message = "No dialer app available on this device.")
        }
    }

    @SuppressLint("MissingPermission")
    fun placeCall(
        rawNumber: String,
        simOption: SimAccountOption? = null,
        useDirectCall: Boolean = true
    ): CallActionOutcome {
        if (isEmergencyNumber(rawNumber)) {
            return CallActionOutcome(
                succeeded = false,
                usedDirectCall = false,
                message = "Emergency numbers cannot be automated. Please dial $rawNumber manually."
            )
        }
        val sanitized = rawNumber.filter { it.isDigit() || it == '+' || it == '*' || it == '#' }
        if (sanitized.isBlank()) {
            return CallActionOutcome(false, usedDirectCall = false, message = "Invalid phone number.")
        }

        if (!useDirectCall) {
            return openDialerWithNumber(sanitized, simOption?.phoneAccountHandle)
        }

        val simStatus = getSimNetworkStatus()
        if (!simStatus.hasTelephonyHardware) {
            return CallActionOutcome(false, usedDirectCall = false, message = simStatus.statusMessage)
        }
        if (simStatus.isAirplaneModeOn) {
            return CallActionOutcome(false, usedDirectCall = false, message = simStatus.statusMessage)
        }
        if (!simStatus.hasSimCard) {
            return CallActionOutcome(false, usedDirectCall = false, message = simStatus.statusMessage)
        }
        if (!simStatus.hasCellularService) {
            return CallActionOutcome(false, usedDirectCall = false, message = simStatus.statusMessage)
        }

        if (!hasCallPhonePermission()) {
            val dialFallback = openDialerWithNumber(sanitized, simOption?.phoneAccountHandle)
            return CallActionOutcome(
                succeeded = dialFallback.succeeded,
                usedDirectCall = false,
                openedDialerFallback = dialFallback.succeeded,
                needsCallPhonePermission = true,
                message = "Grant 'Call Phone' permission for direct SIM calling. Opened dialer for $sanitized instead."
            )
        }

        val telUri = Uri.parse("tel:$sanitized")
        val handle = simOption?.phoneAccountHandle
        val simText = simOption?.displayLabel?.let { " via $it" }.orEmpty()

        // Prefer TelecomManager.placeCall when a specific SIM PhoneAccountHandle is chosen
        if (handle != null) {
            try {
                val tm = appContext.getSystemService(Context.TELECOM_SERVICE) as TelecomManager
                val extras = Bundle().apply {
                    putParcelable(TelecomManager.EXTRA_PHONE_ACCOUNT_HANDLE, handle)
                }
                tm.placeCall(telUri, extras)
                return CallActionOutcome(
                    succeeded = true,
                    usedDirectCall = true,
                    message = "Calling $sanitized$simText..."
                )
            } catch (e: SecurityException) {
                Log.w(TAG, "TelecomManager.placeCall denied, trying ACTION_CALL", e)
            } catch (e: Exception) {
                Log.w(TAG, "TelecomManager.placeCall failed, trying ACTION_CALL", e)
            }
        }

        return try {
            val callIntent = Intent(Intent.ACTION_CALL, telUri).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                if (handle != null) {
                    putExtra(TelecomManager.EXTRA_PHONE_ACCOUNT_HANDLE, handle)
                }
                if (simOption != null && simOption.subscriptionId >= 0) {
                    putExtra("com.android.phone.extra.slot", (simOption.slotNumber - 1).coerceAtLeast(0))
                    putExtra("simSlot", (simOption.slotNumber - 1).coerceAtLeast(0))
                }
            }
            appContext.startActivity(callIntent)
            CallActionOutcome(
                succeeded = true,
                usedDirectCall = true,
                message = "Calling $sanitized$simText..."
            )
        } catch (e: SecurityException) {
            Log.e(TAG, "ACTION_CALL security exception", e)
            val fallback = openDialerWithNumber(sanitized, handle)
            fallback.copy(
                needsCallPhonePermission = true,
                message = "Direct call permission was denied. Opened dialer for $sanitized instead."
            )
        } catch (e: Exception) {
            Log.e(TAG, "ACTION_CALL failed", e)
            openDialerWithNumber(sanitized, handle).copy(
                message = "Could not start direct SIM call. Opened dialer for $sanitized."
            )
        }
    }

    @SuppressLint("MissingPermission")
    fun answerIncomingCall(): Pair<Boolean, String> {
        if (!hasTelephonyHardware()) {
            return false to "No cellular calling hardware on this device."
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            return false to "Answering calls by voice requires Android 8.0 or newer."
        }
        if (!hasAnswerCallsPermission()) {
            return false to "Grant 'Answer Phone Calls' permission in Permission Setup first."
        }
        return try {
            val tm = appContext.getSystemService(Context.TELECOM_SERVICE) as TelecomManager
            @Suppress("DEPRECATION")
            tm.acceptRingingCall()
            true to "Answering incoming call."
        } catch (e: SecurityException) {
            Log.e(TAG, "acceptRingingCall security exception", e)
            false to "Permission required. Enable 'Answer Phone Calls' or set SHRI AI as Default Dialer."
        } catch (e: Exception) {
            Log.e(TAG, "acceptRingingCall failed", e)
            false to "No active incoming call to answer right now."
        }
    }

    @SuppressLint("MissingPermission")
    fun rejectIncomingCall(): Pair<Boolean, String> {
        if (!hasTelephonyHardware()) {
            return false to "No cellular calling hardware on this device."
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
            return false to "Rejecting calls requires Android 9.0 or newer."
        }
        if (!hasAnswerCallsPermission()) {
            return false to "Grant 'Answer Phone Calls' permission or set SHRI AI as Default Dialer."
        }
        return try {
            val tm = appContext.getSystemService(Context.TELECOM_SERVICE) as TelecomManager
            @Suppress("DEPRECATION")
            val ended = tm.endCall()
            if (ended) true to "Incoming call rejected."
            else false to "No incoming call to reject right now."
        } catch (e: SecurityException) {
            Log.e(TAG, "rejectIncomingCall security exception", e)
            false to "Permission denied. Grant 'Answer Phone Calls' or set SHRI AI as Default Dialer."
        } catch (e: Exception) {
            Log.e(TAG, "rejectIncomingCall failed", e)
            false to "Could not reject call right now."
        }
    }

    @SuppressLint("MissingPermission")
    fun endOrRejectCall(): Pair<Boolean, String> {
        if (!hasTelephonyHardware()) {
            return false to "No cellular calling hardware on this device."
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
            return false to "Ending calls requires Android 9.0 or newer."
        }
        if (!hasAnswerCallsPermission()) {
            return false to "Grant 'Answer Phone Calls' permission in Permission Setup first."
        }
        return try {
            val tm = appContext.getSystemService(Context.TELECOM_SERVICE) as TelecomManager
            @Suppress("DEPRECATION")
            val ended = tm.endCall()
            if (ended) true to "Call ended." else false to "No active or ringing call to end right now."
        } catch (e: SecurityException) {
            Log.e(TAG, "endCall security exception", e)
            false to "Permission denied. Grant 'Answer Phone Calls' or set SHRI AI as Default Dialer."
        } catch (e: Exception) {
            Log.e(TAG, "endCall failed", e)
            false to "Could not end call. Ensure call permission or Default Dialer role is granted."
        }
    }

    fun isSpeakerphoneOn(): Boolean {
        return try {
            val audio = appContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                audio.communicationDevice?.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
            } else {
                @Suppress("DEPRECATION")
                audio.isSpeakerphoneOn
            }
        } catch (_: Exception) {
            false
        }
    }

    fun isCallMicrophoneMuted(): Boolean {
        return try {
            val audio = appContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            audio.isMicrophoneMute
        } catch (_: Exception) {
            false
        }
    }

    fun setSpeakerphone(enabled: Boolean): Pair<Boolean, String> {
        return try {
            val audio = appContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                if (enabled) {
                    val speaker = audio.availableCommunicationDevices
                        .firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
                    if (speaker != null) {
                        audio.setCommunicationDevice(speaker)
                    } else {
                        @Suppress("DEPRECATION")
                        audio.isSpeakerphoneOn = true
                    }
                } else {
                    audio.clearCommunicationDevice()
                    @Suppress("DEPRECATION")
                    audio.isSpeakerphoneOn = false
                }
            } else {
                @Suppress("DEPRECATION")
                audio.isSpeakerphoneOn = enabled
            }
            true to if (enabled) "Speakerphone turned ON." else "Speakerphone turned OFF."
        } catch (e: Exception) {
            Log.e(TAG, "Speakerphone toggle failed", e)
            false to "Could not change speakerphone state right now."
        }
    }

    fun setCallMicrophoneMuted(muted: Boolean): Pair<Boolean, String> {
        return try {
            val audio = appContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            audio.isMicrophoneMute = muted
            true to if (muted) "Call microphone muted." else "Call microphone unmuted."
        } catch (e: Exception) {
            Log.e(TAG, "Call mic mute failed", e)
            false to "Could not toggle microphone mute."
        }
    }
}
