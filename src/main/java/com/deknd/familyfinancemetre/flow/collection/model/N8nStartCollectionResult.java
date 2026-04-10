package com.deknd.familyfinancemetre.flow.collection.model;

/**
 * Результат запуска intake workflow в {@code n8n}.
 */
public sealed interface N8nStartCollectionResult permits Accepted, Failed {
}
