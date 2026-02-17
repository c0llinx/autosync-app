package com.autosync.core.queue

import com.autosync.core.model.SyncOperation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.PriorityQueue
import javax.inject.Inject
import javax.inject.Singleton

/**
 * In-memory sync operation queue with priority ordering.
 * Operations are persisted separately via QueuePersistence.
 */
@Singleton
class SyncQueue @Inject constructor() {

    private val mutex = Mutex()

    private val queue = PriorityQueue<SyncOperation>(
        compareBy({ it.priority }, { it.createdAt })
    )

    private val _queueState = MutableStateFlow(QueueState())
    val queueState: StateFlow<QueueState> = _queueState.asStateFlow()

    private val _currentOperation = MutableStateFlow<SyncOperation?>(null)
    val currentOperation: StateFlow<SyncOperation?> = _currentOperation.asStateFlow()

    /**
     * Adds operations to the queue.
     */
    suspend fun enqueue(operations: List<SyncOperation>) {
        mutex.withLock {
            operations.forEach { queue.offer(it) }
            updateState()
        }
    }

    /**
     * Adds a single operation to the queue.
     */
    suspend fun enqueue(operation: SyncOperation) {
        mutex.withLock {
            queue.offer(operation)
            updateState()
        }
    }

    /**
     * Gets and removes the next operation from the queue.
     */
    suspend fun dequeue(): SyncOperation? {
        return mutex.withLock {
            val operation = queue.poll()
            _currentOperation.value = operation
            updateState()
            operation
        }
    }

    /**
     * Peeks at the next operation without removing it.
     */
    suspend fun peek(): SyncOperation? {
        return mutex.withLock {
            queue.peek()
        }
    }

    /**
     * Marks the current operation as complete.
     */
    suspend fun completeCurrentOperation() {
        mutex.withLock {
            _currentOperation.value = null
            updateState()
        }
    }

    /**
     * Re-queues an operation (e.g., for retry).
     */
    suspend fun requeue(operation: SyncOperation) {
        mutex.withLock {
            queue.offer(operation)
            _currentOperation.value = null
            updateState()
        }
    }

    /**
     * Removes a specific operation from the queue.
     */
    suspend fun remove(operationId: String): Boolean {
        return mutex.withLock {
            val removed = queue.removeIf { it.id == operationId }
            updateState()
            removed
        }
    }

    /**
     * Clears all operations from the queue.
     */
    suspend fun clear() {
        mutex.withLock {
            queue.clear()
            _currentOperation.value = null
            updateState()
        }
    }

    /**
     * Gets all queued operations (for persistence).
     */
    suspend fun getAllOperations(): List<SyncOperation> {
        return mutex.withLock {
            queue.toList().sortedWith(compareBy({ it.priority }, { it.createdAt }))
        }
    }

    /**
     * Restores operations from persistence.
     */
    suspend fun restore(operations: List<SyncOperation>) {
        mutex.withLock {
            queue.clear()
            operations.forEach { queue.offer(it) }
            updateState()
        }
    }

    /**
     * Calculates total bytes to transfer for progress tracking.
     */
    suspend fun calculateTotalBytes(): Long {
        return mutex.withLock {
            queue.sumOf { operation ->
                when (operation) {
                    is SyncOperation.Create -> operation.item.size
                    is SyncOperation.Update -> operation.item.size
                    else -> 0L
                }
            }
        }
    }

    private fun updateState() {
        _queueState.value = QueueState(
            size = queue.size,
            isEmpty = queue.isEmpty(),
            hasCurrentOperation = _currentOperation.value != null
        )
    }
}

/**
 * Represents the current state of the queue.
 */
data class QueueState(
    val size: Int = 0,
    val isEmpty: Boolean = true,
    val hasCurrentOperation: Boolean = false,
) {
    val totalPending: Int get() = size + if (hasCurrentOperation) 1 else 0
}
