"use client";

import Link from "next/link";
import { useRouter } from "next/navigation";
import { useState } from "react";
import { Button, Callout, Icon } from "@marunthagam/ui";
import { problemMessage } from "@/lib/problem";
import { CashDrawerNote, PrintTest, ScanTest } from "@/features/devices/components/HardwareChecks";
import { DeviceRegisterForm } from "@/features/devices/components/DeviceRegisterForm";
import { CountersCard } from "@/features/devices/components/CountersCard";
import { DeviceRow } from "@/features/devices/components/DeviceRow";
import { PrinterProfilesCard } from "@/features/devices/components/PrinterProfilesCard";
import { useCounters, useDeviceOptions, useDevices } from "@/features/devices/queries";
import { useChecklist, useSkipStep } from "../queries";
import { useGoNext } from "../useGoNext";
import { nextRoute } from "../utils";
import { StepFrame } from "./StepFrame";

/** /onboarding/devices (AUT-11): register counters to a branch and test the scanner and printer from the browser. Optional. */
export function DevicesStep() {
  const options = useDeviceOptions();
  const devices = useDevices();
  const counters = useCounters();
  const checklist = useChecklist();
  const skip = useSkipStep();
  const goNext = useGoNext("DEVICES");
  const router = useRouter();
  const [adding, setAdding] = useState(false);
  const list = devices.data?.items ?? [];
  const branches = options.data?.branches ?? [];
  const step = checklist.data?.steps?.find((s) => s.code === "DEVICES");
  const canSkip = list.length === 0 && step?.status === "TODO" && !checklist.data?.live;
  const showForm = branches.length > 0 && (adding || (devices.isSuccess && list.length === 0));

  return (
    <StepFrame
      code="DEVICES"
      loading={options.isPending || devices.isPending}
      loadError={options.error ?? devices.error}
      onRetry={() => void Promise.all([options.refetch(), devices.refetch()])}
    >
      <div className="flex flex-col gap-6">
        <Callout tone="info">
          The Marunthagam desktop app isn't released yet. Until it is, billing runs in the browser and the checks below use your browser.
        </Callout>

        {branches.length === 0 ? (
          <Callout tone="warning">
            Add a branch first: each device belongs to one branch.{" "}
            <Link href="/onboarding/branches/" className="underline underline-offset-2">
              Go to branches
            </Link>
          </Callout>
        ) : (
          <p className="text-[13.5px] text-ink-2">Give each billing counter a name so its bills and stock movements can be traced back to it.</p>
        )}

        {list.length > 0 && (
          <ul className="flex flex-col divide-y divide-line rounded-tile shadow-[inset_0_0_0_1px_var(--line)]" data-testid="device-list">
            {list.map((d) => (
              <DeviceRow key={d.id} device={d} counters={counters.data?.items ?? []} onReload={() => void Promise.all([devices.refetch(), counters.refetch()])} />
            ))}
          </ul>
        )}

        {showForm && options.data ? (
          <DeviceRegisterForm key={list.length} options={options.data} onDone={() => setAdding(false)} onCancel={list.length > 0 ? () => setAdding(false) : undefined} />
        ) : null}

        {options.data && (
          <div className="grid gap-6 border-t border-line pt-5 lg:grid-cols-2">
            <PrinterProfilesCard options={options.data} />
            <CountersCard options={options.data} />
          </div>
        )}
        <p className="text-[12.5px] text-ink-3" data-testid="desktop-note">
          Printing without a dialog and opening the cash drawer work in the desktop app. In a browser, bills print through the browser&rsquo;s own print window.
        </p>

        <div className="grid gap-6 border-t border-line pt-5 lg:grid-cols-3">
          <ScanTest />
          <PrintTest />
          <CashDrawerNote />
        </div>

        {skip.isError && <Callout tone="critical">{problemMessage(skip.error, "Couldn't skip this step.")}</Callout>}
        <div className="flex flex-wrap items-center gap-2 border-t border-line pt-4">
          {!showForm && branches.length > 0 && (
            <Button variant="outline" onClick={() => setAdding(true)}>
              <Icon name="monitor" />
              Register another device
            </Button>
          )}
          <div className="ml-auto flex items-center gap-2">
            {canSkip && (
              <Button variant="ghost" loading={skip.isPending} onClick={() => skip.mutate("DEVICES", { onSuccess: (cl) => router.push(nextRoute(cl, "DEVICES")) })} data-testid="devices-skip">
                Skip for now
              </Button>
            )}
            {list.length > 0 && (
              <Button onClick={() => void goNext()} data-testid="step-save">
                Continue
                <Icon name="arrow-right" />
              </Button>
            )}
          </div>
        </div>
      </div>
    </StepFrame>
  );
}
