import assert from "node:assert/strict";
import { readFile } from "node:fs/promises";
import test from "node:test";
import postgres from "postgres";
import { postgresStore } from "../../src/v2/email-code";

const databaseUrl = process.env.TEST_DATABASE_URL;
const acknowledged = process.env.MIGRATION_TEST_ACK === "1";
const skipReason = !databaseUrl || !acknowledged
  ? "Set TEST_DATABASE_URL and MIGRATION_TEST_ACK=1"
  : false;

const CHAIN = ["0001_accounts.sql", "0002_friends_ready_accounts.sql", "0010_email_sign_in_codes.sql"];

async function withSchema(run: (sql: ReturnType<typeof postgres>) => Promise<void>): Promise<void> {
  const sql = postgres(databaseUrl!, { max: 1, prepare: false, onnotice: () => {} });
  const schema = `email_codes_${crypto.randomUUID().replaceAll("-", "")}`;
  try {
    await sql.unsafe(`CREATE SCHEMA ${schema}`);
    await sql.unsafe(`SET search_path TO ${schema}, public`);
    for (const name of CHAIN) {
      await sql.unsafe(await readFile(new URL(`../../postgres-migrations/${name}`, import.meta.url), "utf8"));
    }
    // Safe to apply twice.
    await sql.unsafe(await readFile(new URL("../../postgres-migrations/0010_email_sign_in_codes.sql", import.meta.url), "utf8"));
    await run(sql);
  } finally {
    await sql.unsafe("SET search_path TO public");
    await sql.unsafe(`DROP SCHEMA IF EXISTS ${schema} CASCADE`);
    await sql.end();
  }
}

test("the Postgres code store saves, counts failures, consumes once and replaces", { skip: skipReason }, async () => {
  await withSchema(async (sql) => {
    const store = postgresStore(sql);
    const later = new Date(Date.now() + 600_000);
    await store.save("email-key", "hash-1", later);
    assert.deepEqual(await store.read("email-key"), { codeHash: "hash-1", expiresAt: later, failedAttempts: 0 });
    assert.equal(await store.recordFailure("email-key"), 1);
    assert.equal(await store.recordFailure("missing"), null);

    await store.save("email-key", "hash-2", later);
    assert.equal((await store.read("email-key"))?.failedAttempts, 0, "a new code resets the tries");
    assert.equal(await store.consume("email-key", "hash-1"), false);
    assert.equal(await store.consume("email-key", "hash-2"), true);
    assert.equal(await store.consume("email-key", "hash-2"), false, "a code works once");

    await store.save("old-key", "hash", new Date(Date.now() - 1000));
    assert.equal(await store.consume("old-key", "hash"), false, "an expired code is not consumed");

    assert.equal(await store.count("ip:1", "email_code_send_minute", "minute"), 1);
    assert.equal(await store.count("ip:1", "email_code_send_minute", "minute"), 2);
    assert.equal(await store.count("ip:1", "email_code_send_day", "day"), 1);
  });
});
