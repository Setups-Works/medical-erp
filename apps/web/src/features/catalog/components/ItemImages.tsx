"use client";

import { useRef, useState } from "react";
import { Button, Callout, Card, Input, Skeleton } from "@marunthagam/ui";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { photoBatchProblem } from "../imageUtils";
import { useAddItemImage, useItemImages, useRemoveItemImage } from "../imageQueries";
import { ItemImageThumb } from "./ItemImageThumb";

/**
 * The photos of one medicine (CAT-13): the main photo first, JPEG or PNG, with the limits the API tells (count and
 * size). Adding and removing need catalog.item.manage; the API checks every call and the bytes (not the file name).
 */
export function ItemImages({ id }: { id: string }) {
  const permissions = usePermissions();
  const canManage = permissions.has("catalog.item.manage");
  const images = useItemImages(id);
  const add = useAddItemImage();
  const remove = useRemoveItemImage();
  const input = useRef<HTMLInputElement>(null);
  const [message, setMessage] = useState<string | null>(null);

  const rows = images.data?.images ?? [];
  const maxPerItem = images.data?.maxPerItem ?? 0;
  const maxBytes = images.data?.maxBytes ?? 0;

  const pick = async (files: FileList | null) => {
    setMessage(null);
    const picked = [...(files ?? [])];
    if (input.current) input.current.value = "";
    if (picked.length === 0) return;
    const problem = photoBatchProblem(picked, rows.length, maxPerItem, maxBytes);
    if (problem) return setMessage(problem);
    for (const file of picked) {
      try {
        await add.mutateAsync({ itemId: id, file });
      } catch (e) {
        return setMessage(problemMessage(e, `Couldn't add ${file.name}.`));
      }
    }
  };

  if (images.isPending) return <Skeleton className="h-28 rounded-card" />;
  if (images.isError) return <Callout tone="critical">{problemMessage(images.error, "Couldn't load the photos.")}</Callout>;
  if (rows.length === 0 && !canManage) return null;

  return (
    <Card className="flex flex-col gap-3" data-testid="item-images">
      <div className="flex flex-wrap items-center gap-3">
        <h2 className="text-[13.5px] font-medium text-ink">Photos</h2>
        <span className="text-[12.5px] text-ink-3">
          {rows.length} of {maxPerItem}
        </span>
        {canManage && (
          <>
            <Input ref={input} type="file" accept="image/jpeg,image/png" multiple className="hidden" onChange={(e) => void pick(e.target.files)} data-testid="photo-input" />
            <Button variant="outline" size="sm" className="ml-auto" disabled={rows.length >= maxPerItem} loading={add.isPending} onClick={() => input.current?.click()} data-testid="add-photo">
              Add photo
            </Button>
          </>
        )}
      </div>
      {message && <Callout tone="critical">{message}</Callout>}
      {rows.length === 0 ? (
        <p className="text-[13px] text-ink-3">No photos yet. JPEG or PNG.</p>
      ) : (
        <ul className="flex flex-wrap gap-3" data-testid="photo-list">
          {rows.map((r, i) => (
            <li key={r.id} className="flex flex-col items-start gap-1">
              <ItemImageThumb itemId={id} imageId={r.id ?? ""} name={r.name ?? "Photo"} />
              <span className="text-[12px] text-ink-3">{i === 0 ? "Main photo" : `Photo ${i + 1}`}</span>
              {canManage && (
                <Button variant="ghost" size="sm" onClick={() => remove.mutate({ itemId: id, imageId: r.id ?? "" })} aria-label={`Remove ${r.name}`}>
                  Remove
                </Button>
              )}
            </li>
          ))}
        </ul>
      )}
    </Card>
  );
}
