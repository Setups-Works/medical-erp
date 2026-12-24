import type { Metadata } from "next";
import { site } from "@/content/site";

/** Title, description, canonical and social tags of one page. */
export function pageMeta(title: string, description: string, path: string): Metadata {
  return {
    title,
    description,
    alternates: { canonical: path },
    openGraph: { title: `${title} · ${site.name}`, description, url: path, siteName: site.name, type: "website", locale: "en_IN" },
  };
}
