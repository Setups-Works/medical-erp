import { router } from "expo-router";
import { useAccess } from "@/access/queries";
import { useChecklist } from "@/features/setup/queries";
import { firstPage, STEPS, stepOf } from "@/features/setup/steps";
import { Callout, Card, ListRow } from "@/ui";

/** A new business has no company or branch yet, so nothing works. Until it is live, this leads to Set up my shop, or says who can do it. */
export function SetUpNote() {
  const { has } = useAccess();
  const { data } = useChecklist(has("tenancy.onboarding.view"));
  if (data?.live !== false) return null;
  if (!has("tenancy.onboarding.manage")) return <Callout title="Your shop is not set up yet">Ask the business owner to finish Set up my shop.</Callout>;
  const at = stepOf(firstPage(data));
  return (
    <Card list>
      <ListRow icon="store" title="Set up my shop" sub={`Step ${at + 1} of ${STEPS.length}: ${STEPS[at]!.title}`} onPress={() => router.navigate("/setup")} />
    </Card>
  );
}
