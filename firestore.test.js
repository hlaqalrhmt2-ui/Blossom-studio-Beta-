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
const EVE_UID = "eve_789";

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
  const unauth = testEnv.unauthenticatedContext().firestore();
  const now = new Date(Date.now() - 1000);
  await assertFails(unauth.collection("projects").get());
  await assertFails(
    unauth.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Alice",
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertFails(
    unauth.collection("users").doc(ALICE_UID).collection("geminiMessages").doc("m1").set({
      userId: ALICE_UID,
      role: "user",
      mode: "CHAT",
      text: "hi",
      createdAt: now,
    })
  );
});

test("User profile: owner create/update works; cross-user and extra keys denied", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bob = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = new Date(Date.now() - 5000);

  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Alice Producer",
      email: "alice@example.com",
      themeVariant: "WARM_CHARCOAL",
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).update({
      themeVariant: "OLED_BLACK",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Cross-user read denied
  await assertFails(bob.collection("users").doc(ALICE_UID).get());
  // Shadow ghost field denied
  await assertFails(
    alice.collection("users").doc(ALICE_UID).update({
      isAdmin: true,
      updatedAt: new Date(Date.now() - 1000),
    })
  );
});

test("Cloud projects: owner/collaborator access, filtered query alignment, and outsider denial", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bob = testEnv.authenticatedContext(BOB_UID).firestore();
  const eve = testEnv.authenticatedContext(EVE_UID).firestore();
  const created = new Date(Date.now() - 5000);

  await assertSucceeds(
    alice.collection("projects").doc("proj_1").set({
      ownerId: ALICE_UID,
      memberUids: [ALICE_UID, BOB_UID],
      title: "Hijaz Trap Beat",
      genre: "Oriental Trap",
      bpm: 128,
      scaleType: "HIJAZ",
      trackCount: 6,
      totalTrackedSeconds: 120,
      completedTasks: 1,
      totalTasks: 4,
      notesSummary: "Kick + 808 + Oud",
      createdAt: created,
      updatedAt: created,
    })
  );

  // Matching Kotlin query
  await assertSucceeds(
    bob.collection("projects").where("memberUids", "array-contains", BOB_UID).get()
  );
  // Unfiltered query denied
  await assertFails(bob.collection("projects").get());
  // Outsider denied
  await assertFails(eve.collection("projects").doc("proj_1").get());
  // Collaborator can update bpm/notesSummary without changing memberUids
  await assertSucceeds(
    bob.collection("projects").doc("proj_1").update({
      bpm: 132,
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  // Collaborator cannot alter memberUids
  await assertFails(
    bob.collection("projects").doc("proj_1").update({
      memberUids: [BOB_UID],
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  // Future timestamp denied
  await assertFails(
    alice.collection("projects").doc("proj_future").set({
      ownerId: ALICE_UID,
      memberUids: [ALICE_UID],
      title: "Future",
      bpm: 120,
      createdAt: new Date(Date.now() + 60000),
      updatedAt: new Date(Date.now() + 60000),
    })
  );
});

test("Project chat messages: member send/list succeeds; outsider and spoofed sender denied", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bob = testEnv.authenticatedContext(BOB_UID).firestore();
  const eve = testEnv.authenticatedContext(EVE_UID).firestore();
  const created = new Date(Date.now() - 5000);

  await assertSucceeds(
    alice.collection("projects").doc("proj_chat").set({
      ownerId: ALICE_UID,
      memberUids: [ALICE_UID, BOB_UID],
      title: "Collab Track",
      bpm: 124,
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(
    bob.collection("projects").doc("proj_chat").collection("messages").doc("msg_1").set({
      projectId: "proj_chat",
      senderUid: BOB_UID,
      senderName: "Bob",
      memberUids: [ALICE_UID, BOB_UID],
      text: "Check the Oud hook at Bar 4",
      barTag: "BAR 4",
      createdAt: new Date(Date.now() - 1000),
    })
  );

  await assertSucceeds(
    alice.collection("projects").doc("proj_chat").collection("messages")
      .where("memberUids", "array-contains", ALICE_UID).get()
  );

  // Outsider denied
  await assertFails(
    eve.collection("projects").doc("proj_chat").collection("messages").doc("msg_1").get()
  );
  // Spoofed sender denied
  await assertFails(
    bob.collection("projects").doc("proj_chat").collection("messages").doc("msg_2").set({
      projectId: "proj_chat",
      senderUid: ALICE_UID,
      senderName: "Fake Alice",
      memberUids: [ALICE_UID, BOB_UID],
      text: "spoofed",
      createdAt: new Date(Date.now() - 1000),
    })
  );
});

test("Gemini saved messages: owner-only CRUD and strict schema validation", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bob = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = new Date(Date.now() - 1000);

  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).collection("geminiMessages").doc("g1").set({
      userId: ALICE_UID,
      role: "user",
      mode: "MELODY",
      text: "اكتب لحن عود على مقام حجاز",
      createdAt: created,
    })
  );

  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).collection("geminiMessages").get()
  );
  await assertFails(
    bob.collection("users").doc(ALICE_UID).collection("geminiMessages").get()
  );
  await assertFails(
    alice.collection("users").doc(ALICE_UID).collection("geminiMessages").doc("g2").set({
      userId: ALICE_UID,
      role: "system", // invalid enum
      mode: "CHAT",
      text: "invalid",
      createdAt: created,
    })
  );
});
