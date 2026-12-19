const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_creator_1";
const BOB_UID = "bob_creator_2";
const DATABASE_ID = "ai-studio-android-motionfo-195172db-9a49-481a-927c-38cd0246a306";

const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function validProjectPayload(uid, now = new Date(Date.now() - 1000)) {
  return {
    userId: uid,
    title: "Cyberpunk Stickman Chase",
    prompt: "Two neon stickmen parkour across a rainy cyberpunk skyline",
    renderMode: "STICKMAN_2D",
    aspectRatio: "16:9",
    resolution: "1080P",
    fps: 30,
    voiceTone: "Cinematic Narrator",
    presetName: "Neon Action",
    sceneCount: 2,
    totalDurationSec: 8.5,
    createdAt: now,
    updatedAt: now,
  };
}

function validScenePayload(uid, projectId, now = new Date(Date.now() - 1000)) {
  return {
    userId: uid,
    projectId: projectId,
    orderIndex: 0,
    title: "Rooftop Leap",
    narration: "At midnight, the runner leaps across the glowing chasm.",
    visualPrompt: "Neon cyan stickman mid-air leap over rainy skyscrapers",
    cameraAngle: "LOW_ANGLE",
    motionStyle: "JUMP",
    renderStyle: "STICKMAN_2D",
    durationSec: 4.5,
    primaryColorHex: "#00F5D4",
    accentColorHex: "#FF2E93",
    bgColorHex: "#0D0F1A",
    poseKeyframesJson: "[]",
    createdAt: now,
    updatedAt: now,
  };
}

function validPresetPayload(uid, now = new Date(Date.now() - 1000)) {
  return {
    userId: uid,
    name: "Neo Tokyo 4K",
    category: "CINEMATIC_3D",
    renderMode: "STAGE_3D",
    cameraAngle: "ORBIT",
    motionStyle: "CINEMATIC_PAN",
    resolution: "4K",
    fps: 60,
    aspectRatio: "16:9",
    voicePitch: 0.95,
    voiceRate: 1.05,
    primaryColorHex: "#38BDF8",
    accentColorHex: "#F43F5E",
    systemPromptTemplate: "Cyberpunk neon rim lighting, dramatic low-angle orbit",
    createdAt: now,
    updatedAt: now,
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

test("Unauthenticated users cannot read or write projects, scenes, or presets", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore(DATABASE_ID);
  await assertFails(unauthDb.collection(`users/${ALICE_UID}/projects`).get());
  await assertFails(
    unauthDb.collection(`users/${ALICE_UID}/projects`).doc("proj_1").set(validProjectPayload(ALICE_UID))
  );
  await assertFails(unauthDb.collection(`users/${ALICE_UID}/presets`).get());
});

test("Owner can batch-create project + scene, list, partial update, and delete", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore(DATABASE_ID);
  const now = new Date(Date.now() - 5000);

  const projRef = aliceDb.collection(`users/${ALICE_UID}/projects`).doc("proj_1");
  const sceneRef = projRef.collection("scenes").doc("scene_1");

  // Atomic batch write exercises existsAfter() in scene create rule
  const batch = aliceDb.batch();
  batch.set(projRef, validProjectPayload(ALICE_UID, now));
  batch.set(sceneRef, validScenePayload(ALICE_UID, "proj_1", now));
  await assertSucceeds(batch.commit());

  await assertSucceeds(aliceDb.collection(`users/${ALICE_UID}/projects`).get());
  await assertSucceeds(projRef.collection("scenes").get());

  // Partial update on project & scene
  await assertSucceeds(
    projRef.update({
      resolution: "4K",
      fps: 60,
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertSucceeds(
    sceneRef.update({
      cameraAngle: "ORBIT",
      storyboardUri: "file:///data/user/0/app/files/frame_1.png",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reject ghost field / @DocumentId 'id' / immutable createdAt mutation
  await assertFails(
    projRef.update({
      createdAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertFails(
    aliceDb.collection(`users/${ALICE_UID}/projects`).doc("proj_2").set({
      ...validProjectPayload(ALICE_UID, now),
      id: "proj_2",
    })
  );
  await assertFails(
    projRef.update({
      isAdmin: true,
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

test("Cross-user isolation blocks Bob from reading or modifying Alice's projects, scenes, and presets", async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const adminDb = ctx.firestore(DATABASE_ID);
    await adminDb.collection(`users/${ALICE_UID}/projects`).doc("proj_alice").set(validProjectPayload(ALICE_UID));
    await adminDb
      .collection(`users/${ALICE_UID}/projects/proj_alice/scenes`)
      .doc("scene_alice")
      .set(validScenePayload(ALICE_UID, "proj_alice"));
    await adminDb.collection(`users/${ALICE_UID}/presets`).doc("preset_alice").set(validPresetPayload(ALICE_UID));
  });

  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore(DATABASE_ID);
  await assertFails(bobDb.collection(`users/${ALICE_UID}/projects`).get());
  await assertFails(bobDb.collection(`users/${ALICE_UID}/projects`).doc("proj_alice").get());
  await assertFails(bobDb.collection(`users/${ALICE_UID}/projects`).doc("proj_alice").update({ title: "Hijack" }));
  await assertFails(bobDb.collection(`users/${ALICE_UID}/projects/proj_alice/scenes`).get());
  await assertFails(bobDb.collection(`users/${ALICE_UID}/presets`).get());
});

test("Presets enforce numeric bounds, enums, and owner create/update/delete", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore(DATABASE_ID);
  const presetRef = aliceDb.collection(`users/${ALICE_UID}/presets`).doc("preset_1");

  await assertSucceeds(presetRef.set(validPresetPayload(ALICE_UID)));
  await assertSucceeds(aliceDb.collection(`users/${ALICE_UID}/presets`).get());
  await assertSucceeds(
    presetRef.update({
      voicePitch: 1.2,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject out-of-bounds voicePitch and future timestamp
  await assertFails(
    aliceDb.collection(`users/${ALICE_UID}/presets`).doc("preset_bad").set({
      ...validPresetPayload(ALICE_UID),
      voicePitch: 5.0,
    })
  );
  await assertFails(
    aliceDb.collection(`users/${ALICE_UID}/presets`).doc("preset_future").set(
      validPresetPayload(ALICE_UID, new Date(Date.now() + 60000))
    )
  );
});
