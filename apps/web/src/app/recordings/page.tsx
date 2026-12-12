"use client";

import { useCallback, useEffect, useRef, useState } from "react";
import { AppShell } from "@/components/AppShell";
import { ConfirmActionModal } from "@/components/ConfirmActionModal";
import { ErrorAlert, type ErrorAlertState, toErrorAlert } from "@/components/ErrorAlert";
import {
  type AiInsightView,
  type MemberView,
  type QuotaSummaryView,
  type RecordingSourceType,
  type RecordingStatus,
  type RecordingView,
  type TranscriptView,
  type TranscriptionJobView,
  applyAiFollowUpSuggestion,
  cancelTranscriptionJob,
  completeRecordingUpload,
  computeSha256Hex,
  createRecordingUploadSession,
  deleteRecording,
  fetchAiInsightsForRecording,
  fetchRecordingPlaybackBlob,
  fetchTranscriptForRecording,
  flagAiInsightInaccuracy,
  generateAiInsights,
  listMembers,
  listRecordings,
  listTranscriptionJobs,
  processPendingTranscriptions,
  retryTranscriptionJob,
  startTranscriptionJob,
  updateRecordingRetention,
  uploadRecordingBytes,
} from "@/lib/api-client";
import { useAuth } from "@/lib/auth-context";
import {
  formatDuration,
  formatInOrgTimezone,
  formatStorageBytes,
  orgLocalDateTimeToUtcIso,
  utcIsoToOrgDateTimeLocalInput,
} from "@/lib/format";

function getInitialCallEventParam(): string {
  if (typeof window === "undefined") return "";
  return new URLSearchParams(window.location.search).get("callEventId") ?? "";
}

function getScoreBadge(score: number): { label: string; className: string } {
  if (score >= 80) {
    return {
      label: "Strong Call",
      className: "bg-emerald-100 text-emerald-900",
    };
  }
  if (score >= 50) {
    return {
      label: "Needs Review",
      className: "bg-amber-100 text-amber-900",
    };
  }
  return {
    label: "Low Quality",
    className: "bg-red-100 text-red-900",
  };
}

export default function RecordingsPage() {
  const { apiBaseUrl, accessToken, user, hasCapability } = useAuth();
  const orgId = user?.activeOrganizationId ?? null;
  const activeOrg = user?.memberships.find((m) => m.organizationId === orgId);
  const orgTimezone = activeOrg?.timezone ?? "Asia/Kolkata";

  const canReadRecordings =
    hasCapability("recordings.read") || hasCapability("transcripts.read");
  const canPlayRecordings = hasCapability("recordings.play");
  const canDeleteRecordings = hasCapability("recordings.delete");
  const canCreateTranscripts = hasCapability("transcripts.create");
  const canReadTranscripts = hasCapability("transcripts.read");
  const canManageFollowUps = hasCapability("followups.manage");
  const canFilterEmployees =
    hasCapability("members.manage") ||
    hasCapability("calls.read.organization") ||
    hasCapability("calls.read.team");

  const [recordings, setRecordings] = useState<RecordingView[]>([]);
  const [jobs, setJobs] = useState<TranscriptionJobView[]>([]);
  const [members, setMembers] = useState<MemberView[]>([]);
  const [quota, setQuota] = useState<QuotaSummaryView | null>(null);
  const [totalElements, setTotalElements] = useState(0);
  const [page, setPage] = useState(0);
  const [totalPages, setTotalPages] = useState(0);
  const [statusFilter, setStatusFilter] = useState<RecordingStatus | "">("");
  const [ownerFilter, setOwnerFilter] = useState("");
  const [callEventFilter, setCallEventFilter] = useState(() =>
    getInitialCallEventParam(),
  );
  const [transcriptionLanguage, setTranscriptionLanguage] = useState("en");
  const [maskingApplied, setMaskingApplied] = useState(false);

  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<ErrorAlertState | null>(null);
  const [feedback, setFeedback] = useState<string | null>(null);
  const [pendingDeleteRecording, setPendingDeleteRecording] =
    useState<RecordingView | null>(null);
  const [deletingRecording, setDeletingRecording] = useState(false);

  // Upload form state
  const [showUploadPanel, setShowUploadPanel] = useState(() =>
    Boolean(getInitialCallEventParam()),
  );
  const [selectedFile, setSelectedFile] = useState<File | null>(null);
  const [uploadCallId, setUploadCallId] = useState(() =>
    getInitialCallEventParam(),
  );
  const [uploadSource, setUploadSource] =
    useState<RecordingSourceType>("USER_UPLOAD");
  const [uploadDurationSec, setUploadDurationSec] = useState("");
  const [consentAttested, setConsentAttested] = useState(false);
  const [uploading, setUploading] = useState(false);

  // Authorized audio playback state
  const [playingRecording, setPlayingRecording] = useState<RecordingView | null>(
    null,
  );
  const [playbackObjectUrl, setPlaybackObjectUrl] = useState<string | null>(
    null,
  );
  const [playbackLoadingId, setPlaybackLoadingId] = useState<string | null>(
    null,
  );
  const playbackUrlRef = useRef<string | null>(null);

  // Transcript viewer drawer
  const [viewingTranscript, setViewingTranscript] =
    useState<TranscriptView | null>(null);
  const [loadingTranscriptId, setLoadingTranscriptId] = useState<string | null>(
    null,
  );

  // Isolated AI Insights drawer
  const [insightsRecordingId, setInsightsRecordingId] = useState<string | null>(
    null,
  );
  const [viewingInsights, setViewingInsights] = useState<AiInsightView | null>(
    null,
  );
  const [loadingInsightsId, setLoadingInsightsId] = useState<string | null>(
    null,
  );
  const [generatingInsights, setGeneratingInsights] = useState(false);
  const [flagReason, setFlagReason] = useState("");
  const [flaggingInsight, setFlaggingInsight] = useState(false);
  const [approvingStepIndex, setApprovingStepIndex] = useState<number | null>(
    null,
  );
  const [editedStepTitles, setEditedStepTitles] = useState<Record<number, string>>({});
  const [approveDueAt, setApproveDueAt] = useState(() => {
    const tomorrow = new Date(Date.now() + 24 * 60 * 60 * 1000);
    tomorrow.setMinutes(0, 0, 0);
    return utcIsoToOrgDateTimeLocalInput(tomorrow.toISOString(), orgTimezone);
  });

  const closePlayer = useCallback(() => {
    if (playbackUrlRef.current) {
      URL.revokeObjectURL(playbackUrlRef.current);
      playbackUrlRef.current = null;
    }
    setPlaybackObjectUrl(null);
    setPlayingRecording(null);
  }, []);

  useEffect(() => {
    return () => {
      if (playbackUrlRef.current) {
        URL.revokeObjectURL(playbackUrlRef.current);
        playbackUrlRef.current = null;
      }
    };
  }, []);

  useEffect(() => {
    if (!accessToken || !orgId || !canReadRecordings || !canFilterEmployees) {
      setMembers([]);
      return;
    }
    listMembers(apiBaseUrl, accessToken, orgId)
      .then((list) => setMembers(list.filter((m) => m.status === "ACTIVE")))
      .catch(() => undefined);
  }, [accessToken, apiBaseUrl, canFilterEmployees, canReadRecordings, orgId]);

  const loadWorkspace = useCallback(async () => {
    if (!accessToken || !orgId || !canReadRecordings) {
      setLoading(false);
      return;
    }
    setLoading(true);
    setError(null);
    try {
      const [recPage, jobList] = await Promise.all([
        listRecordings(apiBaseUrl, accessToken, orgId, {
          status: statusFilter || undefined,
          ownerUserId: ownerFilter || undefined,
          callEventId: callEventFilter.trim() || undefined,
          page,
          size: 20,
        }),
        canReadTranscripts
          ? listTranscriptionJobs(apiBaseUrl, accessToken, orgId)
          : Promise.resolve([]),
      ]);
      setRecordings(recPage.items);
      setQuota(recPage.quota);
      setTotalElements(recPage.totalElements);
      setTotalPages(recPage.totalPages);
      setMaskingApplied(recPage.phoneMaskingApplied);
      setJobs(jobList);
    } catch (err) {
      setError(toErrorAlert(err, "Unable to load call recordings workspace"));
    } finally {
      setLoading(false);
    }
  }, [
    accessToken,
    apiBaseUrl,
    callEventFilter,
    canReadRecordings,
    canReadTranscripts,
    orgId,
    ownerFilter,
    page,
    statusFilter,
  ]);

  useEffect(() => {
    void loadWorkspace();
  }, [loadWorkspace]);

  useEffect(() => {
    if (!accessToken || !orgId || !canReadTranscripts) return;
    const hasActiveJob = jobs.some(
      (j) => j.status === "PENDING" || j.status === "QUEUED" || j.status === "PROCESSING",
    );
    if (!hasActiveJob) return;
    const timer = window.setInterval(() => {
      void loadWorkspace();
    }, 5000);
    return () => window.clearInterval(timer);
  }, [accessToken, canReadTranscripts, jobs, loadWorkspace, orgId]);

  const handleUploadSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!accessToken || !orgId || !selectedFile) return;
    setUploading(true);
    setError(null);
    setFeedback(null);
    try {
      const buffer = await selectedFile.arrayBuffer();
      const checksumSha256 = await computeSha256Hex(buffer);
      const declaredType = selectedFile.type || "audio/wav";
      const parsedDuration =
        uploadDurationSec.trim() !== "" ? Number(uploadDurationSec) : undefined;

      const session = await createRecordingUploadSession(
        apiBaseUrl,
        accessToken,
        orgId,
        {
          callEventId: uploadCallId.trim() || undefined,
          sourceType: uploadSource,
          consentAttested,
          filename: selectedFile.name,
          contentType: declaredType,
          sizeBytes: selectedFile.size,
          durationSeconds:
            parsedDuration !== undefined && !Number.isNaN(parsedDuration)
              ? parsedDuration
              : undefined,
          checksumSha256,
        },
      );

      await uploadRecordingBytes(
        apiBaseUrl,
        accessToken,
        orgId,
        session.uploadUrl,
        buffer,
      );

      const completed = await completeRecordingUpload(
        apiBaseUrl,
        accessToken,
        orgId,
        session.recording.id,
        session.uploadToken,
      );

      setFeedback(
        `Recording "${completed.originalFilename}" verified and stored cleanly.`,
      );
      setSelectedFile(null);
      setUploadDurationSec("");
      setConsentAttested(false);
      setShowUploadPanel(false);
      await loadWorkspace();
    } catch (err) {
      setError(toErrorAlert(err, "Failed to upload and verify call recording"));
    } finally {
      setUploading(false);
    }
  };

  const handlePlayRecording = async (rec: RecordingView) => {
    if (!accessToken || !orgId) return;
    setPlaybackLoadingId(rec.id);
    setError(null);
    try {
      const streamed = await fetchRecordingPlaybackBlob(
        apiBaseUrl,
        accessToken,
        orgId,
        rec.id,
      );
      if (playbackUrlRef.current) {
        URL.revokeObjectURL(playbackUrlRef.current);
      }
      const nextUrl = URL.createObjectURL(streamed.blob);
      playbackUrlRef.current = nextUrl;
      setPlaybackObjectUrl(nextUrl);
      setPlayingRecording(rec);
    } catch (err) {
      setError(toErrorAlert(err, "Unable to play audio recording"));
    } finally {
      setPlaybackLoadingId(null);
    }
  };

  const handleStartTranscription = async (
    rec: RecordingView,
    reprocess = false,
  ) => {
    if (!accessToken || !orgId) return;
    setError(null);
    setFeedback(null);
    try {
      const job = await startTranscriptionJob(
        apiBaseUrl,
        accessToken,
        orgId,
        rec.id,
        { languageCode: transcriptionLanguage, reprocess },
      );
      setFeedback(
        `Transcription job queued (${job.provider} • ${job.status}) for ${rec.originalFilename}.`,
      );
      await loadWorkspace();
    } catch (err) {
      setError(toErrorAlert(err, "Unable to queue transcription job"));
    }
  };

  const handleProcessPending = async () => {
    if (!accessToken || !orgId) return;
    setError(null);
    setFeedback(null);
    try {
      await processPendingTranscriptions(apiBaseUrl, accessToken, orgId);
      setFeedback("Pending transcription jobs processed.");
      await loadWorkspace();
    } catch (err) {
      setError(toErrorAlert(err, "Unable to process transcription queue"));
    }
  };

  const handleRetryJob = async (jobId: string) => {
    if (!accessToken || !orgId) return;
    setError(null);
    try {
      await retryTranscriptionJob(apiBaseUrl, accessToken, orgId, jobId);
      setFeedback("Failed transcription job re-queued for retry.");
      await loadWorkspace();
    } catch (err) {
      setError(toErrorAlert(err, "Unable to retry job"));
    }
  };

  const handleCancelJob = async (jobId: string) => {
    if (!accessToken || !orgId) return;
    setError(null);
    try {
      await cancelTranscriptionJob(apiBaseUrl, accessToken, orgId, jobId);
      setFeedback("Queued transcription job cancelled.");
      await loadWorkspace();
    } catch (err) {
      setError(toErrorAlert(err, "Unable to cancel job"));
    }
  };

  const handleViewTranscript = async (recordingId: string) => {
    if (!accessToken || !orgId) return;
    setLoadingTranscriptId(recordingId);
    setError(null);
    try {
      const transcript = await fetchTranscriptForRecording(
        apiBaseUrl,
        accessToken,
        orgId,
        recordingId,
      );
      setViewingTranscript(transcript);
    } catch (err) {
      setError(toErrorAlert(err, "Unable to load transcript"));
    } finally {
      setLoadingTranscriptId(null);
    }
  };

  const handleViewAiInsights = async (recordingId: string) => {
    if (!accessToken || !orgId) return;
    setLoadingInsightsId(recordingId);
    setInsightsRecordingId(recordingId);
    setError(null);
    setFlagReason("");
    setApprovingStepIndex(null);
    setEditedStepTitles({});
    try {
      const insight = await fetchAiInsightsForRecording(
        apiBaseUrl,
        accessToken,
        orgId,
        recordingId,
      );
      setViewingInsights(insight);
    } catch (err) {
      const errObj = err as { status?: number };
      if (errObj?.status === 404) {
        setViewingInsights(null);
      } else {
        setError(toErrorAlert(err, "Unable to load AI insights"));
      }
    } finally {
      setLoadingInsightsId(null);
    }
  };

  const handleGenerateInsights = async (recordingId: string) => {
    if (!accessToken || !orgId) return;
    setGeneratingInsights(true);
    setError(null);
    try {
      const generated = await generateAiInsights(
        apiBaseUrl,
        accessToken,
        orgId,
        recordingId,
      );
      setViewingInsights(generated);
      setFeedback("AI insights generated and schema-validated.");
      await loadWorkspace();
    } catch (err) {
      setError(toErrorAlert(err, "Unable to generate AI insights"));
    } finally {
      setGeneratingInsights(false);
    }
  };

  const handleToggleFlagInaccuracy = async (flagged: boolean) => {
    if (!accessToken || !orgId || !viewingInsights) return;
    setFlaggingInsight(true);
    setError(null);
    try {
      const updated = await flagAiInsightInaccuracy(
        apiBaseUrl,
        accessToken,
        orgId,
        viewingInsights.recordingId,
        { flagged, reason: flagged ? flagReason.trim() || undefined : undefined },
      );
      setViewingInsights(updated);
      setFeedback(
        flagged
          ? "AI insights flagged as inaccurate for review."
          : "Inaccuracy flag cleared.",
      );
      if (!flagged) setFlagReason("");
    } catch (err) {
      setError(toErrorAlert(err, "Unable to update AI insight flag"));
    } finally {
      setFlaggingInsight(false);
    }
  };

  const handleApproveFollowUpSuggestion = async (suggestionIndex: number) => {
    if (!accessToken || !orgId || !viewingInsights) return;
    setApprovingStepIndex(suggestionIndex);
    setError(null);
    try {
      const dueIso = approveDueAt
        ? orgLocalDateTimeToUtcIso(approveDueAt, orgTimezone)
        : new Date(Date.now() + 24 * 60 * 60 * 1000).toISOString();
      const customTitle = editedStepTitles[suggestionIndex]?.trim();
      const originalStep = viewingInsights.suggestedNextSteps[suggestionIndex];
      const payload: {
        suggestionIndex?: number;
        dueAt: string;
        overrideTitle?: string;
      } = {
        suggestionIndex,
        dueAt: dueIso,
      };
      if (customTitle && customTitle !== originalStep) {
        payload.overrideTitle = customTitle;
      }
      const created = await applyAiFollowUpSuggestion(
        apiBaseUrl,
        accessToken,
        orgId,
        viewingInsights.recordingId,
        payload,
      );
      setFeedback(
        `Follow-up "${created.title}" created after explicit human approval.`,
      );
    } catch (err) {
      setError(toErrorAlert(err, "Unable to create CRM follow-up from suggestion"));
    } finally {
      setApprovingStepIndex(null);
    }
  };

  const handleToggleLegalHold = async (rec: RecordingView) => {
    if (!accessToken || !orgId) return;
    setError(null);
    const nextState =
      rec.retentionState === "LEGAL_HOLD" ? "ACTIVE" : "LEGAL_HOLD";
    try {
      await updateRecordingRetention(apiBaseUrl, accessToken, orgId, rec.id, {
        retentionState: nextState,
      });
      setFeedback(
        `Updated retention for ${rec.originalFilename} to ${nextState}.`,
      );
      await loadWorkspace();
    } catch (err) {
      setError(toErrorAlert(err, "Unable to update retention hold"));
    }
  };

  const handleConfirmDeleteRecording = async (reason: string) => {
    if (!accessToken || !orgId || !pendingDeleteRecording) return;
    setDeletingRecording(true);
    setError(null);
    try {
      await deleteRecording(
        apiBaseUrl,
        accessToken,
        orgId,
        pendingDeleteRecording.id,
        reason || "Purged from Recordings workspace",
      );
      setFeedback(
        `Deleted recording "${pendingDeleteRecording.originalFilename}" from private storage.`,
      );
      if (playingRecording?.id === pendingDeleteRecording.id) {
        closePlayer();
      }
      if (viewingTranscript?.recordingId === pendingDeleteRecording.id) {
        setViewingTranscript(null);
      }
      if (insightsRecordingId === pendingDeleteRecording.id) {
        setInsightsRecordingId(null);
        setViewingInsights(null);
      }
      setPendingDeleteRecording(null);
      await loadWorkspace();
    } catch (err) {
      setError(toErrorAlert(err, "Unable to delete recording"));
    } finally {
      setDeletingRecording(false);
    }
  };

  if (!canReadRecordings) {
    return (
      <AppShell>
        <div
          role="alert"
          className="rounded-xl border border-red-200 bg-red-50 p-6 text-sm text-red-900"
        >
          Permission Denied: Your role does not include Recordings or
          Transcripts access.
        </div>
      </AppShell>
    );
  }

  const quotaPct = quota && quota.quotaBytes > 0
    ? Math.min(100, Math.round((quota.usedBytes / quota.quotaBytes) * 100))
    : 0;

  return (
    <AppShell>
      <div className="space-y-6">
        <div className="flex flex-wrap items-center justify-between gap-4">
          <div>
            <h1 className="text-2xl font-bold text-slate-900">
              Recordings &amp; Transcribe
            </h1>
            <p className="mt-1 text-sm text-slate-600">
              Private audio storage, consent attestation, short-lived playback,
              and asynchronous speech-to-text transcripts (Timezone:{" "}
              <strong>{orgTimezone}</strong>
              {maskingApplied ? " • Phone Masking Active" : ""}).
            </p>
          </div>
          <div className="flex flex-wrap items-center gap-2">
            {canCreateTranscripts && (
              <button
                type="button"
                onClick={() => void handleProcessPending()}
                className="rounded-lg border border-slate-300 bg-white px-3 py-2 text-xs font-medium text-slate-700 hover:bg-slate-50"
              >
                Process Queue
              </button>
            )}
            <button
              type="button"
              onClick={() => setShowUploadPanel((prev) => !prev)}
              className="rounded-lg bg-slate-900 px-3 py-2 text-xs font-medium text-white hover:bg-slate-800"
            >
              {showUploadPanel ? "Hide Upload Panel" : "Upload Audio Recording"}
            </button>
          </div>
        </div>

        {quota && (
          <div className="grid grid-cols-1 gap-4 rounded-xl border border-slate-200 bg-white p-4 shadow-sm sm:grid-cols-4">
            <div>
              <p className="text-xs font-medium text-slate-500">
                Available Recordings
              </p>
              <p className="mt-1 text-lg font-bold text-slate-900">
                {quota.availableCount}
              </p>
            </div>
            <div>
              <p className="text-xs font-medium text-slate-500">
                Storage Quota Used
              </p>
              <p className="mt-1 text-sm font-semibold text-slate-900">
                {formatStorageBytes(quota.usedBytes)} /{" "}
                {formatStorageBytes(quota.quotaBytes)} ({quotaPct}%)
              </p>
            </div>
            <div>
              <p className="text-xs font-medium text-slate-500">
                Default Retention
              </p>
              <p className="mt-1 text-sm font-semibold text-slate-900">
                {quota.retentionDays} days
              </p>
            </div>
            <div>
              <p className="text-xs font-medium text-slate-500">
                Recording Policy
              </p>
              <p className="mt-1 text-sm font-semibold text-slate-900">
                {quota.recordingEnabled ? "Enabled" : "Disabled"}
              </p>
            </div>
          </div>
        )}

        {feedback && (
          <div
            role="status"
            className="rounded-lg border border-emerald-200 bg-emerald-50 px-4 py-2 text-sm text-emerald-900"
          >
            {feedback}
          </div>
        )}

        <ErrorAlert error={error} onDismiss={() => setError(null)} />

        {showUploadPanel && (
          <form
            onSubmit={(e) => void handleUploadSubmit(e)}
            className="space-y-4 rounded-xl border border-slate-200 bg-white p-5 shadow-sm"
          >
            <h2 className="text-sm font-semibold text-slate-900">
              Upload Private Call Recording
            </h2>
            <div className="rounded-lg border border-amber-200 bg-amber-50 p-3 text-xs text-amber-900">
              <strong>Organization Consent Disclosure:</strong>{" "}
              {quota?.recordingConsentNotice ??
                "By uploading or attaching call audio, you confirm required participant notice and consent."}
            </div>

            <div className="grid grid-cols-1 gap-4 sm:grid-cols-3">
              <div>
                <label
                  htmlFor="rec-file"
                  className="block text-xs font-medium text-slate-600"
                >
                  Audio File (.wav, .mp3, .m4a, .ogg, .webm, .aac)
                </label>
                <input
                  id="rec-file"
                  name="audioFile"
                  type="file"
                  accept="audio/*,.wav,.mp3,.m4a,.mp4,.ogg,.webm,.aac"
                  onChange={(e) => setSelectedFile(e.target.files?.[0] ?? null)}
                  className="mt-1 block w-full text-xs text-slate-700"
                />
              </div>
              <div>
                <label
                  htmlFor="rec-call-id"
                  className="block text-xs font-medium text-slate-600"
                >
                  Linked Call Event ID (Optional)
                </label>
                <input
                  id="rec-call-id"
                  name="callEventId"
                  type="text"
                  placeholder="UUID of Call Event"
                  value={uploadCallId}
                  onChange={(e) => setUploadCallId(e.target.value)}
                  className="mt-1 w-full rounded-lg border border-slate-300 px-3 py-1.5 font-mono text-xs text-slate-900"
                />
              </div>
              <div className="grid grid-cols-2 gap-2">
                <div>
                  <label
                    htmlFor="rec-source"
                    className="block text-xs font-medium text-slate-600"
                  >
                    Source
                  </label>
                  <select
                    id="rec-source"
                    name="sourceType"
                    value={uploadSource}
                    onChange={(e) =>
                      setUploadSource(e.target.value as RecordingSourceType)
                    }
                    className="mt-1 w-full rounded-lg border border-slate-300 bg-white px-2 py-1.5 text-xs text-slate-900"
                  >
                    <option value="USER_UPLOAD">User Upload</option>
                    {hasCapability("settings.manage") && (
                      <option value="ADMIN_IMPORT">Admin Import</option>
                    )}
                  </select>
                </div>
                <div>
                  <label
                    htmlFor="rec-duration"
                    className="block text-xs font-medium text-slate-600"
                  >
                    Duration (sec)
                  </label>
                  <input
                    id="rec-duration"
                    name="durationSeconds"
                    type="number"
                    min={0}
                    max={86400}
                    placeholder="e.g. 95"
                    value={uploadDurationSec}
                    onChange={(e) => setUploadDurationSec(e.target.value)}
                    className="mt-1 w-full rounded-lg border border-slate-300 px-2 py-1.5 text-xs text-slate-900"
                  />
                </div>
              </div>
            </div>

            <div className="flex flex-wrap items-center justify-between gap-4">
              <label className="flex items-center gap-2 text-xs text-slate-800">
                <input
                  id="rec-consent-check"
                  name="consentAttested"
                  type="checkbox"
                  checked={consentAttested}
                  onChange={(e) => setConsentAttested(e.target.checked)}
                  className="h-4 w-4 rounded border-slate-300"
                />
                <span>
                  I attest that required participant recording notice &amp; consent
                  have been obtained.
                </span>
              </label>
              <button
                type="submit"
                disabled={uploading || !selectedFile || !consentAttested}
                className="rounded-lg bg-slate-900 px-4 py-2 text-xs font-medium text-white hover:bg-slate-800 disabled:opacity-50"
              >
                {uploading ? "Uploading & Verifying..." : "Upload Audio"}
              </button>
            </div>
          </form>
        )}

        {playingRecording && playbackObjectUrl && (
          <div className="flex flex-wrap items-center justify-between gap-4 rounded-xl border border-slate-200 bg-slate-900 px-4 py-3 text-white">
            <div className="text-xs">
              <p className="font-semibold">{playingRecording.originalFilename}</p>
              <p className="text-slate-300">
                Owner: {playingRecording.ownerName} • Short-lived authorized stream
              </p>
            </div>
            <audio
              controls
              src={playbackObjectUrl}
              aria-label={`Audio player for ${playingRecording.originalFilename}`}
              className="h-9 max-w-md flex-1"
            />
            <button
              type="button"
              onClick={closePlayer}
              className="rounded-lg border border-slate-600 px-3 py-1 text-xs font-medium text-slate-200 hover:bg-slate-800"
            >
              Close Player
            </button>
          </div>
        )}

        <div className="flex flex-wrap items-end gap-3 rounded-xl border border-slate-200 bg-white p-4 shadow-sm">
          <div>
            <label
              htmlFor="filter-rec-status"
              className="block text-xs font-medium text-slate-600"
            >
              Status
            </label>
            <select
              id="filter-rec-status"
              name="statusFilter"
              value={statusFilter}
              onChange={(e) => {
                setPage(0);
                setStatusFilter(e.target.value as RecordingStatus | "");
              }}
              className="mt-1 rounded-lg border border-slate-300 bg-white px-3 py-1.5 text-xs text-slate-900"
            >
              <option value="">Active (Available &amp; Pending)</option>
              <option value="AVAILABLE">AVAILABLE</option>
              <option value="PENDING_UPLOAD">PENDING_UPLOAD</option>
              <option value="DELETED">DELETED</option>
            </select>
          </div>
          {canFilterEmployees && members.length > 0 && (
            <div>
              <label
                htmlFor="filter-rec-owner"
                className="block text-xs font-medium text-slate-600"
              >
                Employee
              </label>
              <select
                id="filter-rec-owner"
                name="ownerFilter"
                value={ownerFilter}
                onChange={(e) => {
                  setPage(0);
                  setOwnerFilter(e.target.value);
                }}
                className="mt-1 rounded-lg border border-slate-300 bg-white px-3 py-1.5 text-xs text-slate-900"
              >
                <option value="">All Employees</option>
                {members.map((m) => (
                  <option key={m.userId} value={m.userId}>
                    {m.fullName}
                  </option>
                ))}
              </select>
            </div>
          )}
          <div className="min-w-56 flex-1">
            <label
              htmlFor="filter-call-id"
              className="block text-xs font-medium text-slate-600"
            >
              Filter by Linked Call Event ID
            </label>
            <input
              id="filter-call-id"
              name="callEventFilter"
              type="text"
              placeholder="Optional Call Event UUID"
              value={callEventFilter}
              onChange={(e) => {
                setPage(0);
                setCallEventFilter(e.target.value);
              }}
              className="mt-1 w-full rounded-lg border border-slate-300 px-3 py-1.5 font-mono text-xs text-slate-900"
            />
          </div>
          {canCreateTranscripts && (
            <div>
              <label
                htmlFor="transcription-language"
                className="block text-xs font-medium text-slate-600"
              >
                Transcript Language
              </label>
              <select
                id="transcription-language"
                name="transcriptionLanguage"
                value={transcriptionLanguage}
                onChange={(e) => setTranscriptionLanguage(e.target.value)}
                className="mt-1 rounded-lg border border-slate-300 bg-white px-3 py-1.5 text-xs text-slate-900"
              >
                <option value="en">English (en)</option>
                <option value="en-IN">English India (en-IN)</option>
                <option value="hi-IN">Hindi (hi-IN)</option>
                <option value="mr-IN">Marathi (mr-IN)</option>
                <option value="ta-IN">Tamil (ta-IN)</option>
                <option value="te-IN">Telugu (te-IN)</option>
              </select>
            </div>
          )}
          {(statusFilter || ownerFilter || callEventFilter) && (
            <button
              type="button"
              onClick={() => {
                setStatusFilter("");
                setOwnerFilter("");
                setCallEventFilter("");
                setPage(0);
              }}
              className="rounded-lg border border-slate-300 px-3 py-1.5 text-xs font-medium text-slate-700 hover:bg-slate-50"
            >
              Clear Filters
            </button>
          )}
        </div>

        <div className="overflow-x-auto rounded-xl border border-slate-200 bg-white shadow-sm">
          {loading ? (
            <div role="status" className="p-6 text-sm text-slate-600">
              Loading recordings &amp; transcription jobs...
            </div>
          ) : recordings.length === 0 ? (
            <div className="p-6 text-sm text-slate-600">
              No recordings match the current filter. Upload an audio recording to
              begin playback &amp; transcription.
            </div>
          ) : (
            <table className="min-w-full divide-y divide-slate-200 text-left text-xs">
              <thead className="bg-slate-50 font-semibold text-slate-700">
                <tr>
                  <th className="px-4 py-3">Date</th>
                  <th className="px-4 py-3">Employee</th>
                  <th className="px-4 py-3">Phone / Contact</th>
                  <th className="px-4 py-3">Audio File</th>
                  <th className="px-4 py-3">Duration / Size</th>
                  <th className="px-4 py-3">Status &amp; Hold</th>
                  <th className="px-4 py-3">Transcription</th>
                  <th className="px-4 py-3">AI Score</th>
                  <th className="px-4 py-3 text-right">Actions</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-slate-100 text-slate-700">
                {recordings.map((rec) => {
                  const latestJob = jobs.find((j) => j.recordingId === rec.id);
                  const txStatus =
                    latestJob?.status ?? rec.latestTranscriptionStatus ?? "NOT_STARTED";
                  return (
                    <tr key={rec.id} className="hover:bg-slate-50">
                      <td className="whitespace-nowrap px-4 py-3">
                        {formatInOrgTimezone(rec.createdAt, orgTimezone)}
                      </td>
                      <td className="px-4 py-3 font-medium text-slate-900">
                        {rec.ownerName}
                      </td>
                      <td className="px-4 py-3">
                        <div className="font-mono">{rec.phoneNumber ?? "—"}</div>
                        {rec.contactName && (
                          <div className="text-slate-500">{rec.contactName}</div>
                        )}
                      </td>
                      <td className="px-4 py-3">
                        <div className="font-medium text-slate-900">
                          {rec.originalFilename}
                        </div>
                        <div className="text-slate-500">
                          {rec.sourceType} • {rec.contentType}
                        </div>
                      </td>
                      <td className="whitespace-nowrap px-4 py-3 font-mono">
                        <div>{formatDuration(rec.durationSeconds)}</div>
                        <div className="text-slate-500">
                          {formatStorageBytes(rec.sizeBytes)}
                        </div>
                      </td>
                      <td className="px-4 py-3">
                        <span className="inline-block rounded bg-slate-100 px-2 py-0.5 font-medium text-slate-800">
                          {rec.status}
                        </span>
                        <div className="mt-1 text-[11px] text-slate-500">
                          {rec.retentionState}
                        </div>
                      </td>
                      <td className="px-4 py-3">
                        <span className="inline-block rounded bg-slate-100 px-2 py-0.5 font-medium text-slate-800">
                          {txStatus}
                        </span>
                        {latestJob?.failureMessage && (
                          <p className="mt-1 max-w-44 truncate text-[11px] text-red-700">
                            {latestJob.failureMessage}
                          </p>
                        )}
                      </td>
                      <td className="whitespace-nowrap px-4 py-3 font-mono">
                        {rec.aiScore !== null ? (
                          <span className="inline-block rounded bg-indigo-50 px-2 py-0.5 font-semibold text-indigo-800">
                            {rec.aiScore}/100
                          </span>
                        ) : rec.aiInsightStatus ? (
                          <span className="text-[11px] text-slate-500">
                            {rec.aiInsightStatus}
                          </span>
                        ) : (
                          <span className="text-slate-400">—</span>
                        )}
                      </td>
                      <td className="whitespace-nowrap px-4 py-3 text-right">
                        <div className="inline-flex flex-wrap justify-end gap-1.5">
                          {canPlayRecordings && rec.status === "AVAILABLE" && (
                            <button
                              type="button"
                              disabled={playbackLoadingId === rec.id}
                              onClick={() => void handlePlayRecording(rec)}
                              className="rounded border border-slate-300 px-2 py-1 font-medium text-slate-700 hover:bg-slate-100"
                            >
                              {playbackLoadingId === rec.id ? "..." : "Play"}
                            </button>
                          )}

                          {canCreateTranscripts &&
                            rec.status === "AVAILABLE" &&
                            txStatus !== "PENDING" &&
                            txStatus !== "QUEUED" &&
                            txStatus !== "PROCESSING" && (
                              <button
                                type="button"
                                onClick={() =>
                                  void handleStartTranscription(
                                    rec,
                                    txStatus === "COMPLETED" ||
                                      txStatus === "NO_VOICE",
                                  )
                                }
                                className="rounded bg-amber-400 px-2 py-1 font-semibold text-slate-950 hover:bg-amber-300"
                              >
                                {txStatus === "COMPLETED" || txStatus === "NO_VOICE"
                                  ? "Reprocess"
                                  : "Transcribe"}
                              </button>
                            )}

                          {canCreateTranscripts &&
                            latestJob &&
                            latestJob.status === "FAILED" && (
                              <button
                                type="button"
                                onClick={() => void handleRetryJob(latestJob.id)}
                                className="rounded border border-amber-400 px-2 py-1 font-medium text-amber-900 hover:bg-amber-50"
                              >
                                Retry
                              </button>
                            )}

                          {canCreateTranscripts &&
                            latestJob &&
                            (latestJob.status === "PENDING" ||
                              latestJob.status === "QUEUED") && (
                              <button
                                type="button"
                                onClick={() => void handleCancelJob(latestJob.id)}
                                className="rounded border border-slate-300 px-2 py-1 font-medium text-slate-600 hover:bg-slate-100"
                              >
                                Cancel
                              </button>
                            )}

                          {canReadTranscripts && rec.transcriptAvailable && (
                            <>
                              <button
                                type="button"
                                disabled={loadingTranscriptId === rec.id}
                                onClick={() => void handleViewTranscript(rec.id)}
                                className="rounded bg-slate-900 px-2 py-1 font-medium text-white hover:bg-slate-800"
                              >
                                View Transcript
                              </button>
                              <button
                                type="button"
                                disabled={loadingInsightsId === rec.id}
                                onClick={() => void handleViewAiInsights(rec.id)}
                                className="rounded bg-indigo-600 px-2 py-1 font-medium text-white hover:bg-indigo-500"
                              >
                                {loadingInsightsId === rec.id
                                  ? "..."
                                  : "AI Insights"}
                              </button>
                            </>
                          )}

                          {canDeleteRecordings && rec.status === "AVAILABLE" && (
                            <>
                              <button
                                type="button"
                                onClick={() => void handleToggleLegalHold(rec)}
                                className="rounded border border-slate-300 px-2 py-1 font-medium text-slate-700 hover:bg-slate-100"
                              >
                                {rec.retentionState === "LEGAL_HOLD"
                                  ? "Release Hold"
                                  : "Legal Hold"}
                              </button>
                              <button
                                type="button"
                                onClick={() => setPendingDeleteRecording(rec)}
                                className="rounded border border-red-300 px-2 py-1 font-medium text-red-700 hover:bg-red-50"
                              >
                                Delete
                              </button>
                            </>
                          )}
                        </div>
                      </td>
                    </tr>
                  );
                })}
              </tbody>
            </table>
          )}
        </div>

        {totalPages > 1 && (
          <div className="flex items-center justify-between text-xs text-slate-600">
            <span>
              Page {page + 1} of {totalPages} ({totalElements} recordings)
            </span>
            <div className="flex gap-2">
              <button
                type="button"
                disabled={page === 0}
                onClick={() => setPage((p) => Math.max(0, p - 1))}
                className="rounded border border-slate-300 px-3 py-1 disabled:opacity-40"
              >
                Previous
              </button>
              <button
                type="button"
                disabled={page + 1 >= totalPages}
                onClick={() => setPage((p) => p + 1)}
                className="rounded border border-slate-300 px-3 py-1 disabled:opacity-40"
              >
                Next
              </button>
            </div>
          </div>
        )}

        {viewingTranscript && (
          <section
            aria-label="Transcript viewer"
            className="space-y-4 rounded-xl border border-slate-200 bg-white p-6 shadow-sm"
          >
            <div className="flex flex-wrap items-start justify-between gap-4">
              <div>
                <div className="flex items-center gap-2">
                  <h2 className="text-base font-bold text-slate-900">
                    Call Transcript
                  </h2>
                  <span className="rounded bg-slate-100 px-2 py-0.5 text-[11px] font-semibold text-slate-700">
                    {viewingTranscript.contentLabel} (Raw Speech — Not AI Summary)
                  </span>
                </div>
                <p className="mt-1 text-xs text-slate-500">
                  Provider: <strong>{viewingTranscript.provider}</strong> • Model:{" "}
                  <code>{viewingTranscript.modelVersion}</code> • Language:{" "}
                  <strong>{viewingTranscript.detectedLanguage}</strong>
                  {viewingTranscript.confidenceScore !== null &&
                    ` • Confidence: ${(viewingTranscript.confidenceScore * 100).toFixed(0)}%`}
                </p>
              </div>
              <button
                type="button"
                onClick={() => setViewingTranscript(null)}
                className="rounded-lg border border-slate-300 px-3 py-1 text-xs font-medium text-slate-700 hover:bg-slate-50"
              >
                Close Transcript
              </button>
            </div>

            {viewingTranscript.segments.length > 0 ? (
              <ul className="space-y-2 text-sm">
                {viewingTranscript.segments.map((seg, idx) => (
                  <li
                    key={`${seg.startSeconds}-${idx}`}
                    className="rounded-lg border border-slate-100 bg-slate-50 px-3 py-2"
                  >
                    <div className="flex items-center gap-2 text-xs text-slate-500">
                      <span className="font-semibold text-slate-800">
                        {seg.speaker}
                      </span>
                      <span className="font-mono">
                        {seg.startSeconds.toFixed(1)}s – {seg.endSeconds.toFixed(1)}s
                      </span>
                    </div>
                    <p className="mt-1 text-slate-800">{seg.text}</p>
                  </li>
                ))}
              </ul>
            ) : (
              <pre className="whitespace-pre-wrap rounded-lg bg-slate-50 p-4 text-sm text-slate-800">
                {viewingTranscript.transcriptText}
              </pre>
            )}
          </section>
        )}

        {insightsRecordingId && (
          <section
            aria-label="AI Call Insights"
            className="space-y-4 rounded-xl border border-indigo-200 bg-white p-6 shadow-sm"
          >
            <div className="flex flex-wrap items-start justify-between gap-4">
              <div>
                <div className="flex flex-wrap items-center gap-2">
                  <h2 className="text-base font-bold text-slate-900">
                    AI Call Insights
                  </h2>
                  <span className="rounded bg-indigo-100 px-2 py-0.5 text-[11px] font-semibold text-indigo-900">
                    {viewingInsights?.contentLabel ?? "AI_GENERATED_INTERPRETATION"} (AI-Generated — Verify Before Acting)
                  </span>
                  {viewingInsights?.flaggedInaccurate && (
                    <span className="rounded bg-red-100 px-2 py-0.5 text-[11px] font-semibold text-red-800">
                      Flagged Inaccurate
                    </span>
                  )}
                </div>
                {viewingInsights && (
                  <p className="mt-1 text-xs text-slate-500">
                    Provider: <strong>{viewingInsights.provider}</strong> • Model:{" "}
                    <code>{viewingInsights.modelVersion}</code> • Prompt:{" "}
                    <code>{viewingInsights.promptTemplateVersion}</code> • Schema{" "}
                    <code>{viewingInsights.schemaVersion}</code>
                  </p>
                )}
              </div>
              <div className="flex flex-wrap items-center gap-2">
                {canCreateTranscripts && (
                  <button
                    type="button"
                    disabled={generatingInsights}
                    onClick={() =>
                      void handleGenerateInsights(insightsRecordingId)
                    }
                    className="rounded-lg border border-indigo-300 bg-indigo-50 px-3 py-1 text-xs font-semibold text-indigo-900 hover:bg-indigo-100 disabled:opacity-50"
                  >
                    {generatingInsights
                      ? "Generating..."
                      : viewingInsights
                        ? "Regenerate Insights"
                        : "Generate AI Insights"}
                  </button>
                )}
                <button
                  type="button"
                  onClick={() => {
                    setInsightsRecordingId(null);
                    setViewingInsights(null);
                  }}
                  className="rounded-lg border border-slate-300 px-3 py-1 text-xs font-medium text-slate-700 hover:bg-slate-50"
                >
                  Close Insights
                </button>
              </div>
            </div>

            {!viewingInsights ? (
              <p className="rounded-lg bg-slate-50 p-4 text-xs text-slate-600">
                No AI insights recorded for this call yet. Click Generate AI
                Insights to run schema-validated extraction.
              </p>
            ) : viewingInsights.status === "FAILED" ? (
              <div className="rounded-lg border border-amber-200 bg-amber-50 p-4 text-xs text-amber-900">
                <strong>AI extraction failed cleanly:</strong>{" "}
                {viewingInsights.failureMessage ??
                  viewingInsights.failureCategory ??
                  "Model output did not pass schema validation"}
              </div>
            ) : (
              <div className="space-y-4">
                <div className="grid gap-4 md:grid-cols-3">
                  <div className="rounded-lg border border-slate-100 bg-slate-50 p-3 md:col-span-2">
                    <h3 className="text-xs font-semibold uppercase tracking-wide text-slate-500">
                      Summary
                    </h3>
                    <p className="mt-1 text-sm text-slate-800">
                      {viewingInsights.summary}
                    </p>
                    <p className="mt-2 text-xs text-slate-600">
                      <strong>Purpose:</strong>{" "}
                      {viewingInsights.conversationPurpose ?? "—"} •{" "}
                      <strong>Intent:</strong>{" "}
                      {viewingInsights.customerIntent ?? "—"}
                    </p>
                  </div>
                  <div className="flex flex-col items-center justify-center rounded-lg border border-indigo-100 bg-indigo-50 p-4 text-center">
                    <span className="text-xs font-semibold uppercase tracking-wide text-indigo-700">
                      Call Quality Score
                    </span>
                    <span className="mt-1 text-3xl font-extrabold text-indigo-950">
                      {viewingInsights.score !== null
                        ? `${viewingInsights.score}/100`
                        : "—"}
                    </span>
                    {viewingInsights.score !== null && (
                      <span
                        className={`mt-2 rounded-full px-2.5 py-0.5 text-[11px] font-semibold ${getScoreBadge(viewingInsights.score).className}`}
                      >
                        {getScoreBadge(viewingInsights.score).label}
                      </span>
                    )}
                  </div>
                </div>

                <div className="grid gap-4 md:grid-cols-3">
                  <div className="rounded-lg border border-slate-100 bg-slate-50 p-3">
                    <h3 className="text-xs font-semibold uppercase tracking-wide text-slate-500">
                      Key Topics
                    </h3>
                    <ul className="mt-2 list-disc space-y-1 pl-4 text-xs text-slate-700">
                      {viewingInsights.keyTopics.length > 0 ? (
                        viewingInsights.keyTopics.map((topic, idx) => (
                          <li key={idx}>{topic}</li>
                        ))
                      ) : (
                        <li className="list-none pl-0 text-slate-400">
                          None detected
                        </li>
                      )}
                    </ul>
                  </div>

                  <div className="rounded-lg border border-slate-100 bg-slate-50 p-3">
                    <h3 className="text-xs font-semibold uppercase tracking-wide text-slate-500">
                      Objections Raised
                    </h3>
                    <ul className="mt-2 list-disc space-y-1 pl-4 text-xs text-slate-700">
                      {viewingInsights.objections.length > 0 ? (
                        viewingInsights.objections.map((obj, idx) => (
                          <li key={idx}>{obj}</li>
                        ))
                      ) : (
                        <li className="list-none pl-0 text-slate-400">
                          None detected
                        </li>
                      )}
                    </ul>
                  </div>

                  <div className="rounded-lg border border-slate-100 bg-slate-50 p-3">
                    <h3 className="text-xs font-semibold uppercase tracking-wide text-slate-500">
                      Commitments
                    </h3>
                    <ul className="mt-2 list-disc space-y-1 pl-4 text-xs text-slate-700">
                      {viewingInsights.commitments.length > 0 ? (
                        viewingInsights.commitments.map((item, idx) => (
                          <li key={idx}>{item}</li>
                        ))
                      ) : (
                        <li className="list-none pl-0 text-slate-400">
                          None detected
                        </li>
                      )}
                    </ul>
                  </div>
                </div>

                <div className="rounded-lg border border-slate-200 bg-slate-50 p-4">
                  <div className="flex flex-wrap items-center justify-between gap-2">
                    <div>
                      <h3 className="text-xs font-semibold uppercase tracking-wide text-slate-700">
                        Suggested Next Steps (Human Approval Required)
                      </h3>
                      <p className="text-[11px] text-slate-500">
                        AI suggestions never modify CRM records automatically.
                      </p>
                    </div>
                    {canManageFollowUps && (
                      <label className="flex items-center gap-2 text-xs text-slate-700">
                        <span>Follow-up Due ({orgTimezone}):</span>
                        <input
                          id="ai-approve-due-at"
                          name="approveDueAt"
                          type="datetime-local"
                          value={approveDueAt}
                          onChange={(e) => setApproveDueAt(e.target.value)}
                          className="rounded border border-slate-300 bg-white px-2 py-1 text-xs"
                        />
                      </label>
                    )}
                  </div>
                  <ul className="mt-3 space-y-2">
                    {viewingInsights.suggestedNextSteps.map((step, idx) => (
                      <li
                        key={idx}
                        className="flex flex-wrap items-center justify-between gap-2 rounded border border-slate-200 bg-white px-3 py-2 text-xs"
                      >
                        <div className="min-w-60 flex-1 space-y-1">
                          <p className="text-slate-800">{step}</p>
                          {canManageFollowUps && viewingInsights.validationPassed && (
                            <input
                              type="text"
                              name={`suggestionTitle_${idx}`}
                              aria-label={`Optional custom follow-up title for suggestion ${idx + 1}`}
                              placeholder="Optional custom follow-up title..."
                              value={editedStepTitles[idx] ?? ""}
                              onChange={(e) =>
                                setEditedStepTitles((prev) => ({
                                  ...prev,
                                  [idx]: e.target.value,
                                }))
                              }
                              className="w-full rounded border border-slate-200 px-2 py-1 text-xs text-slate-800"
                            />
                          )}
                        </div>
                        {canManageFollowUps && viewingInsights.validationPassed && (
                          <button
                            type="button"
                            disabled={approvingStepIndex === idx}
                            onClick={() =>
                              void handleApproveFollowUpSuggestion(idx)
                            }
                            className="rounded bg-emerald-600 px-2.5 py-1 font-semibold text-white hover:bg-emerald-500 disabled:opacity-50"
                          >
                            {approvingStepIndex === idx
                              ? "Creating..."
                              : "Approve & Create Follow-up"}
                          </button>
                        )}
                      </li>
                    ))}
                  </ul>
                </div>

                <div className="flex flex-wrap items-center justify-between gap-3 border-t border-slate-200 pt-3">
                  {viewingInsights.flaggedInaccurate ? (
                    <div className="flex flex-wrap items-center gap-3 text-xs text-red-800">
                      <span>
                        Flagged inaccurate
                        {viewingInsights.flagReason
                          ? `: "${viewingInsights.flagReason}"`
                          : "."}
                      </span>
                      <button
                        type="button"
                        disabled={flaggingInsight}
                        onClick={() => void handleToggleFlagInaccuracy(false)}
                        className="rounded border border-slate-300 px-2.5 py-1 font-medium text-slate-700 hover:bg-slate-50"
                      >
                        Clear Flag
                      </button>
                    </div>
                  ) : (
                    <div className="flex flex-wrap items-center gap-2">
                      <input
                        type="text"
                        value={flagReason}
                        onChange={(e) => setFlagReason(e.target.value)}
                        placeholder="Optional inaccuracy note..."
                        aria-label="Inaccuracy reason"
                        className="rounded border border-slate-300 px-2.5 py-1 text-xs"
                      />
                      <button
                        type="button"
                        disabled={flaggingInsight}
                        onClick={() => void handleToggleFlagInaccuracy(true)}
                        className="rounded border border-red-300 px-2.5 py-1 text-xs font-medium text-red-700 hover:bg-red-50"
                      >
                        Flag Inaccuracy
                      </button>
                    </div>
                  )}
                </div>
              </div>
            )}
          </section>
        )}
      </div>
      <ConfirmActionModal
        open={Boolean(pendingDeleteRecording)}
        title="Delete Call Recording"
        description={
          pendingDeleteRecording
            ? `Permanently purge "${pendingDeleteRecording.originalFilename}" and its associated transcript from private storage? Recordings on Legal Hold cannot be purged.`
            : ""
        }
        confirmLabel="Delete Recording"
        busy={deletingRecording}
        reasonLabel="Deletion audit reason (optional)"
        reasonPlaceholder="e.g. Duplicate upload or policy purge"
        onConfirm={(reason) => void handleConfirmDeleteRecording(reason)}
        onCancel={() => setPendingDeleteRecording(null)}
      />
    </AppShell>
  );
}
