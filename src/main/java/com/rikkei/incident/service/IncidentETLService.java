package com.rikkei.incident.service;

import com.rikkei.incident.dto.IncidentExtraction;
import com.rikkei.incident.entity.IncidentReport;
import com.rikkei.incident.exception.IncidentValidationException;
import com.rikkei.incident.repository.IncidentRepository;
import com.rikkei.incident.util.AiResponseSanitizer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.converter.BeanOutputConverter;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

@Service
public class IncidentETLService {

    private static final Logger log = LoggerFactory.getLogger(IncidentETLService.class);

    private static final Pattern LICENSE_PLATE_PATTERN = Pattern.compile(
            "^(?:\\d{2}[A-Z]{1,2}-?\\d{4,5}|\\d{2}[A-Z]-?\\d{3}\\.\\d{2})$"
    );

    private static final Set<String> VALID_URGENCIES =
            Set.of("LOW", "MEDIUM", "HIGH", "CRITICAL");

    private final ChatModel chatModel;
    private final IncidentRepository repository;
    private final BeanOutputConverter<IncidentExtraction> converter;

    public IncidentETLService(ChatModel chatModel, IncidentRepository repository) {
        this.chatModel = chatModel;
        this.repository = repository;
        this.converter = new BeanOutputConverter<>(IncidentExtraction.class);
    }

    @Transactional
    public IncidentReport processReport(String rawMessage) {
        log.info("Received incident message for ETL. rawMessage={}", safeForLog(rawMessage));

        try {
            validateRawMessage(rawMessage);

            String promptText = """
                    Phân tích tin nhắn sự cố sau và trả về đúng JSON theo schema.
                    Không thêm markdown hoặc giải thích bên ngoài JSON.

                    Tin nhắn:
                    %s

                    %s
                    """.formatted(rawMessage, converter.getFormatInstructions());

            String aiResponse = chatModel.call(new Prompt(promptText))
                    .getResult()
                    .getOutput()
                    .getText();

            String cleanedResponse = AiResponseSanitizer.sanitize(aiResponse);
            IncidentExtraction dto = converter.convert(cleanedResponse);

            log.info(
                    "AI response parsed successfully. orderCode={}, licensePlate={}, urgency={}",
                    dto != null ? dto.orderCode() : null,
                    dto != null ? dto.licensePlate() : null,
                    dto != null ? dto.urgency() : null
            );

            IncidentExtraction validated = validateAndNormalize(dto);

            IncidentReport entity = new IncidentReport(
                    validated.orderCode(),
                    validated.licensePlate(),
                    validated.incidentType(),
                    IncidentReport.Urgency.valueOf(validated.urgency())
            );

            IncidentReport saved = repository.save(entity);

            log.info(
                    "Incident persisted successfully. id={}, orderCode={}",
                    saved.getId(),
                    saved.getOrderCode()
            );

            return saved;

        } catch (Exception ex) {
            log.error(
                    "Incident ETL failed. rawMessage={}, errorType={}, message={}",
                    safeForLog(rawMessage),
                    ex.getClass().getSimpleName(),
                    ex.getMessage(),
                    ex
            );
            throw ex;
        }
    }

    private IncidentExtraction validateAndNormalize(IncidentExtraction dto) {
        if (dto == null) {
            throw new IncidentValidationException("AI extraction result is null");
        }

        String orderCode = requireNonBlank(dto.orderCode(), "orderCode");
        String licensePlate = normalizeLicensePlate(
                requireNonBlank(dto.licensePlate(), "licensePlate")
        );
        String incidentType = requireNonBlank(dto.incidentType(), "incidentType");
        String urgency = requireNonBlank(dto.urgency(), "urgency")
                .toUpperCase(Locale.ROOT);

        if (!LICENSE_PLATE_PATTERN.matcher(licensePlate).matches()) {
            throw new IncidentValidationException(
                    "licensePlate has invalid format: " + licensePlate
            );
        }

        if (!VALID_URGENCIES.contains(urgency)) {
            throw new IncidentValidationException(
                    "urgency must be one of " + VALID_URGENCIES + ", actual=" + urgency
            );
        }

        return new IncidentExtraction(
                orderCode,
                licensePlate,
                incidentType.trim(),
                urgency
        );
    }

    private void validateRawMessage(String rawMessage) {
        if (rawMessage == null || rawMessage.isBlank()) {
            throw new IncidentValidationException("rawMessage must not be blank");
        }
    }

    private String requireNonBlank(String value, String field) {
        if (value == null || value.isBlank()) {
            throw new IncidentValidationException(field + " must not be blank");
        }
        return value.trim();
    }

    private String normalizeLicensePlate(String value) {
        return value
                .toUpperCase(Locale.ROOT)
                .replace(" ", "");
    }

    private String safeForLog(String rawMessage) {
        if (rawMessage == null) {
            return null;
        }
        String compact = rawMessage.replaceAll("\\s+", " ").trim();
        return compact.length() <= 200 ? compact : compact.substring(0, 200) + "...";
    }
}
