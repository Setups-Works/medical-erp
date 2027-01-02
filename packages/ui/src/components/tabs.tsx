"use client";

import * as T from "@radix-ui/react-tabs";
import { forwardRef } from "react";
import { cn } from "../cn";

export const Tabs = T.Root;

/**
 * Tab strip: hairline underline, the active tab in ink. ← / → move, Home / End jump (Radix roving focus). The line is a
 * shadow the active tab draws over: hanging the tabs over a real border made them 1 px too tall for a strip that scrolls
 * sideways, and the browser added an up-and-down scrollbar.
 */
export const TabsList = forwardRef<HTMLDivElement, T.TabsListProps>(function TabsList({ className, ...props }, ref) {
  return <T.List ref={ref} className={cn("flex gap-1 overflow-x-auto overflow-y-hidden shadow-[inset_0_-1px_0_var(--line)] [scrollbar-width:none]", className)} {...props} />;
});

export const TabsTrigger = forwardRef<HTMLButtonElement, T.TabsTriggerProps>(function TabsTrigger({ className, ...props }, ref) {
  return (
    <T.Trigger
      ref={ref}
      className={cn(
        "h-9 shrink-0 border-b-2 border-transparent px-3 text-[13.5px] text-ink-3 hover:text-ink focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring data-[state=active]:border-ink data-[state=active]:font-medium data-[state=active]:text-ink pointer-coarse:h-11",
        className,
      )}
      {...props}
    />
  );
});

export const TabsContent = forwardRef<HTMLDivElement, T.TabsContentProps>(function TabsContent({ className, ...props }, ref) {
  return <T.Content ref={ref} className={cn("pt-4 outline-none", className)} {...props} />;
});
