package com.brinza.notary.dto;

/**
 * One row of Utilitare &gt; Număr autentic.
 *
 * @param lockedBy user currently reserving this type's number, when that's someone else; {@code null} otherwise
 */
public record AuthenticNumberRowView(Long documentTypeId, String documentTypeName, int nextNumber, String lockedBy) {
}
