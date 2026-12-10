import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";
import RecordingsPage from "../page";
import * as apiClient from "@/lib/api-client";

const replaceMock = vi.fn();
const pushMock = vi.fn();

vi.mock("next/navigation", () => ({
  useRouter: () => ({ replace: replaceMock, push: pushMock }),
  usePathname: () => "/recordings",
}));

let mockCapabilities = [
  "recordings.read",
  "recordings.play",
  "transcripts.read",
  "transcripts.create",
  "recordings.delete",
];
const hasCapabilityFn = (cap: string) => mockCapabilities.includes(cap);

const stableAuthState = {
  status: "authenticated" as const,
  accessToken: "jwt-1",
  user: {
    userId: "owner-1",
    email: "owner@example.com",
    fullName: "Owner User",
    emailVerified: true,
    activeOrganizationId: "org-1",
    activeRole: "OWNER" as const,
    capabilities: mockCapabilities,
    memberships: [
      {
        membershipId: "m-1",
        organizationId: "org-1",
        organizationName: "Acme Corp",
        organizationCode: "ORG-ABC123",
        timezone: "Asia/Kolkata",
        role: "OWNER" as const,
        capabilities: mockCapabilities,
        teamId: null,
      },
    ],
  },
  apiBaseUrl: "http://localhost:8080",
  applySession: vi.fn(),
  login: vi.fn(),
  register: vi.fn(),
  logout: vi.fn().mockResolvedValue(undefined),
  selectOrganization: vi.fn(),
  reloadSession: vi.fn(),
  hasCapability: hasCapabilityFn,
};

vi.mock("@/lib/auth-context", () => ({
  useAuth: () => stableAuthState,
}));

const sampleRecording: apiClient.RecordingView = {
  id: "rec-1",
  callEventId: "call-1",
  ownerUserId: "emp-1",
  ownerName: "Riya Rep",
  sourceType: "USER_UPLOAD",
  sourceDeviceId: null,
  consentAttested: true,
  consentNoticeSnapshot: "Notice attested",
  status: "AVAILABLE",
  originalFilename: "sales-call.wav",
  contentType: "audio/wav",
  sizeBytes: 2048,
  durationSeconds: 45,
  checksumSha256: "a".repeat(64),
  retentionState: "ACTIVE",
  retainUntil: "2027-06-08T00:00:00Z",
  callType: "INCOMING",
  phoneNumber: "9876543210",
  contactName: "Acme Lead",
  callTimestamp: "2026-12-10T09:00:00Z",
  latestTranscriptionJobId: "job-1",
  latestTranscriptionStatus: "COMPLETED",
  transcriptAvailable: true,
  aiScore: 88,
  aiInsightStatus: "COMPLETED",
  createdAt: "2026-12-10T09:05:00Z",
  updatedAt: "2026-12-10T09:06:00Z",
};

describe("RecordingsPage", () => {
  beforeEach(() => {
    vi.restoreAllMocks();
    mockCapabilities = [
      "recordings.read",
      "recordings.play",
      "transcripts.read",
      "transcripts.create",
      "recordings.delete",
      "followups.manage",
    ];
    URL.createObjectURL = vi.fn(() => "blob:mock-audio-stream");
    URL.revokeObjectURL = vi.fn();

    vi.spyOn(apiClient, "listRecordings").mockResolvedValue({
      items: [sampleRecording],
      page: 0,
      size: 20,
      totalElements: 1,
      totalPages: 1,
      phoneMaskingApplied: false,
      quota: {
        usedBytes: 2048,
        quotaBytes: 10485760,
        availableCount: 1,
        recordingEnabled: true,
        recordingConsentNotice: "Participant notice & consent verified.",
        retentionDays: 180,
      },
    });
    vi.spyOn(apiClient, "listTranscriptionJobs").mockResolvedValue([
      {
        id: "job-1",
        recordingId: "rec-1",
        originalFilename: "sales-call.wav",
        status: "COMPLETED",
        languageCode: "en",
        provider: "mock",
        modelVersion: "mock-stt-v1",
        attemptCount: 1,
        maxAttempts: 3,
        reprocessOfJobId: null,
        failureCategory: null,
        failureMessage: null,
        requestedByUserId: "emp-1",
        requestedByName: "Riya Rep",
        startedAt: "2026-12-10T09:05:10Z",
        completedAt: "2026-12-10T09:05:12Z",
        createdAt: "2026-12-10T09:05:05Z",
        updatedAt: "2026-12-10T09:05:12Z",
      },
    ]);
  });

  it("renders quota summary, streams audio on Play, and opens verbatim transcript viewer", async () => {
    vi.spyOn(apiClient, "fetchRecordingPlaybackBlob").mockResolvedValue({
      blob: new Blob(["RIFF....WAVE"], { type: "audio/wav" }),
      filename: "sales-call.wav",
      contentType: "audio/wav",
      expiresAt: "2026-12-10T10:00:00Z",
    });
    vi.spyOn(apiClient, "fetchTranscriptForRecording").mockResolvedValue({
      id: "tr-1",
      recordingId: "rec-1",
      transcriptionJobId: "job-1",
      transcriptText: "Rep: Hello demo",
      segments: [
        {
          startSeconds: 0.0,
          endSeconds: 4.5,
          speaker: "Rep",
          text: "Hello, calling from Shraviq regarding your sales workflow demo.",
        },
      ],
      detectedLanguage: "en",
      provider: "mock",
      modelVersion: "mock-stt-v1",
      confidenceScore: 0.95,
      aiGenerated: false,
      contentLabel: "VERBATIM_TRANSCRIPT",
      createdAt: "2026-12-10T09:05:12Z",
    });

    render(<RecordingsPage />);

    expect(await screen.findByText("sales-call.wav")).toBeInTheDocument();
    expect(screen.getByText(/180 days/)).toBeInTheDocument();

    fireEvent.click(screen.getByRole("button", { name: /^Play$/i }));
    expect(
      await screen.findByLabelText(/Audio player for sales-call\.wav/i),
    ).toBeInTheDocument();

    fireEvent.click(screen.getByRole("button", { name: /View Transcript/i }));
    expect(await screen.findByText(/VERBATIM_TRANSCRIPT/)).toBeInTheDocument();
    expect(
      screen.getByText(/Hello, calling from Shraviq regarding your sales workflow demo\./),
    ).toBeInTheDocument();
  });

  it("uploads WAV recording only after explicit consent attestation", async () => {
    const sessionSpy = vi
      .spyOn(apiClient, "createRecordingUploadSession")
      .mockResolvedValue({
        recording: { ...sampleRecording, id: "rec-new", status: "PENDING_UPLOAD" },
        uploadUrl: "/api/v1/recordings/rec-new/upload?token=tok",
        uploadToken: "tok",
        expiresAt: "2026-12-10T10:15:00Z",
      });
    const uploadSpy = vi
      .spyOn(apiClient, "uploadRecordingBytes")
      .mockResolvedValue(undefined);
    const completeSpy = vi
      .spyOn(apiClient, "completeRecordingUpload")
      .mockResolvedValue({ ...sampleRecording, id: "rec-new", status: "AVAILABLE" });

    render(<RecordingsPage />);
    expect(await screen.findByText("sales-call.wav")).toBeInTheDocument();

    fireEvent.click(screen.getByRole("button", { name: /Upload Audio Recording/i }));
    expect(
      screen.getByText(/Participant notice & consent verified\./),
    ).toBeInTheDocument();

    const uploadBtn = screen.getByRole("button", { name: /^Upload Audio$/i });
    expect(uploadBtn).toBeDisabled();

    const wavFile = new File([new Uint8Array([1, 2, 3, 4])], "new-call.wav", {
      type: "audio/wav",
    });
    Object.defineProperty(wavFile, "arrayBuffer", {
      value: async () => new Uint8Array([1, 2, 3, 4]).buffer,
    });

    const fileInput = screen.getByLabelText(/Audio File/i);
    fireEvent.change(fileInput, { target: { files: [wavFile] } });
    fireEvent.click(screen.getByLabelText(/I attest that required participant recording notice/i));

    expect(uploadBtn).not.toBeDisabled();
    fireEvent.click(uploadBtn);

    await waitFor(() => {
      expect(sessionSpy).toHaveBeenCalledWith(
        "http://localhost:8080",
        "jwt-1",
        "org-1",
        expect.objectContaining({
          consentAttested: true,
          filename: "new-call.wav",
          checksumSha256: expect.stringMatching(/^[0-9a-f]{64}$/),
        }),
      );
      expect(uploadSpy).toHaveBeenCalled();
      expect(completeSpy).toHaveBeenCalledWith(
        "http://localhost:8080",
        "jwt-1",
        "org-1",
        "rec-new",
        "tok",
      );
    });
  });

  it("shows permission denied when role lacks recordings.read and transcripts.read", async () => {
    mockCapabilities = [];
    render(<RecordingsPage />);

    const alert = await screen.findByRole("alert");
    expect(alert).toHaveTextContent(
      /Permission Denied: Your role does not include Recordings or Transcripts access\./,
    );
  });

  it("opens isolated AI insights, allows inaccuracy flagging, and gates follow-up creation behind human click", async () => {
    const baseInsight: apiClient.AiInsightView = {
      id: "ins-1",
      recordingId: "rec-1",
      transcriptionJobId: "job-1",
      transcriptId: "tr-1",
      status: "COMPLETED",
      summary: "Client requested annual pricing proposal and implementation timeline.",
      conversationPurpose: "Commercial discovery call",
      customerIntent: "High buying intent",
      keyTopics: ["Pricing tier", "Onboarding SLA"],
      objections: ["Needs CFO sign-off"],
      commitments: ["Rep promised proposal by Friday"],
      suggestedNextSteps: ["Send final pricing proposal"],
      score: 88,
      provider: "mock",
      modelVersion: "mock-insights-v1",
      promptTemplateVersion: "callos-insights-v1",
      schemaVersion: "1.0",
      validationPassed: true,
      failureCategory: null,
      failureMessage: null,
      flaggedInaccurate: false,
      flagReason: null,
      flaggedAt: null,
      aiGenerated: true,
      contentLabel: "AI_GENERATED_INTERPRETATION",
      createdAt: "2026-12-10T09:06:00Z",
      updatedAt: "2026-12-10T09:06:00Z",
    };

    const fetchInsightsSpy = vi
      .spyOn(apiClient, "fetchAiInsightsForRecording")
      .mockResolvedValue(baseInsight);
    const flagSpy = vi
      .spyOn(apiClient, "flagAiInsightInaccuracy")
      .mockResolvedValue({
        ...baseInsight,
        flaggedInaccurate: true,
        flagReason: "Wrong billing frequency",
      });
    const applyFollowUpSpy = vi
      .spyOn(apiClient, "applyAiFollowUpSuggestion")
      .mockResolvedValue({
        id: "fu-1",
        contactId: "c-1",
        contactName: "Acme Lead",
        callEventId: "call-1",
        ownerUserId: "emp-1",
        ownerName: "Riya Rep",
        title: "Send final pricing proposal",
        notes: "Human-approved",
        dueAt: "2026-12-11T10:00:00Z",
        status: "PENDING",
        overdue: false,
        completedAt: null,
        createdAt: "2026-12-10T09:07:00Z",
      });

    render(<RecordingsPage />);
    expect(await screen.findByText("sales-call.wav")).toBeInTheDocument();
    expect(screen.getAllByText("88/100").length).toBeGreaterThanOrEqual(1);
    expect(applyFollowUpSpy).not.toHaveBeenCalled();

    fireEvent.click(screen.getByRole("button", { name: /^AI Insights$/i }));

    expect(await screen.findByText(/AI_GENERATED_INTERPRETATION/)).toBeInTheDocument();
    expect(fetchInsightsSpy).toHaveBeenCalledWith(
      "http://localhost:8080",
      "jwt-1",
      "org-1",
      "rec-1",
    );
    expect(
      screen.getByText(/Client requested annual pricing proposal and implementation timeline\./),
    ).toBeInTheDocument();
    expect(screen.getByText("Pricing tier")).toBeInTheDocument();
    expect(screen.getByText("Needs CFO sign-off")).toBeInTheDocument();

    // Flag inaccuracy
    fireEvent.change(screen.getByLabelText(/Inaccuracy reason/i), {
      target: { value: "Wrong billing frequency" },
    });
    fireEvent.click(screen.getByRole("button", { name: /^Flag Inaccuracy$/i }));
    await waitFor(() => {
      expect(flagSpy).toHaveBeenCalledWith(
        "http://localhost:8080",
        "jwt-1",
        "org-1",
        "rec-1",
        { flagged: true, reason: "Wrong billing frequency" },
      );
    });
    expect(await screen.findByText(/Flagged Inaccurate/)).toBeInTheDocument();

    // Explicit human approval creates CRM follow-up
    fireEvent.click(
      screen.getByRole("button", { name: /Approve & Create Follow-up/i }),
    );
    await waitFor(() => {
      expect(applyFollowUpSpy).toHaveBeenCalledWith(
        "http://localhost:8080",
        "jwt-1",
        "org-1",
        "rec-1",
        expect.objectContaining({ suggestionIndex: 0 }),
      );
    });
    expect(
      await screen.findByText(
        /Follow-up "Send final pricing proposal" created after explicit human approval\./,
      ),
    ).toBeInTheDocument();
  });
});
