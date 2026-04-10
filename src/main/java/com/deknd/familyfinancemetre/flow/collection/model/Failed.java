package com.deknd.familyfinancemetre.flow.collection.model;

import com.fasterxml.jackson.databind.JsonNode;

/**
 * Неуспешный результат вызова {@code n8n}.
 *
 * @param httpStatus HTTP-статус ответа, если сервер успел его вернуть; иначе {@code null}
 * @param responsePayload исходный JSON payload ошибки, если тело ответа удалось распарсить как JSON
 * @param errorMessage понятное текстовое описание причины неуспешного вызова
 */
public record Failed(
    Integer httpStatus,
    JsonNode responsePayload,
    String errorMessage
) implements N8nStartCollectionResult {
}