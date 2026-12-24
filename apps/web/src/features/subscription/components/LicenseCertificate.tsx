"use client";

import { useQuery } from "@tanstack/react-query";
import { formatDate } from "@marunthagam/ui";
import { deviceBridge } from "@/lib/desktopDevice";
import { verifyLicenseCertificate } from "@/lib/licenseCertificate";
import { keys } from "@/lib/query/keys";
import { useSessionUser } from "@/lib/session";

/** LIC-04: says when the signed certificate checks out, from the server's answer or the copy this computer kept. */
export function LicenseCertificate({ certificate }: { certificate?: string | null }) {
  const tenantId = useSessionUser()?.tenantId;
  const checked = useQuery({
    queryKey: [...keys.license.state, "certificate", certificate ?? "stored"],
    enabled: !!tenantId,
    networkMode: "always",
    queryFn: async () => {
      const jws = certificate ?? (await deviceBridge()?.license?.get());
      return jws && tenantId ? verifyLicenseCertificate(jws, tenantId) : null;
    },
  });
  if (!checked.data) return null;
  return (
    <p className="text-[12.5px] text-ink-3" data-testid="license-certificate">
      Signed certificate checked. Valid offline until {formatDate(new Date(checked.data.exp * 1000).toISOString())}.
    </p>
  );
}
