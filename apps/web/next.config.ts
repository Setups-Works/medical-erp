import type { NextConfig } from "next";

const isBuild = process.env.NODE_ENV === "production";
// Local dev only: proxy /api to marunthagam-api so the refresh cookie is same-origin (in production Nginx does this).
const apiOrigin = process.env.MENO_API_ORIGIN ?? "http://localhost:8080";
// The Playwright server (mocks on) builds into its own folder. Sharing `.next` with `pnpm dev` (mocks off) let one
// server serve pages compiled with the other's NEXT_PUBLIC_API_MOCKING, since Next inlines NEXT_PUBLIC_* values.
const distDir = process.env.NEXT_DIST_DIR || ".next";

const config: NextConfig = {
  // Static SPA (ADR-0003): no server, no API routes; the same build runs inside the Electron app.
  output: isBuild ? "export" : undefined,
  distDir,
  // The dev-only indicator sits over bottom-left buttons on a phone; the Playwright server does without it.
  ...(distDir === ".next-e2e" ? { devIndicators: false as const } : {}),
  trailingSlash: true,
  // On Vercel the slash redirect would run before the /api rewrite (vercel.json), and marunthagam-api has no slash routes.
  skipTrailingSlashRedirect: true,
  images: { unoptimized: true },
  // A cache written under the old package names still compiles JSX against them, and Vercel restores it between builds.
  // Change the suffix whenever a workspace package is renamed.
  webpack: (webpackConfig) => {
    if (webpackConfig.cache && webpackConfig.cache !== true && webpackConfig.cache.type === "filesystem") {
      webpackConfig.cache.version = `${webpackConfig.cache.version ?? ""}|marunthagam`;
    }
    return webpackConfig;
  },
  reactStrictMode: true,
  transpilePackages: ["@marunthagam/ui", "@marunthagam/validation", "@marunthagam/api-client", "@marunthagam/billing-engine"],
  ...(isBuild ? {} : { rewrites: async () => [{ source: "/api/:path*", destination: `${apiOrigin}/api/:path*` }, { source: "/.well-known/security.txt", destination: `${apiOrigin}/.well-known/security.txt` }] }),
};

export default config;
