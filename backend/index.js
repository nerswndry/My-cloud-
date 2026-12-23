/**
 * MyCloud Secure Multi-Account ImageKit Backend Proxy (Cloud Run / Node.js 20+)
 *
 * Security invariants:
 * - Private API keys are encrypted at rest with AES-256-GCM using MYCLOUD_MASTER_KEY
 *   stored exclusively in server-side Secret Manager (NEVER in Android APK or client-readable Firestore docs).
 * - Default Storage and Extra Storage accounts are stored and verified independently.
 * - Every endpoint validates the caller's Firebase ID Token and checks uid ownership.
 * - Every file operation resolves the exact accountId where the file lives.
 */
const express = require("express");
const cors = require("cors");
const rateLimit = require("express-rate-limit");
const multer = require("multer");
const admin = require("firebase-admin");
const ImageKit = require("imagekit");
const crypto = require("crypto");

admin.initializeApp();
const db = admin.firestore();

const app = express();
app.use(express.json({ limit: "1mb" }));
app.use(cors({ origin: false }));

const limiter = rateLimit({
  windowMs: 60 * 1000,
  max: 120,
  standardHeaders: true,
  legacyHeaders: false,
});
app.use("/api/", limiter);

const upload = multer({
  storage: multer.memoryStorage(),
  limits: { fileSize: 100 * 1024 * 1024 },
});

// Server-side AES-256-GCM encryption helper for storing user-configured ImageKit private keys securely
function getMasterKey() {
  const raw = process.env.MYCLOUD_MASTER_KEY || "";
  if (!raw || raw.length < 32) return null;
  return crypto.createHash("sha256").update(raw).digest();
}

function encryptSecret(plaintext) {
  const key = getMasterKey();
  if (!key) throw new Error("Server missing MYCLOUD_MASTER_KEY (min 32 chars)");
  const iv = crypto.randomBytes(12);
  const cipher = crypto.createCipheriv("aes-256-gcm", key, iv);
  const encrypted = Buffer.concat([cipher.update(plaintext, "utf8"), cipher.final()]);
  const tag = cipher.getAuthTag();
  return `${iv.toString("base64")}:${tag.toString("base64")}:${encrypted.toString("base64")}`;
}

function decryptSecret(blob) {
  const key = getMasterKey();
  if (!key || !blob) throw new Error("Cannot decrypt secret: server key missing");
  const [ivB64, tagB64, encB64] = String(blob).split(":");
  const iv = Buffer.from(ivB64, "base64");
  const tag = Buffer.from(tagB64, "base64");
  const encrypted = Buffer.from(encB64, "base64");
  const decipher = crypto.createDecipheriv("aes-256-gcm", key, iv);
  decipher.setAuthTag(tag);
  return Buffer.concat([decipher.update(encrypted), decipher.final()]).toString("utf8");
}

function secretsCollection(uid) {
  // Server-only collection denied to all clients by firestore.rules default-deny catch-all!
  return db.collection("_server_secrets").doc(uid).collection("storage_accounts");
}

async function buildImageKitClient(uid, accountId) {
  const doc = await secretsCollection(uid).doc(accountId).get();
  if (doc.exists) {
    const data = doc.data();
    const privateKey = decryptSecret(data.encryptedPrivateKey);
    return {
      client: new ImageKit({
        publicKey: data.publicKey,
        privateKey,
        urlEndpoint: data.urlEndpoint,
      }),
      config: data,
    };
  }
  // Optional fallback for operator-level Default ImageKit environment credentials
  if (
    accountId === "default_imagekit" &&
    process.env.IMAGEKIT_PUBLIC_KEY &&
    process.env.IMAGEKIT_PRIVATE_KEY &&
    process.env.IMAGEKIT_URL_ENDPOINT
  ) {
    return {
      client: new ImageKit({
        publicKey: process.env.IMAGEKIT_PUBLIC_KEY,
        privateKey: process.env.IMAGEKIT_PRIVATE_KEY,
        urlEndpoint: process.env.IMAGEKIT_URL_ENDPOINT,
      }),
      config: {
        accountId: "default_imagekit",
        accountRole: "DEFAULT",
        name: "Default ImageKit",
        publicKey: process.env.IMAGEKIT_PUBLIC_KEY,
        urlEndpoint: process.env.IMAGEKIT_URL_ENDPOINT,
        verifiedCapacityBytes: Number(process.env.IMAGEKIT_VERIFIED_CAPACITY_BYTES || 0),
      },
    };
  }
  return null;
}

async function requireFirebaseUser(req, res, next) {
  try {
    const header = req.headers.authorization || "";
    if (!header.startsWith("Bearer ")) {
      return res.status(401).json({ error: "Missing Firebase Bearer token" });
    }
    const idToken = header.slice("Bearer ".length).trim();
    req.user = await admin.auth().verifyIdToken(idToken);
    next();
  } catch (err) {
    return res.status(401).json({ error: "Invalid or expired Firebase ID token" });
  }
}

function userFolderPrefix(uid) {
  return `/mycloud/${uid}`;
}

function sanitizeFolder(uid, requestedFolder) {
  const prefix = userFolderPrefix(uid);
  const raw = String(requestedFolder || prefix).replace(/\\/g, "/");
  const normalized = raw.replace(/\.\./g, "").replace(/\/+/g, "/");
  return normalized.startsWith(prefix) ? normalized : prefix;
}

async function listAllFilesPaginated(ik, folderPath) {
  const all = [];
  let skip = 0;
  const limit = 1000;
  while (true) {
    const page = await ik.listFiles({ path: folderPath, skip, limit });
    if (!Array.isArray(page) || page.length === 0) break;
    all.push(...page);
    if (page.length < limit) break;
    skip += limit;
  }
  return all;
}

async function verifyOwnership(ik, uid, fileId) {
  const details = await ik.getFileDetails(fileId);
  const expectedPrefix = userFolderPrefix(uid) + "/";
  if (!details || !String(details.filePath || "").startsWith(expectedPrefix)) {
    const err = new Error("Forbidden: file does not belong to caller");
    err.statusCode = 403;
    throw err;
  }
  return details;
}

// 1. Register or update a Default or Extra ImageKit account (encrypts private key on server ONLY)
app.post("/api/accounts", requireFirebaseUser, async (req, res) => {
  try {
    const {
      accountId,
      accountRole,
      name,
      urlEndpoint,
      publicKey,
      privateKey,
      verifiedCapacityBytes,
    } = req.body || {};

    if (!accountId || !/^[a-zA-Z0-9_-]{3,80}$/.test(accountId)) {
      return res.status(400).json({ error: "Valid accountId required" });
    }
    if (!["DEFAULT", "EXTRA"].includes(accountRole)) {
      return res.status(400).json({ error: "accountRole must be DEFAULT or EXTRA" });
    }
    if (!urlEndpoint || !String(urlEndpoint).startsWith("https://")) {
      return res.status(400).json({ error: "urlEndpoint must use HTTPS" });
    }
    if (!publicKey || !privateKey) {
      return res.status(400).json({ error: "Both publicKey and privateKey are required" });
    }

    // Verify credentials against ImageKit before saving
    const ik = new ImageKit({ publicKey, privateKey, urlEndpoint });
    const files = await listAllFilesPaginated(ik, userFolderPrefix(req.user.uid));
    const usedBytes = files.reduce((sum, f) => sum + (Number(f.size) || 0), 0);

    const encryptedPrivateKey = encryptSecret(privateKey);
    await secretsCollection(req.user.uid).doc(accountId).set({
      accountId,
      accountRole,
      name: String(name || accountId).slice(0, 80),
      urlEndpoint: String(urlEndpoint).trim(),
      publicKey: String(publicKey).trim(),
      encryptedPrivateKey,
      verifiedCapacityBytes: Math.max(0, Number(verifiedCapacityBytes) || 0),
      updatedAt: admin.firestore.FieldValue.serverTimestamp(),
    });

    return res.json({
      accountId,
      accountRole,
      status: "CONNECTED",
      verified: true,
      hasPrivateKey: true,
      verifiedCapacityBytes: Math.max(0, Number(verifiedCapacityBytes) || 0),
      usedBytes,
      fileCount: files.length,
    });
  } catch (err) {
    return res.status(400).json({ error: err.message || "Invalid ImageKit credentials" });
  }
});

// 2. Verify a single account connection (either saved or newly supplied credentials)
app.post("/api/accounts/verify", requireFirebaseUser, async (req, res) => {
  try {
    const { accountId, urlEndpoint, publicKey, privateKey, verifiedCapacityBytes } = req.body || {};
    let ik;
    let capacity = Math.max(0, Number(verifiedCapacityBytes) || 0);
    if (urlEndpoint && publicKey && privateKey) {
      ik = new ImageKit({ publicKey, privateKey, urlEndpoint });
    } else if (accountId) {
      const loaded = await buildImageKitClient(req.user.uid, accountId);
      if (!loaded) return res.status(404).json({ error: "Account not configured on backend" });
      ik = loaded.client;
      capacity = capacity || Number(loaded.config.verifiedCapacityBytes || 0);
    } else {
      return res.status(400).json({ error: "Supply accountId or credentials to verify" });
    }

    const files = await listAllFilesPaginated(ik, userFolderPrefix(req.user.uid));
    const usedBytes = files.reduce((sum, f) => sum + (Number(f.size) || 0), 0);
    const status = capacity > 0 && usedBytes >= capacity ? "EXHAUSTED" : "CONNECTED";
    return res.json({
      accountId: accountId || "",
      status,
      verified: true,
      verifiedCapacityBytes: capacity,
      usedBytes,
      fileCount: files.length,
      message: "ImageKit connection verified",
    });
  } catch (err) {
    return res.status(502).json({ error: err.message || "Verification failed" });
  }
});

// 3. Remove encrypted credentials (NEVER deletes cloud files automatically)
app.delete("/api/accounts/:accountId", requireFirebaseUser, async (req, res) => {
  try {
    await secretsCollection(req.user.uid).doc(req.params.accountId).delete();
    return res.json({ ok: true });
  } catch (err) {
    return res.status(500).json({ error: err.message });
  }
});

// 4. Sync all connected accounts (health, real usage, file count, metadata listings)
app.get("/api/providers/status", requireFirebaseUser, async (req, res) => {
  const results = [];
  const snap = await secretsCollection(req.user.uid).get();
  const ids = snap.docs.map((d) => d.id);
  if (!ids.includes("default_imagekit")) ids.unshift("default_imagekit");

  for (const id of ids) {
    try {
      const loaded = await buildImageKitClient(req.user.uid, id);
      if (!loaded) {
        if (id === "default_imagekit") {
          results.push({
            providerId: "default_imagekit",
            status: "NEEDS_CONFIG",
            verified: false,
            verifiedCapacityBytes: 0,
            usedBytes: 0,
            fileCount: 0,
            message: "Configure Default ImageKit credentials.",
          });
        }
        continue;
      }
      const files = await listAllFilesPaginated(loaded.client, userFolderPrefix(req.user.uid));
      const usedBytes = files.reduce((sum, f) => sum + (Number(f.size) || 0), 0);
      const cap = Number(loaded.config.verifiedCapacityBytes || 0);
      const status = cap > 0 && usedBytes >= cap ? "EXHAUSTED" : "CONNECTED";
      results.push({
        providerId: id,
        status,
        verified: true,
        verifiedCapacityBytes: cap,
        usedBytes,
        fileCount: files.length,
        message: "Verified",
      });
    } catch (err) {
      results.push({
        providerId: id,
        status: "UNAVAILABLE",
        verified: false,
        verifiedCapacityBytes: 0,
        usedBytes: 0,
        fileCount: 0,
        message: err.message || "Temporarily unavailable",
      });
    }
  }
  return res.json({ providers: results });
});

// 5. Upload original uncompressed file to a specific storage accountId
app.post("/api/files/upload", requireFirebaseUser, upload.single("file"), async (req, res) => {
  const accountId = String(req.body.accountId || req.body.providerId || "default_imagekit");
  const loaded = await buildImageKitClient(req.user.uid, accountId);
  if (!loaded) return res.status(503).json({ error: `Storage account '${accountId}' is not configured` });
  if (!req.file) return res.status(400).json({ error: "No file provided" });

  try {
    const folder = sanitizeFolder(req.user.uid, req.body.folder);
    const fileName = String(req.body.fileName || req.file.originalname || "file")
      .replace(/[^a-zA-Z0-9._ -]/g, "_")
      .slice(0, 180);

    const uploaded = await loaded.client.upload({
      file: req.file.buffer,
      fileName,
      folder,
      useUniqueFileName: true,
      isPrivateFile: true,
    });

    const signedUrl = loaded.client.url({
      path: uploaded.filePath,
      signed: true,
      expireSeconds: 3600,
    });

    return res.json({
      providerId: accountId,
      storageAccountId: accountId,
      storageProvider: "IMAGEKIT",
      providerFileId: uploaded.fileId,
      providerFilePath: uploaded.filePath,
      remoteUrl: signedUrl,
      thumbnailUrl: signedUrl,
      sizeBytes: Number(uploaded.size) || req.file.size,
    });
  } catch (err) {
    return res.status(502).json({ error: err.message || "ImageKit upload failed" });
  }
});

// 6. Real cross-account file copy (downloads from source account, uploads to target account, verifies!)
app.post("/api/files/copy", requireFirebaseUser, async (req, res) => {
  const { sourceAccountId, targetAccountId, sourceFileId, fileName, folder } = req.body || {};
  const src = await buildImageKitClient(req.user.uid, sourceAccountId);
  const dst = await buildImageKitClient(req.user.uid, targetAccountId);
  if (!src || !dst) return res.status(503).json({ error: "Source or target account not configured" });

  try {
    const details = await verifyOwnership(src.client, req.user.uid, sourceFileId);
    const signedSource = src.client.url({ path: details.filePath, signed: true, expireSeconds: 300 });
    const resp = await fetch(signedSource);
    if (!resp.ok) throw new Error(`Failed reading source file (HTTP ${resp.status})`);
    const buffer = Buffer.from(await resp.arrayBuffer());

    const uploaded = await dst.client.upload({
      file: buffer,
      fileName: String(fileName || details.name).slice(0, 180),
      folder: sanitizeFolder(req.user.uid, folder),
      useUniqueFileName: true,
      isPrivateFile: true,
    });

    const signedUrl = dst.client.url({ path: uploaded.filePath, signed: true, expireSeconds: 3600 });
    return res.json({
      providerId: targetAccountId,
      storageAccountId: targetAccountId,
      storageProvider: "IMAGEKIT",
      providerFileId: uploaded.fileId,
      providerFilePath: uploaded.filePath,
      remoteUrl: signedUrl,
      thumbnailUrl: signedUrl,
      sizeBytes: Number(uploaded.size) || buffer.length,
    });
  } catch (err) {
    return res.status(err.statusCode || 502).json({ error: err.message });
  }
});

// 7. Paginated sync listing for a specific account
app.get("/api/accounts/:accountId/files", requireFirebaseUser, async (req, res) => {
  const loaded = await buildImageKitClient(req.user.uid, req.params.accountId);
  if (!loaded) return res.status(503).json({ error: "Account not configured" });
  try {
    const files = await listAllFilesPaginated(loaded.client, userFolderPrefix(req.user.uid));
    return res.json({
      accountId: req.params.accountId,
      files: files.map((f) => ({
        providerFileId: f.fileId,
        providerFilePath: f.filePath,
        name: f.name,
        mimeType: f.mime || "application/octet-stream",
        sizeBytes: Number(f.size) || 0,
        createdAt: f.createdAt,
      })),
    });
  } catch (err) {
    return res.status(502).json({ error: err.message });
  }
});

app.patch("/api/files/:fileId", requireFirebaseUser, async (req, res) => {
  const accountId = String(req.body.accountId || req.body.providerId || "default_imagekit");
  const loaded = await buildImageKitClient(req.user.uid, accountId);
  if (!loaded) return res.status(503).json({ error: "Account not configured" });
  try {
    await verifyOwnership(loaded.client, req.user.uid, req.params.fileId);
    const name = String(req.body.name || "").trim().slice(0, 180);
    if (!name) return res.status(400).json({ error: "Invalid name" });
    await loaded.client.updateFileDetails(req.params.fileId, { customMetadata: { displayName: name } });
    return res.json({ ok: true, name });
  } catch (err) {
    return res.status(err.statusCode || 502).json({ error: err.message });
  }
});

app.delete("/api/files/:fileId", requireFirebaseUser, async (req, res) => {
  const accountId = String(req.query.accountId || req.query.providerId || "default_imagekit");
  const loaded = await buildImageKitClient(req.user.uid, accountId);
  if (!loaded) return res.status(503).json({ error: "Account not configured" });
  try {
    await verifyOwnership(loaded.client, req.user.uid, req.params.fileId);
    await loaded.client.deleteFile(req.params.fileId);
    return res.json({ ok: true });
  } catch (err) {
    return res.status(err.statusCode || 502).json({ error: err.message });
  }
});

app.post("/api/files/:fileId/signed-url", requireFirebaseUser, async (req, res) => {
  const accountId = String(req.body.accountId || req.body.providerId || "default_imagekit");
  const loaded = await buildImageKitClient(req.user.uid, accountId);
  if (!loaded) return res.status(503).json({ error: "Account not configured" });
  try {
    const details = await verifyOwnership(loaded.client, req.user.uid, req.params.fileId);
    const expireSeconds = Math.min(Math.max(Number(req.body.expiresInSeconds) || 300, 60), 3600);
    const signedUrl = loaded.client.url({
      path: details.filePath,
      signed: true,
      expireSeconds,
    });
    return res.json({ signedUrl, expiresInSeconds: expireSeconds });
  } catch (err) {
    return res.status(err.statusCode || 502).json({ error: err.message });
  }
});

const port = Number(process.env.PORT || 8080);
app.listen(port, () => {
  console.log(`MyCloud multi-account backend listening on port ${port}`);
});
