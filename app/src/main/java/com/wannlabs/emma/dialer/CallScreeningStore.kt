package com.wannlabs.emma.dialer

import android.content.ContentValues
import android.content.Context
import android.provider.BlockedNumberContract
import com.wannlabs.emma.core.CallScreeningMode
import com.wannlabs.emma.core.DefaultRoleHelper
import com.wannlabs.emma.core.ScreenedCallRecord
import com.wannlabs.emma.core.SecureStorage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Reactive store for Emma Call Screening settings, blocked/VIP lists, and screened call history.
 * Synchronizes blocked numbers with Android's system BlockedNumberContract when Emma is default dialer.
 */
class CallScreeningStore(
    private val context: Context,
    private val storage: SecureStorage
) {
    private val _mode = MutableStateFlow(storage.getCallScreeningMode())
    val mode: StateFlow<CallScreeningMode> = _mode.asStateFlow()

    private val _greeting = MutableStateFlow(storage.getCallScreeningGreeting())
    val greeting: StateFlow<String> = _greeting.asStateFlow()

    private val _blockedNumbers = MutableStateFlow(storage.getBlockedNumbers())
    val blockedNumbers: StateFlow<List<String>> = _blockedNumbers.asStateFlow()

    private val _vipNumbers = MutableStateFlow(storage.getVipNumbers())
    val vipNumbers: StateFlow<List<String>> = _vipNumbers.asStateFlow()

    private val _screenedCalls = MutableStateFlow(storage.getScreenedCalls())
    val screenedCalls: StateFlow<List<ScreenedCallRecord>> = _screenedCalls.asStateFlow()

    fun setMode(mode: CallScreeningMode) {
        storage.setCallScreeningMode(mode)
        _mode.value = mode
    }

    fun setGreeting(greeting: String) {
        storage.setCallScreeningGreeting(greeting)
        _greeting.value = storage.getCallScreeningGreeting()
    }

    fun isBlocked(number: String?): Boolean {
        if (number.isNullOrBlank()) return false
        if (_blockedNumbers.value.any { CallScreeningEngine.numbersMatch(it, number) }) return true
        if (DefaultRoleHelper.isDefaultDialer(context)) {
            val sysBlocked = runCatching {
                BlockedNumberContract.isBlocked(context, number)
            }.getOrDefault(false)
            if (sysBlocked) return true
        }
        return false
    }

    fun blockNumber(number: String) {
        val clean = number.trim()
        if (clean.isBlank()) return
        val next = (_blockedNumbers.value.filterNot { CallScreeningEngine.numbersMatch(it, clean) } + clean)
        storage.setBlockedNumbers(next)
        _blockedNumbers.value = next

        if (DefaultRoleHelper.isDefaultDialer(context)) {
            runCatching {
                val values = ContentValues().apply {
                    put(BlockedNumberContract.BlockedNumbers.COLUMN_ORIGINAL_NUMBER, clean)
                }
                context.contentResolver.insert(BlockedNumberContract.BlockedNumbers.CONTENT_URI, values)
            }
        }
    }

    fun unblockNumber(number: String) {
        val clean = number.trim()
        val next = _blockedNumbers.value.filterNot { CallScreeningEngine.numbersMatch(it, clean) }
        storage.setBlockedNumbers(next)
        _blockedNumbers.value = next

        if (DefaultRoleHelper.isDefaultDialer(context)) {
            runCatching {
                BlockedNumberContract.unblock(context, clean)
            }
        }
    }

    fun addVipNumber(number: String) {
        val clean = number.trim()
        if (clean.isBlank()) return
        val next = (_vipNumbers.value.filterNot { CallScreeningEngine.numbersMatch(it, clean) } + clean)
        storage.setVipNumbers(next)
        _vipNumbers.value = next
    }

    fun removeVipNumber(number: String) {
        val clean = number.trim()
        val next = _vipNumbers.value.filterNot { CallScreeningEngine.numbersMatch(it, clean) }
        storage.setVipNumbers(next)
        _vipNumbers.value = next
    }

    fun recordScreenedCall(record: ScreenedCallRecord) {
        val filtered = _screenedCalls.value.filterNot { it.id == record.id }
        val next = listOf(record) + filtered
        storage.setScreenedCalls(next)
        _screenedCalls.value = next.take(100)
    }

    fun latestScreenedForNumber(number: String): ScreenedCallRecord? =
        _screenedCalls.value.firstOrNull { CallScreeningEngine.numbersMatch(it.number, number) }

    fun deleteScreenedRecord(id: String) {
        val next = _screenedCalls.value.filterNot { it.id == id }
        storage.setScreenedCalls(next)
        _screenedCalls.value = next
    }
}
