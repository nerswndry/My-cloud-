# MyCloud Secure Multi-Account Backend Setup (Firebase + ImageKit.io)

Keep **all ImageKit private API keys** strictly encrypted on the backend — never store them in Android source code, DataStore, logs, APK, or client-readable Firestore documents.

## 1. Required Server Secret

Generate a random 32+ character master encryption key and store it in Secret Manager:

- `MYCLOUD_MASTER_KEY` — **REQUIRED** (at least 32 characters). Used with **AES-256-GCM** to encrypt every user's Default and Extra ImageKit private API keys inside the server-only `_server_secrets/{uid}/storage_accounts` Firestore path (blocked from all client reads/writes via `firestore.rules`).

Optional bootstrap env vars (only if you want a pre-seeded server default account):
- `IMAGEKIT_PUBLIC_KEY`
- `IMAGEKIT_PRIVATE_KEY`
- `IMAGEKIT_URL_ENDPOINT`
- `IMAGEKIT_VERIFIED_CAPACITY_BYTES`

## 2. Deploy to Google Cloud Run

```bash
cd backend
npm install
gcloud run deploy mycloud-proxy \
  --source . \
  --region us-central1 \
  --allow-unauthenticated \
  --set-secrets="MYCLOUD_MASTER_KEY=MYCLOUD_MASTER_KEY:latest"
```

Every `/api/*` endpoint verifies the caller's Firebase ID Token and scopes operations strictly to `/mycloud/{uid}/`.

## 3. Connect the Android App

1. Copy the deployed HTTPS Cloud Run URL (e.g., `https://mycloud-proxy-xyz.a.run.app`).
2. Open **MyCloud → Profile → Storage Management → Proxy URL**, paste the URL, and save.
3. Configure **Default ImageKit Storage** (primary account) and add any **Extra Storage** accounts independently.
4. Credentials entered in the app are transmitted once over HTTPS to `POST /api/accounts`, verified against ImageKit, encrypted with AES-256-GCM, and immediately cleared from the Android screen.

## 4. API Endpoints

- `POST /api/accounts` — verify, encrypt, and store Default or Extra ImageKit account credentials
- `POST /api/accounts/verify` — verify live connectivity & quota (accepts optional transient credentials or checks stored account)
- `DELETE /api/accounts/:accountId` — remove encrypted account credentials (never deletes cloud files)
- `GET /api/providers/status` — live health, quota, used bytes, and file count across all user accounts
- `GET /api/accounts/:accountId/files` — paginated metadata sync for a specific account
- `POST /api/files/upload` — upload original uncompressed bytes to a specific `accountId`
- `POST /api/files/copy` — server-side cross-account copy between ImageKit accounts
- `PATCH /api/files/:fileId` — rename file inside the exact owning `accountId`
- `DELETE /api/files/:fileId?accountId=...` — permanent delete from the exact owning `accountId`
- `POST /api/files/:fileId/signed-url` — generate short-lived signed download URL
