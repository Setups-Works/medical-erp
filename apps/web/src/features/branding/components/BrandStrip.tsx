"use client";

import { useBranding } from "../queries";

/** The chain's logo and accent line above every page, when it has set them. */
export function BrandStrip() {
  const { data } = useBranding();
  if (!data?.logo && !data?.accent) return null;
  return (
    <div className="mb-3 flex items-center border-b-2 border-line pb-2 print:hidden" style={data.accent ? { borderColor: data.accent } : undefined} data-testid="brand-strip">
      {/* eslint-disable-next-line @next/next/no-img-element -- a data URL from the business's own settings */}
      {data.logo ? <img src={data.logo} alt="Business logo" className="h-8 max-w-40 object-contain" /> : <span className="h-2" />}
    </div>
  );
}
