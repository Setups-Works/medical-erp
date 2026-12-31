"use client";

import { useEffect, useState } from "react";
import { Skeleton } from "@marunthagam/ui";
import { useItemImageBlob } from "../imageQueries";

/** One photo, fetched with the sign-in token and shown from a short-lived object URL. */
export function ItemImageThumb({ itemId, imageId, name }: { itemId: string; imageId: string; name: string }) {
  const blob = useItemImageBlob(itemId, imageId);
  const [url, setUrl] = useState<string | null>(null);

  useEffect(() => {
    if (!blob.data) return;
    const next = URL.createObjectURL(blob.data);
    setUrl(next);
    return () => URL.revokeObjectURL(next);
  }, [blob.data]);

  if (blob.isError) return <div className="flex size-24 items-center justify-center rounded-card text-center text-[12px] text-ink-3 shadow-[inset_0_0_0_1px_var(--line)]">Couldn&rsquo;t load</div>;
  if (!url) return <Skeleton className="size-24 rounded-card" />;
  // eslint-disable-next-line @next/next/no-img-element -- an object URL, which next/image can't optimise
  return <img src={url} alt={name} className="size-24 rounded-card object-cover shadow-[inset_0_0_0_1px_var(--line)]" />;
}
