package com.autosync.core.retry

import com.autosync.core.model.SyncErrorType
import com.autosync.core.model.SyncOperation
import kotlinx.coroutines.delay
import javax.inject.Inject
import kotlin.math.min
import kotlin.math.pow

/**
 * Manages retry logic with exponential backoff for failed sync operations.
 */
class RetryManager @Inject constructor() {

    companion object {
        const val DEFAULT_MAX_RETRIES = 3
        const val BASE_DELAY_MS = 1000L
        const val MAX_DELAY_MS = 60_000L // 1 minute max
        const val BACKOFF_MULTIPLIER = 2.0
    }

    /**
     * Determines if an operation should be retried based on error type and retry count.
     */
    fun shouldRetry(
        operation: SyncOperation,
        errorType: SyncErrorType,
        maxRetries: Int = DEFAULT_MAX_RETRIES,
    ): Boolean {
        if (operation.retryCount >= maxRetries) {
            return false
        }

        return when (errorType) {
            // Retryable errors
            SyncErrorType.NETWORK_ERROR -> true
            SyncErrorType.TIMEOUT -> true

            // May be retryable after some delay (e.g., rate limiting)
            SyncErrorType.QUOTA_EXCEEDED -> operation.retryCount < 1 // Only retry once

            // Not retryable
            SyncErrorType.AUTH_ERROR -> false
            SyncErrorType.PERMISSION_ERROR -> false
            SyncErrorType.FILE_NOT_FOUND -> false
            SyncErrorType.STORAGE_FULL -> false
            SyncErrorType.CONFLICT -> false
            SyncErrorType.UNKNOWN -> operation.retryCount < 1 // One retry for unknown
        }
    }

    /**
     * Calculates the delay before the next retry attempt.
     */
    fun calculateRetryDelay(retryCount: Int): Long {
        val exponentialDelay = BASE_DELAY_MS * BACKOFF_MULTIPLIER.pow(retryCount.toDouble())
        val jitter = (Math.random() * 0.3 * exponentialDelay).toLong() // Add 0-30% jitter
        return min((exponentialDelay + jitter).toLong(), MAX_DELAY_MS)
    }

    /**
     * Executes an operation with automatic retry logic.
     * @param operation The sync operation to execute
     * @param maxRetries Maximum number of retry attempts
     * @param execute The actual execution function
     * @return Result of the operation
     */
    suspend fun <T> executeWithRetry(
        operation: SyncOperation,
        maxRetries: Int = DEFAULT_MAX_RETRIES,
        execute: suspend (SyncOperation) -> Result<T>,
    ): RetryResult<T> {
        var currentOperation = operation
        var lastError: Throwable? = null
        var lastErrorType = SyncErrorType.UNKNOWN

        while (true) {
            val result = execute(currentOperation)

            if (result.isSuccess) {
                return RetryResult.Success(
                    value = result.getOrThrow(),
                    attemptCount = currentOperation.retryCount + 1
                )
            }

            val error = result.exceptionOrNull()
            lastError = error
            lastErrorType = classifyError(error)

            if (!shouldRetry(currentOperation, lastErrorType, maxRetries)) {
                return RetryResult.Failure(
                    error = error ?: Exception("Unknown error"),
                    errorType = lastErrorType,
                    attemptCount = currentOperation.retryCount + 1,
                    operation = currentOperation
                )
            }

            val delayMs = calculateRetryDelay(currentOperation.retryCount)
            delay(delayMs)

            currentOperation = currentOperation.withRetry()
        }
    }

    /**
     * Classifies an exception into a SyncErrorType.
     */
    fun classifyError(error: Throwable?): SyncErrorType {
        if (error == null) return SyncErrorType.UNKNOWN

        val message = error.message?.lowercase() ?: ""

        return when {
            error is java.net.UnknownHostException -> SyncErrorType.NETWORK_ERROR
            error is java.net.SocketTimeoutException -> SyncErrorType.TIMEOUT
            error is java.net.ConnectException -> SyncErrorType.NETWORK_ERROR
            error is java.io.InterruptedIOException -> SyncErrorType.TIMEOUT
            message.contains("401") || message.contains("unauthorized") -> SyncErrorType.AUTH_ERROR
            message.contains("403") || message.contains("forbidden") -> SyncErrorType.PERMISSION_ERROR
            message.contains("404") || message.contains("not found") -> SyncErrorType.FILE_NOT_FOUND
            message.contains("429") || message.contains("rate limit") -> SyncErrorType.QUOTA_EXCEEDED
            message.contains("quota") || message.contains("storage") -> SyncErrorType.STORAGE_FULL
            message.contains("timeout") -> SyncErrorType.TIMEOUT
            message.contains("network") || message.contains("connection") -> SyncErrorType.NETWORK_ERROR
            else -> SyncErrorType.UNKNOWN
        }
    }
}

/**
 * Result of an operation execution with retry.
 */
sealed class RetryResult<T> {
    data class Success<T>(
        val value: T,
        val attemptCount: Int,
    ) : RetryResult<T>()

    data class Failure<T>(
        val error: Throwable,
        val errorType: SyncErrorType,
        val attemptCount: Int,
        val operation: SyncOperation,
    ) : RetryResult<T>()

    val isSuccess: Boolean get() = this is Success
    val isFailure: Boolean get() = this is Failure
}
