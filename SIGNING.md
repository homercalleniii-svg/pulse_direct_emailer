# Persistent APK signing

The repository is public. Never commit a keystore, backup file or Gmail app password.
Generate a dedicated local debug-compatible signing key on a trusted computer, back it up securely, and set the repository Actions secret PULSE_DEBUG_KEYSTORE_B64 to the base64 encoding of that file. The workflow installs it as ~/.android/debug.keystore. Use Android's standard debug alias androiddebugkey and store/key password android; the private file itself must remain secret. Example:

    keytool -genkeypair -keystore pulse-private.keystore -storetype JKS -alias androiddebugkey -keyalg RSA -keysize 3072 -validity 10000 -storepass android -keypass android -dname "CN=Pulse Private Signing"
    base64 -w 0 pulse-private.keystore

Use the value only in the private GitHub Actions secret, never in a commit or chat. Existing ephemeral-signed installations require one final uninstall. Export an encrypted settings backup first if the installed version supports it. If the key is not configured, the workflow still builds a debug APK but warns that updates may require reinstalling.

## Upgrading without uninstalling

Android requires an identical application ID and compatible signing identity. Each build increments versionCode. After the one-time migration to a permanent signing key, install the newer APK over the previous APK; Android will restart the app process but preserve its data and settings. The package-replaced receiver restores scheduled work. Android still controls runtime permission state and scheduling; verify the operations screen after updating.

For Windows PowerShell (with JDK installed):

    keytool -genkeypair -keystore pulse-private.keystore -storetype JKS -alias androiddebugkey -keyalg RSA -keysize 3072 -validity 10000 -storepass android -keypass android -dname "CN=Pulse Private Signing"
    [Convert]::ToBase64String([IO.File]::ReadAllBytes((Resolve-Path .\pulse-private.keystore))) | Set-Clipboard

Paste directly into the Actions repository secret PULSE_DEBUG_KEYSTORE_B64, then clear the clipboard. Never post it in chat. Back up the private key securely. Do not regenerate it for later builds.

Use Actions → Build Direct-SMTP Pulse APK → Run workflow with require_persistent_signing enabled. The workflow fails rather than silently producing a temporary-key package in that mode. Push-triggered test builds can still use a temporary key and are explicitly marked in SIGNING.txt. Compare the signing certificate SHA-256 digest across upgrades.

The old temporary private keys were not retained; the existing temporary-signed install cannot be upgraded with a different key. Export encrypted settings first; the current backup does not contain the local telemetry database. Historical provider data may be reimported where available, but the local-only observations are lost on uninstall.
