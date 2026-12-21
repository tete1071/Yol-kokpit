const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_123";
const BOB_UID = "bob_456";

const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function validConfig(uid, ts) {
  return {
    userId: uid,
    speedUnit: "KMH",
    speedLimitValue: 120,
    hapticWarningEnabled: true,
    keepScreenOn: true,
    dayModeEnabled: false,
    autoRecordOnCarConnect: true,
    gaugeStyle: "SPORT",
    clusterTheme: "DYNAMIC",
    clusterLayoutMode: "CLASSIC_CENTER",
    driveProfile: "PERFORMANCE",
    bestZeroToHundredMs: 7450,
    allTimeTopSpeedMps: 38.5,
    driverName: "Hakan",
    hasSeenWelcomePrompt: true,
    assistantVoiceEnabled: true,
    assistantCommentaryEnabled: true,
    humorLevel: "WITTY",
    homeLabel: "Ev",
    homeAddress: "Kadikoy",
    workLabel: "Is",
    workAddress: "Levent",
    favLabel: "Favori",
    favAddress: "",
    createdAt: ts,
    updatedAt: ts,
  };
}

function validTrip(uid, startTimeMs, ts) {
  return {
    userId: uid,
    title: "Aksam Surusu",
    startTimeMs,
    endTimeMs: startTimeMs + 600000,
    durationSeconds: 600,
    distanceMeters: 8420.5,
    avgSpeedMps: 14.0,
    maxSpeedMps: 27.2,
    maxSlopePercent: 5.5,
    elevationGainMeters: 42.0,
    hardBrakeCount: 1,
    hardAccelCount: 2,
    stopGoCount: 3,
    startLat: 41.0082,
    startLng: 28.9784,
    endLat: 41.0522,
    endLng: 29.0123,
    routePointsCount: 2,
    encodedRoute: "41.00820,28.97840,0.0,10;41.05220,29.01230,15.2,52",
    gaugeStyleName: "SPORT",
    createdAt: ts,
    updatedAt: ts,
  };
}

before(async () => {
  const rules = fs.readFileSync("./firestore.rules", "utf8");
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: {
      rules,
      host: emulatorHost,
      port: emulatorPort,
    },
  });
});

after(async () => {
  if (testEnv) {
    await testEnv.cleanup();
  }
});

beforeEach(async () => {
  if (testEnv) {
    await testEnv.clearFirestore();
  }
});

test("Unauthenticated user cannot read or write config or trips", async () => {
  const unauth = testEnv.unauthenticatedContext().firestore();
  const ts = new Date(Date.now() - 1000);
  await assertFails(unauth.collection("users").doc(ALICE_UID).collection("config").doc("settings").get());
  await assertFails(unauth.collection("users").doc(ALICE_UID).collection("config").doc("settings").set(validConfig(ALICE_UID, ts)));
  await assertFails(unauth.collection("users").doc(ALICE_UID).collection("trips").get());
  await assertFails(unauth.collection("users").doc(ALICE_UID).collection("trips").doc("trip_1000").set(validTrip(ALICE_UID, 1000, ts)));
});

test("Owner can create, update, and read settings config; ghost fields and future timestamps denied", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = new Date(Date.now() - 5000);
  const ref = alice.collection("users").doc(ALICE_UID).collection("config").doc("settings");

  await assertSucceeds(ref.set(validConfig(ALICE_UID, created)));
  await assertSucceeds(ref.get());
  await assertSucceeds(ref.update({ speedLimitValue: 130, gaugeStyle: "TRACK", updatedAt: new Date(Date.now() - 1000) }));

  // Deny immutable field overwrite
  await assertFails(ref.update({ createdAt: new Date(Date.now() - 500), updatedAt: new Date(Date.now() - 500) }));
  // Deny invalid speed limit
  await assertFails(ref.update({ speedLimitValue: 500, updatedAt: new Date(Date.now() - 500) }));
  // Deny ghost field
  await assertFails(alice.collection("users").doc(ALICE_UID).collection("config").doc("other").set(validConfig(ALICE_UID, created)));
  // Deny future timestamp
  await assertFails(ref.update({ speedLimitValue: 110, updatedAt: new Date(Date.now() + 60000) }));
});

test("Owner can create, rename, list, and delete trips; cross-user access denied", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bob = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = new Date(Date.now() - 5000);
  const tripRef = alice.collection("users").doc(ALICE_UID).collection("trips").doc("trip_1700000000000");

  await assertSucceeds(tripRef.set(validTrip(ALICE_UID, 1700000000000, created)));
  await assertSucceeds(alice.collection("users").doc(ALICE_UID).collection("trips").get());
  await assertSucceeds(tripRef.update({ title: "Is Donusu", updatedAt: new Date(Date.now() - 1000) }));

  // Cross-user isolation
  await assertFails(bob.collection("users").doc(ALICE_UID).collection("trips").doc("trip_1700000000000").get());
  await assertFails(bob.collection("users").doc(ALICE_UID).collection("trips").get());
  await assertFails(bob.collection("users").doc(ALICE_UID).collection("trips").doc("trip_1700000000000").update({ title: "Hacked", updatedAt: new Date(Date.now() - 1000) }));
  await assertFails(bob.collection("users").doc(ALICE_UID).collection("config").doc("settings").get());

  // Deny startTimeMs change
  await assertFails(tripRef.update({ startTimeMs: 1700000000001, updatedAt: new Date(Date.now() - 500) }));
  // Owner can delete
  await assertSucceeds(tripRef.delete());
});
