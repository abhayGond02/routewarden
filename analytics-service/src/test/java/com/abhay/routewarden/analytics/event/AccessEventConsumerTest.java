package com.abhay.routewarden.analytics.event;

import com.abhay.routewarden.analytics.document.AccessEventDocument;
import com.abhay.routewarden.analytics.repository.AccessEventRepository;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import tools.jackson.databind.json.JsonMapper;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

class AccessEventConsumerTest {

    private final AccessEventRepository repository = mock(AccessEventRepository.class);
    private final AccessEventConsumer consumer = new AccessEventConsumer(repository, JsonMapper.builder().build());

    @Test
    void storesEventUsingEventIdAsDocumentId() {
        consumer.consume("{\"eventId\":\"e-1\",\"correlationId\":\"c-1\",\"organizationId\":3,\"routeId\":\"orders\"," +
                "\"method\":\"GET\",\"path\":\"/shop/orders/1\",\"statusCode\":200,\"outcome\":\"FORWARDED\"," +
                "\"rateLimited\":false,\"durationMs\":12,\"targetDurationMs\":10,\"clientIp\":\"127.0.0.1\"," +
                "\"timestamp\":\"2026-11-21T10:15:42.123Z\"}");

        ArgumentCaptor<AccessEventDocument> saved = ArgumentCaptor.forClass(AccessEventDocument.class);
        verify(repository).save(saved.capture());
        AccessEventDocument document = saved.getValue();
        assertThat(document.getId()).isEqualTo("e-1");
        assertThat(document.getOrganizationId()).isEqualTo(3L);
        assertThat(document.getStatusCode()).isEqualTo(200);
        assertThat(document.getMinuteBucket()).isEqualTo(Instant.parse("2026-11-21T10:15:00Z"));
    }

    @Test
    void skipsMessagesThatCannotBeUsed() {
        consumer.consume("not json");
        consumer.consume("{\"eventId\":\"e-2\"}");

        verify(repository, never()).save(any());
    }
}
