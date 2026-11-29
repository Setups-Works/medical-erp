import path from "node:path";
import type { NextConfig } from "next";

const nextConfig: NextConfig = {
  poweredByHeader: false,
  serverExternalPackages: ["mongoose", "mongodb-memory-server"],
  // Azure App Service (deploy-pms.yml) runs a self-contained server: HUB_STANDALONE=1 builds .next/standalone.
  // Vercel builds without it. The tracing root stays this folder, so server.js sits at the top of the bundle.
  ...(process.env.HUB_STANDALONE === "1" ? { output: "standalone" as const, outputFileTracingRoot: path.resolve(".") } : {}),
};

export default nextConfig;
