import { Button } from "@marunthagam/ui";
import { DashCard } from "@/features/dashboard/components/DashCard";
import type { PhoneAlertState } from "../usePhoneAlerts";

const WORDS: Record<PhoneAlertState, string> = {
  on: "On. New alerts and requests show on this phone while Marunthagam stays open, also in the background.",
  off: "Get a notification on this phone for new alerts and requests while Marunthagam stays open.",
  blocked: "Notifications are blocked for Marunthagam. Allow them in your browser's site settings, then come back.",
  unsupported: "This browser can't show notifications here. On an iPhone, add this page to the Home screen first.",
};

/** The choice to be told on this phone (MOB-01). */
export function PhoneAlertsCard({ state, onOn, onOff }: { state: PhoneAlertState; onOn: () => void; onOff: () => void }) {
  return (
    <DashCard title="Alerts on this phone" data-testid="owner-phone-alerts">
      <p className="text-[13px] text-ink-3" role="status">{WORDS[state]}</p>
      {(state === "off" || state === "on") && (
        <div className="mt-3">
          <Button variant={state === "off" ? "default" : "outline"} size="sm" onClick={state === "off" ? onOn : onOff} data-testid="owner-phone-toggle">
            {state === "off" ? "Turn on" : "Turn off"}
          </Button>
        </div>
      )}
      <p className="mt-3 text-[12px] text-ink-4">To open this like an app, use your browser&rsquo;s &ldquo;Add to Home screen&rdquo;.</p>
    </DashCard>
  );
}
