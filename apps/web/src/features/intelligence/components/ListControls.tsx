"use client";

import type { IntelligenceBranch } from "@marunthagam/api-client";
import { SearchInput, Segmented, Select } from "@marunthagam/ui";
import { MIN_SEARCH } from "@/features/catalog/utils";
import { ALL } from "../utils";

type Props = {
  search: string;
  onSearch: (v: string) => void;
  placeholder: string;
  branch: string;
  onBranch: (v: string) => void;
  branches?: IntelligenceBranch[];
  flag: string;
  onFlag: (v: string) => void;
  options: { value: string; label: string }[];
  flagLabel: string;
  action?: React.ReactNode;
};

/** Search, branch and flag: the same row on the three tabs. */
export function ListControls({ search, onSearch, placeholder, branch, onBranch, branches, flag, onFlag, options, flagLabel, action }: Props) {
  const short = search.trim().length > 0 && search.trim().length < MIN_SEARCH;
  return (
    <div className="flex flex-col gap-3">
      <div className="flex flex-wrap items-center gap-2">
        <div className="min-w-[220px] flex-1">
          <SearchInput value={search} onChange={onSearch} placeholder={placeholder} label={placeholder} data-testid="intel-search" />
        </div>
        {(branches?.length ?? 0) > 1 && (
          <Select value={branch} onValueChange={onBranch} aria-label="Branch" options={[{ value: ALL, label: "All branches" }, ...(branches ?? []).map((b) => ({ value: b.id ?? "", label: b.name ?? "" }))]} />
        )}
        {action}
      </div>
      {short && <p className="text-[12.5px] text-ink-3">Type at least {MIN_SEARCH} letters to search.</p>}
      <div className="max-w-full overflow-x-auto">
        <Segmented aria-label={flagLabel} value={flag} onValueChange={onFlag} options={options} />
      </div>
    </div>
  );
}
