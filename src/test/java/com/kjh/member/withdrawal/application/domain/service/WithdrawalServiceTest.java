package com.kjh.member.withdrawal.application.domain.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.kjh.member.common.StoreTransactions;
import com.kjh.member.follow.application.domain.model.FollowException;
import com.kjh.member.follow.application.port.out.FollowStorePort;
import com.kjh.member.outbox.application.domain.model.OutboxEvent;
import com.kjh.member.outbox.application.port.out.OutboxStorePort;
import com.kjh.member.profile.application.port.out.ProfileStorePort;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.transaction.support.TransactionOperations;

class WithdrawalServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-10T00:00:00Z");
    private final ProfileStorePort profiles = mock(ProfileStorePort.class);
    private final FollowStorePort follows = mock(FollowStorePort.class);
    private final OutboxStorePort outbox = mock(OutboxStorePort.class);
    private final WithdrawalService service = new WithdrawalService(profiles, follows, outbox,
            new StoreTransactions(TransactionOperations.withoutTransaction()), Clock.fixed(NOW, ZoneOffset.UTC));
    private final UUID accountId = UUID.randomUUID();

    @Test
    void hidesProfileBeforeRemovingRelationships() {
        service.withdraw(accountId);
        var order = inOrder(profiles, follows);
        order.verify(profiles).withdraw(accountId, NOW);
        order.verify(follows).deleteAll(accountId);
    }

    @Test
    void firstWithdrawalRecordsWithdrawnEventWithEmptyPayload() {
        when(profiles.withdraw(accountId, NOW)).thenReturn(true);
        service.withdraw(accountId);
        ArgumentCaptor<OutboxEvent> event = ArgumentCaptor.forClass(OutboxEvent.class);
        verify(outbox).append(event.capture());
        assertEquals("member.profile.withdrawn", event.getValue().eventType());
        assertEquals(accountId, event.getValue().aggregateUuid());
        assertEquals(Map.of(), event.getValue().payload());
        assertEquals(NOW, event.getValue().occurredAt());
    }

    @Test
    void retriedWithdrawalRecordsNoEvent() {
        when(profiles.withdraw(accountId, NOW)).thenReturn(false);
        service.withdraw(accountId);
        verify(outbox, never()).append(any());
        verify(follows).deleteAll(accountId);
    }

    @Test
    void relationshipFailurePropagatesSoAuthRetries() {
        doThrow(new FollowException(FollowException.Reason.SERVICE_UNAVAILABLE)).when(follows).deleteAll(accountId);
        assertThrows(FollowException.class, () -> service.withdraw(accountId));
        verify(profiles).withdraw(accountId, NOW);
    }
}
