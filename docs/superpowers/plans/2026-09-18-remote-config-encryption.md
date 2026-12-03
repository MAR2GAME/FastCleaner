# FastCleaner Remote Config Encryption Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Encrypt the requested FastCleaner Remote Config, configure its generated key locally, archive both generated artifacts in the project, and prove the complete round trip works.

**Architecture:** Use AdConfig's existing server API as the only producer of the AES-256-GCM envelope and key metadata. Keep secret build inputs in ignored `local.properties`, retain the requested key and ciphertext artifacts under `key/`, and activate the SDK's existing Remote Config capability flag.

**Tech Stack:** Node.js, AdConfig HTTP API, PowerShell, Android Gradle Plugin, Kotlin

---

### Task 1: Validate The Source Configuration

**Files:**
- Read: `C:\Users\weiyu\Downloads\remote_config_fastcleaner_storagemanager_260917.json`
- Read: `D:\work\AdConfig-master\scripts\check.js`

- [x] **Step 1: Run the AdConfig validation suite against the requested source**

Run from `D:\work\AdConfig-master`:

```powershell
$env:REMOTE_CONFIG_SOURCE='C:\Users\weiyu\Downloads\remote_config_fastcleaner_storagemanager_260917.json'
npm run check
```

Expected: exit code 0 and four `OK:` lines, including encryption/decryption/import validation.

- [x] **Step 2: Record the source SHA-256 for later equivalence checks**

Run:

```powershell
Get-FileHash -Algorithm SHA256 'C:\Users\weiyu\Downloads\remote_config_fastcleaner_storagemanager_260917.json'
```

Expected: SHA-256 `7D591BF363CE855CA1BD0C2E003876B2E277231774EC6DCB78D54322EAC4AB68`.

### Task 2: Generate The Encrypted Export

**Files:**
- Create externally: `D:\work\AdConfig-master\exports\remote_config_encrypted_<timestamp>.json`
- Create externally: `D:\work\AdConfig-master\exports\remote_config_key_<timestamp>.json`

- [x] **Step 1: Start AdConfig against the requested source on an unused local port**

Run from `D:\work\AdConfig-master`:

```powershell
$env:REMOTE_CONFIG_SOURCE='C:\Users\weiyu\Downloads\remote_config_fastcleaner_storagemanager_260917.json'
$env:PORT='4174'
node server.js
```

Expected: the process remains running and reports the local AdConfig URL.

- [x] **Step 2: Load the normalized config and request encrypted export**

Run in another PowerShell process:

```powershell
$loaded=Invoke-RestMethod -Uri 'http://127.0.0.1:4174/api/config'
$body=@{config=$loaded.config; encrypted=$true} | ConvertTo-Json -Depth 100 -Compress
Invoke-RestMethod -Method Post -Uri 'http://127.0.0.1:4174/api/export' -ContentType 'application/json; charset=utf-8' -Body $body
```

Expected: HTTP 200 with `encrypted=true`, an encrypted filename, a key filename, and one shared non-empty key ID.

### Task 3: Archive Artifacts And Configure The Android Build

**Files:**
- Create: `key/remote_config_encrypted_<timestamp>.json`
- Create: `key/remote_config_key_<timestamp>.json`
- Modify: `local.properties`
- Modify: `app/src/main/java/com/fastcleaner/storagemanager/advertise/AdvertiseConfigFactory.kt`

- [x] **Step 1: Create `key/` and copy the two files returned by the export response**

Use the exact `filePath` and `keyFile.filePath` returned by Task 2, preserving each basename under `D:\work\qingli\FastCleaner\key`.

Expected: exactly one matching encrypted file and its matching key file are present for this run.

- [x] **Step 2: Add generated build inputs to ignored local properties**

Read the generated key JSON's `buildConfigFields` object and add these two properties to `local.properties`:

```properties
ADV_REMOTE_CONFIG_ENCRYPTION_KEY=<value from buildConfigFields.ADV_REMOTE_CONFIG_ENCRYPTION_KEY>
ADV_REMOTE_CONFIG_ENCRYPTION_KEY_ID=<value from buildConfigFields.ADV_REMOTE_CONFIG_ENCRYPTION_KEY_ID>
```

Expected: both properties are non-empty and match the generated key file byte-for-byte.

- [x] **Step 3: Activate the existing Remote Config capability**

Change the existing SDK builder call in `AdvertiseConfigFactory.kt` to:

```kotlin
remoteConfig(
    enabled = AdvertiseRuntimeCapabilities.REMOTE_CONFIG_ENABLED,
    encryptionKeyBase64 = BuildConfig.ADV_REMOTE_CONFIG_ENCRYPTION_KEY,
    encryptionKeyId = BuildConfig.ADV_REMOTE_CONFIG_ENCRYPTION_KEY_ID,
)
```

Expected: no hardcoded `enabled = false` remains in the `remoteConfig` block.

- [x] **Step 4: Commit**

Not applicable: `D:\work\qingli\FastCleaner` is not a Git repository, and this task must not initialize one implicitly.

### Task 4: Verify The Complete Integration

**Files:**
- Verify: `key/remote_config_encrypted_<timestamp>.json`
- Verify: `key/remote_config_key_<timestamp>.json`
- Verify: `local.properties`
- Verify: generated `app/build/generated/source/buildConfig` output

- [x] **Step 1: Decrypt and compare the generated envelope**

Use `D:\work\AdConfig-master\lib\remote-config-crypto.js` with the key and key ID from the generated key file. Parse both decrypted and source JSON and compare their complete `parameters` objects through canonical `JSON.stringify` output.

Expected: exact equality, encrypted schema `remote_config_encrypted`, algorithm `AES-256-GCM`, and matching key IDs.

- [x] **Step 2: Verify Android build-property wiring without disclosing the key**

Run the BuildConfig generation task, then check that generated `BuildConfig` contains non-empty `ADV_REMOTE_CONFIG_ENCRYPTION_KEY` and the expected key ID. Report only presence, decoded key length (32 bytes), and key-ID equality.

- [x] **Step 3: Compile the debug Kotlin sources**

Run from `D:\work\qingli\FastCleaner`:

```powershell
$env:ANDROID_HOME='D:\sdk'
.\gradlew.bat :app:compileDebugKotlin --no-daemon --console=plain
```

Expected: `BUILD SUCCESSFUL`.

- [x] **Step 4: Final artifact audit**

Confirm both files exist under `key/`, the generated key is a Base64-encoded 32-byte value, all three key IDs match, Remote Config is enabled through the capability constant, and no key value appears in tracked Gradle/Kotlin source.

Expected: every explicit goal requirement has direct file or command evidence.
