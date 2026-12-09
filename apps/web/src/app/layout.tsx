import type { Metadata } from "next";
import "./globals.css";
import { AuthProvider } from "@/lib/auth-context";
import { getPublicEnv } from "@/lib/env";

const env = getPublicEnv();

export const metadata: Metadata = {
  title: `${env.appName} — Call Management & Conversation Intelligence`,
  description: "Multi-tenant B2B Call Management and Conversation Intelligence Platform",
};

export default function RootLayout({
  children,
}: Readonly<{
  children: React.ReactNode;
}>) {
  return (
    <html lang="en">
      <body className="min-h-screen antialiased">
        <AuthProvider>{children}</AuthProvider>
      </body>
    </html>
  );
}
