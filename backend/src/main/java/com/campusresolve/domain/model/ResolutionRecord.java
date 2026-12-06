package com.campusresolve.domain.model;

import com.campusresolve.exception.ResolutionProofMissingException;
import com.campusresolve.security.AesGcmAttributeConverter;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Embeddable;

import java.time.Instant;

/**
 * Encapsulated Resolution value object enforcing object guarantees (CO1):
 * A verified ResolutionRecord cannot be constructed without both diagnostic notes
 * and at least one completion photo/video proof attachment.
 */
@Embeddable
public class ResolutionRecord {

    private static final ObjectMapper VALIDATION_MAPPER = new ObjectMapper();

    @Convert(converter = AesGcmAttributeConverter.class)
    @Column(name = "resolution_notes", length = 4000)
    private String resolutionNotes;

    @Convert(converter = AesGcmAttributeConverter.class)
    @Column(name = "resolution_proof_json", length = 8000)
    private String resolutionProofJson;

    @Column(name = "resolved_at")
    private Instant resolvedAt;

    protected ResolutionRecord() {
        // Required by JPA
    }

    private ResolutionRecord(String resolutionNotes, String resolutionProofJson, Instant resolvedAt) {
        this.resolutionNotes = resolutionNotes;
        this.resolutionProofJson = resolutionProofJson;
        this.resolvedAt = resolvedAt;
    }

    /**
     * Factory enforcing CO1 invariants before a ticket can transition to RESOLVED.
     */
    public static ResolutionRecord verified(String notes, String proofJson) {
        if (notes == null || notes.isBlank()) {
            throw new ResolutionProofMissingException(
                    "Diagnostic summary / resolution notes are mandatory before completing this ticket.");
        }
        if (!hasValidProofMedia(proofJson)) {
            throw new ResolutionProofMissingException(
                    "Uploading at least one completion photo or video proof is mandatory before completing this ticket.");
        }
        return new ResolutionRecord(notes.trim(), proofJson.trim(), Instant.now());
    }

    /**
     * Rehydrates an existing persisted resolution record (used during DB migration).
     */
    public static ResolutionRecord fromPersisted(String notes, String proofJson, Instant resolvedAt) {
        return new ResolutionRecord(notes, proofJson, resolvedAt);
    }

    private static boolean hasValidProofMedia(String proofJson) {
        if (proofJson == null || proofJson.isBlank()) return false;
        try {
            JsonNode node = VALIDATION_MAPPER.readTree(proofJson);
            return node.isArray() && !node.isEmpty();
        } catch (Exception e) {
            return false;
        }
    }

    public String getResolutionNotes() { return resolutionNotes; }
    public String getResolutionProofJson() { return resolutionProofJson; }
    public Instant getResolvedAt() { return resolvedAt; }
}
