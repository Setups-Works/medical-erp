import * as LocalAuthentication from "expo-local-authentication";

/** Is a fingerprint or face set up on this phone? */
export async function canUseBiometrics(): Promise<boolean> {
  try {
    return (await LocalAuthentication.hasHardwareAsync()) && (await LocalAuthentication.isEnrolledAsync());
  } catch {
    return false;
  }
}

/**
 * Asks the phone. Never the phone's own PIN: in a shop several people may know it, and our password is the other way in. Expo Go on an
 * iPhone has no Face ID, so there this answers false.
 */
export async function askBiometrics(): Promise<boolean> {
  try {
    const answer = await LocalAuthentication.authenticateAsync({ promptMessage: "Unlock Marunthagam", cancelLabel: "Use password", fallbackLabel: "", disableDeviceFallback: true });
    return answer.success;
  } catch {
    return false;
  }
}
