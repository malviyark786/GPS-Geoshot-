const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { describe, it, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_123";
const BOB_UID = "bob_456";

const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

let testEnv;

function pastDate(msAgo = 5000) {
  return new Date(Date.now() - msAgo);
}

function validUserProfile(userId, overrides = {}) {
  const now = pastDate(5000);
  return {
    userId,
    displayName: "Field Surveyor",
    email: "surveyor@example.com",
    photoUrl: "https://example.com/avatar.png",
    createdAt: now,
    updatedAt: now,
    ...overrides,
  };
}

function validGeoPhoto(userId, overrides = {}) {
  const now = pastDate(5000);
  return {
    userId,
    localPhotoId: 1,
    displayName: "GPS_Geoshot_20261207_100000.jpg",
    latitude: 12.971599,
    longitude: 77.594563,
    altitudeMeters: 918.4,
    accuracyMeters: 4.2,
    headingDegrees: 245.5,
    addressLine: "MG Road, Bengaluru",
    localityLine: "Bengaluru Urban, Karnataka",
    city: "Bengaluru",
    region: "Karnataka",
    surveyNumber: "142/2B",
    note: "North boundary pillar verified",
    stampStyle: "FIELD_CARD",
    capturedAtMillis: 1733572800000,
    createdAt: now,
    updatedAt: now,
    ...overrides,
  };
}

function validStampSettings(userId, overrides = {}) {
  const now = pastDate(5000);
  return {
    userId,
    style: "FIELD_CARD",
    coordinateFormat: "DECIMAL",
    unitSystem: "METRIC",
    showCoordinates: true,
    showAddress: true,
    showAltitude: true,
    showCompass: true,
    showAccuracy: true,
    showTimestamp: true,
    timestampFormat: "FULL_DAY_TZ",
    showSurveyNumber: true,
    autoFetchSurveyNumber: true,
    surveyNumber: "142",
    surveySubDivision: "2B",
    surveyVillageOverride: "Shanthala Nagar",
    surveySearchRadius: "MEDIUM",
    includePlotRefFallback: true,
    showRevenueDetails: true,
    customGisEndpoint: "",
    showCustomTag: true,
    customTag: "Site Survey A",
    createdAt: now,
    updatedAt: now,
    ...overrides,
  };
}

describe("GPS Geoshot Firestore Security Rules", () => {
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

  beforeEach(async () => {
    if (testEnv) {
      await testEnv.clearFirestore();
    }
  });

  after(async () => {
    if (testEnv) {
      await testEnv.cleanup();
    }
  });

  it("denies all unauthenticated reads and writes across collections", async () => {
    const anonDb = testEnv.unauthenticatedContext().firestore();
    await assertFails(anonDb.collection("users").doc(ALICE_UID).get());
    await assertFails(anonDb.collection("users").doc(ALICE_UID).set(validUserProfile(ALICE_UID)));
    await assertFails(anonDb.collection("users").doc(ALICE_UID).collection("geo_photos").get());
    await assertFails(
      anonDb.collection("users").doc(ALICE_UID).collection("geo_photos").doc("photo_1").set(validGeoPhoto(ALICE_UID)),
    );
    await assertFails(
      anonDb.collection("users").doc(ALICE_UID).collection("settings").doc("stamp_config").get(),
    );
  });

  it("enforces UserProfile ownership, schema validation, and immutable fields", async () => {
    const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
    const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();

    // Create & read own profile succeeds
    await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).set(validUserProfile(ALICE_UID)));
    await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).get());

    // Cross-user read/write & collection enumeration denied
    await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
    await assertFails(
      bobDb.collection("users").doc(ALICE_UID).update({
        displayName: "Mallory",
        updatedAt: pastDate(1000),
      }),
    );
    await assertFails(aliceDb.collection("users").get());

    // Partial update of allowed fields succeeds
    await assertSucceeds(
      aliceDb.collection("users").doc(ALICE_UID).update({
        displayName: "Updated Surveyor",
        updatedAt: pastDate(1000),
      }),
    );

    // Mutating createdAt or injecting ghost field fails
    await assertFails(
      aliceDb.collection("users").doc(ALICE_UID).update({
        createdAt: pastDate(100),
        updatedAt: pastDate(100),
      }),
    );
    await assertFails(
      aliceDb.collection("users").doc(ALICE_UID).update({
        role: "admin",
        updatedAt: pastDate(100),
      }),
    );

    // Future timestamp rejected
    await assertFails(
      bobDb.collection("users").doc(BOB_UID).set(
        validUserProfile(BOB_UID, { createdAt: new Date(Date.now() + 60_000) }),
      ),
    );
  });

  it("enforces CloudGeoPhoto CRUD, list queries, validation, and cross-user isolation", async () => {
    const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
    const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
    const photoRef = aliceDb.collection("users").doc(ALICE_UID).collection("geo_photos").doc("photo_1733572800000_1");

    // Valid create (with GPS and with nullable GPS)
    await assertSucceeds(photoRef.set(validGeoPhoto(ALICE_UID)));
    await assertSucceeds(
      aliceDb.collection("users").doc(ALICE_UID).collection("geo_photos").doc("photo_1733572800001_2").set(
        validGeoPhoto(ALICE_UID, {
          localPhotoId: 2,
          latitude: null,
          longitude: null,
          altitudeMeters: null,
          accuracyMeters: null,
        }),
      ),
    );

    // Owner get & ordered list query succeed
    await assertSucceeds(photoRef.get());
    await assertSucceeds(
      aliceDb.collection("users").doc(ALICE_UID).collection("geo_photos").orderBy("capturedAtMillis", "desc").get(),
    );

    // Cross-user read/list/delete denied
    await assertFails(
      bobDb.collection("users").doc(ALICE_UID).collection("geo_photos").doc("photo_1733572800000_1").get(),
    );
    await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("geo_photos").get());
    await assertFails(
      bobDb.collection("users").doc(ALICE_UID).collection("geo_photos").doc("photo_1733572800000_1").delete(),
    );

    // Partial update of note succeeds
    await assertSucceeds(
      photoRef.update({
        note: "Updated boundary verification note",
        updatedAt: pastDate(1000),
      }),
    );

    // Immutable fields, oversized note, invalid latitude, and ghost fields fail
    await assertFails(
      photoRef.update({
        localPhotoId: 999,
        updatedAt: pastDate(1000),
      }),
    );
    await assertFails(
      photoRef.update({
        note: "x".repeat(2001),
        updatedAt: pastDate(1000),
      }),
    );
    await assertFails(
      aliceDb.collection("users").doc(ALICE_UID).collection("geo_photos").doc("photo_bad_lat").set(
        validGeoPhoto(ALICE_UID, { latitude: 120.0 }),
      ),
    );
    await assertFails(
      aliceDb.collection("users").doc(ALICE_UID).collection("geo_photos").doc("photo_extra").set(
        validGeoPhoto(ALICE_UID, { id: "photo_extra" }),
      ),
    );

    // Owner delete succeeds
    await assertSucceeds(photoRef.delete());
  });

  it("enforces CloudStampSettings strict enum validation and single-doc path", async () => {
    const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
    const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
    const settingsRef = aliceDb.collection("users").doc(ALICE_UID).collection("settings").doc("stamp_config");

    // Valid create & read
    await assertSucceeds(settingsRef.set(validStampSettings(ALICE_UID)));
    await assertSucceeds(settingsRef.get());

    // Partial update succeeds
    await assertSucceeds(
      settingsRef.update({
        style: "SURVEY_STRIP",
        unitSystem: "IMPERIAL",
        updatedAt: pastDate(1000),
      }),
    );

    // Invalid settingId or invalid enum fails
    await assertFails(
      aliceDb.collection("users").doc(ALICE_UID).collection("settings").doc("other_doc").set(
        validStampSettings(ALICE_UID),
      ),
    );
    await assertFails(
      settingsRef.update({
        style: "UNKNOWN_STYLE",
        updatedAt: pastDate(1000),
      }),
    );

    // Cross-user access & list denied
    await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("settings").doc("stamp_config").get());
    await assertFails(aliceDb.collection("users").doc(ALICE_UID).collection("settings").get());
  });
});
