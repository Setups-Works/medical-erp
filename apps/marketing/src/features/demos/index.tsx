import { DashboardDemo } from "./DashboardDemo";
import { ExpiryShelf } from "./ExpiryShelf";
import { GstSplit } from "./GstSplit";
import { ImportDemo } from "./ImportDemo";
import { KeyboardMap } from "./KeyboardMap";
import { OfflineDemo } from "./OfflineDemo";
import { PostingDemo } from "./PostingDemo";
import { RefillDemo } from "./RefillDemo";
import { RolesDemo } from "./RolesDemo";
import { SaltFinder } from "./SaltFinder";
import { ScheduleDemo } from "./ScheduleDemo";
import { SchemeDemo } from "./SchemeDemo";

/** The interactive piece of each module page, by module slug (content/modules.ts). */
export const demoFor: Record<string, React.ComponentType> = {
  billing: KeyboardMap,
  inventory: ExpiryShelf,
  purchase: ImportDemo,
  catalogue: SaltFinder,
  wholesale: SchemeDemo,
  gst: GstSplit,
  accounting: PostingDemo,
  compliance: ScheduleDemo,
  customers: RefillDemo,
  reports: DashboardDemo,
  administration: RolesDemo,
  "offline-desktop": OfflineDemo,
};
