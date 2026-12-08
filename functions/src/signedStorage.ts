import * as crypto from "node:crypto";
import { onCall, HttpsError } from "firebase-functions/v2/https";
import { Firestore, FieldValue, Timestamp } from "firebase-admin/firestore";
import {
  FINORA_FUNCTIONS_REGION,
  FINORA_STORAGE_BUCKET,
  getFinoraDb,
  getFinoraStorage,
  logInfo,
  logWarn,
} from "./config";
import {
  enforceRateLimit,
  hashSha256,
  isValidId,
  sanitizeShortString,
} from "./shared/validation";

export type StorageBucketCategory =
  | "USER_PROFILE"
  | "WORKSPACE_RECEIPT"
  | "WORKSPACE_DOCUMENT"
  | "INVOICE_ATTACHMENT"
  | "BUSINESS_DOCUMENT";

interface BucketPolicy {
  maxBytes: number;
  allowedMimes: readonly string[];
  ownerOrAdminOnlyWrite: boolean;
  workspaceScoped: boolean;
  requiresInvoiceId: boolean;
}

export const STORAGE_BUCKET_POLICIES: Record<StorageBucketCategory, BucketPolicy> = {
  USER_PROFILE: {
    maxBytes: 2 * 1024 * 1024,
    allowedMimes: ["image/jpeg", "image/png", "image/webp"],
    ownerOrAdminOnlyWrite: false,
    workspaceScoped: false,
    requiresInvoiceId: false,
  },
  WORKSPACE_RECEIPT: {
    maxBytes: 5 * 1024 * 1024,
    allowedMimes: ["image/jpeg", "image/png", "image/webp", "application/pdf"],
    ownerOrAdminOnlyWrite: false,
    workspaceScoped: true,
    requiresInvoiceId: false,
  },
  WORKSPACE_DOCUMENT: {
    maxBytes: 10 * 1024 * 1024,
    allowedMimes: ["image/jpeg", "image/png", "image/webp", "application/pdf"],
    ownerOrAdminOnlyWrite: false,
    workspaceScoped: true,
    requiresInvoiceId: false,
  },
  INVOICE_ATTACHMENT: {
    maxBytes: 10 * 1024 * 1024,
    allowedMimes: ["image/jpeg", "image/png", "image/webp", "application/pdf"],
    ownerOrAdminOnlyWrite: false,
    workspaceScoped: true,
    requiresInvoiceId: true,
  },
  BUSINESS_DOCUMENT: {
    maxBytes: 10 * 1024 * 1024,
    allowedMimes: ["image/jpeg", "image/png", "image/webp", "application/pdf", "text/csv"],
    ownerOrAdminOnlyWrite: true,
    workspaceScoped: true,
    requiresInvoiceId: false,
  },
};

const MIME_TO_EXTENSION: Record<string, string> = {
  "image/jpeg": "jpg",
  "image/png": "png",
  "image/webp": "webp",
  "application/pdf": "pdf",
  "text/csv": "csv",
};

const SAFE_ORIGINAL_FILENAME_REGEX = /^[a-zA-Z0-9][a-zA-Z0-9._-]{1,118}[a-zA-Z0-9]$/;
const BLOCKED_EXTENSION_REGEX =
  /\.(exe|apk|sh|bat|cmd|ps1|js|mjs|cjs|html|htm|svg|php|jar|dex|so|dll|msi|vbs|scr|com)$/i;

export const UPLOAD_URL_TTL_SECONDS = 300; // 5 minutes
export const DOWNLOAD_URL_TTL_SECONDS = 120; // 2 minutes
export const GCS_IF_GENERATION_MATCH_HEADER = "x-goog-if-generation-match";
export const GCS_CREATE_ONLY_GENERATION_MATCH = "0";

export interface SignedUploadUrlRequest {
  bucketCategory: StorageBucketCategory;
  workspaceId?: string;
  invoiceId?: string;
  fileName: string;
  mimeType: string;
  sizeBytes: number;
}

export interface SignedUploadUrlResponse {
  attachmentId: string;
  objectPath: string;
  uploadUrl: string;
  requiredHeaders: Record<string, string>;
  expiresAtEpochMs: number;
  maxBytes: number;
  mimeType: string;
}

export interface ConfirmStorageUploadRequest {
  attachmentId: string;
  workspaceId?: string;
}

export interface ConfirmStorageUploadResponse {
  attachmentId: string;
  objectPath: string;
  status: "CONFIRMED";
  sizeBytes: number;
  mimeType: string;
}

export interface SignedDownloadUrlRequest {
  attachmentId?: string;
  objectPath?: string;
  workspaceId?: string;
}

export interface SignedDownloadUrlResponse {
  attachmentId?: string;
  objectPath: string;
  downloadUrl: string;
  expiresAtEpochMs: number;
  mimeType: string;
}

export interface StoredObjectMetadata {
  exists: boolean;
  sizeBytes: number;
  contentType: string;
}

export interface SignedStorageAdapter {
  createSignedUploadUrl(params: {
    objectPath: string;
    contentType: string;
    maxBytes: number;
    expiresAtMs: number;
  }): Promise<{ url: string; requiredHeaders: Record<string, string> }>;
  createSignedDownloadUrl(params: {
    objectPath: string;
    expiresAtMs: number;
  }): Promise<string>;
  getObjectMetadata(objectPath: string): Promise<StoredObjectMetadata>;
}

export function createFirebaseSignedStorageAdapter(
  bucketName: string = FINORA_STORAGE_BUCKET
): SignedStorageAdapter {
  return {
    async createSignedUploadUrl(params) {
      const bucket = getFinoraStorage().bucket(bucketName);
      const file = bucket.file(params.objectPath);
      const contentLengthRange = `1,${params.maxBytes}`;
      const [url] = await file.getSignedUrl({
        version: "v4",
        action: "write",
        expires: params.expiresAtMs,
        contentType: params.contentType,
        extensionHeaders: {
          "x-goog-content-length-range": contentLengthRange,
          [GCS_IF_GENERATION_MATCH_HEADER]: GCS_CREATE_ONLY_GENERATION_MATCH,
        },
      });
      return {
        url,
        requiredHeaders: {
          "Content-Type": params.contentType,
          "x-goog-content-length-range": contentLengthRange,
          [GCS_IF_GENERATION_MATCH_HEADER]: GCS_CREATE_ONLY_GENERATION_MATCH,
        },
      };
    },
    async createSignedDownloadUrl(params) {
      const bucket = getFinoraStorage().bucket(bucketName);
      const file = bucket.file(params.objectPath);
      const [url] = await file.getSignedUrl({
        version: "v4",
        action: "read",
        expires: params.expiresAtMs,
      });
      return url;
    },
    async getObjectMetadata(objectPath) {
      const bucket = getFinoraStorage().bucket(bucketName);
      const file = bucket.file(objectPath);
      const [exists] = await file.exists();
      if (!exists) {
        return { exists: false, sizeBytes: 0, contentType: "" };
      }
      const [meta] = await file.getMetadata();
      const sizeNum =
        typeof meta.size === "number"
          ? meta.size
          : typeof meta.size === "string"
            ? Number.parseInt(meta.size, 10)
            : 0;
      return {
        exists: true,
        sizeBytes: Number.isFinite(sizeNum) ? sizeNum : 0,
        contentType: typeof meta.contentType === "string" ? meta.contentType : "",
      };
    },
  };
}

export function isValidBucketCategory(value: unknown): value is StorageBucketCategory {
  return (
    typeof value === "string" &&
    Object.prototype.hasOwnProperty.call(STORAGE_BUCKET_POLICIES, value)
  );
}

export function isSafeOriginalFileName(fileName: unknown): fileName is string {
  if (typeof fileName !== "string") return false;
  const trimmed = fileName.trim();
  if (trimmed.length < 3 || trimmed.length > 120) return false;
  if (trimmed.includes("..") || trimmed.includes("/") || trimmed.includes("\\")) {
    return false;
  }
  if (!SAFE_ORIGINAL_FILENAME_REGEX.test(trimmed)) return false;
  if (BLOCKED_EXTENSION_REGEX.test(trimmed)) return false;
  return true;
}

export function isValidObjectPath(objectPath: unknown): objectPath is string {
  if (typeof objectPath !== "string") return false;
  if (objectPath.length < 8 || objectPath.length > 320) return false;
  if (
    objectPath.startsWith("/") ||
    objectPath.endsWith("/") ||
    objectPath.includes("..") ||
    objectPath.includes("\\") ||
    objectPath.includes("//") ||
    /[\s?#%]/.test(objectPath)
  ) {
    return false;
  }
  return /^[a-zA-Z0-9._/-]+$/.test(objectPath);
}

async function verifyActiveWorkspaceMembership(
  db: Firestore,
  workspaceId: string,
  uid: string
): Promise<{ role: string }> {
  const [wsSnap, memSnap] = await Promise.all([
    db.collection("workspaces").doc(workspaceId).get(),
    db.collection("memberships").doc(`${workspaceId}_${uid}`).get(),
  ]);

  if (!wsSnap.exists || !memSnap.exists) {
    throw new HttpsError(
      "permission-denied",
      "Active workspace membership is required for this storage operation.",
      { reason: "WORKSPACE_ACCESS_DENIED" }
    );
  }

  const memData = memSnap.data();
  const wsData = wsSnap.data();
  const memberUids = Array.isArray(wsData?.memberUids)
    ? (wsData!.memberUids as unknown[])
    : [];

  if (memData?.status !== "ACTIVE" || !memberUids.includes(uid)) {
    throw new HttpsError(
      "permission-denied",
      "Active workspace membership is required for this storage operation.",
      { reason: "WORKSPACE_ACCESS_DENIED" }
    );
  }

  const role = typeof memData?.role === "string" ? memData.role : "";
  if (!["OWNER", "ADMIN", "MEMBER", "VIEWER"].includes(role)) {
    throw new HttpsError("permission-denied", "Invalid workspace role.", {
      reason: "WORKSPACE_ACCESS_DENIED",
    });
  }

  return { role };
}

function buildUnpredictableObjectPath(params: {
  bucketCategory: StorageBucketCategory;
  uid: string;
  workspaceId?: string;
  invoiceId?: string;
  attachmentId: string;
  extension: string;
}): string {
  const entropy = crypto.randomBytes(8).toString("hex");
  const safeFile = `${params.attachmentId}_${entropy}.${params.extension}`;
  switch (params.bucketCategory) {
    case "USER_PROFILE":
      return `users/${params.uid}/profile/${safeFile}`;
    case "WORKSPACE_RECEIPT":
      return `workspaces/${params.workspaceId}/receipts/${safeFile}`;
    case "WORKSPACE_DOCUMENT":
      return `workspaces/${params.workspaceId}/documents/${safeFile}`;
    case "INVOICE_ATTACHMENT":
      return `workspaces/${params.workspaceId}/invoices/${params.invoiceId}/${safeFile}`;
    case "BUSINESS_DOCUMENT":
      return `workspaces/${params.workspaceId}/businessDocs/${safeFile}`;
  }
}

/**
 * Issues a short-lived V4 Signed Upload URL after validating auth, active workspace RBAC
 * against FINORA's named Firestore DB, bucket/MIME/size caps, and generating an unpredictable
 * server-controlled object path. Never logs or stores signed URLs.
 */
export async function requestStorageUploadUrlCore(
  db: Firestore,
  signer: SignedStorageAdapter,
  uid: string,
  input: SignedUploadUrlRequest,
  nowMs: number = Date.now()
): Promise<SignedUploadUrlResponse> {
  if (!uid || !isValidId(uid)) {
    throw new HttpsError("unauthenticated", "Authentication required.");
  }
  if (!isValidBucketCategory(input.bucketCategory)) {
    throw new HttpsError("invalid-argument", "Unsupported storage bucket category.");
  }

  const policy = STORAGE_BUCKET_POLICIES[input.bucketCategory];
  if (!isSafeOriginalFileName(input.fileName)) {
    throw new HttpsError(
      "invalid-argument",
      "Filename contains disallowed characters, path traversal, or a blocked extension."
    );
  }

  const normalizedMime =
    typeof input.mimeType === "string" ? input.mimeType.trim().toLowerCase() : "";
  if (!policy.allowedMimes.includes(normalizedMime)) {
    throw new HttpsError(
      "invalid-argument",
      `MIME type '${normalizedMime}' is not allowed for ${input.bucketCategory}.`
    );
  }

  if (
    typeof input.sizeBytes !== "number" ||
    !Number.isInteger(input.sizeBytes) ||
    input.sizeBytes <= 0 ||
    input.sizeBytes > policy.maxBytes
  ) {
    throw new HttpsError(
      "invalid-argument",
      `File size must be between 1 byte and ${policy.maxBytes} bytes.`
    );
  }

  let validatedWorkspaceId: string | undefined;
  let validatedInvoiceId: string | undefined;

  if (policy.workspaceScoped) {
    if (!isValidId(input.workspaceId)) {
      throw new HttpsError("invalid-argument", "A valid workspaceId is required.");
    }
    validatedWorkspaceId = input.workspaceId;
    const { role } = await verifyActiveWorkspaceMembership(db, validatedWorkspaceId, uid);

    if (policy.ownerOrAdminOnlyWrite) {
      if (role !== "OWNER" && role !== "ADMIN") {
        throw new HttpsError(
          "permission-denied",
          "Only workspace OWNER or ADMIN can upload business documents.",
          { reason: "FORBIDDEN_STORAGE_ROLE" }
        );
      }
    } else if (!["OWNER", "ADMIN", "MEMBER"].includes(role)) {
      throw new HttpsError(
        "permission-denied",
        "VIEWER role cannot upload workspace files.",
        { reason: "FORBIDDEN_STORAGE_ROLE" }
      );
    }

    if (policy.requiresInvoiceId) {
      if (!isValidId(input.invoiceId)) {
        throw new HttpsError(
          "invalid-argument",
          "A valid invoiceId is required for invoice attachments."
        );
      }
      validatedInvoiceId = input.invoiceId;
    }
  }

  const extension = MIME_TO_EXTENSION[normalizedMime];
  if (!extension) {
    throw new HttpsError("invalid-argument", "Unsupported MIME extension mapping.");
  }

  const attachmentId = `att_${crypto.randomUUID().replace(/-/g, "")}`;
  const objectPath = buildUnpredictableObjectPath({
    bucketCategory: input.bucketCategory,
    uid,
    workspaceId: validatedWorkspaceId,
    invoiceId: validatedInvoiceId,
    attachmentId,
    extension,
  });

  const expiresAtEpochMs = nowMs + UPLOAD_URL_TTL_SECONDS * 1000;
  const signed = await signer.createSignedUploadUrl({
    objectPath,
    contentType: normalizedMime,
    maxBytes: policy.maxBytes,
    expiresAtMs: expiresAtEpochMs,
  });

  // Persist ONLY stable non-secret attachment metadata (NEVER store signedUrl!)
  const metadataRef = validatedWorkspaceId
    ? db
        .collection("workspaces")
        .doc(validatedWorkspaceId)
        .collection("attachments")
        .doc(attachmentId)
    : db.collection("users").doc(uid).collection("attachments").doc(attachmentId);

  const now = FieldValue.serverTimestamp();
  await metadataRef.set({
    attachmentId,
    bucketCategory: input.bucketCategory,
    workspaceId: validatedWorkspaceId || null,
    invoiceId: validatedInvoiceId || null,
    ownerUid: uid,
    uploadedByUid: uid,
    objectPath,
    originalFileName: sanitizeShortString(input.fileName, "attachment", 120),
    mimeType: normalizedMime,
    expectedSizeBytes: input.sizeBytes,
    actualSizeBytes: null,
    status: "PENDING_UPLOAD",
    uploadUrlExpiresAt: Timestamp.fromMillis(expiresAtEpochMs),
    createdAt: now,
    updatedAt: now,
  });

  logInfo("storage_upload_url_issued", {
    attachmentId,
    bucketCategory: input.bucketCategory,
    workspaceScoped: policy.workspaceScoped,
    uidHash: hashSha256(uid).slice(0, 12),
    ttlSeconds: UPLOAD_URL_TTL_SECONDS,
  });

  return {
    attachmentId,
    objectPath,
    uploadUrl: signed.url,
    requiredHeaders: {
      ...signed.requiredHeaders,
      [GCS_IF_GENERATION_MATCH_HEADER]: GCS_CREATE_ONLY_GENERATION_MATCH,
    },
    expiresAtEpochMs,
    maxBytes: policy.maxBytes,
    mimeType: normalizedMime,
  };
}

/**
 * Confirms an uploaded object exists in Storage and matches the authorized MIME & size policy
 * before marking the attachment CONFIRMED. Clients must NOT declare upload success until this succeeds.
 */
export async function confirmStorageUploadCore(
  db: Firestore,
  signer: SignedStorageAdapter,
  uid: string,
  input: ConfirmStorageUploadRequest,
  nowMs: number = Date.now()
): Promise<ConfirmStorageUploadResponse> {
  if (!uid || !isValidId(uid)) {
    throw new HttpsError("unauthenticated", "Authentication required.");
  }
  if (!isValidId(input.attachmentId)) {
    throw new HttpsError("invalid-argument", "Valid attachmentId is required.");
  }
  if (input.workspaceId !== undefined && input.workspaceId !== "" && !isValidId(input.workspaceId)) {
    throw new HttpsError("invalid-argument", "Invalid workspaceId.");
  }

  const workspaceId = input.workspaceId && input.workspaceId.length > 0 ? input.workspaceId : undefined;
  let callerRole: string | undefined;
  if (workspaceId) {
    const membership = await verifyActiveWorkspaceMembership(db, workspaceId, uid);
    callerRole = membership.role;
    if (!["OWNER", "ADMIN", "MEMBER"].includes(callerRole)) {
      throw new HttpsError("permission-denied", "VIEWER role cannot confirm uploads.", {
        reason: "FORBIDDEN_STORAGE_ROLE",
      });
    }
  }

  const metadataRef = workspaceId
    ? db.collection("workspaces").doc(workspaceId).collection("attachments").doc(input.attachmentId)
    : db.collection("users").doc(uid).collection("attachments").doc(input.attachmentId);

  const snap = await metadataRef.get();
  if (!snap.exists) {
    throw new HttpsError("not-found", "Attachment upload session was not found.", {
      reason: "ATTACHMENT_NOT_FOUND",
    });
  }

  const data = snap.data()!;
  if (data.uploadedByUid !== uid) {
    throw new HttpsError("permission-denied", "Only the uploading user can confirm this upload.");
  }
  if ((data.workspaceId ?? null) !== (workspaceId ?? null)) {
    throw new HttpsError("permission-denied", "Attachment workspace scope mismatch.");
  }

  const category = data.bucketCategory as StorageBucketCategory;
  if (!isValidBucketCategory(category)) {
    throw new HttpsError("failed-precondition", "Corrupted attachment bucket metadata.");
  }
  const policy = STORAGE_BUCKET_POLICIES[category];
  if (policy.ownerOrAdminOnlyWrite && callerRole !== "OWNER" && callerRole !== "ADMIN") {
    throw new HttpsError(
      "permission-denied",
      "Only workspace OWNER or ADMIN can confirm business document uploads.",
      { reason: "FORBIDDEN_STORAGE_ROLE" }
    );
  }
  const objectPath = String(data.objectPath || "");
  if (!isValidObjectPath(objectPath)) {
    throw new HttpsError("failed-precondition", "Invalid stored object path.");
  }

  // Idempotent confirmation if already CONFIRMED
  if (data.status === "CONFIRMED") {
    return {
      attachmentId: input.attachmentId,
      objectPath,
      status: "CONFIRMED",
      sizeBytes: typeof data.actualSizeBytes === "number" ? data.actualSizeBytes : Number(data.expectedSizeBytes || 0),
      mimeType: String(data.mimeType || ""),
    };
  }

  const expiresAtMs =
    data.uploadUrlExpiresAt instanceof Timestamp ? data.uploadUrlExpiresAt.toMillis() : 0;
  if (expiresAtMs > 0 && nowMs > expiresAtMs + 60_000) {
    throw new HttpsError(
      "deadline-exceeded",
      "Upload authorization window expired. Request a fresh upload URL.",
      { reason: "UPLOAD_URL_EXPIRED" }
    );
  }

  const storedMeta = await signer.getObjectMetadata(objectPath);
  if (!storedMeta.exists) {
    throw new HttpsError(
      "failed-precondition",
      "Uploaded file was not found in Storage. Complete the PUT transfer before confirming.",
      { reason: "OBJECT_NOT_UPLOADED" }
    );
  }
  if (storedMeta.sizeBytes <= 0 || storedMeta.sizeBytes > policy.maxBytes) {
    throw new HttpsError(
      "failed-precondition",
      `Stored object size (${storedMeta.sizeBytes} bytes) violates bucket policy.`,
      { reason: "OBJECT_POLICY_VIOLATION" }
    );
  }
  const actualMime = storedMeta.contentType.split(";")[0].trim().toLowerCase();
  const expectedMime = String(data.mimeType || "").trim().toLowerCase();
  if (!policy.allowedMimes.includes(actualMime) || (expectedMime && actualMime !== expectedMime)) {
    throw new HttpsError(
      "failed-precondition",
      `Stored object MIME type '${actualMime}' does not match authorized policy/ticket MIME.`,
      { reason: "OBJECT_POLICY_VIOLATION" }
    );
  }

  const now = FieldValue.serverTimestamp();
  await metadataRef.update({
    status: "CONFIRMED",
    actualSizeBytes: storedMeta.sizeBytes,
    mimeType: actualMime,
    confirmedAt: now,
    updatedAt: now,
  });

  logInfo("storage_upload_confirmed", {
    attachmentId: input.attachmentId,
    bucketCategory: category,
    sizeBytes: storedMeta.sizeBytes,
    uidHash: hashSha256(uid).slice(0, 12),
  });

  return {
    attachmentId: input.attachmentId,
    objectPath,
    status: "CONFIRMED",
    sizeBytes: storedMeta.sizeBytes,
    mimeType: actualMime,
  };
}

/**
 * Re-validates ownership / active workspace membership against FINORA's named Firestore DB
 * and issues a short-lived V4 Signed Download URL. Rejects path traversal, unconfirmed objects,
 * and unauthorized cross-user / cross-workspace requests. Never logs signed URLs.
 */
export async function requestStorageDownloadUrlCore(
  db: Firestore,
  signer: SignedStorageAdapter,
  uid: string,
  input: SignedDownloadUrlRequest,
  nowMs: number = Date.now()
): Promise<SignedDownloadUrlResponse> {
  if (!uid || !isValidId(uid)) {
    throw new HttpsError("unauthenticated", "Authentication required.");
  }

  const hasAttachmentId = typeof input.attachmentId === "string" && input.attachmentId.trim().length > 0;
  const hasObjectPath = typeof input.objectPath === "string" && input.objectPath.trim().length > 0;
  if (!hasAttachmentId && !hasObjectPath) {
    throw new HttpsError("invalid-argument", "Provide attachmentId or objectPath.");
  }

  let resolvedObjectPath = "";
  let resolvedMime = "application/octet-stream";
  let resolvedAttachmentId: string | undefined;

  if (hasAttachmentId) {
    const attId = input.attachmentId!.trim();
    if (!isValidId(attId)) {
      throw new HttpsError("invalid-argument", "Invalid attachmentId.");
    }
    const wsId = input.workspaceId?.trim();
    if (wsId && !isValidId(wsId)) {
      throw new HttpsError("invalid-argument", "Invalid workspaceId.");
    }

    if (wsId) {
      await verifyActiveWorkspaceMembership(db, wsId, uid);
      const attSnap = await db
        .collection("workspaces")
        .doc(wsId)
        .collection("attachments")
        .doc(attId)
        .get();
      if (!attSnap.exists) {
        throw new HttpsError("not-found", "Attachment not found in workspace.", {
          reason: "ATTACHMENT_NOT_FOUND",
        });
      }
      const data = attSnap.data()!;
      if (data.status !== "CONFIRMED") {
        throw new HttpsError("failed-precondition", "Attachment upload is not yet confirmed.");
      }
      resolvedObjectPath = String(data.objectPath || "");
      if (!resolvedObjectPath.startsWith(`workspaces/${wsId}/`)) {
        throw new HttpsError("permission-denied", "Attachment path workspace mismatch.");
      }
      resolvedMime = String(data.mimeType || resolvedMime);
      resolvedAttachmentId = attId;
    } else {
      const attSnap = await db
        .collection("users")
        .doc(uid)
        .collection("attachments")
        .doc(attId)
        .get();
      if (!attSnap.exists) {
        throw new HttpsError("not-found", "User attachment not found.", {
          reason: "ATTACHMENT_NOT_FOUND",
        });
      }
      const data = attSnap.data()!;
      if (data.ownerUid !== uid || data.status !== "CONFIRMED") {
        throw new HttpsError("permission-denied", "Attachment is unavailable or unauthorized.");
      }
      resolvedObjectPath = String(data.objectPath || "");
      if (!resolvedObjectPath.startsWith(`users/${uid}/`)) {
        throw new HttpsError("permission-denied", "Attachment path owner mismatch.");
      }
      resolvedMime = String(data.mimeType || resolvedMime);
      resolvedAttachmentId = attId;
    }
  } else {
    const rawPath = input.objectPath!.trim();
    if (!isValidObjectPath(rawPath)) {
      throw new HttpsError("invalid-argument", "Invalid or unsafe objectPath.");
    }

    const segments = rawPath.split("/");
    if (segments[0] === "users") {
      if (
        segments.length !== 4 ||
        segments[1] !== uid ||
        !["profile", "avatar"].includes(segments[2]) ||
        !isSafeOriginalFileName(segments[3])
      ) {
        throw new HttpsError(
          "permission-denied",
          "Cannot access another user's private storage files."
        );
      }
      resolvedObjectPath = rawPath;
    } else if (segments[0] === "workspaces") {
      const wsId = segments[1];
      const prefix = segments[2];
      if (!isValidId(wsId)) {
        throw new HttpsError("invalid-argument", "Malformed workspace object path.");
      }
      if (input.workspaceId && input.workspaceId.trim() !== wsId) {
        throw new HttpsError("permission-denied", "Workspace path mismatch.");
      }
      let fileSegment = "";
      if (prefix === "invoices") {
        if (segments.length !== 5 || !isValidId(segments[3]) || !isSafeOriginalFileName(segments[4])) {
          throw new HttpsError("invalid-argument", "Malformed invoice attachment path.");
        }
        fileSegment = segments[4];
      } else if (["receipts", "documents", "businessDocs"].includes(prefix)) {
        if (segments.length !== 4 || !isSafeOriginalFileName(segments[3])) {
          throw new HttpsError("invalid-argument", "Malformed workspace storage path.");
        }
        fileSegment = segments[3];
      } else {
        throw new HttpsError("permission-denied", "Unsupported workspace storage prefix.");
      }
      await verifyActiveWorkspaceMembership(db, wsId, uid);

      // Enforce CONFIRMED server-side metadata for workspace objectPath downloads
      // so unconfirmed / policy-violating uploads cannot bypass confirmStorageUpload.
      const attMatch = /^(att_[a-f0-9]{32})_[a-f0-9]{16}\.[a-z0-9]+$/i.exec(fileSegment);
      if (!attMatch) {
        throw new HttpsError(
          "permission-denied",
          "Workspace downloads require a server-registered confirmed attachment.",
          { reason: "UNREGISTERED_WORKSPACE_OBJECT" }
        );
      }
      const derivedAttachmentId = attMatch[1];
      const attSnap = await db
        .collection("workspaces")
        .doc(wsId)
        .collection("attachments")
        .doc(derivedAttachmentId)
        .get();
      if (!attSnap.exists) {
        throw new HttpsError("not-found", "Attachment metadata not found in workspace.", {
          reason: "ATTACHMENT_NOT_FOUND",
        });
      }
      const attData = attSnap.data()!;
      if (attData.status !== "CONFIRMED" || attData.objectPath !== rawPath) {
        throw new HttpsError(
          "failed-precondition",
          "Attachment upload is not yet confirmed.",
          { reason: "ATTACHMENT_NOT_CONFIRMED" }
        );
      }
      resolvedAttachmentId = derivedAttachmentId;
      resolvedMime = String(attData.mimeType || resolvedMime);
      resolvedObjectPath = rawPath;
    } else {
      throw new HttpsError("permission-denied", "Storage path is outside authorized prefixes.");
    }
  }

  if (!isValidObjectPath(resolvedObjectPath)) {
    throw new HttpsError("invalid-argument", "Resolved storage path failed validation.");
  }

  const storedMeta = await signer.getObjectMetadata(resolvedObjectPath);
  if (!storedMeta.exists) {
    throw new HttpsError("not-found", "Requested file does not exist in Storage.", {
      reason: "OBJECT_NOT_FOUND",
    });
  }
  const normalizedStoredMime = storedMeta.contentType.split(";")[0].trim().toLowerCase();
  if (normalizedStoredMime && !Object.prototype.hasOwnProperty.call(MIME_TO_EXTENSION, normalizedStoredMime)) {
    throw new HttpsError(
      "failed-precondition",
      `Stored object MIME type '${normalizedStoredMime}' is disallowed for download.`,
      { reason: "OBJECT_POLICY_VIOLATION" }
    );
  }
  if (normalizedStoredMime) {
    resolvedMime = normalizedStoredMime;
  }

  const expiresAtEpochMs = nowMs + DOWNLOAD_URL_TTL_SECONDS * 1000;
  const downloadUrl = await signer.createSignedDownloadUrl({
    objectPath: resolvedObjectPath,
    expiresAtMs: expiresAtEpochMs,
  });

  logInfo("storage_download_url_issued", {
    attachmentId: resolvedAttachmentId || null,
    uidHash: hashSha256(uid).slice(0, 12),
    ttlSeconds: DOWNLOAD_URL_TTL_SECONDS,
  });

  return {
    attachmentId: resolvedAttachmentId,
    objectPath: resolvedObjectPath,
    downloadUrl,
    expiresAtEpochMs,
    mimeType: resolvedMime,
  };
}

// --- Exported Firebase Callable Cloud Functions (v2) ---

export const requestStorageUploadUrl = onCall(
  { region: FINORA_FUNCTIONS_REGION, enforceAppCheck: false },
  async (request) => {
    const uid = request.auth?.uid;
    if (!uid) {
      throw new HttpsError("unauthenticated", "Authentication required.");
    }
    const db = getFinoraDb();
    await enforceRateLimit(db, `storage_up_url:${uid}`, 30, 60_000);
    const data = (request.data || {}) as SignedUploadUrlRequest;
    return requestStorageUploadUrlCore(db, createFirebaseSignedStorageAdapter(), uid, data);
  }
);

export const confirmStorageUpload = onCall(
  { region: FINORA_FUNCTIONS_REGION, enforceAppCheck: false },
  async (request) => {
    const uid = request.auth?.uid;
    if (!uid) {
      throw new HttpsError("unauthenticated", "Authentication required.");
    }
    const db = getFinoraDb();
    await enforceRateLimit(db, `storage_confirm:${uid}`, 30, 60_000);
    const data = (request.data || {}) as ConfirmStorageUploadRequest;
    return confirmStorageUploadCore(db, createFirebaseSignedStorageAdapter(), uid, data);
  }
);

export const requestStorageDownloadUrl = onCall(
  { region: FINORA_FUNCTIONS_REGION, enforceAppCheck: false },
  async (request) => {
    const uid = request.auth?.uid;
    if (!uid) {
      throw new HttpsError("unauthenticated", "Authentication required.");
    }
    const db = getFinoraDb();
    await enforceRateLimit(db, `storage_dl_url:${uid}`, 60, 60_000);
    const data = (request.data || {}) as SignedDownloadUrlRequest;
    try {
      return await requestStorageDownloadUrlCore(
        db,
        createFirebaseSignedStorageAdapter(),
        uid,
        data
      );
    } catch (err) {
      if (err instanceof HttpsError && err.code === "permission-denied") {
        logWarn("storage_download_url_denied", {
          uidHash: hashSha256(uid).slice(0, 12),
        });
      }
      throw err;
    }
  }
);
