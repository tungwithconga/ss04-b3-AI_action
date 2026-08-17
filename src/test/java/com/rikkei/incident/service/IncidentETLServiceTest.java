package com.rikkei.incident.service;

import com.rikkei.incident.entity.IncidentReport;
import com.rikkei.incident.exception.IncidentValidationException;
import com.rikkei.incident.repository.IncidentRepository;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.chat.model.Generation;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class IncidentETLServiceTest {

    @Test
    void shouldStripMarkdownValidateAndPersist() {
        ChatModel chatModel = mock(ChatModel.class);
        IncidentRepository repository = mock(IncidentRepository.class);

        String markdownJson = """
                ```json
                {
                  "orderCode": "ORD-001",
                  "licensePlate": "29H-12345",
                  "incidentType": "VEHICLE_BREAKDOWN",
                  "urgency": "HIGH"
                }
                ```
                """;

        ChatResponse response = new ChatResponse(
                java.util.List.of(
                        new Generation(new AssistantMessage(markdownJson))
                )
        );

        when(chatModel.call(any(Prompt.class))).thenReturn(response);
        when(repository.save(any(IncidentReport.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        IncidentETLService service = new IncidentETLService(chatModel, repository);

        IncidentReport saved = service.processReport("Xe hỏng lốp, đơn ORD-001, biển 29H-12345");

        assertEquals("ORD-001", saved.getOrderCode());
        assertEquals("29H-12345", saved.getLicensePlate());
        assertEquals(IncidentReport.Urgency.HIGH, saved.getUrgency());
        verify(repository).save(any(IncidentReport.class));
    }

    @Test
    void shouldRejectMissingOrderCodeBeforeDatabase() {
        ChatModel chatModel = mock(ChatModel.class);
        IncidentRepository repository = mock(IncidentRepository.class);

        String invalidJson = """
                {
                  "orderCode": null,
                  "licensePlate": "29H-12345",
                  "incidentType": "DELIVERY_DELAY",
                  "urgency": "HIGH"
                }
                """;

        ChatResponse response = new ChatResponse(
                java.util.List.of(
                        new Generation(new AssistantMessage(invalidJson))
                )
        );

        when(chatModel.call(any(Prompt.class))).thenReturn(response);

        IncidentETLService service = new IncidentETLService(chatModel, repository);

        assertThrows(
                IncidentValidationException.class,
                () -> service.processReport("Đơn bị chậm, biển 29H-12345")
        );

        verify(repository, never()).save(any());
    }
}
