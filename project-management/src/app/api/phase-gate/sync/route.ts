import { requireAdmin, route } from "@/lib/api";
import { publish } from "@/lib/events";
import { syncFeatures } from "@/lib/feature-sync";

/**
 * Moves to Done every feature card whose pages are all Completed (same rule as `agent-task sync-features`).
 * Safe to repeat; it only moves cards forward. Admin only (Nitheesh), like the CLI command.
 */
export const POST = route(async (_req, { session }) => {
  requireAdmin(session);
  const moved = await syncFeatures(session.uid);
  publish({ type: "product.changed", actor: session.uid });
  return { ok: true, moved: moved.map((m) => ({ number: m.number, featureId: m.featureId })) };
});
