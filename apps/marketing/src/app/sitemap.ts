import type { MetadataRoute } from "next";
import { siteUrl } from "@/content/site";

// Static export: generated once at build time.
export const dynamic = "force-static";

const routes = ["", "features", "solutions", "gst", "integrations", "demo", "compare", "roadmap", "glossary", "retail", "wholesale", "offline", "security", "pricing", "pilot", "about", "contact", "faq", "privacy", "terms"];

export default function sitemap(): MetadataRoute.Sitemap {
  return routes.map((r) => ({
    url: `${siteUrl}/${r ? `${r}/` : ""}`,
    changeFrequency: "monthly",
    priority: r === "" ? 1 : r === "privacy" || r === "terms" ? 0.3 : 0.7,
  }));
}
