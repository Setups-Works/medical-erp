/* global jest, Buffer */
// The phone's own parts that Jest does not have, for every test. Real SQL on Node's own SQLite; `mockPhone.cipher` says whether this is our
// own build (encrypted) or Expo Go (not). Files stay when a test loads the app again, as on a phone when the app is closed.
const mockPhone = (globalThis.mockPhone ??= { cipher: true, files: new Map(), network: new Set() });

jest.mock("expo-crypto", () => {
  const { webcrypto } = require("node:crypto");
  const fill = (a) => webcrypto.getRandomValues(a);
  return { getRandomValues: fill, getRandomBytesAsync: async (n) => fill(new Uint8Array(n)) };
});

jest.mock("expo-network", () => ({
  addNetworkStateListener: (f) => {
    mockPhone.network.add(f);
    return { remove: () => mockPhone.network.delete(f) };
  },
}));

jest.mock("expo-sqlite", () => {
  const { DatabaseSync } = require("node:sqlite");
  return {
    openDatabaseAsync: async (name) => {
      const inMemory = name === ":memory:";
      if (!inMemory && !mockPhone.files.has(name)) mockPhone.files.set(name, { db: new DatabaseSync(":memory:"), key: null });
      const file = inMemory ? { db: new DatabaseSync(":memory:"), key: null } : mockPhone.files.get(name);
      const flat = (p) => (p.length === 1 && Array.isArray(p[0]) ? p[0] : p);
      return {
        execAsync: async (sql) => {
          const key = /pragma key = "x'(\w+)'"/.exec(sql)?.[1];
          if (key) file.key ??= key;
          if (file.damaged || (key && key !== file.key)) throw new Error("Error code 26: file is not a database");
          file.db.exec(sql);
        },
        runAsync: async (sql, ...p) => file.db.prepare(sql).run(...flat(p)),
        getAllAsync: async (sql, ...p) => file.db.prepare(sql).all(...flat(p)),
        getFirstAsync: async (sql, ...p) => (sql.includes("cipher_version") ? (mockPhone.cipher ? { cipher_version: "4" } : null) : (file.db.prepare(sql).get(...flat(p)) ?? null)),
        closeAsync: async () => undefined,
      };
    },
  };
});

// Bluetooth, camera, printing, files and sharing. A test reads and sets them through `mockPhone`.
Object.assign(mockPhone, { bluetooth: null, camera: { granted: true, canAskAgain: true }, scan: null, paper: new Map(), printed: [], shared: [], print: null });

jest.mock("react-native-ble-manager", () => ({ __esModule: true, default: new Proxy({}, { get: (_, name) => mockPhone.bluetooth[name] }) }));

jest.mock("expo-camera", () => {
  const React = require("react");
  const { View } = require("react-native");
  return {
    CameraView: (props) => {
      mockPhone.scan = props;
      React.useImperativeHandle(props.ref, () => ({
        takePictureAsync: async () => {
          mockPhone.paper.set("file:///cache/Camera/1.jpg", "a photo");
          return { uri: "file:///cache/Camera/1.jpg" };
        },
      }));
      return React.createElement(View, { testID: "camera", torch: props.enableTorch });
    },
    useCameraPermissions: () => {
      const [answer, set] = React.useState(mockPhone.camera);
      const check = React.useCallback(async () => set(mockPhone.camera), []);
      return [answer, mockPhone.ask ?? check, check];
    },
  };
});

jest.mock("expo-print", () => ({
  printAsync: async (options) => {
    if (mockPhone.print) throw mockPhone.print;
    mockPhone.printed.push({ ...options, file: options.uri && mockPhone.paper.get(options.uri) });
  },
}));

jest.mock("expo-sharing", () => ({
  isAvailableAsync: async () => true,
  shareAsync: async (uri, options) => void mockPhone.shared.push({ uri, options, file: mockPhone.paper.get(uri) }),
}));

jest.mock("expo-file-system", () => {
  class Directory {
    constructor(...parts) {
      this.uri = parts.join("/");
    }
    get exists() {
      return [...mockPhone.paper.keys()].some((k) => k.startsWith(`${this.uri}/`));
    }
    delete() {
      for (const k of mockPhone.paper.keys()) if (k.startsWith(`${this.uri}/`)) mockPhone.paper.delete(k);
    }
  }
  class File {
    constructor(folder, name) {
      this.uri = name === undefined ? folder : `${folder.uri}/${name}`;
    }
    /** What the person chose, set by a test: `{ uri, text }`. Nothing set means they closed the picker. */
    static async pickFileAsync(options) {
      mockPhone.asked = options;
      if (!mockPhone.pick) return { canceled: true, result: null };
      mockPhone.paper.set(mockPhone.pick.uri, mockPhone.pick.text);
      return { canceled: false, result: new File(mockPhone.pick.uri) };
    }
    get name() {
      return this.uri.split("/").pop();
    }
    get size() {
      return mockPhone.paper.get(this.uri)?.length ?? 0;
    }
    get type() {
      return "";
    }
    async bytes() {
      return new Uint8Array(Buffer.from(mockPhone.paper.get(this.uri) ?? ""));
    }
    delete() {
      mockPhone.paper.delete(this.uri);
    }
    create() {
      mockPhone.paper.set(this.uri, "");
    }
    write(text, { encoding }) {
      mockPhone.paper.set(this.uri, Buffer.from(text, encoding).toString("latin1"));
    }
  }
  return { Directory, File, Paths: { cache: "file:///cache" } };
});

// Push. `mockPhone.expoGo` says whether the app runs in Expo Go; `tap(link)` is a tap on a push, `started` the one that opened the app.
Object.assign(mockPhone, { expoGo: false, push: null });
mockPhone.newPush = (given = {}) => {
  const listeners = { address: new Set(), tap: new Set() };
  const response = (link) => ({ notification: { request: { content: { data: { link } } } } });
  const add = (set) => (f) => {
    set.add(f);
    return { remove: () => set.delete(f) };
  };
  mockPhone.push = {
    permission: { granted: false, canAskAgain: true },
    answer: { granted: true, canAskAgain: true },
    token: "ExponentPushToken[phone-one-1]",
    started: null,
    stopped: 0,
    asked: 0,
    addAddress: add(listeners.address),
    addTap: add(listeners.tap),
    response,
    tap: (link) => listeners.tap.forEach((f) => f(response(link))),
    moved: (token) => {
      mockPhone.push.token = token;
      listeners.address.forEach((f) => f({ type: "ios", data: "x" }));
    },
    ...given,
  };
  return mockPhone.push;
};
mockPhone.newPush();

jest.mock("expo", () => ({ ...jest.requireActual("expo"), isRunningInExpoGo: () => mockPhone.expoGo }));

jest.mock("expo-notifications", () => {
  if (mockPhone.expoGo) throw new Error("removed from Expo Go");
  const p = () => mockPhone.push;
  return {
    AndroidImportance: { HIGH: 6 },
    getPermissionsAsync: async () => p().permission,
    requestPermissionsAsync: async () => {
      p().asked++;
      return (p().permission = p().answer);
    },
    setNotificationChannelAsync: async () => null,
    getExpoPushTokenAsync: async () => ({ type: "expo", data: p().token }),
    addPushTokenListener: (f) => p().addAddress(f),
    setNotificationHandler: () => undefined,
    getLastNotificationResponse: () => p().started && p().response(p().started),
    clearLastNotificationResponse: () => void (p().started = null),
    addNotificationResponseReceivedListener: (f) => p().addTap(f),
    dismissAllNotificationsAsync: async () => undefined,
    setAutoServerRegistrationEnabledAsync: async () => undefined,
    unregisterForNotificationsAsync: async () => void p().stopped++,
  };
});

// React Native's own, which Node does not have.
globalThis.FileReader ??= class {
  readAsDataURL(blob) {
    blob.arrayBuffer().then((b) => {
      this.result = `data:;base64,${Buffer.from(b).toString("base64")}`;
      this.onload();
    }, this.onerror);
  }
};
