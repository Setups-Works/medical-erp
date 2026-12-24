"use client";

import { useRef, useState } from "react";
import { Button, Callout, Input } from "@marunthagam/ui";
import { photoBatchProblem } from "../imageUtils";

/**
 * Photos picked on the Add medicine form (CAT-13). A medicine has no id until it is saved, so the files wait here and
 * are uploaded right after the save. Type, size and count are checked now with the limits the API gave; the API checks
 * the bytes again.
 */
export function StagedPhotos({ files, onChange, maxPerItem, maxBytes }: { files: File[]; onChange: (files: File[]) => void; maxPerItem: number; maxBytes: number }) {
  const input = useRef<HTMLInputElement>(null);
  const [problem, setProblem] = useState<string | null>(null);

  const pick = (list: FileList | null) => {
    const picked = [...(list ?? [])];
    if (input.current) input.current.value = "";
    if (picked.length === 0) return;
    const bad = photoBatchProblem(picked, files.length, maxPerItem, maxBytes);
    setProblem(bad);
    if (!bad) onChange([...files, ...picked]);
  };

  return (
    <div className="flex flex-col gap-2" data-testid="staged-photos">
      <div className="flex flex-wrap items-center gap-3">
        <Input ref={input} type="file" accept="image/jpeg,image/png" multiple className="hidden" onChange={(e) => pick(e.target.files)} data-testid="staged-photo-input" />
        <Button variant="outline" size="sm" disabled={files.length >= maxPerItem} onClick={() => input.current?.click()}>
          Add photo
        </Button>
        <span className="text-[12.5px] text-ink-3">
          {files.length} of {maxPerItem}. JPEG or PNG. Saved with the medicine.
        </span>
      </div>
      {problem && <Callout tone="critical">{problem}</Callout>}
      {files.length > 0 && (
        <ul className="flex flex-col gap-1">
          {files.map((f, i) => (
            <li key={`${f.name}-${i}`} className="flex items-center gap-2 text-[13px] text-ink">
              <span className="truncate">{f.name}</span>
              <Button variant="ghost" size="sm" onClick={() => onChange(files.filter((_, j) => j !== i))} aria-label={`Remove ${f.name}`}>
                Remove
              </Button>
            </li>
          ))}
        </ul>
      )}
    </div>
  );
}
