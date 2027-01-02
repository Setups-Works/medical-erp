import type { PermissionResponse } from "expo-camera";
import { Linking } from "react-native";
import { Button, Callout, type IconName } from "@/ui";

/** Asks for the camera when it is used. After a no the phone asks nothing more, so then it leads to the phone's settings. */
export function CameraPermission({ permission, ask, why, otherwise, icon }: { permission: PermissionResponse | null; ask: () => Promise<unknown>; why: string; /** What works without it, such as "type the code below". */ otherwise: string; icon: IconName }) {
  if (!permission || permission.granted) return null;
  return permission.canAskAgain ? (
    <>
      <Callout>{why}</Callout>
      <Button block icon={icon} title="Use the camera" onPress={() => void ask()} />
    </>
  ) : (
    <>
      <Callout tone="warning">{`Marunthagam may not use the camera. Allow it in the phone's settings, or ${otherwise}.`}</Callout>
      <Button block variant="outline" title="Open settings" onPress={() => void Linking.openSettings()} />
    </>
  );
}
