# FastCleaner Remote Config Encryption Design

## Goal

Encrypt `C:\Users\weiyu\Downloads\remote_config_fastcleaner_storagemanager_260917.json`
with the existing `D:\work\AdConfig-master` tool, configure the generated key for the
FastCleaner Android build, and retain both generated artifacts under the project's
`key` directory.

## Approach

Use the AdConfig HTTP export path so encryption and key-file generation follow the
tool's production behavior. Start the tool with `REMOTE_CONFIG_SOURCE` pointing at the
requested source file, load the parsed config from its API, and submit an encrypted
export request. Copy the matching encrypted-config and key JSON files from the tool's
`exports` directory into `D:\work\qingli\FastCleaner\key` without changing their
generated names.

## Project Configuration

Read `buildConfigFields.ADV_REMOTE_CONFIG_ENCRYPTION_KEY` and
`buildConfigFields.ADV_REMOTE_CONFIG_ENCRYPTION_KEY_ID` from the generated key file and
add them to `local.properties`. This file is already ignored and is already supported
by `app/build.gradle.kts`, so the production key is not added to source-controlled
Gradle files. Change `AdvertiseConfigFactory` to use
`AdvertiseRuntimeCapabilities.REMOTE_CONFIG_ENABLED` instead of the hardcoded `false`,
activating the capability that is already declared as enabled.

## Validation

Validate the source structure with the AdConfig tool, decrypt the generated envelope
with the generated key, and compare the recovered configuration with the source JSON.
Then verify that the key ID in the encrypted envelope, generated key file, and Android
BuildConfig inputs all match. Finally, run the relevant Gradle compile task to prove the
project configuration is accepted.

## Security And Failure Handling

Do not print the generated AES key in status messages or the final report. Stop if the
source validation fails, the export does not produce both artifacts, decryption differs
from the source, or Gradle cannot consume the configured values. Keep the key only in
the explicitly requested `key` directory and the ignored `local.properties` file.
