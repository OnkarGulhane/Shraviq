import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { HealthStatusCard } from "../HealthStatusCard";

describe("HealthStatusCard", () => {
  beforeEach(() => {
    vi.restoreAllMocks();
  });

  it("renders loading state then displays healthy backend status", async () => {
    const fetchMock = vi.spyOn(globalThis, "fetch").mockResolvedValue(
      new Response(
        JSON.stringify({
          status: "UP",
          service: "callos-api",
          environment: "test",
          database: "UP",
          timestampUtc: "2026-12-08T18:00:00Z",
        }),
        {
          status: 200,
          headers: {
            "Content-Type": "application/json",
            "X-Correlation-Id": "corr-web-test-1",
          },
        },
      ),
    );

    render(<HealthStatusCard apiBaseUrl="http://localhost:8080" />);

    expect(screen.getByText(/Checking API and database readiness/i)).toBeInTheDocument();

    await waitFor(() => {
      expect(screen.getByText(/Status: Connected \(UP\)/i)).toBeInTheDocument();
    });

    expect(screen.getByText("callos-api")).toBeInTheDocument();
    expect(screen.getByText("corr-web-test-1")).toBeInTheDocument();
    expect(fetchMock).toHaveBeenCalledTimes(1);
  });

  it("renders safe error state when API returns an error payload", async () => {
    vi.spyOn(globalThis, "fetch").mockResolvedValue(
      new Response(
        JSON.stringify({
          code: "DATABASE_UNAVAILABLE",
          message: "Primary database dependency is unavailable",
          status: 503,
          correlationId: "corr-err-99",
          timestampUtc: "2026-12-08T18:00:00Z",
        }),
        {
          status: 503,
          headers: { "Content-Type": "application/json" },
        },
      ),
    );

    render(<HealthStatusCard apiBaseUrl="http://localhost:8080" />);

    await waitFor(() => {
      expect(
        screen.getByText(/Status: Unavailable \(DATABASE_UNAVAILABLE\)/i),
      ).toBeInTheDocument();
    });

    expect(screen.getByText(/Primary database dependency is unavailable/i)).toBeInTheDocument();
    expect(screen.getByText(/corr-err-99/i)).toBeInTheDocument();
  });

  it("shows NETWORK_ERROR on fetch rejection and recovers when Recheck is clicked", async () => {
    const fetchMock = vi
      .spyOn(globalThis, "fetch")
      .mockRejectedValueOnce(new TypeError("Failed to fetch"))
      .mockResolvedValueOnce(
        new Response(
          JSON.stringify({
            status: "UP",
            service: "callos-api",
            environment: "local",
            database: "UP",
            timestampUtc: "2026-12-09T07:05:00Z",
          }),
          {
            status: 200,
            headers: {
              "Content-Type": "application/json",
              "X-Correlation-Id": "corr-retry-ok",
            },
          },
        ),
      );

    render(<HealthStatusCard apiBaseUrl="http://localhost:8080" />);

    await waitFor(() => {
      expect(screen.getByText(/Status: Unavailable \(NETWORK_ERROR\)/i)).toBeInTheDocument();
    });

    fireEvent.click(screen.getByRole("button", { name: /Recheck/i }));

    await waitFor(() => {
      expect(screen.getByText(/Status: Connected \(UP\)/i)).toBeInTheDocument();
    });
    expect(screen.getByText("corr-retry-ok")).toBeInTheDocument();
    expect(fetchMock).toHaveBeenCalledTimes(2);
  });
});
