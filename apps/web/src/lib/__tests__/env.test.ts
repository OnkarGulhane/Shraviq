import { afterEach, describe, expect, it } from "vitest";
import { getPublicEnv } from "../env";

describe("getPublicEnv", () => {
  const originalEnv = { ...process.env };

  afterEach(() => {
    process.env = { ...originalEnv };
  });

  it("returns safe local defaults when env variables are unset", () => {
    delete process.env.NEXT_PUBLIC_APP_NAME;
    delete process.env.NEXT_PUBLIC_APP_ENV;
    delete process.env.NEXT_PUBLIC_API_BASE_URL;

    expect(getPublicEnv()).toEqual({
      appName: "CallOS",
      appEnv: "local",
      apiBaseUrl: "http://localhost:8080",
    });
  });

  it("parses custom staging environment values", () => {
    process.env.NEXT_PUBLIC_APP_NAME = "CallOS Staging";
    process.env.NEXT_PUBLIC_APP_ENV = "staging";
    process.env.NEXT_PUBLIC_API_BASE_URL = "https://api-staging.example.com";

    expect(getPublicEnv()).toEqual({
      appName: "CallOS Staging",
      appEnv: "staging",
      apiBaseUrl: "https://api-staging.example.com",
    });
  });

  it("throws a validation error when apiBaseUrl is not a valid URL", () => {
    process.env.NEXT_PUBLIC_API_BASE_URL = "not-a-valid-url";

    expect(() => getPublicEnv()).toThrow();
  });
});
