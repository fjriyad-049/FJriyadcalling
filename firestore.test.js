const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ADMIN_UID = "provider_admin_uid";
const ADMIN_EMAIL = "farhan049049@gmail.com";
const ALICE_UID = "alice_customer_1";
const BOB_UID = "bob_customer_2";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function adminContext() {
  return testEnv.authenticatedContext(ADMIN_UID, {
    email: ADMIN_EMAIL,
    email_verified: true,
  });
}

function spoofedAdminContext() {
  return testEnv.authenticatedContext("spoof_uid", {
    email: ADMIN_EMAIL,
    email_verified: false,
  });
}

function aliceContext() {
  return testEnv.authenticatedContext(ALICE_UID, {
    email: "alice@example.com",
    email_verified: true,
  });
}

function bobContext() {
  return testEnv.authenticatedContext(BOB_UID, {
    email: "bob@example.com",
    email_verified: true,
  });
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

test("Unauthenticated user cannot read or write any collection", async () => {
  const unauth = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauth.collection("minute_offers").get());
  await assertFails(unauth.collection("caller_numbers").get());
  await assertFails(unauth.collection("app_config").doc("provider").get());
  await assertFails(
    unauth.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Anon",
      role: "CUSTOMER",
      minutesBalance: 0,
      smsBalance: 0,
      totalCalls: 0,
      totalSms: 0,
      createdAt: new Date(Date.now() - 1000),
      updatedAt: new Date(Date.now() - 1000),
    })
  );
});

test("Email spoofing with unverified admin email is rejected", async () => {
  const spoofDb = spoofedAdminContext().firestore();
  const now = new Date(Date.now() - 1000);
  await assertFails(
    spoofDb.collection("app_config").doc("provider").set({
      providerName: "Fake Provider",
      autoApproveRecharge: true,
      rotateCallerId: true,
      updatedAt: now,
    })
  );
  await assertFails(
    spoofDb.collection("minute_offers").doc("offer_1").set({
      title: "Free 9999 Min",
      minutes: 9999,
      smsCount: 0,
      priceBdt: 0,
      validityDays: 30,
      sortOrder: 1,
      active: true,
      createdAt: now,
      updatedAt: now,
    })
  );
});

test("Provider admin can manage config, caller numbers, offers, and vouchers; customer cannot", async () => {
  const adminDb = adminContext().firestore();
  const aliceDb = aliceContext().firestore();
  const now = new Date(Date.now() - 1000);

  await assertSucceeds(
    adminDb.collection("app_config").doc("provider").set({
      providerName: "AloCall Global",
      bkashNumber: "01700000000",
      nagadNumber: "01800000000",
      autoApproveRecharge: true,
      rotateCallerId: true,
      gatewayProvider: "CUSTOM_WEBHOOK",
      customWebhookUrl: "https://sip.example.com/api/dispatch",
      telnyxConnectionId: "conn_123",
      updatedAt: now,
    })
  );

  await assertSucceeds(
    adminDb.collection("app_config").doc("provider").update({
      gatewayProvider: "DEVICE_CARRIER",
      updatedAt: now,
    })
  );

  await assertSucceeds(
    adminDb.collection("caller_numbers").doc("num_us_1").set({
      phoneNumber: "+14155550101",
      countryLabel: "USA Virtual",
      active: true,
      usageCount: 0,
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertSucceeds(
    adminDb.collection("minute_offers").doc("offer_50").set({
      title: "50 Min Talk Pack",
      description: "Internet charai call",
      minutes: 50,
      smsCount: 20,
      priceBdt: 100,
      validityDays: 30,
      badgeText: "Popular",
      sortOrder: 1,
      active: true,
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertSucceeds(
    adminDb.collection("recharge_vouchers").doc("ALO-5001").set({
      code: "ALO-5001",
      minutes: 100,
      smsCount: 50,
      redeemed: false,
      createdAt: now,
    })
  );

  // Customer cannot mutate provider resources or list vouchers
  await assertFails(
    aliceDb.collection("app_config").doc("provider").update({
      autoApproveRecharge: false,
      updatedAt: now,
    })
  );
  await assertFails(
    aliceDb.collection("minute_offers").doc("offer_hack").set({
      title: "Hack",
      minutes: 5000,
      smsCount: 0,
      priceBdt: 1,
      validityDays: 30,
      sortOrder: 1,
      active: true,
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertFails(aliceDb.collection("recharge_vouchers").get());

  // Customer CAN read offers, caller numbers, and config
  await assertSucceeds(aliceDb.collection("minute_offers").get());
  await assertSucceeds(aliceDb.collection("caller_numbers").get());
  await assertSucceeds(aliceDb.collection("app_config").doc("provider").get());
});

test("Customer account creation enforces zero balance & CUSTOMER role; self-inflation fails", async () => {
  const aliceDb = aliceContext().firestore();
  const bobDb = bobContext().firestore();
  const now = new Date(Date.now() - 2000);

  // Forged starting balance or role must fail
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Alice",
      email: "alice@example.com",
      role: "CUSTOMER",
      minutesBalance: 500,
      smsBalance: 0,
      totalCalls: 0,
      totalSms: 0,
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Alice",
      role: "PROVIDER",
      minutesBalance: 0,
      smsBalance: 0,
      totalCalls: 0,
      totalSms: 0,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Valid customer registration
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Alice",
      email: "alice@example.com",
      role: "CUSTOMER",
      minutesBalance: 0,
      smsBalance: 0,
      totalCalls: 0,
      totalSms: 0,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Bob cannot read or modify Alice's user doc
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
  await assertFails(bobDb.collection("users").get());

  // Alice cannot arbitrarily increment her own balance
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      minutesBalance: 100,
      updatedAt: new Date(Date.now() - 1000),
    })
  );
});

test("Atomic auto-recharge via instant offer and voucher PIN succeeds; tampering fails", async () => {
  const adminDb = adminContext().firestore();
  const aliceDb = aliceContext().firestore();
  const now = new Date(Date.now() - 5000);

  await adminDb.collection("app_config").doc("provider").set({
    providerName: "AloCall",
    autoApproveRecharge: true,
    rotateCallerId: true,
    updatedAt: now,
  });
  await adminDb.collection("minute_offers").doc("offer_50").set({
    title: "50 Min Pack",
    minutes: 50,
    smsCount: 15,
    priceBdt: 100,
    validityDays: 30,
    sortOrder: 1,
    active: true,
    createdAt: now,
    updatedAt: now,
  });
  await adminDb.collection("recharge_vouchers").doc("ALO-9999").set({
    code: "ALO-9999",
    minutes: 30,
    smsCount: 10,
    redeemed: false,
    createdAt: now,
  });
  await aliceDb.collection("users").doc(ALICE_UID).set({
    userId: ALICE_UID,
    displayName: "Alice",
    role: "CUSTOMER",
    minutesBalance: 0,
    smsBalance: 0,
    totalCalls: 0,
    totalSms: 0,
    createdAt: now,
    updatedAt: now,
  });

  // 1. Atomic auto-recharge via offer
  const t1 = new Date(Date.now() - 2000);
  const batch1 = aliceDb.batch();
  batch1.set(aliceDb.collection("recharge_requests").doc("req_1"), {
    userId: ALICE_UID,
    userName: "Alice",
    offerId: "offer_50",
    offerTitle: "50 Min Pack",
    minutes: 50,
    smsCount: 15,
    amountBdt: 100,
    paymentMethod: "bKash",
    trxId: "BK99887766",
    status: "APPROVED",
    createdAt: t1,
    updatedAt: t1,
  });
  batch1.update(aliceDb.collection("users").doc(ALICE_UID), {
    minutesBalance: 50,
    smsBalance: 15,
    lastRechargeId: "req_1",
    updatedAt: t1,
  });
  await assertSucceeds(batch1.commit());

  // 2. Tampered offer minutes must fail
  const batchTamper = aliceDb.batch();
  batchTamper.set(aliceDb.collection("recharge_requests").doc("req_hack"), {
    userId: ALICE_UID,
    offerId: "offer_50",
    offerTitle: "50 Min Pack",
    minutes: 5000,
    smsCount: 15,
    amountBdt: 100,
    paymentMethod: "bKash",
    trxId: "BK000011",
    status: "APPROVED",
    createdAt: t1,
    updatedAt: t1,
  });
  batchTamper.update(aliceDb.collection("users").doc(ALICE_UID), {
    minutesBalance: 5050,
    smsBalance: 30,
    lastRechargeId: "req_hack",
    updatedAt: t1,
  });
  await assertFails(batchTamper.commit());

  // 3. Atomic voucher PIN redemption
  const t2 = new Date(Date.now() - 1000);
  const batchVoucher = aliceDb.batch();
  batchVoucher.update(aliceDb.collection("recharge_vouchers").doc("ALO-9999"), {
    redeemed: true,
    redeemedBy: ALICE_UID,
    redeemedAt: t2,
  });
  batchVoucher.update(aliceDb.collection("users").doc(ALICE_UID), {
    minutesBalance: 80,
    smsBalance: 25,
    lastVoucherCode: "ALO-9999",
    updatedAt: t2,
  });
  await assertSucceeds(batchVoucher.commit());

  // 4. Re-redeeming same voucher must fail
  const batchReuse = aliceDb.batch();
  batchReuse.update(aliceDb.collection("recharge_vouchers").doc("ALO-9999"), {
    redeemed: true,
    redeemedBy: ALICE_UID,
    redeemedAt: t2,
  });
  batchReuse.update(aliceDb.collection("users").doc(ALICE_UID), {
    minutesBalance: 110,
    smsBalance: 35,
    lastVoucherCode: "ALO-9999",
    updatedAt: t2,
  });
  await assertFails(batchReuse.commit());
});

test("Outgoing call/SMS log, balance deduction, and caller-ID rotation counter work securely", async () => {
  const adminDb = adminContext().firestore();
  const aliceDb = aliceContext().firestore();
  const bobDb = bobContext().firestore();
  const now = new Date(Date.now() - 4000);

  await adminDb.collection("caller_numbers").doc("num_1").set({
    phoneNumber: "+14155550101",
    countryLabel: "USA",
    active: true,
    usageCount: 0,
    createdAt: now,
    updatedAt: now,
  });
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Alice",
      role: "CUSTOMER",
      minutesBalance: 20,
      smsBalance: 5,
      totalCalls: 0,
      totalSms: 0,
      createdAt: now,
      updatedAt: now,
    });
  });

  const t1 = new Date(Date.now() - 1000);
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("call_logs").doc("log_1").set({
      userId: ALICE_UID,
      type: "CALL",
      destinationNumber: "+8801711000000",
      callerIdUsed: "+14155550101",
      gatewaySid: "CA123456",
      minutesUsed: 1,
      status: "QUEUED",
      createdAt: t1,
    })
  );
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      minutesBalance: 19,
      smsBalance: 5,
      totalCalls: 1,
      totalSms: 0,
      updatedAt: t1,
    })
  );
  await assertSucceeds(
    aliceDb.collection("caller_numbers").doc("num_1").update({
      usageCount: 1,
      updatedAt: t1,
    })
  );

  // Bob cannot list Alice's call logs or queries without userId filter on recharge_requests
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("call_logs").get()
  );
  await assertFails(bobDb.collection("recharge_requests").get());
  await assertSucceeds(
    aliceDb.collection("recharge_requests").where("userId", "==", ALICE_UID).get()
  );
});
