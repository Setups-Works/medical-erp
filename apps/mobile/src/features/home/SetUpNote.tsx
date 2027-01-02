import { useQuery } from "@tanstack/react-query";
import { useAccess } from "@/access/queries";
import { api } from "@/api/client";
import { Callout } from "@/ui";

/** A new business has no company or branch yet, so nothing works. Until Set up my shop is in the app, this says where to go. */
export function SetUpNote() {
  const mayLook = useAccess().has("tenancy.onboarding.view");
  const setUp = useQuery({ queryKey: ["onboarding"], enabled: mayLook, queryFn: () => api.get("/api/v1/onboarding"), staleTime: 60_000 });
  if (setUp.data?.live !== false) return null;
  return (
    <Callout title="Your shop is not set up yet">Add your company, licence and branch in Marunthagam on the web. Sign in there with the same email and password.</Callout>
  );
}
