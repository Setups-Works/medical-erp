import type { Metadata, Viewport } from "next";
import { Manrope } from "next/font/google";
import { RevealOnScroll } from "@/components/RevealOnScroll";
import { SiteFooter } from "@/components/SiteFooter";
import { SiteHeader } from "@/components/SiteHeader";
import { siteUrl } from "@/content/site";
import "./globals.css";
import "./pages.css";

const manrope = Manrope({ subsets: ["latin"], weight: ["300", "400", "500", "600", "700"], variable: "--font-manrope" });

export const metadata: Metadata = {
  metadataBase: new URL(siteUrl),
  title: { default: "Marunthagam — Pharmacy management, simplified", template: "%s · Marunthagam" },
  description:
    "Pharmacy billing and inventory for medical shops, chains and distributors in India. Keyboard-first counter billing that works offline, batch-wise stock and expiry, GST-ready exports.",
  openGraph: {
    title: "Marunthagam — Pharmacy management, simplified",
    description: "Retail and wholesale pharmacy software for India. Billing that keeps working when the internet doesn't.",
    type: "website",
    siteName: "Marunthagam",
  },
};

export const viewport: Viewport = { width: "device-width", initialScale: 1, themeColor: "#ffffff" }; // design-ok: meta tag needs a literal

// Marks JS as available before paint, so scroll-in animations hide content only when they can reveal it again.
const jsFlag = `document.documentElement.classList.add('js')`;

export default function RootLayout({ children }: { children: React.ReactNode }) {
  return (
    <html lang="en-IN" className={manrope.variable} suppressHydrationWarning>
      <head>
        <script dangerouslySetInnerHTML={{ __html: jsFlag }} />
      </head>
      <body>
        <SiteHeader />
        <main>{children}</main>
        <SiteFooter />
        <RevealOnScroll />
      </body>
    </html>
  );
}
