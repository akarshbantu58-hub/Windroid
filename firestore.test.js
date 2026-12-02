const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ADMIN_UID = "admin_akarsh_001";
const ADMIN_EMAIL = "akarshbantu58@gmail.com";
const ALICE_UID = "alice_123";
const BOB_UID = "bob_456";

const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function validUpdatePayload(uid, overrides = {}) {
  const ts = new Date(Date.now() - 5000);
  return {
    active: true,
    versionName: "1.1.0",
    versionCode: 2,
    channel: "stable",
    title: "QEMU 9.2 + EDK2 OVMF Update",
    changelog: "Adds live firmware download progress and updated OVMF UEFI release.",
    ovmfCodeUrl: "https://raw.githubusercontent.com/retrage/edk2-nightly/master/bin/RELEASEX64_OVMF_CODE.fd",
    ovmfVarsUrl: "https://raw.githubusercontent.com/retrage/edk2-nightly/master/bin/RELEASEX64_OVMF_VARS.fd",
    qemuReleaseUrl: "https://github.com/Windroid11/releases/latest",
    qemuReleaseVersion: "QEMU 9.2 ARM64",
    mandatory: false,
    publishedByUid: uid,
    createdAt: ts,
    updatedAt: ts,
    ...overrides,
  };
}

function validUserSyncPayload(uid, overrides = {}) {
  const ts = new Date(Date.now() - 5000);
  return {
    userId: uid,
    displayName: "Galaxy Tab User",
    deviceModel: "Samsung SM-X110",
    installedUpdateVersion: "1.0.0",
    firmwareCached: true,
    qemuLinked: false,
    createdAt: ts,
    updatedAt: ts,
    ...overrides,
  };
}

function validDownloadLogPayload(overrides = {}) {
  const ts = new Date(Date.now() - 5000);
  return {
    packageTitle: "EDK2 OVMF UEFI Pack",
    versionName: "1.1.0",
    artifactType: "firmware",
    status: "downloading",
    bytesTransferred: 1048576,
    detail: "Streaming OVMF_CODE.fd",
    createdAt: ts,
    updatedAt: ts,
    ...overrides,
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

test("Unauthenticated user: denied across app_updates, admins, users, and download_logs", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("app_updates").where("active", "==", true).get());
  await assertFails(unauthDb.collection("app_updates").doc("u1").get());
  await assertFails(unauthDb.collection("admins").doc(ADMIN_UID).get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("download_logs").get());
});

test("Admin online updates: verified admin publishes & updates; standard user and unverified email spoof are rejected", async () => {
  const verifiedAdminDb = testEnv.authenticatedContext(ADMIN_UID, {
    email: ADMIN_EMAIL,
    email_verified: true,
  }).firestore();

  const spoofedAdminDb = testEnv.authenticatedContext("spoof_uid", {
    email: ADMIN_EMAIL,
    email_verified: false,
  }).firestore();

  const regularUserDb = testEnv.authenticatedContext(ALICE_UID, {
    email: "alice@example.com",
    email_verified: true,
  }).firestore();

  // Verified admin creates update
  const payload = validUpdatePayload(ADMIN_UID);
  await assertSucceeds(verifiedAdminDb.collection("app_updates").doc("rel_1_1_0").set(payload));

  // Unverified email spoof must fail
  await assertFails(
    spoofedAdminDb.collection("app_updates").doc("rel_spoof").set(validUpdatePayload("spoof_uid"))
  );

  // Regular user cannot create, modify, or delete updates
  await assertFails(
    regularUserDb.collection("app_updates").doc("rel_user").set(validUpdatePayload(ALICE_UID))
  );
  await assertFails(
    regularUserDb.collection("app_updates").doc("rel_1_1_0").update({
      title: "Hijacked Update",
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(regularUserDb.collection("app_updates").doc("rel_1_1_0").delete());

  // Regular user CAN list active updates using Kotlin repository filter (active == true)
  await assertSucceeds(
    regularUserDb.collection("app_updates").where("active", "==", true).get()
  );

  // Unfiltered list on app_updates fails (Query Trust rule)
  await assertFails(regularUserDb.collection("app_updates").get());

  // Admin can update mutable fields while preserving createdAt/publishedByUid
  await assertSucceeds(
    verifiedAdminDb.collection("app_updates").doc("rel_1_1_0").update({
      title: "QEMU 9.2 + Verified UEFI Pack",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Admin update attempting to mutate immutable createdAt or inject ghost field fails
  await assertFails(
    verifiedAdminDb.collection("app_updates").doc("rel_1_1_0").update({
      createdAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertFails(
    verifiedAdminDb.collection("app_updates").doc("rel_ghost").set({
      ...validUpdatePayload(ADMIN_UID),
      isVerified: true,
    })
  );
});

test("Admins collection: prevents privilege escalation via client writes", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  await assertFails(
    aliceDb.collection("admins").doc(ALICE_UID).set({
      email: "alice@example.com",
      createdAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(aliceDb.collection("admins").get());
});

test("User sync state: strict owner isolation, @DocumentId parity, timestamp & shadow field guards", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set(validUserSyncPayload(ALICE_UID))
  );

  // Partial update on mutable fields succeeds
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      firmwareCached: true,
      installedUpdateVersion: "1.1.0",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Bob cannot read, list, or update Alice's sync state
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
  await assertFails(bobDb.collection("users").get());
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).update({
      installedUpdateVersion: "9.9.9",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reject extra `id` field, future timestamp, and oversized displayName
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).set({
      ...validUserSyncPayload(ALICE_UID),
      id: ALICE_UID,
    })
  );
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      updatedAt: new Date(Date.now() + 60000),
    })
  );
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      displayName: "A".repeat(120),
      updatedAt: new Date(Date.now() - 1000),
    })
  );
});

test("User download_logs subcollection: lifecycle, terminal state lock, and owner isolation", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();

  const aliceLogs = aliceDb.collection("users").doc(ALICE_UID).collection("download_logs");

  // Empty list query works (no existing() evaluated on allow list)
  await assertSucceeds(aliceLogs.get());

  // Create downloading record
  await assertSucceeds(aliceLogs.doc("log_1").set(validDownloadLogPayload()));

  // Transition downloading -> cached
  await assertSucceeds(
    aliceLogs.doc("log_1").update({
      status: "cached",
      bytesTransferred: 4194304,
      detail: "Verified OVMF UEFI images offline.",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Terminal state lock: owner cannot mutate already 'cached' entry
  await assertFails(
    aliceLogs.doc("log_1").update({
      status: "downloading",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Cross-user denial
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("download_logs").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("download_logs").doc("log_1").get());

  // Owner can delete own log entry
  await assertSucceeds(aliceLogs.doc("log_1").delete());
});
