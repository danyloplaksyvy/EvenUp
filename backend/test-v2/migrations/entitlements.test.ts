import assert from "node:assert/strict";
import { readFile } from "node:fs/promises";
import test from "node:test";
import postgres from "postgres";
import { postgresEntitlementStore } from "../../src/v2/entitlements";
import { postgresRevenueCatStore } from "../../src/v2/revenuecat";

const databaseUrl = process.env.TEST_DATABASE_URL;
const acknowledged = process.env.MIGRATION_TEST_ACK === "1";
const skipReason = !databaseUrl || !acknowledged
  ? "Set TEST_DATABASE_URL and MIGRATION_TEST_ACK=1"
  : false;

const CHAIN = ["0001_accounts.sql", "0002_friends_ready_accounts.sql", "0011_entitlements_and_ai_usage.sql", "0012_revenuecat_entitlements.sql"];

async function withSchema(run: (sql: ReturnType<typeof postgres>, userId: string) => Promise<void>): Promise<void> {
  const admin = postgres(databaseUrl!, { max: 1, prepare: false, onnotice: () => {} });
  const schema = `entitlements_${crypto.randomUUID().replaceAll("-", "")}`;
  await admin.unsafe(`CREATE SCHEMA ${schema}`);
  // Several connections, so concurrent calls really race; each one starts in the test schema.
  const sql = postgres(databaseUrl!, {
    max: 4,
    prepare: false,
    onnotice: () => {},
    connection: { search_path: `${schema}, public` },
  });
  try {
    for (const name of CHAIN) {
      await sql.unsafe(await readFile(new URL(`../../postgres-migrations/${name}`, import.meta.url), "utf8"));
    }
    // Safe to apply twice.
    await sql.unsafe(await readFile(new URL("../../postgres-migrations/0011_entitlements_and_ai_usage.sql", import.meta.url), "utf8"));
    await sql.unsafe(await readFile(new URL("../../postgres-migrations/0012_revenuecat_entitlements.sql", import.meta.url), "utf8"));
    const [user] = await sql`INSERT INTO users (firebase_uid, status) VALUES ('owner', 'ACTIVE') RETURNING id::text`;
    await run(sql, String(user.id));
  } finally {
    await sql.end();
    await admin.unsafe(`DROP SCHEMA IF EXISTS ${schema} CASCADE`);
    await admin.end();
  }
}

test("PRO is active only while ACTIVE and not expired", { skip: skipReason }, async () => {
  await withSchema(async (sql, userId) => {
    const store = postgresEntitlementStore(sql);
    const now = new Date();
    assert.equal((await store.proStatus(userId, now)).active, false);

    await sql`INSERT INTO entitlements (user_id, entitlement_key, status, source) VALUES (${userId}::uuid, 'pro', 'ACTIVE', 'MANUAL')`;
    assert.deepEqual(await store.proStatus(userId, now), { active: true, source: "MANUAL", productId: null, expiresAt: null });

    const past = new Date(now.getTime() - 1000);
    await sql`UPDATE entitlements SET expires_at = ${past}, source = 'REVENUECAT', product_id = 'pro_yearly'`;
    const expired = await store.proStatus(userId, now);
    assert.equal(expired.active, false);
    assert.equal(expired.productId, "pro_yearly");

    await sql`UPDATE entitlements SET expires_at = NULL, status = 'EXPIRED'`;
    assert.equal((await store.proStatus(userId, now)).active, false);

    await assert.rejects(sql`UPDATE entitlements SET entitlement_key = 'gold'`, "only known entitlements");
  });
});

test("Describe it uses: new sessions count, clarifications don't, refunds give them back", { skip: skipReason }, async () => {
  await withSchema(async (sql, userId) => {
    const store = postgresEntitlementStore(sql);
    const period = "2026-12-01";
    assert.equal(await store.useDescribe(userId, period, "a", 2, 3), "NEW");
    assert.equal(await store.useDescribe(userId, period, "a", 2, 3), "CONTINUED");
    assert.equal(await store.useDescribe(userId, period, "a", 2, 3), "CONTINUED");
    assert.equal(await store.useDescribe(userId, period, "a", 2, 3), "SESSION_LIMIT");
    assert.equal(await store.describesUsed(userId, period), 1);

    assert.equal(await store.useDescribe(userId, period, "b", 2, 3), "NEW");
    assert.equal(await store.useDescribe(userId, period, "c", 2, 3), "MONTHLY_LIMIT");
    assert.equal(await store.useDescribe(userId, "2027-01-01", "c", 2, 3), "NEW", "a new month starts fresh");

    await store.refundDescribe(userId, period, "b", "NEW");
    assert.equal(await store.describesUsed(userId, period), 1);
    await store.refundDescribe(userId, period, "a", "CONTINUED");
    assert.equal(await store.useDescribe(userId, period, "a", 2, 3), "CONTINUED", "a refunded call can be made again");
  });
});

test("concurrent new sessions can't take more than the allowance", { skip: skipReason }, async () => {
  await withSchema(async (sql, userId) => {
    const store = postgresEntitlementStore(sql);
    const results = await Promise.all(
      Array.from({ length: 8 }, (_, index) => store.useDescribe(userId, "2026-12-01", `s${index}`, 3, 11)),
    );
    assert.equal(results.filter((result) => result === "NEW").length, 3);
    assert.equal(results.filter((result) => result === "MONTHLY_LIMIT").length, 5);
    assert.equal(await store.describesUsed(userId, "2026-12-01"), 3);
  });
});

test("usage and entitlements go with a deleted account", { skip: skipReason }, async () => {
  await withSchema(async (sql, userId) => {
    const store = postgresEntitlementStore(sql);
    await sql`INSERT INTO entitlements (user_id, entitlement_key, status, source) VALUES (${userId}::uuid, 'pro', 'ACTIVE', 'MANUAL')`;
    await store.useDescribe(userId, "2026-12-01", "a", 5, 11);
    await sql`DELETE FROM users WHERE id = ${userId}::uuid`;
    const [counts] = await sql`
      SELECT (SELECT count(*) FROM entitlements)::int AS entitlements,
             (SELECT count(*) FROM ai_usage_sessions)::int AS sessions
    `;
    assert.deepEqual({ ...counts }, { entitlements: 0, sessions: 0 });
  });
});

test("RevenueCat rows: grants, late events, trip passes, transfers and manual grants", { skip: skipReason }, async () => {
  await withSchema(async (sql, userId) => {
    const pro = postgresEntitlementStore(sql);
    const store = postgresRevenueCatStore(sql);
    const now = new Date("2026-12-18T12:00:00Z");
    const at = (iso: string) => new Date(iso);
    const day = 24 * 60 * 60 * 1000;

    assert.equal(await store.claimEvent("e1"), true);
    assert.equal(await store.claimEvent("e1"), false, "an event id is applied once");
    await store.releaseEvent("e1");
    assert.equal(await store.claimEvent("e1"), true);

    const yearEnd = at("2027-12-18T12:00:00Z");
    await store.apply({ kind: "GRANT", userId, productId: "pro_yearly", expiresAt: yearEnd, extend: false, eventAt: at("2026-12-18T10:00:00Z") }, now);
    assert.deepEqual(await pro.proStatus(userId, now), { active: true, source: "REVENUECAT", productId: "pro_yearly", expiresAt: yearEnd });

    // An older event arriving late changes nothing.
    await store.apply({ kind: "EXPIRE", userId, eventAt: at("2026-12-17T00:00:00Z") }, now);
    assert.equal((await pro.proStatus(userId, now)).active, true);

    // A manual grant is its own row; expiring the purchase leaves it, and it wins while active.
    await sql`INSERT INTO entitlements (user_id, entitlement_key, status, source) VALUES (${userId}::uuid, 'pro', 'ACTIVE', 'MANUAL')`;
    await store.apply({ kind: "EXPIRE", userId, eventAt: at("2026-12-18T11:00:00Z") }, now);
    assert.deepEqual(await pro.proStatus(userId, now), { active: true, source: "MANUAL", productId: null, expiresAt: null });
    await sql`UPDATE entitlements SET status = 'EXPIRED' WHERE source = 'MANUAL'`;
    assert.equal((await pro.proStatus(userId, now)).active, false);

    // A trip pass bought while another is running adds its 30 days on top.
    const firstPass = new Date(now.getTime() + 30 * day);
    await store.apply({ kind: "GRANT", userId, productId: "pro_trip_pass", expiresAt: firstPass, extend: true, eventAt: now }, now);
    assert.deepEqual((await pro.proStatus(userId, now)).expiresAt, firstPass);
    const later = new Date(now.getTime() + day);
    await store.apply({ kind: "GRANT", userId, productId: "pro_trip_pass", expiresAt: new Date(later.getTime() + 30 * day), extend: true, eventAt: later }, later);
    assert.deepEqual((await pro.proStatus(userId, later)).expiresAt, new Date(now.getTime() + 60 * day));

    // Transfer to another account (Play restore on a different Split Pay account).
    const [other] = await sql`INSERT INTO users (firebase_uid, status) VALUES ('other', 'ACTIVE') RETURNING id::text`;
    const otherId = String(other.id);
    await store.apply({ kind: "TRANSFER", from: [userId], to: otherId, eventAt: new Date(later.getTime() + 1000) }, later);
    assert.equal((await pro.proStatus(userId, later)).active, false);
    const moved = await pro.proStatus(otherId, later);
    assert.equal(moved.active, true);
    assert.deepEqual(moved.expiresAt, new Date(now.getTime() + 60 * day));

    // Unknown accounts get nothing (and no error, so RevenueCat stops retrying).
    await store.apply({ kind: "GRANT", userId: crypto.randomUUID(), productId: "pro_monthly", expiresAt: yearEnd, extend: false, eventAt: now }, now);
    const [{ count }] = await sql`SELECT count(*)::int AS count FROM entitlements`;
    assert.equal(count, 3);
  });
});
