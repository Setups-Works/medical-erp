import type { MetadataRoute } from "next";
import { ease, extras } from "@/content/ease";
import { policies } from "@/content/legal";
import { modules } from "@/content/modules";
import { site } from "@/content/site";

export const dynamic = "force-static";

const pages = ["/", "/features/", "/retail/", "/wholesale/", "/network/", "/different/", "/offline/", ...[...ease, ...extras].map((e) => e.href), "/demo/", "/security/", "/roles/", "/pricing/", "/about/", "/early-access/", "/contact/", "/faq/", "/glossary/", "/legal/", ...policies.map((p) => p.href)];

export default function sitemap(): MetadataRoute.Sitemap {
  return [...pages, ...modules.map((m) => `/features/${m.slug}/`)].map((path) => ({ url: new URL(path, site.url).href }));
}
