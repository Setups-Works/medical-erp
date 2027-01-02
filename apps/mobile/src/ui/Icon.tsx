import type { LucideIcon } from "lucide-react-native";
import AlertTriangle from "lucide-react-native/icons/triangle-alert";
import ArrowLeft from "lucide-react-native/icons/arrow-left";
import BarChart from "lucide-react-native/icons/chart-column";
import Bell from "lucide-react-native/icons/bell";
import Boxes from "lucide-react-native/icons/boxes";
import Check from "lucide-react-native/icons/check";
import CheckCircle from "lucide-react-native/icons/circle-check";
import ChevronDown from "lucide-react-native/icons/chevron-down";
import ChevronRight from "lucide-react-native/icons/chevron-right";
import CreditCard from "lucide-react-native/icons/credit-card";
import Eye from "lucide-react-native/icons/eye";
import EyeOff from "lucide-react-native/icons/eye-off";
import Fingerprint from "lucide-react-native/icons/fingerprint-pattern";
import Info from "lucide-react-native/icons/info";
import LayoutDashboard from "lucide-react-native/icons/layout-dashboard";
import Languages from "lucide-react-native/icons/languages";
import Lock from "lucide-react-native/icons/lock";
import LogOut from "lucide-react-native/icons/log-out";
import Menu from "lucide-react-native/icons/menu";
import Monitor from "lucide-react-native/icons/monitor";
import Minus from "lucide-react-native/icons/minus";
import Pill from "lucide-react-native/icons/pill";
import Plus from "lucide-react-native/icons/plus";
import Printer from "lucide-react-native/icons/printer";
import Receipt from "lucide-react-native/icons/receipt";
import Scan from "lucide-react-native/icons/scan-line";
import Search from "lucide-react-native/icons/search";
import ShoppingCart from "lucide-react-native/icons/shopping-cart";
import Smartphone from "lucide-react-native/icons/smartphone";
import Store from "lucide-react-native/icons/store";
import Sun from "lucide-react-native/icons/sun-moon";
import Truck from "lucide-react-native/icons/truck";
import Upload from "lucide-react-native/icons/upload";
import User from "lucide-react-native/icons/user-round";
import Users from "lucide-react-native/icons/users";
import X from "lucide-react-native/icons/x";
import XCircle from "lucide-react-native/icons/circle-x";
import BadgeCheck from "lucide-react-native/icons/badge-check";
import Building from "lucide-react-native/icons/building-2";
import Camera from "lucide-react-native/icons/camera";
import Calendar from "lucide-react-native/icons/calendar-check";
import Clipboard from "lucide-react-native/icons/clipboard-check";
import FileText from "lucide-react-native/icons/file-text";
import License from "lucide-react-native/icons/file-badge";
import Package from "lucide-react-native/icons/package";
import Return from "lucide-react-native/icons/undo-2";
import Route from "lucide-react-native/icons/route";
import Rocket from "lucide-react-native/icons/rocket";
import Rupee from "lucide-react-native/icons/indian-rupee";
import { type ColorName, useTheme } from "@/theme/ThemeProvider";

/**
 * Icons by name: lucide only, and the same names as the web's <Icon>. Add one here when you need it, imported from its
 * own file: the package's main entry would put every lucide icon in the app.
 */
const ICONS = {
  alert: AlertTriangle,
  "arrow-left": ArrowLeft,
  "bar-chart": BarChart,
  bell: Bell,
  boxes: Boxes,
  check: Check,
  "check-circle": CheckCircle,
  "chevron-down": ChevronDown,
  "chevron-right": ChevronRight,
  "credit-card": CreditCard,
  eye: Eye,
  "eye-off": EyeOff,
  fingerprint: Fingerprint,
  info: Info,
  "layout-dashboard": LayoutDashboard,
  languages: Languages,
  lock: Lock,
  "log-out": LogOut,
  menu: Menu,
  minus: Minus,
  monitor: Monitor,
  pill: Pill,
  plus: Plus,
  printer: Printer,
  receipt: Receipt,
  scan: Scan,
  search: Search,
  "shopping-cart": ShoppingCart,
  smartphone: Smartphone,
  store: Store,
  "sun-moon": Sun,
  truck: Truck,
  upload: Upload,
  user: User,
  users: Users,
  x: X,
  "x-circle": XCircle,
  "badge-check": BadgeCheck,
  building: Building,
  calendar: Calendar,
  camera: Camera,
  clipboard: Clipboard,
  file: FileText,
  licence: License,
  package: Package,
  "return": Return,
  route: Route,
  rocket: Rocket,
  rupee: Rupee,
} satisfies Record<string, LucideIcon>;

export type IconName = keyof typeof ICONS;

/** Decoration for the text or label beside it, so screen readers skip it. */
export function Icon({ name, size = 18, color = "ink2" }: { name: IconName; size?: number; color?: ColorName }) {
  const { colors } = useTheme();
  const Glyph = ICONS[name];
  return <Glyph size={size} color={colors[color]} strokeWidth={1.7} accessible={false} aria-hidden />;
}
