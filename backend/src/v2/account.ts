import { SignJWT, importPKCS8 } from "jose";
import postgres, { type Sql, type TransactionSql } from "postgres";
import { requireRecentAuthentication, AuthenticationError } from "./auth";
import { bootstrapSchema, characterSchema, deletionSchema, profilePatchSchema } from "./schemas";
import type { R2BucketLike, VerifiedIdentity, WorkerEnv } from "./types";

const USERNAME_PATTERN = /^[a-z][a-z0-9_]{1,22}[a-z0-9]$/;
const MAX_AVATAR_BYTES = 5 * 1024 * 1024;
const RECOVERY_DAYS = 14;

export async function handleAccountRequest(
  request: Request,
  env: WorkerEnv,
  identity: VerifiedIdentity,
  requestId: string,
): Promise<Response> {
  if (env.ACCOUNT_FOUNDATION_ENABLED !== "true") {
    return problem(503, "ACCOUNT_FOUNDATION_DISABLED", requestId);
  }
  if (!env.HYPERDRIVE?.connectionString) {
    return problem(503, "DATABASE_UNAVAILABLE", requestId);
  }

  const sql = postgres(env.HYPERDRIVE.connectionString, { prepare: false, max: 2 });
  const url = new URL(request.url);
  try {
    if (url.pathname === "/v2/account" && request.method === "GET") {
      return await getAccount(sql, identity, env, requestId);
    }
    if (url.pathname === "/v2/account/bootstrap" && request.method === "POST") {
      await enforceRateLimit(sql, identity.principal, "bootstrap", 10);
      return await bootstrap(request, sql, identity, env, requestId);
    }
    if (url.pathname.startsWith("/v2/usernames/") &&
        url.pathname.endsWith("/availability") && request.method === "GET") {
      await enforceRateLimit(sql, identity.principal, "username-availability", 30);
      const username = decodeURIComponent(
        url.pathname.slice("/v2/usernames/".length, -"/availability".length),
      ).trim().toLowerCase();
      const [existing] = await sql`
        SELECT id::text AS user_id FROM users WHERE firebase_uid = ${identity.principal} LIMIT 1
      `;
      return await usernameAvailability(sql, username, existing ? String(existing.user_id) : null, requestId);
    }

    const account = await requireAccount(sql, identity);
    enforceInternalRevocation(account.tokenValidAfter, identity);

    if (url.pathname === "/v2/profile" && request.method === "GET") {
      return await getProfile(sql, account.userId, account.status, requestId);
    }
    if (url.pathname === "/v2/profile" && request.method === "PATCH") {
      return await patchProfile(request, sql, account.userId, account.status, requestId);
    }
    if (url.pathname === "/v2/profile/character" && request.method === "PUT") {
      await enforceRateLimit(sql, identity.principal, "profile-character", 30);
      return await putCharacter(request, sql, account.userId, account.status, requestId);
    }
    if (url.pathname === "/v2/profile/avatar" && request.method === "GET") {
      return await getAvatar(sql, env.PROFILE_AVATARS, account.userId, account.status, requestId);
    }
    if (url.pathname === "/v2/profile/avatar/google-import" && request.method === "POST") {
      return await requestGoogleAvatarImport(
        request, sql, env.PROFILE_AVATARS, account.userId, account.status, identity, requestId,
      );
    }
    if (url.pathname === "/v2/profile/avatar" && request.method === "DELETE") {
      return await removeAvatar(sql, env.PROFILE_AVATARS, account.userId, account.status, requestId);
    }
    if (url.pathname === "/v2/account" && request.method === "DELETE") {
      return await requestDeletion(request, sql, account.userId, account.status, identity, env, requestId);
    }
    if (url.pathname === "/v2/account/deletion/cancel" && request.method === "POST") {
      return await cancelDeletion(sql, account.userId, account.status, identity, env, requestId);
    }
    return problem(404, "NOT_FOUND", requestId);
  } catch (error) {
    if (error instanceof AccountHttpError) return problem(error.status, error.code, requestId);
    if (error instanceof AuthenticationError) return problem(error.status, error.code, requestId);
    if (isUniqueViolation(error)) return problem(409, "USERNAME_UNAVAILABLE", requestId);
    console.error(JSON.stringify({
      event: "account_request_failed",
      requestId,
      route: url.pathname,
      status: 500,
      code: "INTERNAL_ERROR",
    }));
    return problem(500, "INTERNAL_ERROR", requestId);
  } finally {
    await sql.end();
  }
}

export async function runAccountMaintenance(env: WorkerEnv): Promise<void> {
  if (env.ACCOUNT_FOUNDATION_ENABLED !== "true" || !env.HYPERDRIVE?.connectionString) return;
  const sql = postgres(env.HYPERDRIVE.connectionString, { prepare: false, max: 1 });
  try {
    await scrubLegacyAvatarImports(sql);
    await processAvatarDeletes(sql, env.PROFILE_AVATARS);
    await processFirebaseRevocations(sql, env);
    await finalizeExpiredDeletions(sql, env);
    await sql`DELETE FROM account_rate_limits WHERE window_start < now() - interval '1 day'`;
    await sql`DELETE FROM username_reservations WHERE expires_at <= now()`;
  } finally {
    await sql.end();
  }
}

async function getAccount(
  sql: Sql,
  identity: VerifiedIdentity,
  env: WorkerEnv,
  requestId: string,
): Promise<Response> {
  let rows = await sql`
    SELECT u.id::text AS user_id, u.status, u.token_valid_after,
           p.username, p.display_name, p.version, p.updated_at,
           p.avatar_object_key, p.avatar_import_state, p.avatar_import_version,
           p.google_avatar_sync_enabled, p.avatar_source, p.avatar_content_hash,
           d.recover_until
    FROM users u
    LEFT JOIN profiles p ON p.user_id = u.id
    LEFT JOIN account_deletion_requests d
      ON d.user_id = u.id AND d.cancelled_at IS NULL AND d.erased_at IS NULL
    WHERE u.firebase_uid = ${identity.principal}
    LIMIT 1
  `;
  const row = rows[0];
  if (!row) return json({ state: "ACTIVATION_REQUIRED", profile: null }, 200, requestId);
  enforceInternalRevocation(row.token_valid_after ? new Date(row.token_valid_after) : undefined, identity);
  if (row.status === "DELETION_PENDING") {
    return json({
      state: "DELETION_PENDING",
      accountId: String(row.user_id),
      recoveryEndsAt: row.recover_until ? new Date(row.recover_until).toISOString() : null,
      profile: null,
    }, 200, requestId);
  }
  if (row.status !== "ACTIVE" || !row.username) {
    return json({ state: "ACTIVATION_REQUIRED", profile: null }, 200, requestId);
  }
  if (row.google_avatar_sync_enabled && identity.photoUrl) {
    await synchronizeGoogleAvatar(
      sql, env.PROFILE_AVATARS, String(row.user_id), identity.photoUrl, false,
    ).catch(async () => {
      await sql`
        UPDATE profiles SET avatar_import_state = 'PENDING', updated_at = now()
        WHERE user_id = ${String(row.user_id)}::uuid AND google_avatar_sync_enabled = TRUE
      `;
    });
    rows = await sql`
      SELECT u.id::text AS user_id, u.status, u.token_valid_after,
             p.username, p.display_name, p.version, p.updated_at,
             p.avatar_object_key, p.avatar_import_state, p.avatar_import_version,
             p.google_avatar_sync_enabled, p.avatar_source, p.avatar_content_hash,
             d.recover_until
      FROM users u
      LEFT JOIN profiles p ON p.user_id = u.id
      LEFT JOIN account_deletion_requests d
        ON d.user_id = u.id AND d.cancelled_at IS NULL AND d.erased_at IS NULL
      WHERE u.id = ${String(row.user_id)}::uuid LIMIT 1
    `;
  }
  return json(accountPayload(rows[0]), 200, requestId);
}

async function bootstrap(
  request: Request,
  sql: Sql,
  identity: VerifiedIdentity,
  env: WorkerEnv,
  requestId: string,
): Promise<Response> {
  const parsed = bootstrapSchema.safeParse(await safeJson(request));
  if (!parsed.success) return problem(400, "INVALID_INPUT", requestId);
  if (parsed.data.legalAcceptance.termsVersion !== env.TERMS_VERSION ||
      parsed.data.legalAcceptance.privacyVersion !== env.PRIVACY_VERSION) {
    return problem(409, "LEGAL_VERSION_OUTDATED", requestId);
  }
  const idempotencyKey = requireIdempotencyKey(request);
  const requestHash = await sha256(JSON.stringify(parsed.data));

  const payload = await sql.begin(async (tx) => {
    const [user] = await tx`
      INSERT INTO users (firebase_uid, status)
      VALUES (${identity.principal}, 'ACTIVE')
      ON CONFLICT (firebase_uid) DO UPDATE SET updated_at = now()
      RETURNING id::text, status
    `;
    if (user.status === "DELETION_PENDING") throw new AccountHttpError(409, "ACCOUNT_DELETION_PENDING");
    const replay = await readIdempotency(tx, String(user.id), "ACCOUNT_BOOTSTRAP", idempotencyKey, requestHash);
    if (replay) return replay;

    let [profile] = await tx`SELECT * FROM profiles WHERE user_id = ${String(user.id)}::uuid`;
    if (!profile) {
      const reserved = await tx`
        SELECT 1 FROM username_reservations
        WHERE username = ${parsed.data.username} AND expires_at > now()
        LIMIT 1
      `;
      if (reserved.length) throw new AccountHttpError(409, "USERNAME_UNAVAILABLE");
      [profile] = await tx`
        INSERT INTO profiles (
          user_id, username, username_normalized, display_name,
          default_currency, locale, avatar_url, avatar_import_state, avatar_import_version,
          google_avatar_sync_enabled, avatar_source
        ) VALUES (
          ${String(user.id)}::uuid, ${parsed.data.username}, ${parsed.data.username},
          ${cleanDisplayName(parsed.data.displayName)}, NULL, NULL, NULL,
          ${identity.photoUrl ? "PENDING" : "NONE"},
          0, TRUE, 'NONE'
        ) RETURNING *
      `;
      await tx`
        INSERT INTO legal_acceptances (user_id, document_type, version)
        VALUES
          (${String(user.id)}::uuid, 'TERMS', ${parsed.data.legalAcceptance.termsVersion}),
          (${String(user.id)}::uuid, 'PRIVACY', ${parsed.data.legalAcceptance.privacyVersion})
        ON CONFLICT DO NOTHING
      `;
      await tx`
        INSERT INTO outbox_events (aggregate_type, aggregate_id, event_type, payload)
        VALUES ('ACCOUNT', ${String(user.id)}::uuid, 'ACCOUNT_CREATED', '{}'::jsonb)
      `;
    }
    const result = accountPayload({ ...profile, user_id: user.id, status: "ACTIVE" });
    await storeIdempotency(tx, String(user.id), "ACCOUNT_BOOTSTRAP", idempotencyKey, requestHash, 200, result);
    return result;
  });
  if (identity.photoUrl) {
    await synchronizeGoogleAvatar(sql, env.PROFILE_AVATARS, String(payload.accountId), identity.photoUrl, false)
      .catch(() => undefined);
    const [fresh] = await sql`
      SELECT *, user_id::text FROM profiles WHERE user_id = ${String(payload.accountId)}::uuid
    `;
    if (fresh) return json(accountPayload({ ...fresh, status: "ACTIVE" }), 200, requestId);
  }
  return json(payload, 200, requestId);
}

async function requireAccount(sql: Sql, identity: VerifiedIdentity): Promise<AccountRow> {
  const [row] = await sql`
    SELECT id::text AS user_id, status, token_valid_after
    FROM users WHERE firebase_uid = ${identity.principal} LIMIT 1
  `;
  if (!row) throw new AccountHttpError(409, "ACCOUNT_ACTIVATION_REQUIRED");
  return {
    userId: String(row.user_id),
    status: String(row.status),
    tokenValidAfter: row.token_valid_after ? new Date(row.token_valid_after) : undefined,
  };
}

async function getProfile(sql: Sql, userId: string, status: string, requestId: string): Promise<Response> {
  requireActive(status);
  const [profile] = await sql`SELECT * FROM profiles WHERE user_id = ${userId}::uuid`;
  return profile
    ? json(profilePayload(profile), 200, requestId)
    : problem(409, "ACCOUNT_ACTIVATION_REQUIRED", requestId);
}

async function patchProfile(
  request: Request,
  sql: Sql,
  userId: string,
  status: string,
  requestId: string,
): Promise<Response> {
  requireActive(status);
  const expectedVersion = Number(request.headers.get("If-Match"));
  if (!Number.isSafeInteger(expectedVersion) || expectedVersion < 1) {
    return problem(428, "PROFILE_VERSION_REQUIRED", requestId);
  }
  const parsed = profilePatchSchema.safeParse(await safeJson(request));
  if (!parsed.success) return problem(400, "INVALID_INPUT", requestId);
  const result = await sql.begin(async (tx) => {
    const [current] = await tx`
      SELECT username_normalized, version FROM profiles
      WHERE user_id = ${userId}::uuid FOR UPDATE
    `;
    if (!current) throw new AccountHttpError(409, "ACCOUNT_ACTIVATION_REQUIRED");
    if (Number(current.version) !== expectedVersion) {
      throw new AccountHttpError(409, "PROFILE_VERSION_CONFLICT");
    }
    if (current.username_normalized !== parsed.data.username) {
      const reserved = await tx`
        SELECT 1 FROM username_reservations
        WHERE username = ${parsed.data.username} AND user_id <> ${userId}::uuid
          AND expires_at > now() LIMIT 1
      `;
      if (reserved.length) throw new AccountHttpError(409, "USERNAME_UNAVAILABLE");
    }
    const [updated] = await tx`
      UPDATE profiles
      SET display_name = ${cleanDisplayName(parsed.data.displayName)},
          username = ${parsed.data.username}, username_normalized = ${parsed.data.username},
          version = version + 1, updated_at = now()
      WHERE user_id = ${userId}::uuid AND version = ${expectedVersion}
      RETURNING *
    `;
    if (!updated) throw new AccountHttpError(409, "PROFILE_VERSION_CONFLICT");
    if (current.username_normalized !== parsed.data.username) {
      await tx`
        INSERT INTO username_reservations (username, user_id, expires_at)
        VALUES (${String(current.username_normalized)}, ${userId}::uuid, now() + interval '30 days')
        ON CONFLICT (username) DO UPDATE
        SET user_id = excluded.user_id, expires_at = excluded.expires_at
      `;
    }
    return profilePayload(updated);
  });
  return json(result, 200, requestId);
}

/**
 * Sets the picked character. Last write wins and needs no profile version: the character is
 * not part of the name and username edit, and the outcome is the same if repeated.
 */
async function putCharacter(
  request: Request,
  sql: Sql,
  userId: string,
  status: string,
  requestId: string,
): Promise<Response> {
  requireActive(status);
  const parsed = characterSchema.safeParse(await safeJson(request));
  if (!parsed.success) return problem(400, "INVALID_INPUT", requestId);
  const [updated] = await sql`
    UPDATE profiles
    SET character_key = ${parsed.data.character}, updated_at = now()
    WHERE user_id = ${userId}::uuid
    RETURNING *
  `;
  return updated
    ? json(profilePayload(updated), 200, requestId)
    : problem(409, "ACCOUNT_ACTIVATION_REQUIRED", requestId);
}

async function usernameAvailability(
  sql: Sql,
  username: string,
  userId: string | null,
  requestId: string,
): Promise<Response> {
  if (!validUsername(username)) return json({ username, available: false, reason: "INVALID" }, 200, requestId);
  const rows = userId
    ? await sql`
        SELECT 1 FROM profiles
        WHERE username_normalized = ${username} AND user_id <> ${userId}::uuid
        UNION ALL
        SELECT 1 FROM username_reservations
        WHERE username = ${username} AND user_id <> ${userId}::uuid AND expires_at > now()
        LIMIT 1
      `
    : await sql`
        SELECT 1 FROM profiles WHERE username_normalized = ${username}
        UNION ALL
        SELECT 1 FROM username_reservations
        WHERE username = ${username} AND expires_at > now()
        LIMIT 1
      `;
  return json({ username, available: rows.length === 0 }, 200, requestId);
}

async function requestGoogleAvatarImport(
  request: Request,
  sql: Sql,
  bucket: R2BucketLike | undefined,
  userId: string,
  status: string,
  identity: VerifiedIdentity,
  requestId: string,
): Promise<Response> {
  requireActive(status);
  if (!identity.photoUrl) return problem(409, "GOOGLE_PHOTO_UNAVAILABLE", requestId);
  const key = requireIdempotencyKey(request);
  const requestHash = await sha256("google-avatar-import");
  const replay = await readIdempotency(sql, userId, "GOOGLE_AVATAR_IMPORT", key, requestHash);
  if (replay) return json(replay, 200, requestId);
  await sql`
    UPDATE profiles SET google_avatar_sync_enabled = TRUE, avatar_import_state = 'PENDING',
      updated_at = now() WHERE user_id = ${userId}::uuid
  `;
  try {
    await synchronizeGoogleAvatar(sql, bucket, userId, identity.photoUrl, true);
  } catch {
    throw new AccountHttpError(503, "AVATAR_STORAGE_UNAVAILABLE");
  }
  const [profile] = await sql`SELECT * FROM profiles WHERE user_id = ${userId}::uuid`;
  const payload = profilePayload(profile);
  await storeIdempotency(sql, userId, "GOOGLE_AVATAR_IMPORT", key, requestHash, 200, payload);
  return json(payload, 200, requestId);
}

async function getAvatar(
  sql: Sql,
  bucket: R2BucketLike | undefined,
  userId: string,
  status: string,
  requestId: string,
): Promise<Response> {
  requireActive(status);
  if (!bucket) return problem(503, "AVATAR_STORAGE_UNAVAILABLE", requestId);
  const [profile] = await sql`SELECT avatar_object_key FROM profiles WHERE user_id = ${userId}::uuid`;
  if (!profile?.avatar_object_key) return problem(404, "AVATAR_NOT_FOUND", requestId);
  const object = await bucket.get(String(profile.avatar_object_key));
  if (!object) return problem(404, "AVATAR_NOT_FOUND", requestId);
  return new Response(object.body, {
    status: 200,
    headers: {
      "Content-Type": object.httpMetadata?.contentType ?? "application/octet-stream",
      "Cache-Control": "private, no-store",
      "X-Request-Id": requestId,
    },
  });
}

async function removeAvatar(
  sql: Sql,
  bucket: R2BucketLike | undefined,
  userId: string,
  status: string,
  requestId: string,
): Promise<Response> {
  requireActive(status);
  const profile = await sql.begin(async (tx) => {
    const [current] = await tx`
      SELECT avatar_object_key FROM profiles WHERE user_id = ${userId}::uuid FOR UPDATE
    `;
    const [updated] = await tx`
      UPDATE profiles
      SET avatar_object_key = NULL, avatar_import_state = 'NONE',
          avatar_import_version = avatar_import_version + 1,
          google_avatar_sync_enabled = FALSE, avatar_source = 'NONE', avatar_content_hash = NULL,
          avatar_updated_at = now(), updated_at = now()
      WHERE user_id = ${userId}::uuid
      RETURNING *
    `;
    if (current?.avatar_object_key) {
      await tx`
        INSERT INTO outbox_events (aggregate_type, aggregate_id, event_type, payload)
        VALUES ('ACCOUNT', ${userId}::uuid, 'AVATAR_DELETE_REQUESTED',
          ${tx.json({ objectKey: String(current.avatar_object_key) })})
      `;
    }
    return updated;
  });
  if (bucket) await processAvatarDeletes(sql, bucket);
  return json(profilePayload(profile), 200, requestId);
}

async function requestDeletion(
  request: Request,
  sql: Sql,
  userId: string,
  status: string,
  identity: VerifiedIdentity,
  env: WorkerEnv,
  requestId: string,
): Promise<Response> {
  requireActive(status);
  requireRecentAuthentication(identity);
  await verifyFirebaseNotRevoked(identity, env);
  const parsed = deletionSchema.safeParse(await safeJson(request));
  if (!parsed.success) return problem(400, "DELETE_CONFIRMATION_REQUIRED", requestId);
  const key = requireIdempotencyKey(request);
  const requestHash = await sha256(JSON.stringify(parsed.data));
  const payload = await sql.begin(async (tx) => {
    const replay = await readIdempotency(tx, userId, "ACCOUNT_DELETE", key, requestHash);
    if (replay) return replay;
    const [deletion] = await tx`
      INSERT INTO account_deletion_requests (user_id, requested_at, recover_until)
      VALUES (${userId}::uuid, now(), now() + ${`${RECOVERY_DAYS} days`}::interval)
      ON CONFLICT (user_id) DO UPDATE
      SET requested_at = CASE WHEN account_deletion_requests.cancelled_at IS NULL
            THEN account_deletion_requests.requested_at ELSE now() END,
          recover_until = CASE WHEN account_deletion_requests.cancelled_at IS NULL
            THEN account_deletion_requests.recover_until ELSE now() + ${`${RECOVERY_DAYS} days`}::interval END,
          cancelled_at = NULL, erased_at = NULL
      RETURNING recover_until
    `;
    await tx`
      UPDATE users SET status = 'DELETION_PENDING', token_valid_after = now(), updated_at = now()
      WHERE id = ${userId}::uuid
    `;
    await tx`
      INSERT INTO outbox_events (aggregate_type, aggregate_id, event_type, payload)
      VALUES ('ACCOUNT', ${userId}::uuid, 'FIREBASE_REFRESH_TOKENS_REVOKE_REQUESTED', '{}'::jsonb)
    `;
    const result = {
      state: "DELETION_PENDING",
      recoveryEndsAt: new Date(deletion.recover_until).toISOString(),
    };
    await storeIdempotency(tx, userId, "ACCOUNT_DELETE", key, requestHash, 202, result);
    return result;
  });
  return json(payload, 202, requestId);
}

async function cancelDeletion(
  sql: Sql,
  userId: string,
  status: string,
  identity: VerifiedIdentity,
  env: WorkerEnv,
  requestId: string,
): Promise<Response> {
  if (status !== "DELETION_PENDING") throw new AccountHttpError(409, "ACCOUNT_NOT_DELETION_PENDING");
  requireRecentAuthentication(identity);
  await verifyFirebaseNotRevoked(identity, env);
  const payload = await sql.begin(async (tx) => {
    const [request] = await tx`
      UPDATE account_deletion_requests SET cancelled_at = now()
      WHERE user_id = ${userId}::uuid AND cancelled_at IS NULL AND erased_at IS NULL
        AND recover_until > now()
      RETURNING user_id
    `;
    if (!request) throw new AccountHttpError(409, "DELETION_RECOVERY_EXPIRED");
    await tx`
      UPDATE users SET status = 'ACTIVE', token_valid_after = NULL, updated_at = now()
      WHERE id = ${userId}::uuid
    `;
    const [profile] = await tx`SELECT * FROM profiles WHERE user_id = ${userId}::uuid`;
    return accountPayload({ ...profile, user_id: userId, status: "ACTIVE" });
  });
  return json(payload, 200, requestId);
}

async function scrubLegacyAvatarImports(sql: Sql): Promise<void> {
  const events = await sql`
    SELECT id::text, aggregate_id::text AS user_id
    FROM outbox_events
    WHERE event_type = 'GOOGLE_AVATAR_COPY_REQUESTED' AND processed_at IS NULL
    ORDER BY created_at LIMIT 20
  `;
  for (const event of events) {
    await sql`
      UPDATE profiles SET avatar_import_state = 'PENDING', updated_at = now()
      WHERE user_id = ${String(event.user_id)}::uuid AND google_avatar_sync_enabled = TRUE
    `;
    await markOutboxProcessed(sql, String(event.id));
  }
}

async function processAvatarDeletes(sql: Sql, bucket: R2BucketLike | undefined): Promise<void> {
  if (!bucket) return;
  const events = await sql`
    SELECT id::text, payload FROM outbox_events
    WHERE event_type = 'AVATAR_DELETE_REQUESTED' AND processed_at IS NULL
    ORDER BY created_at LIMIT 20
  `;
  for (const event of events) {
    const objectKey = objectPayload(event.payload).objectKey;
    if (typeof objectKey !== "string" || !objectKey.startsWith("profiles/")) {
      await markOutboxProcessed(sql, String(event.id));
      continue;
    }
    try {
      await bucket.delete(objectKey);
      await markOutboxProcessed(sql, String(event.id));
    } catch {
      // Keep the event for the next scheduled retry.
    }
  }
}

async function processFirebaseRevocations(sql: Sql, env: WorkerEnv): Promise<void> {
  const events = await sql`
    SELECT o.id::text, u.firebase_uid
    FROM outbox_events o JOIN users u ON u.id = o.aggregate_id
    WHERE o.event_type = 'FIREBASE_REFRESH_TOKENS_REVOKE_REQUESTED' AND o.processed_at IS NULL
    ORDER BY o.created_at LIMIT 20
  `;
  for (const event of events) {
    try {
      await firebaseAccountCall(env, "update", {
        localId: String(event.firebase_uid),
        validSince: String(Math.floor(Date.now() / 1000)),
      });
      await markOutboxProcessed(sql, String(event.id));
    } catch {
      // Retry on the next scheduled run without logging an identity.
    }
  }
}

async function finalizeExpiredDeletions(sql: Sql, env: WorkerEnv): Promise<void> {
  const rows = await sql`
    SELECT d.user_id::text, u.firebase_uid, p.avatar_object_key
    FROM account_deletion_requests d
    JOIN users u ON u.id = d.user_id
    LEFT JOIN profiles p ON p.user_id = d.user_id
    WHERE d.cancelled_at IS NULL AND d.erased_at IS NULL AND d.recover_until <= now()
    ORDER BY d.recover_until LIMIT 20
  `;
  for (const row of rows) {
    try {
      await firebaseAccountCall(env, "delete", { localId: String(row.firebase_uid) }, true);
      if (row.avatar_object_key && env.PROFILE_AVATARS) {
        await env.PROFILE_AVATARS.delete(String(row.avatar_object_key));
      }
      await sql.begin(async (tx) => {
        await eraseSocialAccountState(tx, String(row.user_id));
        await tx`DELETE FROM avatar_upload_intents WHERE user_id = ${String(row.user_id)}::uuid`;
        await tx`DELETE FROM legal_acceptances WHERE user_id = ${String(row.user_id)}::uuid`;
        await tx`DELETE FROM username_reservations WHERE user_id = ${String(row.user_id)}::uuid`;
        await tx`DELETE FROM idempotency_records WHERE user_id = ${String(row.user_id)}::uuid`;
        await tx`DELETE FROM profiles WHERE user_id = ${String(row.user_id)}::uuid`;
        await tx`
          DELETE FROM outbox_events
          WHERE aggregate_id = ${String(row.user_id)}::uuid
             OR actor_user_id = ${String(row.user_id)}::uuid
        `;
        await tx`
          UPDATE users SET firebase_uid = ${`deleted:${crypto.randomUUID()}`}, verified_email = NULL,
            status = 'DELETED', token_valid_after = now(), updated_at = now(), deleted_at = now()
          WHERE id = ${String(row.user_id)}::uuid
        `;
        await tx`
          UPDATE account_deletion_requests SET erased_at = now()
          WHERE user_id = ${String(row.user_id)}::uuid
        `;
      });
    } catch {
      // External deletion and storage failures are retried; erasure is not acknowledged early.
    }
  }
}

export async function eraseSocialAccountState(tx: Sql | TransactionSql, userId: string): Promise<void> {
  await tx`
    UPDATE expense_participants
    SET linked_user_id = NULL
    WHERE linked_user_id = ${userId}::uuid
  `;
  await tx`
    DELETE FROM friend_usage
    WHERE owner_user_id = ${userId}::uuid OR friend_user_id = ${userId}::uuid
  `;
  await tx`
    DELETE FROM blocked_users
    WHERE blocker_id = ${userId}::uuid OR blocked_id = ${userId}::uuid
  `;
  await tx`
    DELETE FROM friendships
    WHERE user_low_id = ${userId}::uuid OR user_high_id = ${userId}::uuid
  `;
  await tx`
    DELETE FROM friend_requests
    WHERE requester_id = ${userId}::uuid OR recipient_id = ${userId}::uuid
  `;
  await tx`DELETE FROM friend_invites WHERE inviter_id = ${userId}::uuid`;
  // Phase 3: devices, the findable-by-email digest and reminders go with the account.
  await tx`DELETE FROM push_devices WHERE user_id = ${userId}::uuid`;
  await tx`DELETE FROM contact_discovery WHERE user_id = ${userId}::uuid`;
  await tx`
    DELETE FROM payment_reminders
    WHERE from_user_id = ${userId}::uuid OR to_user_id = ${userId}::uuid
  `;
}

async function verifyFirebaseNotRevoked(identity: VerifiedIdentity, env: WorkerEnv): Promise<void> {
  const response = await firebaseAccountCall(env, "lookup", { localId: [identity.principal] });
  const user = Array.isArray(response.users) ? response.users[0] : undefined;
  if (!user || user.disabled === true) throw new AccountHttpError(401, "TOKEN_REVOKED");
  const validSince = Number(user.validSince ?? 0);
  if (Number.isFinite(validSince) && identity.authenticatedAt < validSince) {
    throw new AccountHttpError(401, "TOKEN_REVOKED");
  }
}

let firebaseAccessToken: { value: string; expiresAt: number } | undefined;

async function firebaseAccountCall(
  env: WorkerEnv,
  operation: "lookup" | "update" | "delete",
  body: Record<string, unknown>,
  allowMissing = false,
): Promise<Record<string, any>> {
  if (!env.FIREBASE_PROJECT_ID || !env.FIREBASE_SERVICE_ACCOUNT_EMAIL ||
      !env.FIREBASE_SERVICE_ACCOUNT_PRIVATE_KEY) {
    throw new AccountHttpError(503, "REVOCATION_CHECK_UNAVAILABLE");
  }
  const accessToken = await getFirebaseAccessToken(env);
  const response = await fetch(
    `https://identitytoolkit.googleapis.com/v1/projects/${encodeURIComponent(env.FIREBASE_PROJECT_ID)}/accounts:${operation}`,
    {
      method: "POST",
      headers: { Authorization: `Bearer ${accessToken}`, "Content-Type": "application/json" },
      body: JSON.stringify(body),
    },
  );
  if (!response.ok) {
    const failure = await response.json().catch(() => ({})) as { error?: { message?: string } };
    if (allowMissing && (response.status === 404 || failure.error?.message === "USER_NOT_FOUND")) return {};
    throw new AccountHttpError(503, "REVOCATION_CHECK_UNAVAILABLE");
  }
  return await response.json() as Record<string, any>;
}

async function getFirebaseAccessToken(env: WorkerEnv): Promise<string> {
  const now = Math.floor(Date.now() / 1000);
  if (firebaseAccessToken && firebaseAccessToken.expiresAt > now + 60) return firebaseAccessToken.value;
  const privateKey = await importPKCS8(
    env.FIREBASE_SERVICE_ACCOUNT_PRIVATE_KEY!.replace(/\\n/g, "\n"),
    "RS256",
  );
  const assertion = await new SignJWT({
    scope: "https://www.googleapis.com/auth/identitytoolkit",
  })
    .setProtectedHeader({ alg: "RS256", typ: "JWT" })
    .setIssuer(env.FIREBASE_SERVICE_ACCOUNT_EMAIL!)
    .setSubject(env.FIREBASE_SERVICE_ACCOUNT_EMAIL!)
    .setAudience("https://oauth2.googleapis.com/token")
    .setIssuedAt(now)
    .setExpirationTime(now + 3600)
    .sign(privateKey);
  const tokenResponse = await fetch("https://oauth2.googleapis.com/token", {
    method: "POST",
    headers: { "Content-Type": "application/x-www-form-urlencoded" },
    body: new URLSearchParams({
      grant_type: "urn:ietf:params:oauth:grant-type:jwt-bearer",
      assertion,
    }),
  });
  if (!tokenResponse.ok) throw new AccountHttpError(503, "REVOCATION_CHECK_UNAVAILABLE");
  const token = await tokenResponse.json() as { access_token?: string; expires_in?: number };
  if (!token.access_token) throw new AccountHttpError(503, "REVOCATION_CHECK_UNAVAILABLE");
  firebaseAccessToken = {
    value: token.access_token,
    expiresAt: now + (token.expires_in ?? 3600),
  };
  return token.access_token;
}

async function synchronizeGoogleAvatar(
  sql: Sql,
  bucket: R2BucketLike | undefined,
  userId: string,
  sourceUrl: string,
  forceEnable: boolean,
): Promise<void> {
  if (!bucket) throw new Error("storage-unavailable");
  if (!isSafeGooglePhotoUrl(sourceUrl)) throw new Error("invalid-provider-photo");
  const [current] = await sql`
    SELECT avatar_object_key, avatar_content_hash, avatar_import_version,
           google_avatar_sync_enabled
    FROM profiles WHERE user_id = ${userId}::uuid
  `;
  if (!current || (!forceEnable && !current.google_avatar_sync_enabled)) return;
  const response = await fetch(sourceUrl, { redirect: "error" });
  const bytes = await readLimitedBytes(response, MAX_AVATAR_BYTES);
  const contentType = response.headers.get("Content-Type")?.split(";")[0]?.trim().toLowerCase() ?? "";
  if (!response.ok || bytes.byteLength < 1 || !hasValidImageSignature(contentType, bytes)) {
    throw new Error("invalid-provider-photo");
  }
  const contentHash = await sha256BytesHex(bytes);
  if (current.avatar_object_key && String(current.avatar_content_hash ?? "") === contentHash) {
    await sql`
      UPDATE profiles SET avatar_import_state = 'READY', avatar_source = 'GOOGLE',
        google_avatar_sync_enabled = TRUE, updated_at = now()
      WHERE user_id = ${userId}::uuid
    `;
    return;
  }
  const nextVersion = Number(current.avatar_import_version ?? 0) + 1;
  const objectKey = `profiles/${userId}/google-${nextVersion}-${contentHash.slice(0, 16)}`;
  await bucket.put(objectKey, bytes, { httpMetadata: { contentType } });
  const [updated] = await sql`
    UPDATE profiles SET avatar_object_key = ${objectKey}, avatar_import_state = 'READY',
      avatar_import_version = ${nextVersion}, avatar_source = 'GOOGLE',
      avatar_content_hash = ${contentHash}, google_avatar_sync_enabled = TRUE,
      avatar_updated_at = now(), updated_at = now()
    WHERE user_id = ${userId}::uuid AND (google_avatar_sync_enabled = TRUE OR ${forceEnable})
    RETURNING user_id
  `;
  if (!updated) {
    await bucket.delete(objectKey);
    return;
  }
  if (current.avatar_object_key && String(current.avatar_object_key) !== objectKey) {
    await sql`
      INSERT INTO outbox_events (aggregate_type, aggregate_id, event_type, payload)
      VALUES ('ACCOUNT', ${userId}::uuid, 'AVATAR_DELETE_REQUESTED',
        ${sql.json({ objectKey: String(current.avatar_object_key) })})
    `;
  }
}

async function markOutboxProcessed(sql: Sql, id: string) {
  await sql`
    UPDATE outbox_events SET payload = '{}'::jsonb, processed_at = now()
    WHERE id = ${id}::uuid
  `;
}

async function enforceRateLimit(
  sql: Sql,
  principal: string,
  operation: string,
  maximum: number,
) {
  const hash = await sha256(principal);
  const [row] = await sql`
    INSERT INTO account_rate_limits (principal_hash, operation, window_start, request_count)
    VALUES (${hash}, ${operation}, date_trunc('minute', now()), 1)
    ON CONFLICT (principal_hash, operation, window_start)
    DO UPDATE SET request_count = account_rate_limits.request_count + 1
    RETURNING request_count
  `;
  if (Number(row.request_count) > maximum) throw new AccountHttpError(429, "RATE_LIMITED");
}

async function readIdempotency(
  sql: any,
  userId: string,
  operation: string,
  key: string,
  requestHash: string,
): Promise<Record<string, unknown> | null> {
  const [row] = await sql`
    SELECT request_hash, response_json FROM idempotency_records
    WHERE user_id = ${userId}::uuid AND operation = ${operation}
      AND idempotency_key = ${key} AND expires_at > now()
  `;
  if (!row) return null;
  if (row.request_hash !== requestHash) throw new AccountHttpError(409, "IDEMPOTENCY_KEY_REUSED");
  return objectPayload(row.response_json);
}

async function storeIdempotency(
  sql: any,
  userId: string,
  operation: string,
  key: string,
  requestHash: string,
  status: number,
  response: Record<string, unknown>,
) {
  await sql`
    INSERT INTO idempotency_records (
      user_id, operation, idempotency_key, request_hash,
      response_status, response_json, expires_at
    ) VALUES (
      ${userId}::uuid, ${operation}, ${key}, ${requestHash},
      ${status}, ${sql.json(response as any)}, now() + interval '24 hours'
    ) ON CONFLICT (user_id, operation, idempotency_key) DO NOTHING
  `;
}

function accountPayload(row: any): Record<string, unknown> {
  return {
    state: "READY",
    accountId: String(row.user_id ?? row.userId),
    profile: profilePayload(row),
  };
}

function profilePayload(row: any): Record<string, unknown> {
  return {
    username: String(row.username),
    displayName: String(row.display_name),
    version: Number(row.version),
    character: row.character_key ? String(row.character_key) : null,
    avatar: {
      state: String(row.avatar_import_state ?? "NONE"),
      available: Boolean(row.avatar_object_key),
      revision: Number(row.avatar_import_version ?? 0),
      googleSyncEnabled: Boolean(row.google_avatar_sync_enabled),
      source: String(row.avatar_source ?? "NONE"),
    },
    updatedAt: row.updated_at ? new Date(row.updated_at).toISOString() : new Date(0).toISOString(),
  };
}

function enforceInternalRevocation(validAfter: Date | undefined, identity: VerifiedIdentity) {
  if (validAfter && identity.issuedAt * 1000 < validAfter.getTime()) {
    throw new AccountHttpError(401, "TOKEN_REVOKED");
  }
}

function requireActive(status: string) {
  if (status === "DELETION_PENDING") throw new AccountHttpError(409, "ACCOUNT_DELETION_PENDING");
  if (status !== "ACTIVE") throw new AccountHttpError(403, "ACCOUNT_NOT_ACTIVE");
}

function requireIdempotencyKey(request: Request): string {
  const key = request.headers.get("Idempotency-Key")?.trim();
  if (!key || !/^[A-Za-z0-9._:-]{8,128}$/.test(key)) {
    throw new AccountHttpError(400, "IDEMPOTENCY_KEY_REQUIRED");
  }
  return key;
}

function validUsername(username: string): boolean {
  return USERNAME_PATTERN.test(username) && !username.includes("__");
}

function cleanDisplayName(value: string): string {
  return value.trim().replace(/[\u0000-\u001F\u007F]/gu, "").replace(/\s+/gu, " ").slice(0, 80);
}

export function isSafeGooglePhotoUrl(value: string): boolean {
  try {
    const url = new URL(value);
    return url.protocol === "https:" &&
      (url.hostname === "googleusercontent.com" || url.hostname.endsWith(".googleusercontent.com"));
  } catch {
    return false;
  }
}

export function hasValidImageSignature(contentType: string, bytes: Uint8Array): boolean {
  if (contentType === "image/jpeg") return bytes.length >= 3 && bytes[0] === 0xff && bytes[1] === 0xd8 && bytes[2] === 0xff;
  if (contentType === "image/png") return bytes.length >= 8 && bytes.slice(0, 8).every((value, index) => value === [0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a][index]);
  if (contentType === "image/webp") return bytes.length >= 12 &&
    new TextDecoder().decode(bytes.slice(0, 4)) === "RIFF" &&
    new TextDecoder().decode(bytes.slice(8, 12)) === "WEBP";
  return false;
}

async function readLimitedBytes(response: Response, maximum: number): Promise<Uint8Array> {
  const declaredLength = Number(response.headers.get("Content-Length") ?? 0);
  if (Number.isFinite(declaredLength) && declaredLength > maximum) throw new Error("too-large");
  if (!response.body) return new Uint8Array();
  const reader = response.body.getReader();
  const chunks: Uint8Array[] = [];
  let total = 0;
  while (true) {
    const { done, value } = await reader.read();
    if (done) break;
    total += value.byteLength;
    if (total > maximum) {
      await reader.cancel();
      throw new Error("too-large");
    }
    chunks.push(value);
  }
  const result = new Uint8Array(total);
  let offset = 0;
  for (const chunk of chunks) {
    result.set(chunk, offset);
    offset += chunk.byteLength;
  }
  return result;
}

async function safeJson(request: Request): Promise<unknown> {
  try {
    return await request.json();
  } catch {
    return null;
  }
}

async function sha256(value: string): Promise<string> {
  const bytes = await crypto.subtle.digest("SHA-256", new TextEncoder().encode(value));
  return [...new Uint8Array(bytes)].map((byte) => byte.toString(16).padStart(2, "0")).join("");
}

async function sha256BytesHex(value: Uint8Array): Promise<string> {
  const digest = await crypto.subtle.digest("SHA-256", new Uint8Array(value).buffer as ArrayBuffer);
  return [...new Uint8Array(digest)].map((byte) => byte.toString(16).padStart(2, "0")).join("");
}

function objectPayload(value: unknown): Record<string, any> {
  if (value && typeof value === "object") return value as Record<string, any>;
  if (typeof value === "string") {
    try { return JSON.parse(value) as Record<string, any>; } catch { return {}; }
  }
  return {};
}

function isUniqueViolation(error: unknown): boolean {
  return Boolean(error && typeof error === "object" && "code" in error && error.code === "23505");
}

class AccountHttpError extends Error {
  constructor(readonly status: number, readonly code: string) { super(code); }
}

interface AccountRow {
  userId: string;
  status: string;
  tokenValidAfter?: Date;
}

function json(body: unknown, status: number, requestId: string): Response {
  return new Response(JSON.stringify(body), {
    status,
    headers: { "Content-Type": "application/json", "X-Request-Id": requestId },
  });
}

function problem(status: number, code: string, requestId: string): Response {
  return json({ error: { code, message: userMessage(code) }, requestId }, status, requestId);
}

function userMessage(code: string): string {
  switch (code) {
    case "ACCOUNT_ACTIVATION_REQUIRED": return "Set up your Split Pay profile to continue.";
    case "ACCOUNT_DELETION_PENDING": return "This account is pending deletion.";
    case "USERNAME_UNAVAILABLE": return "That username is not available.";
    case "PROFILE_VERSION_CONFLICT": return "Your profile changed. Refresh and try again.";
    case "RECENT_AUTHENTICATION_REQUIRED": return "Sign in with Google again to continue.";
    case "RATE_LIMITED": return "Too many attempts. Wait a moment and try again.";
    case "DATABASE_UNAVAILABLE": return "Account services are temporarily unavailable.";
    case "AVATAR_STORAGE_UNAVAILABLE": return "Profile photos are temporarily unavailable.";
    default: return "The account request could not be completed.";
  }
}
