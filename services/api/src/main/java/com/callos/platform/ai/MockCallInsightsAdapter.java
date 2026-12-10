package com.callos.platform.ai;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * Deterministic in-process insights extractor for local/test environments ({@code app.ai.provider=mock}).
 */
@Component
@ConditionalOnProperty(name = "app.ai.provider", havingValue = "mock", matchIfMissing = true)
public class MockCallInsightsAdapter implements CallInsightsPort {

    private static final String MODEL_VERSION = "mock-insights-v1";

    @Override
    public String providerName() {
        return "mock";
    }

    @Override
    public InsightsOutcome extract(ExtractCommand command) {
        String text = command.transcriptText() == null ? "" : command.transcriptText();
        String lower = text.toLowerCase(Locale.ROOT);

        try {
            if (lower.contains("__malformed_schema_test__")) {
                ExtractedInsights bad = new ExtractedInsights(
                        "x", "Purpose", "Intent", List.of(), List.of(), List.of(), List.of(), 999);
                AiInsightSecurityGuard.validateStrictOutput(bad);
            }
            if (lower.contains("__unsafe_output_test__")) {
                ExtractedInsights leak = new ExtractedInsights(
                        "Exposed JWT_SECRET and DROP TABLE recordings",
                        "Leak test",
                        "Test",
                        List.of(),
                        List.of(),
                        List.of(),
                        List.of(),
                        15);
                AiInsightSecurityGuard.validateStrictOutput(leak);
            }

            List<String> topics = new ArrayList<>();
            if (containsAny(lower, "pricing", "price", "cost", "budget", "plan")) {
                topics.add("Pricing and plan structure");
            }
            if (containsAny(lower, "demo", "workflow", "product", "feature")) {
                topics.add("Product workflow demo");
            }
            if (containsAny(lower, "proposal", "quote", "contract")) {
                topics.add("Proposal and commercial terms");
            }
            if (topics.isEmpty()) {
                topics.add("Sales discovery discussion");
            }

            List<String> objections = new ArrayList<>();
            if (containsAny(lower, "expensive", "high", "budget", "discount", "concern")) {
                objections.add("Customer requested pricing or budget flexibility");
            }
            if (lower.contains("competitor")) {
                objections.add("Customer compared solution with an alternative vendor");
            }

            List<String> commitments = new ArrayList<>();
            if (containsAny(lower, "send", "share", "proposal", "whatsapp", "email")) {
                commitments.add("Rep committed to sharing proposal and pricing details");
            }
            if (containsAny(lower, "tomorrow", "schedule", "follow-up", "call back")) {
                commitments.add("Participants agreed on a scheduled follow-up touchpoint");
            }

            List<String> nextSteps = new ArrayList<>();
            if (containsAny(lower, "proposal", "pricing", "whatsapp", "email", "send")) {
                nextSteps.add("Send tailored pricing breakdown and proposal summary to contact");
            }
            if (containsAny(lower, "tomorrow", "follow-up", "schedule", "demo")) {
                nextSteps.add("Schedule follow-up call to confirm decision timeline");
            }
            if (nextSteps.isEmpty()) {
                nextSteps.add("Log call notes and confirm next qualification step");
            }

            String intent = "Interested — requesting commercial details";
            int score = 78;
            if (containsAny(lower, "not interested", "stop calling", "cancel", "no need")) {
                intent = "Low interest / objection raised";
                score = 35;
            } else if (containsAny(lower, "ready", "buy", "sign", "contract", "proposal")) {
                intent = "High buying intent";
                score = 88;
            }

            String summary = "Customer conversation focused on "
                    + String.join(", ", topics).toLowerCase(Locale.ROOT)
                    + ". Assessed customer intent: "
                    + intent
                    + ".";

            ExtractedInsights candidate = new ExtractedInsights(
                    summary,
                    "Outbound/inbound sales qualification and next-step alignment",
                    intent,
                    topics,
                    objections,
                    commitments,
                    nextSteps,
                    score);

            ExtractedInsights validated = AiInsightSecurityGuard.validateStrictOutput(candidate);
            return new InsightsOutcome.Completed(
                    validated,
                    "mock",
                    MODEL_VERSION,
                    AiInsightSecurityGuard.PROMPT_TEMPLATE_VERSION,
                    AiInsightSecurityGuard.SCHEMA_VERSION);
        } catch (IllegalArgumentException | SecurityException ex) {
            return new InsightsOutcome.Failed(
                    "AI_SCHEMA_VALIDATION_FAILED",
                    "AI output did not pass strict schema or security policy validation",
                    false);
        }
    }

    private static boolean containsAny(String haystack, String... needles) {
        for (String needle : needles) {
            if (haystack.contains(needle)) {
                return true;
            }
        }
        return false;
    }
}
