package com.campusresolve.service.contracts;

import java.util.List;

/**
 * Dependency Inversion (DIP) interface decoupling ticket classification
 * from any concrete external NLP provider or local fallback engine (CO3, CO6).
 */
public interface ComplaintClassifier {

    record ClassificationResult(
            String category,
            String priority,
            String slaRemaining,
            List<String> suggestedSteps
    ) {}

    ClassificationResult classify(String title, String description, String location);
}
