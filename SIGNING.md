# Persistent APK signing

The repository is public. Never commit a keystore, backup file or Gmail app password.
Generate a dedicated local debug-compatible signing key on a trusted computer, back it up securely, and set the repository Actions secret PULSE_DEBUG_KEYSTORE_B64 to the base64 encoding of that file. The workflow installs it as ~/.android/debug.keystore. Use Android's standard debug alias androiddebugkey and store/key password android; the private file itself must remain secret. Example:

    keytool -genkeypair -keystore pulse-private.keystore -storetype JKS -alias androiddebugkey -keyalg RSA -keysize 3072 -validity 10000 -storepass android -keypass android -dname "CN=Pulse Private Signing"
    base64 -w 0 pulse-private.keystore

Use the value only in the private GitHub Actions secret, never in a commit or chat. Existing ephemeral-signed installations require one final uninstall. Export an encrypted settings backup first if the installed version supports it. If the key is not configured, the workflow still builds a debug APK but warns that updates may require reinstalling.
