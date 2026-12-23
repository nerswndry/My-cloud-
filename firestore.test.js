const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE = "alice_uid_123";
const BOB = "bob_uid_456";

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
  if (testEnv) await testEnv.cleanup();
});

beforeEach(async () => {
  if (testEnv) await testEnv.clearFirestore();
});

test("Unauthenticated users cannot read or write any collection", async () => {
  const db = testEnv.unauthenticatedContext().firestore();
  const past = new Date(Date.now() - 1000);
  await assertFails(db.collection(`users/${ALICE}/files`).get());
  await assertFails(db.collection(`users/${ALICE}/recent`).get());
  await assertFails(db.collection(`users/${ALICE}/providers`).get());
  await assertFails(db.doc(`users/${ALICE}`).set({
    userId: ALICE,
    displayName: "Attacker",
    email: "a@b.com",
    targetCapacityBytes: 1000,
    darkThemeMode: "DARK",
    appLockEnabled: false,
    biometricEnabled: false,
    createdAt: past,
    updatedAt: past,
  }));
});

test("Default & Extra ImageKit accounts forbid storing privateKey in Firestore", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE).firestore();
  const t0 = new Date(Date.now() - 5000);

  await assertSucceeds(aliceDb.collection(`users/${ALICE}/providers`).doc("default_imagekit").set({
    userId: ALICE,
    name: "Default ImageKit",
    accountRole: "DEFAULT",
    providerType: "IMAGEKIT",
    endpointUrl: "https://ik.imagekit.io/default_acct",
    publicKey: "public_default",
    hasPrivateKey: true,
    verifiedCapacityBytes: 21474836480,
    usedBytes: 0,
    fileCount: 0,
    enabled: true,
    verified: true,
    status: "CONNECTED",
    priority: 0,
    lastError: "",
    createdAt: t0,
    updatedAt: t0,
  }));

  await assertSucceeds(aliceDb.collection(`users/${ALICE}/providers`).doc("extra_ik_1").set({
    userId: ALICE,
    name: "Extra Account 1",
    accountRole: "EXTRA",
    providerType: "IMAGEKIT",
    endpointUrl: "https://ik.imagekit.io/extra_acct_1",
    publicKey: "public_extra_1",
    hasPrivateKey: true,
    verifiedCapacityBytes: 21474836480,
    usedBytes: 0,
    fileCount: 0,
    enabled: true,
    verified: true,
    status: "CONNECTED",
    priority: 1,
    lastError: "",
    createdAt: t0,
    updatedAt: t0,
  }));

  // Reject any attempt to store privateKey directly in Firestore!
  await assertFails(aliceDb.collection(`users/${ALICE}/providers`).doc("extra_ik_bad").set({
    userId: ALICE,
    name: "Bad Provider",
    accountRole: "EXTRA",
    providerType: "IMAGEKIT",
    endpointUrl: "https://ik.imagekit.io/bad",
    publicKey: "public_bad",
    privateKey: "private_NEVER_ALLOWED",
    verifiedCapacityBytes: 0,
    usedBytes: 0,
    enabled: false,
    verified: false,
    status: "NEEDS_CONFIG",
    priority: 2,
    createdAt: t0,
    updatedAt: t0,
  }));
});

test("Files store permanent storageAccountId mapping and hidden flag; private folders lock cleanly", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE).firestore();
  const bobDb = testEnv.authenticatedContext(BOB).firestore();
  const t0 = new Date(Date.now() - 8000);
  const t1 = new Date(Date.now() - 1000);

  await assertSucceeds(aliceDb.collection(`users/${ALICE}/folders`).doc("priv_folder").set({
    userId: ALICE,
    name: "Private Vault",
    parentFolderId: "root",
    path: "/Private Vault",
    favorite: false,
    trashed: false,
    privateFolder: true,
    passwordHash: "a".repeat(64),
    passwordSalt: "salt1234",
    createdAt: t0,
    updatedAt: t0,
  }));

  await assertSucceeds(aliceDb.collection(`users/${ALICE}/files`).doc("file_extra_1").set({
    userId: ALICE,
    name: "vacation.jpg",
    folderId: "priv_folder",
    category: "PHOTOS",
    mimeType: "image/jpeg",
    sizeBytes: 3500000,
    sha256Hash: "c".repeat(64),
    providerId: "extra_ik_1",
    storageProvider: "IMAGEKIT",
    storageAccountId: "extra_ik_1",
    providerFileId: "ik_file_999",
    providerFilePath: "/mycloud/alice_uid_123/vacation.jpg",
    storageVerified: true,
    originalUncompressed: true,
    favorite: false,
    trashed: false,
    hidden: true,
    playbackPositionMs: 0,
    createdAt: t0,
    updatedAt: t0,
  }));

  await assertSucceeds(aliceDb.collection(`users/${ALICE}/files`).doc("file_extra_1").update({
    hidden: false,
    favorite: true,
    updatedAt: t1,
  }));

  await assertFails(bobDb.collection(`users/${ALICE}/files`).get());
  await assertFails(bobDb.collection(`users/${ALICE}/folders`).get());
});

test("History & Recent activity deletion works independently from cloud files", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE).firestore();
  const bobDb = testEnv.authenticatedContext(BOB).firestore();
  const t0 = new Date(Date.now() - 4000);

  await assertSucceeds(aliceDb.collection(`users/${ALICE}/transfers`).doc("tr_1").set({
    userId: ALICE,
    fileId: "file_1",
    fileName: "doc.pdf",
    direction: "UPLOAD",
    providerId: "default_imagekit",
    accountName: "Default ImageKit",
    sizeBytes: 102400,
    status: "IN_PROGRESS",
    createdAt: t0,
  }));

  await assertSucceeds(aliceDb.collection(`users/${ALICE}/transfers`).doc("tr_1").update({
    status: "COMPLETED",
  }));

  await assertSucceeds(aliceDb.collection(`users/${ALICE}/transfers`).doc("tr_1").delete());

  await assertSucceeds(aliceDb.collection(`users/${ALICE}/recent`).doc("rec_1").set({
    userId: ALICE,
    fileId: "file_1",
    fileName: "doc.pdf",
    category: "DOCUMENTS",
    mimeType: "application/pdf",
    sizeBytes: 102400,
    activityType: "OPENED",
    storageAccountId: "default_imagekit",
    createdAt: t0,
  }));

  await assertFails(bobDb.collection(`users/${ALICE}/recent`).get());
  await assertFails(aliceDb.collection(`users/${ALICE}/recent`).doc("rec_1").update({ fileName: "hack.pdf" }));
  await assertSucceeds(aliceDb.collection(`users/${ALICE}/recent`).doc("rec_1").delete());
});
