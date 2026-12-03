package com.campusresolve.service;

import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Locale;

/**
 * Pure Java intelligent complaint classification & triage engine.
 * Categorizes tickets, assigns priority + SLA, and suggests diagnostic steps.
 */
@Service
public class ComplaintClassifierService {

    public record ClassificationResult(
            String category,
            String priority,
            String slaRemaining,
            List<String> suggestedSteps
    ) {}

    public ClassificationResult classify(String title, String description, String location) {
        String text = ((title != null ? title : "") + " "
                + (description != null ? description : "") + " "
                + (location != null ? location : "")).toLowerCase(Locale.ROOT);

        String category = detectCategory(text);
        String priority = detectPriority(text);
        String sla = switch (priority) {
            case "EMERGENCY" -> "30m remaining";
            case "HIGH" -> "2h remaining";
            case "MEDIUM" -> "4h remaining";
            default -> "8h remaining";
        };
        List<String> steps = buildSuggestedSteps(category);

        return new ClassificationResult(category, priority, sla, steps);
    }

    private String detectCategory(String text) {
        if (containsAny(text, "smoke", "spark", "transformer", "breaker", "power", "voltage", "wire", "switch", "socket", "electrical", "blackout")) {
            return "Electrical";
        }
        if (containsAny(text, "leak", "clog", "sink", "pipe", "water", "drain", "restroom", "toilet", "faucet", "plumbing", "overflow")) {
            return "Plumbing";
        }
        if (containsAny(text, "projector", "wifi", "network", "hdmi", "audio", "speaker", "mic", "computer", "lab pc", "router", "screen", "av")) {
            return "IT & AV";
        }
        if (containsAny(text, "ac", "hvac", "cooling", "heating", "thermostat", "ventilation", "air conditioning", "chiller")) {
            return "HVAC";
        }
        if (containsAny(text, "handrail", "door", "lock", "window", "chair", "desk", "ceiling", "wall", "stair", "roof", "elevator")) {
            return "Infrastructure";
        }
        return "General Maintenance";
    }

    private String detectPriority(String text) {
        if (containsAny(text, "smoke", "fire", "spark", "explosion", "gas", "flood", "electrocution", "hazard", "emergency", "urgent", "collapse")) {
            return "EMERGENCY";
        }
        if (containsAny(text, "broken", "failed", "failure", "outage", "no power", "postponed", "flickering", "overflow", "safety", "critical")) {
            return "HIGH";
        }
        if (containsAny(text, "clogged", "slow", "intermittent", "noise", "loose", "leaking", "dim", "malfunction")) {
            return "MEDIUM";
        }
        return "LOW";
    }

    private List<String> buildSuggestedSteps(String category) {
        return switch (category) {
            case "Electrical" -> List.of(
                    "Isolate affected circuit breaker at the floor sub-panel before inspection.",
                    "Inspect wiring terminals, outlets, or transformer casing for thermal damage.",
                    "Verify voltage stability and load balance before restoring power."
            );
            case "Plumbing" -> List.of(
                    "Shut off local isolation valve to prevent further water accumulation.",
                    "Clear trap/drain obstruction or inspect gasket and P-trap seals.",
                    "Pressure-test flow and verify zero seepage before reopening area."
            );
            case "IT & AV" -> List.of(
                    "Verify power, HDMI/DisplayPort cabling, and wall-plate signal continuity.",
                    "Check projector lamp hours / network switch port status in AV rack.",
                    "Test audio-visual output and network latency from podium console."
            );
            case "HVAC" -> List.of(
                    "Inspect thermostat setpoint, damper actuator, and air handler filter.",
                    "Check chilled water / refrigerant line pressure and fan belt tension.",
                    "Confirm room temperature stabilization within ±1.5°C of target."
            );
            default -> List.of(
                    "Inspect structural mounting, fasteners, or hardware integrity on site.",
                    "Secure area with caution signage if physical hazard is present.",
                    "Complete repair and log verification photos before closing ticket."
            );
        };
    }

    private boolean containsAny(String text, String... keywords) {
        for (String kw : keywords) {
            if (text.contains(kw)) return true;
        }
        return false;
    }
}
