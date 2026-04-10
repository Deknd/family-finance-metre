package com.deknd.familyfinancemetre.flow.collection.model;

import com.fasterxml.jackson.databind.JsonNode;

/**
 * Успешный ответ {@code n8n} с подтверждением запуска workflow.
 *
 * @param status статус, возвращенный {@code n8n}; для MVP ожидается значение {@code accepted}
 * @param requestId correlation id, возвращенный {@code n8n}
 * @param workflowRunId идентификатор workflow run на стороне {@code n8n}
 * @param responsePayload исходный JSON payload ответа {@code n8n}
 */
public record Accepted(
    String status,
    String requestId,
    String workflowRunId,
    JsonNode responsePayload
) implements N8nStartCollectionResult {
}