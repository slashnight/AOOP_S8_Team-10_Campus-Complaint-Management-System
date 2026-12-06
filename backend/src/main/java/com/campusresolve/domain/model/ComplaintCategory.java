package com.campusresolve.domain.model;

import java.util.List;
import java.util.Locale;

/**
 * Encapsulated Category domain value object guaranteeing valid complaint categories (CO1).
 */
public enum ComplaintCategory {
    ELECTRICAL("Electrical", List.of("electrical", "power", "spark", "transformer", "breaker", "wire", "facilities")),
    PLUMBING("Plumbing", List.of("plumbing", "water", "leak", "pipe", "sink", "drain", "restroom", "facilities")),
    IT_AV("IT & AV", List.of("it", "av", "projector", "network", "wifi", "computer", "audio", "systems")),
    HVAC("HVAC", List.of("hvac", "ac", "cooling", "heating", "thermostat", "ventilation", "chiller")),
    INFRASTRUCTURE("Infrastructure", List.of("infrastructure", "civil", "handrail", "door", "window", "stair", "roof")),
    GENERAL_MAINTENANCE("General Maintenance", List.of("maintenance", "operations", "campus", "general"));

    private final String displayName;
    private final List<String> matchingKeywords;

    ComplaintCategory(String displayName, List<String> matchingKeywords) {
        this.displayName = displayName;
        this.matchingKeywords = matchingKeywords;
    }

    public String getDisplayName() {
        return displayName;
    }

    public boolean matchesDepartmentOrBranch(String department, String branch) {
        String combined = ((department != null ? department : "") + " " + (branch != null ? branch : ""))
                .toLowerCase(Locale.ROOT);
        for (String kw : matchingKeywords) {
            if (combined.contains(kw)) return true;
        }
        return false;
    }

    public static ComplaintCategory fromLabel(String raw) {
        if (raw == null || raw.isBlank()) return GENERAL_MAINTENANCE;
        String norm = raw.trim().toLowerCase(Locale.ROOT);
        for (ComplaintCategory c : values()) {
            if (c.displayName.toLowerCase(Locale.ROOT).equals(norm) || c.name().equalsIgnoreCase(norm)) {
                return c;
            }
        }
        if (norm.contains("electr")) return ELECTRICAL;
        if (norm.contains("plumb")) return PLUMBING;
        if (norm.contains("it") || norm.contains("av")) return IT_AV;
        if (norm.contains("hvac") || norm.contains("ac")) return HVAC;
        if (norm.contains("infra") || norm.contains("civil")) return INFRASTRUCTURE;
        return GENERAL_MAINTENANCE;
    }
}
