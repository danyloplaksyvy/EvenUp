import assert from "node:assert/strict";
import { readFile } from "node:fs/promises";
import test from "node:test";
import postgres from "postgres";

const databaseUrl = process.env.TEST_DATABASE_URL;
const acknowledged = process.env.MIGRATION_TEST_ACK === "1";

test("account migrations support empty and previous schemas and are idempotent", {
  skip: !databaseUrl || !acknowledged ? "Set TEST_DATABASE_URL and MIGRATION_TEST_ACK=1" : false,
}, async () => {
  const sql = postgres(databaseUrl!, { max: 1, prepare: false });
  const schemas = [`evenup_empty_${crypto.randomUUID().replaceAll("-", "")}`, `evenup_previous_${crypto.randomUUID().replaceAll("-", "")}`];
  const migration1 = await readFile(new URL("../../postgres-migrations/0001_accounts.sql", import.meta.url), "utf8");
  const migration2 = await readFile(new URL("../../postgres-migrations/0002_friends_ready_accounts.sql", import.meta.url), "utf8");
  try {
    for (const schema of schemas) {
      await sql.unsafe(`CREATE SCHEMA ${schema}`);
      await sql.unsafe(`SET search_path TO ${schema}, public`);
      await sql.unsafe(migration1);
      if (schema === schemas[1]) {
        const [before] = await sql`SELECT is_nullable FROM information_schema.columns WHERE table_schema = ${schema} AND table_name = 'users' AND column_name = 'verified_email'`;
        assert.equal(before.is_nullable, "NO");
      }
      await sql.unsafe(migration2);
      await sql.unsafe(migration2);
      const [after] = await sql`SELECT is_nullable FROM information_schema.columns WHERE table_schema = ${schema} AND table_name = 'users' AND column_name = 'verified_email'`;
      assert.equal(after.is_nullable, "YES");
      const [profile] = await sql`SELECT count(*)::int AS count FROM information_schema.columns WHERE table_schema = ${schema} AND table_name = 'profiles' AND column_name IN ('username_normalized', 'avatar_object_key', 'avatar_import_state', 'avatar_import_version')`;
      assert.equal(profile.count, 4);
    }
  } finally {
    await sql.unsafe("SET search_path TO public");
    for (const schema of schemas) await sql.unsafe(`DROP SCHEMA IF EXISTS ${schema} CASCADE`);
    await sql.end();
  }
});
