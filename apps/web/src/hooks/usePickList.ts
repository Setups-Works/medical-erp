"use client";

import { keepPreviousData, useInfiniteQuery } from "@tanstack/react-query";
import { searchTerm } from "@/features/catalog/utils";
import { useDebouncedValue } from "./useDebouncedValue";

const PAGE_SIZE = 50;

type Page<T> = { items?: T[]; page?: number; totalPages?: number };

/** What `SearchPicker` needs to list everything before anything is typed. */
export type Browse = {
  /** The list answers what is typed now, not what was typed a moment ago: Enter may pick from it. */
  settled: boolean;
  hasMore?: boolean;
  loadingMore?: boolean;
  loadMore?: () => void;
};

/**
 * A list to choose from (customers, suppliers, companies): everyone until something is typed, then who matches, a page more
 * each time the person scrolls to the end. The API searches from two letters; one letter brings the names starting with it to
 * the top of what is already here.
 */
export function usePickList<T extends { name?: string }>({ key, text, fetchPage }: { key: readonly unknown[]; text: string; fetchPage: (q: string | undefined, page: number, size: number) => Promise<Page<T>> }) {
  const q = searchTerm(useDebouncedValue(text));
  const list = useInfiniteQuery({
    queryKey: [...key, q ?? ""],
    queryFn: ({ pageParam }) => fetchPage(q, pageParam, PAGE_SIZE),
    initialPageParam: 0,
    getNextPageParam: (last, all) => (all.length < (last.totalPages ?? 0) ? all.length : undefined),
    placeholderData: keepPreviousData,
  });
  const { isFetching, isPending, isError, isSuccess, isPlaceholderData, error } = list;
  const all = list.data?.pages.flatMap((p) => p.items ?? []);
  const letter = q ? "" : text.trim().toLowerCase();
  const starts = (row: T) => (row.name ?? "").toLowerCase().startsWith(letter);
  const items = letter && all ? [...all.filter(starts), ...all.filter((r) => !starts(r))] : all;
  const browse: Browse = {
    settled: searchTerm(text) === q && !isPlaceholderData,
    hasMore: list.hasNextPage,
    loadingMore: list.isFetchingNextPage,
    loadMore: () => void (list.hasNextPage && !isFetching && list.fetchNextPage()),
  };
  return { data: items && { items }, isFetching, isPending, isError, isSuccess, error, browse };
}
