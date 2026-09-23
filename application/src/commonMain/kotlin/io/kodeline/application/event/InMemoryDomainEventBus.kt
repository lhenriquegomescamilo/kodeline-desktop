package io.kodeline.application.event

import io.kodeline.domain.event.DomainEvent
import io.kodeline.domain.port.DomainEventBus
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

class InMemoryDomainEventBus(extraBufferCapacity: Int = 64) : DomainEventBus {
    private val flow = MutableSharedFlow<DomainEvent>(extraBufferCapacity = extraBufferCapacity, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    override val events: SharedFlow<DomainEvent> = flow.asSharedFlow()
    override suspend fun publish(event: DomainEvent) = flow.emit(event)
}
