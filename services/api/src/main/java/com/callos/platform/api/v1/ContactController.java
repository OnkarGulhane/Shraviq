package com.callos.platform.api.v1;

import com.callos.platform.crm.ContactService;
import com.callos.platform.crm.LeadStatusService;
import com.callos.platform.security.AuthenticatedPrincipal;
import com.callos.platform.security.AuthorizationService;
import com.callos.platform.security.ClientRequestMetadata;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Contacts, multi-phone normalization, duplicate detection, audited merge, timestamped notes,
 * and configurable organization Lead Status endpoints (CRM-001..012).
 */
@RestController
@RequestMapping("/api/v1")
@Tag(name = "CRM Contacts & Lead Statuses", description = "Contacts, phones, notes, timeline, merge, and lead status pipeline")
public class ContactController {

    private final ContactService contactService;
    private final LeadStatusService leadStatusService;
    private final AuthorizationService authorizationService;

    public ContactController(
            ContactService contactService,
            LeadStatusService leadStatusService,
            AuthorizationService authorizationService) {
        this.contactService = contactService;
        this.leadStatusService = leadStatusService;
        this.authorizationService = authorizationService;
    }

    @GetMapping("/contacts")
    @Operation(summary = "Search, filter, sort, and paginate contacts (RBAC-scoped)")
    public ContactService.ContactsPageResponse listContacts(
            @RequestParam(name = "search", required = false) String search,
            @RequestParam(name = "ownerUserId", required = false) UUID ownerUserId,
            @RequestParam(name = "leadStatus", required = false) String leadStatus,
            @RequestParam(name = "page", defaultValue = "0") int page,
            @RequestParam(name = "size", defaultValue = "20") int size,
            @RequestParam(name = "sortBy", defaultValue = "updatedAt") String sortBy,
            @RequestParam(name = "sortDir", defaultValue = "desc") String sortDir) {
        AuthenticatedPrincipal principal = authorizationService.requireActiveOrganization();
        return contactService.listContacts(
                principal, search, ownerUserId, leadStatus, page, size, sortBy, sortDir);
    }

    @PostMapping("/contacts")
    @Operation(summary = "Create a contact, normalize phone numbers, and auto-link matching calls")
    public ResponseEntity<ContactService.ContactDetailView> createContact(
            @Valid @RequestBody CreateContactRequest request,
            HttpServletRequest httpRequest) {
        AuthenticatedPrincipal principal = authorizationService.requireActiveOrganization();
        List<ContactService.PhoneInput> phones = request.phones() == null
                ? List.of()
                : request.phones().stream()
                        .map(p -> new ContactService.PhoneInput(p.label(), p.phoneNumber(), p.isPrimary()))
                        .toList();
        ContactService.ContactDetailView created = contactService.createContact(
                principal,
                new ContactService.CreateContactCommand(
                        request.fullName(),
                        phones,
                        request.email(),
                        request.company(),
                        request.source(),
                        request.leadStatus(),
                        request.ownerUserId(),
                        request.tags(),
                        request.customFields(),
                        request.linkCallEventId()),
                ClientRequestMetadata.extractIp(httpRequest));
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @GetMapping("/contacts/{contactId}")
    @Operation(summary = "View contact details, duplicate warnings, notes, deals, and unified timeline")
    public ContactService.ContactDetailView getContact(@PathVariable("contactId") UUID contactId) {
        AuthenticatedPrincipal principal = authorizationService.requireActiveOrganization();
        return contactService.getContactDetail(principal, contactId);
    }

    @PatchMapping("/contacts/{contactId}")
    @Operation(summary = "Update contact profile, phones, ownership, or lead status")
    public ContactService.ContactDetailView updateContact(
            @PathVariable("contactId") UUID contactId,
            @Valid @RequestBody UpdateContactRequest request,
            HttpServletRequest httpRequest) {
        AuthenticatedPrincipal principal = authorizationService.requireActiveOrganization();
        List<ContactService.PhoneInput> phones = request.phones() == null
                ? null
                : request.phones().stream()
                        .map(p -> new ContactService.PhoneInput(p.label(), p.phoneNumber(), p.isPrimary()))
                        .toList();
        return contactService.updateContact(
                principal,
                contactId,
                new ContactService.UpdateContactCommand(
                        request.fullName(),
                        phones,
                        request.email(),
                        request.company(),
                        request.source(),
                        request.leadStatus(),
                        request.ownerUserId(),
                        request.tags(),
                        request.customFields()),
                ClientRequestMetadata.extractIp(httpRequest));
    }

    @PostMapping("/contacts/{targetContactId}/merge")
    @Operation(summary = "Audited merge of a duplicate source contact into the target survivor contact (CRM-006)")
    public ContactService.ContactDetailView mergeContacts(
            @PathVariable("targetContactId") UUID targetContactId,
            @Valid @RequestBody MergeContactRequest request,
            HttpServletRequest httpRequest) {
        AuthenticatedPrincipal principal = authorizationService.requireActiveOrganization();
        return contactService.mergeContacts(
                principal,
                targetContactId,
                request.sourceContactId(),
                request.reason(),
                ClientRequestMetadata.extractIp(httpRequest));
    }

    @PostMapping("/contacts/{contactId}/notes")
    @Operation(summary = "Add a timestamped note attributed to the current user (CRM-008)")
    public ResponseEntity<ContactService.NoteView> addContactNote(
            @PathVariable("contactId") UUID contactId,
            @Valid @RequestBody CreateNoteRequest request,
            HttpServletRequest httpRequest) {
        AuthenticatedPrincipal principal = authorizationService.requireActiveOrganization();
        ContactService.NoteView note = contactService.addNote(
                principal,
                new ContactService.AddNoteCommand(contactId, request.callEventId(), request.body()),
                ClientRequestMetadata.extractIp(httpRequest));
        return ResponseEntity.status(HttpStatus.CREATED).body(note);
    }

    @GetMapping("/lead-statuses")
    @Operation(summary = "List configured lead statuses for the active organization")
    public List<LeadStatusService.LeadStatusView> listLeadStatuses(
            @RequestParam(name = "includeInactive", defaultValue = "false") boolean includeInactive) {
        AuthenticatedPrincipal principal = authorizationService.requireActiveOrganization();
        return leadStatusService.listLeadStatuses(principal.activeOrganizationId(), includeInactive);
    }

    @PostMapping("/lead-statuses")
    @Operation(summary = "Add a custom organization lead status (Owner/Admin only)")
    public ResponseEntity<LeadStatusService.LeadStatusView> createLeadStatus(
            @Valid @RequestBody CreateLeadStatusRequest request,
            HttpServletRequest httpRequest) {
        AuthenticatedPrincipal principal = authorizationService.requireActiveOrganization();
        LeadStatusService.LeadStatusView view = leadStatusService.createCustomStatus(
                principal,
                new LeadStatusService.CreateLeadStatusCommand(
                        request.code(), request.label(), request.colorToken(), request.sortOrder()),
                ClientRequestMetadata.extractIp(httpRequest));
        return ResponseEntity.status(HttpStatus.CREATED).body(view);
    }

    @PatchMapping("/lead-statuses/{statusId}")
    @Operation(summary = "Update, reorder, or toggle a custom lead status (Owner/Admin only)")
    public LeadStatusService.LeadStatusView updateLeadStatus(
            @PathVariable("statusId") UUID statusId,
            @Valid @RequestBody UpdateLeadStatusRequest request,
            HttpServletRequest httpRequest) {
        AuthenticatedPrincipal principal = authorizationService.requireActiveOrganization();
        return leadStatusService.updateCustomStatus(
                principal,
                statusId,
                new LeadStatusService.UpdateLeadStatusCommand(
                        request.label(), request.colorToken(), request.sortOrder(), request.active()),
                ClientRequestMetadata.extractIp(httpRequest));
    }

    public record PhonePayload(
            @Size(max = 40) String label,
            @NotBlank @Size(max = 64) String phoneNumber,
            Boolean isPrimary) {}

    public record CreateContactRequest(
            @NotBlank @Size(max = 160) String fullName,
            List<@Valid PhonePayload> phones,
            @Size(max = 255) String email,
            @Size(max = 160) String company,
            @Size(max = 80) String source,
            @Size(max = 64) String leadStatus,
            UUID ownerUserId,
            List<String> tags,
            Map<String, String> customFields,
            UUID linkCallEventId) {}

    public record UpdateContactRequest(
            @Size(max = 160) String fullName,
            List<@Valid PhonePayload> phones,
            @Size(max = 255) String email,
            @Size(max = 160) String company,
            @Size(max = 80) String source,
            @Size(max = 64) String leadStatus,
            UUID ownerUserId,
            List<String> tags,
            Map<String, String> customFields) {}

    public record MergeContactRequest(
            @NotNull UUID sourceContactId,
            @Size(max = 255) String reason) {}

    public record CreateNoteRequest(
            UUID callEventId,
            @NotBlank @Size(max = 4000) String body) {}

    public record CreateLeadStatusRequest(
            @Size(max = 64) String code,
            @NotBlank @Size(max = 80) String label,
            @Size(max = 32) String colorToken,
            Integer sortOrder) {}

    public record UpdateLeadStatusRequest(
            @Size(max = 80) String label,
            @Size(max = 32) String colorToken,
            Integer sortOrder,
            Boolean active) {}
}
