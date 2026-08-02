import { z } from "zod";

export const bootstrapSchema = z.object({
  displayName: z.string().trim().min(1).max(80),
  username: z.string().trim().toLowerCase().regex(/^[a-z][a-z0-9_]{1,22}[a-z0-9]$/),
  importGooglePhoto: z.boolean(),
  legalAcceptance: z.object({
    termsVersion: z.string().trim().min(1).max(80),
    privacyVersion: z.string().trim().min(1).max(80),
  }),
}).strict().refine(({ username }) => !username.includes("__"), {
  path: ["username"],
  message: "Consecutive underscores are not allowed",
});

export const profilePatchSchema = z.object({
  displayName: z.string().trim().min(1).max(80),
  username: z.string().trim().toLowerCase().regex(/^[a-z][a-z0-9_]{1,22}[a-z0-9]$/),
}).strict().refine(({ username }) => !username.includes("__"), {
  path: ["username"],
  message: "Consecutive underscores are not allowed",
});

export const deletionSchema = z.object({
  confirmation: z.literal("DELETE"),
});
