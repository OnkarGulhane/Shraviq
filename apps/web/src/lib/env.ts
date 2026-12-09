import { z } from "zod";

const publicEnvSchema = z.object({
  appName: z.string().min(1).default("CallOS"),
  appEnv: z.string().min(1).default("local"),
  apiBaseUrl: z.string().url().default("http://localhost:8080"),
});

export type PublicEnv = z.infer<typeof publicEnvSchema>;

export function getPublicEnv(): PublicEnv {
  return publicEnvSchema.parse({
    appName: process.env.NEXT_PUBLIC_APP_NAME || undefined,
    appEnv: process.env.NEXT_PUBLIC_APP_ENV || undefined,
    apiBaseUrl: process.env.NEXT_PUBLIC_API_BASE_URL || undefined,
  });
}
