import { Redirect } from "expo-router";

// `__DEV__` is false in a store build, so Metro drops the require and the kit is not in the app at all.
// eslint-disable-next-line @typescript-eslint/no-require-imports
const KitScreen = __DEV__ ? (require("@/features/kit/KitScreen") as typeof import("@/features/kit/KitScreen")).KitScreen : null;

export default function Kit() {
  return KitScreen ? <KitScreen /> : <Redirect href="/" />;
}
