package com.callos.platform.api.v1;

import com.callos.platform.ai.AiInsightsService;
import com.callos.platform.crm.FollowUpService;
import com.callos.platform.security.AuthenticatedPrincipal;
import com.callos.platform.security.AuthorizationService;
import com.callos.platform.security.ClientRequestMetadata;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * AI conversation summary, structured extraction, inaccuracy flagging, and
 * human-approved CRM follow-up creation under {@code /api/v1/recordings/{recordingId}/insights}
 * (AI-009..017, ASEC-001..008).
 */
@RestController
@RequestMapping("/api/v1/recordings/{recordingId}/insights")
@Tag(name = "AI Insights", description = "AI call summaries, structured insights, flagging, and human-approved actions")
public class AiInsightsController {

    private final AiInsightsService aiInsightsService;
    private final AuthorizationService authorizationService;

    public AiInsightsController(
            AiInsightsService aiInsightsService, AuthorizationService authorizationService) {
        this.aiInsightsService = aiInsightsService;
        this.authorizationService = authorizationService;
    }

    @GetMapping
    @Operation(summary = "Fetch AI-generated call summary, topics, objections, commitments, and score (AI-010..014)")
    public AiInsightsService.AiInsightView getInsights(
            @PathVariable("recordingId") UUID recordingId) {
        AuthenticatedPrincipal principal = authorizationService.requireActiveOrganization();
        return aiInsightsService.getInsightsForRecording(principal, recordingId);
    }

    @PostMapping("/generate")
    @Operation(summary = "Generate or regenerate AI call insights for a transcribed recording")
    public AiInsightsService.AiInsightView generateInsights(
            @PathVariable("recordingId") UUID recordingId, HttpServletRequest httpRequest) {
        AuthenticatedPrincipal principal = authorizationService.requireActiveOrganization();
        return aiInsightsService.generateForRecording(
                principal, recordingId, ClientRequestMetadata.extractIp(httpRequest));
    }

    @PostMapping("/flag")
    @Operation(summary = "Flag or clear inaccuracy on AI-generated conversation insights (AI-012)")
    public AiInsightsService.AiInsightView flagInaccuracy(
            @PathVariable("recordingId") UUID recordingId,
            @Valid @RequestBody FlagInsightRequest request,
            HttpServletRequest httpRequest) {
        AuthenticatedPrincipal principal = authorizationService.requireActiveOrganization();
        return aiInsightsService.flagInaccuracy(
                principal,
                recordingId,
                request.flagged(),
                request.reason(),
                ClientRequestMetadata.extractIp(httpRequest));
    }

    @PostMapping("/apply-follow-up")
    @Operation(summary = "Create a scheduled CRM Follow-up ONLY after explicit human approval of an AI suggestion (ASEC-006)")
    public ResponseEntity<FollowUpService.FollowUpView> applyFollowUpSuggestion(
            @PathVariable("recordingId") UUID recordingId,
            @Valid @RequestBody ApplyFollowUpRequest request,
            HttpServletRequest httpRequest) {
        AuthenticatedPrincipal principal = authorizationService.requireActiveOrganization();
        FollowUpService.FollowUpView created = aiInsightsService.applyFollowUpSuggestion(
                principal,
                recordingId,
                request.suggestionIndex(),
                request.dueAt(),
                request.overrideTitle(),
                ClientRequestMetadata.extractIp(httpRequest));
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    public record FlagInsightRequest(
            boolean flagged,
            @Size(max = 255) String reason) {}

    public record ApplyFollowUpRequest(
            Integer suggestionIndex,
            @NotNull Instant dueAt,
            @Size(max = 200) String overrideTitle) {}
}
