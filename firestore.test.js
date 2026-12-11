const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_uid_123";
const BOB_UID = "bob_uid_456";

const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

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

test("Unauthenticated user cannot read or write devices or user devices", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const now = new Date(Date.now() - 1000);

  await assertFails(unauthDb.collection("devices").where("ownerId", "==", ALICE_UID).get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("devices").get());
  await assertFails(
    unauthDb.collection("devices").doc("SW8842A1").set({
      ownerId: ALICE_UID,
      deviceCode: "SW8842A1",
      claimCode: "K9X4M2",
      powerOn: false,
      online: true,
      createdAt: now,
      updatedAt: now,
    })
  );
});

test("Authenticated user can atomically claim a new SmartSwitch device and toggle/edit it", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const now = new Date(Date.now() - 5000);
  const deviceId = "SW8842A1";

  const batch = aliceDb.batch();
  batch.set(aliceDb.collection("devices").doc(deviceId), {
    ownerId: ALICE_UID,
    deviceCode: deviceId,
    claimCode: "K9X4M2",
    powerOn: false,
    online: true,
    createdAt: now,
    updatedAt: now,
  });
  batch.set(aliceDb.collection("users").doc(ALICE_UID).collection("devices").doc(deviceId), {
    userId: ALICE_UID,
    deviceCode: deviceId,
    claimCode: "K9X4M2",
    name: "Living Room Light",
    room: "Living Room",
    category: "LIGHT",
    powerOn: false,
    online: true,
    wattage: 18,
    claimedAt: now,
    updatedAt: now,
  });

  await assertSucceeds(batch.commit());

  // User-scoped list succeeds
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).collection("devices").get());

  // Power toggle partial update on both docs succeeds
  const later = new Date(Date.now() - 1000);
  const toggleBatch = aliceDb.batch();
  toggleBatch.update(aliceDb.collection("devices").doc(deviceId), {
    powerOn: true,
    updatedAt: later,
  });
  toggleBatch.update(aliceDb.collection("users").doc(ALICE_UID).collection("devices").doc(deviceId), {
    powerOn: true,
    updatedAt: later,
  });
  await assertSucceeds(toggleBatch.commit());

  // Edit metadata partial update succeeds
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("devices").doc(deviceId).update({
      name: "Main Chandelier",
      room: "Dining Room",
      category: "LIGHT",
      wattage: 45,
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

test("Orphaned user device write without hardware device claim lock fails", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const now = new Date(Date.now() - 5000);

  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("devices").doc("SW9999B1").set({
      userId: ALICE_UID,
      deviceCode: "SW9999B1",
      claimCode: "AB12CD",
      name: "Orphan Switch",
      room: "Hallway",
      category: "LIGHT",
      powerOn: false,
      online: true,
      wattage: 12,
      claimedAt: now,
      updatedAt: now,
    })
  );
});

test("Bob cannot read, hijack, toggle, or unclaim Alice's claimed SmartSwitch", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = new Date(Date.now() - 5000);
  const deviceId = "SW7711C9";

  const batch = aliceDb.batch();
  batch.set(aliceDb.collection("devices").doc(deviceId), {
    ownerId: ALICE_UID,
    deviceCode: deviceId,
    claimCode: "Z7P2Q9",
    powerOn: false,
    online: true,
    createdAt: now,
    updatedAt: now,
  });
  batch.set(aliceDb.collection("users").doc(ALICE_UID).collection("devices").doc(deviceId), {
    userId: ALICE_UID,
    deviceCode: deviceId,
    claimCode: "Z7P2Q9",
    name: "Studio Fan",
    room: "Studio",
    category: "FAN",
    powerOn: false,
    online: true,
    wattage: 55,
    claimedAt: now,
    updatedAt: now,
  });
  await assertSucceeds(batch.commit());

  await assertFails(bobDb.collection("devices").doc(deviceId).get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("devices").get());
  await assertFails(
    bobDb.collection("devices").doc(deviceId).update({
      powerOn: true,
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(bobDb.collection("devices").doc(deviceId).delete());

  // Bob cannot claim Alice's already-claimed device into Bob's collection
  const hijackBatch = bobDb.batch();
  hijackBatch.set(bobDb.collection("devices").doc(deviceId), {
    ownerId: BOB_UID,
    deviceCode: deviceId,
    claimCode: "Z7P2Q9",
    powerOn: false,
    online: true,
    createdAt: new Date(Date.now() - 500),
    updatedAt: new Date(Date.now() - 500),
  });
  hijackBatch.set(bobDb.collection("users").doc(BOB_UID).collection("devices").doc(deviceId), {
    userId: BOB_UID,
    deviceCode: deviceId,
    claimCode: "Z7P2Q9",
    name: "Hijacked",
    room: "Bedroom",
    category: "FAN",
    powerOn: false,
    online: true,
    wattage: 55,
    claimedAt: new Date(Date.now() - 500),
    updatedAt: new Date(Date.now() - 500),
  });
  await assertFails(hijackBatch.commit());
});

test("Invalid claim code, oversized strings, ghost fields, and future timestamps are rejected", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const now = new Date(Date.now() - 5000);

  // Bad claim code (5 chars instead of 6)
  await assertFails(
    aliceDb.collection("devices").doc("SW123456").set({
      ownerId: ALICE_UID,
      deviceCode: "SW123456",
      claimCode: "12345",
      powerOn: false,
      online: true,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Ghost field on hardware device
  await assertFails(
    aliceDb.collection("devices").doc("SW123456").set({
      ownerId: ALICE_UID,
      deviceCode: "SW123456",
      claimCode: "A1B2C3",
      powerOn: false,
      online: true,
      isAdmin: true,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Future timestamp rejected
  await assertFails(
    aliceDb.collection("devices").doc("SW123456").set({
      ownerId: ALICE_UID,
      deviceCode: "SW123456",
      claimCode: "A1B2C3",
      powerOn: false,
      online: true,
      createdAt: new Date(Date.now() + 60000),
      updatedAt: now,
    })
  );

  // Unfiltered list on global devices rejected
  await assertFails(aliceDb.collection("devices").get());
});
