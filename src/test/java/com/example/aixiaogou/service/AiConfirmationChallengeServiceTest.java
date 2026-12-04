package com.example.aixiaogou.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.math.BigDecimal;
import java.util.List;

import com.example.aixiaogou.common.DomainException;
import com.example.aixiaogou.dto.CartSnapshot;
import com.example.aixiaogou.dto.CartSnapshotItem;
import com.example.aixiaogou.dto.ConfirmationView;
import com.example.aixiaogou.entity.AiConfirmationChallengeEntity;
import com.example.aixiaogou.mapper.AiConfirmationChallengeMapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class AiConfirmationChallengeServiceTest {
    private final AiConfirmationChallengeMapper mapper = mock(AiConfirmationChallengeMapper.class);
    private final CartSnapshotService snapshotService = mock(CartSnapshotService.class);
    private final OrderService orderService = mock(OrderService.class);
    private final PaymentService paymentService = mock(PaymentService.class);
    private final AiChatRequestContextService.Context context =
            new AiChatRequestContextService.Context(7L, "chat-7", "request-1", "7:chat-7");
    private AiConfirmationChallengeService service;

    @BeforeEach
    void setUp() {
        service = new AiConfirmationChallengeService(mapper, snapshotService, orderService, paymentService,
                new ObjectMapper(), 300, 5);
        when(mapper.countActivePending(7L)).thenReturn(0);
        when(snapshotService.captureLocked(7L)).thenReturn(new CartSnapshot("cart-snapshot-v1", 7L,
                List.of(new CartSnapshotItem(1L, 2L, "商品", 2, new BigDecimal("10.00"),
                        new BigDecimal("20.00"), 5)), 2, new BigDecimal("20.00"), "fingerprint"));
    }

    @Test
    void checkoutChallengeStoresOnlyNonceHashAndReturnsSecretOutsideModelResult() {
        service.issueCheckout(context);
        ArgumentCaptor<AiConfirmationChallengeEntity> captor = ArgumentCaptor.forClass(AiConfirmationChallengeEntity.class);
        verify(mapper).insert(captor.capture());
        AiConfirmationChallengeEntity row = captor.getValue();
        when(mapper.selectByIssuedRequestId("request-1")).thenReturn(row);

        ConfirmationView view = service.takeIssuedView(7L, "chat-7", "request-1");

        assertNotNull(view);
        assertNotEquals(view.nonce(), row.getNonceHash());
        assertEquals(64, row.getNonceHash().length());
        assertEquals("fingerprint", row.getSnapshotFingerprint());
        assertNull(service.takeIssuedView(7L, "chat-7", "request-1"));
    }

    @Test
    void missingAuthenticationFailsClosed() {
        assertThrows(DomainException.class, () -> service.issueCheckout(null));
        verify(mapper, never()).insert(any(AiConfirmationChallengeEntity.class));
    }

    @Test
    void pendingLimitRejectsNewChallenge() {
        when(mapper.countActivePending(7L)).thenReturn(5);
        assertThrows(DomainException.class, () -> service.issueCheckout(context));
        verify(mapper, never()).insert(any(AiConfirmationChallengeEntity.class));
    }
}
