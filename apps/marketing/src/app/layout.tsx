import type { Metadata, Viewport } from "next";
import { Geist, Geist_Mono, Instrument_Serif, Noto_Sans_Tamil } from "next/font/google";
import { SiteFooter } from "@/components/layout/SiteFooter";
import { SiteHeader } from "@/components/layout/SiteHeader";
import { site } from "@/content/site";
import { headScript } from "@/lib/headScript";
import "@/styles/globals.css";

const geist = Geist({ subsets: ["latin", "latin-ext"], variable: "--font-geist" });
const geistMono = Geist_Mono({ subsets: ["latin"], variable: "--font-geist-mono" });
/* The app's wordmark face (docs/design/BRAND.md): the logo only. */
const serif = Instrument_Serif({ subsets: ["latin"], weight: "400", variable: "--font-instrument" });
/* Only the footer name uses it, so it loads when needed. */
const tamil = Noto_Sans_Tamil({ subsets: ["tamil"], weight: "800", variable: "--font-noto-tamil", preload: false });

export const metadata: Metadata = {
  metadataBase: new URL(site.url),
  title: { default: `${site.name}: pharmacy software, rebuilt`, template: `%s · ${site.name}` },
  description: site.description,
  openGraph: { title: `${site.name}: pharmacy software, rebuilt`, description: site.description, siteName: site.name, type: "website", locale: "en_IN" },
};

export const viewport: Viewport = { width: "device-width", initialScale: 1, themeColor: "#ffffff" };

export default function RootLayout({ children }: { children: React.ReactNode }) {
  return (
    <html lang="en-IN" className={`${geist.variable} ${geistMono.variable} ${serif.variable} ${tamil.variable}`} suppressHydrationWarning>
      <head><script dangerouslySetInnerHTML={{ __html: headScript }} /></head>
      <body>
        <a href="#main" className="sr-only focus:not-sr-only focus:fixed focus:top-3 focus:left-3 focus:z-[60] focus:rounded-full focus:bg-ink focus:px-5 focus:py-3 focus:text-paper">Skip to content</a>
        <SiteHeader />
        <main id="main" tabIndex={-1} className="outline-none">{children}</main>
        <SiteFooter />
      </body>
    </html>
  );
}
