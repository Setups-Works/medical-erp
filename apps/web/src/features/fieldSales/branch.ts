import type { FieldMe } from "@marunthagam/api-client";

/** The branch the orders go to: the one picked in the top bar when this person works there, else their first. */
export const workBranch = (me: FieldMe, picked: string | undefined) => (me.branches?.find((b) => b.id === picked) ?? me.branches?.[0])?.id;
