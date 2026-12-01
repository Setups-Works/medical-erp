import type { NextConfig } from "next";

// Public marketing site: a plain static export served by Nginx. No API routes, no server code (AGENTS.md rule 1).
const config: NextConfig = {
  output: "export",
  // A production build can use its own folder, so it doesn't clobber a running `next dev` cache (same as apps/web).
  distDir: process.env.NEXT_DIST_DIR || ".next",
  trailingSlash: true,
  images: { unoptimized: true },
  reactStrictMode: true,
};

export default config;
