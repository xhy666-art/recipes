const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_chef_01";
const BOB_UID = "bob_chef_02";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function validRecipePayload(uid, overrides = {}) {
  const now = new Date(Date.now() - 2000);
  return {
    userId: uid,
    title: "秘制焦糖红烧肉",
    category: "HOME_COOKING",
    difficulty: "CHEF",
    cookTimeMinutes: 55,
    servings: 3,
    summary: "肥而不腻、入口即化的私房红烧肉",
    ingredients: ["五花肉 500g", "老冰糖 25g", "姜片 5片", "八角 2颗"],
    steps: ["五花肉冷水焯水洗净", "小火炒出琥珀色糖色", "小火慢炖45分钟后大火收汁"],
    keyTips: "糖色冒泡立刻下肉，最后十分钟再放盐",
    favorite: true,
    cookCount: 0,
    bestRating: 0,
    latestRating: 0,
    coverPreset: "BRAISED",
    createdAt: now,
    updatedAt: now,
    ...overrides,
  };
}

function validCookingLogPayload(uid, recipeId, overrides = {}) {
  const now = new Date(Date.now() - 1000);
  return {
    userId: uid,
    recipeId,
    recipeTitle: "秘制焦糖红烧肉",
    attemptNumber: 1,
    rating: 4,
    heatControl: "JUST_RIGHT",
    seasoningBalance: "TOO_SALTY",
    whatWorked: "糖色焦香透亮，肉皮很Q弹",
    nextAdjustment: "下次老抽少放半勺，焖煮时间多加5分钟",
    appliedToRecipe: false,
    createdAt: now,
    updatedAt: now,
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

test("Unauthenticated users cannot read or write recipes or cooking logs", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("recipes").get());
  await assertFails(
    unauthDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("recipes")
      .doc("recipe_1")
      .set(validRecipePayload(ALICE_UID))
  );
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("cooking_logs").get());
});

test("Authenticated owner can create, list, update, and delete recipes with Kotlin-aligned payloads", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const recipesCol = aliceDb.collection("users").doc(ALICE_UID).collection("recipes");

  // Empty list query succeeds
  await assertSucceeds(recipesCol.get());

  // Create without optional coverImageBase64
  await assertSucceeds(recipesCol.doc("recipe_1").set(validRecipePayload(ALICE_UID)));

  // Action 1: toggle favorite
  await assertSucceeds(
    recipesCol.doc("recipe_1").update({
      favorite: false,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Action 2: update cooking stats + tips
  await assertSucceeds(
    recipesCol.doc("recipe_1").update({
      cookCount: 1,
      bestRating: 5,
      latestRating: 5,
      keyTips: "少放半勺老抽完美",
      updatedAt: new Date(Date.now() - 300),
    })
  );

  // Action 5: full recipe edit with optional coverImageBase64
  await assertSucceeds(
    recipesCol.doc("recipe_1").update({
      title: "招牌私房红烧肉",
      category: "HOME_COOKING",
      difficulty: "CHEF",
      cookTimeMinutes: 60,
      servings: 4,
      summary: "迭代优化后的招牌版本",
      ingredients: ["五花肉 600g"],
      steps: ["慢炖50分钟"],
      keyTips: "少放半勺老抽",
      favorite: true,
      coverPreset: "BRAISED",
      coverImageBase64: "iVBORw0KGgoAAAANSUhEUg==",
      updatedAt: new Date(Date.now() - 100),
    })
  );

  await assertSucceeds(recipesCol.doc("recipe_1").delete());
});

test("Recipe rules reject shadow fields, @DocumentId id key, future timestamps, and immutable mutations", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const recipesCol = aliceDb.collection("users").doc(ALICE_UID).collection("recipes");

  // Reject @DocumentId 'id' inside document body
  await assertFails(
    recipesCol.doc("recipe_bad_id").set(validRecipePayload(ALICE_UID, { id: "recipe_bad_id" }))
  );

  // Reject ghost field (shadow update)
  await assertFails(
    recipesCol.doc("recipe_ghost").set(validRecipePayload(ALICE_UID, { isVerified: true }))
  );

  // Reject future timestamp
  await assertFails(
    recipesCol
      .doc("recipe_future")
      .set(validRecipePayload(ALICE_UID, { createdAt: new Date(Date.now() + 60000) }))
  );

  // Reject oversized title
  await assertFails(
    recipesCol.doc("recipe_long").set(validRecipePayload(ALICE_UID, { title: "菜".repeat(81) }))
  );

  // Create valid recipe then test immutable field mutation
  await assertSucceeds(recipesCol.doc("recipe_ok").set(validRecipePayload(ALICE_UID)));
  await assertFails(
    recipesCol.doc("recipe_ok").update({
      createdAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertFails(
    recipesCol.doc("recipe_ok").update({
      userId: BOB_UID,
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

test("Cooking logs enforce parent recipe existence, schema validation, and valid updates", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const recipesCol = aliceDb.collection("users").doc(ALICE_UID).collection("recipes");
  const logsCol = aliceDb.collection("users").doc(ALICE_UID).collection("cooking_logs");

  // Orphaned log rejected when parent recipe does not exist
  await assertFails(
    logsCol.doc("log_orphan").set(validCookingLogPayload(ALICE_UID, "nonexistent_recipe"))
  );

  // Create parent recipe first
  await assertSucceeds(recipesCol.doc("recipe_1").set(validRecipePayload(ALICE_UID)));

  // Create valid cooking log
  await assertSucceeds(
    logsCol.doc("log_1").set(validCookingLogPayload(ALICE_UID, "recipe_1"))
  );

  // Query logs by recipeId and list all logs
  await assertSucceeds(logsCol.get());
  await assertSucceeds(logsCol.where("recipeId", "==", "recipe_1").get());

  // Mark appliedToRecipe
  await assertSucceeds(
    logsCol.doc("log_1").update({
      appliedToRecipe: true,
      updatedAt: new Date(Date.now() - 200),
    })
  );

  // Reject invalid rating out of bounds (0 or 6)
  await assertFails(
    logsCol.doc("log_1").update({
      rating: 6,
      updatedAt: new Date(Date.now() - 100),
    })
  );

  // Reject changing immutable recipeId
  await assertFails(
    logsCol.doc("log_1").update({
      recipeId: "recipe_2",
      updatedAt: new Date(Date.now() - 100),
    })
  );
});

test("Cross-user isolation blocks Bob from reading or modifying Alice's recipes and logs", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("recipes")
      .doc("recipe_1")
      .set(validRecipePayload(ALICE_UID))
  );
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("cooking_logs")
      .doc("log_1")
      .set(validCookingLogPayload(ALICE_UID, "recipe_1"))
  );

  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("recipes").get());
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("recipes").doc("recipe_1").get()
  );
  await assertFails(
    bobDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("recipes")
      .doc("recipe_1")
      .update({ favorite: false, updatedAt: new Date(Date.now() - 100) })
  );
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("cooking_logs").get());
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("cooking_logs").doc("log_1").delete()
  );
});
