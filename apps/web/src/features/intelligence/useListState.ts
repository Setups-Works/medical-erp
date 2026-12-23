"use client";

import { useEffect, useState } from "react";
import { searchTerm } from "@/features/catalog/utils";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { ALL } from "./utils";

/** Search, branch, flag and page of one tab; any change goes back to the first page. */
export function useListState() {
  const [search, setSearch] = useState("");
  const [branch, setBranch] = useState(ALL);
  const [flag, setFlag] = useState(ALL);
  const [page, setPage] = useState(0);
  const q = searchTerm(useDebouncedValue(search));
  useEffect(() => setPage(0), [q, branch, flag]);
  return { search, setSearch, branch, setBranch, flag, setFlag, page, setPage, q, branchId: branch === ALL ? undefined : branch, chosen: flag === ALL ? undefined : flag };
}
