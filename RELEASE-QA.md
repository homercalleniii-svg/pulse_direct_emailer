# Pulse 2.0 — build 29 release candidate

Activity is manually entered, applied, persisted, displayed read-only, and cleared explicitly. Draft text is never mailed. No automatic activity classification. Blank, invalid or stale values are omitted; valid zero energy is retained. No empty email. Same subject and ordering for all send paths. Today-only weight.

JVM tests do not establish Android UI behavior or successful live delivery. Before production: install on target Android, verify status apply/cancel/clear across restarts and all send modes, midnight weight rollover, Garmin sync, schedule under Doze/reboot, SMTP delivery/BCC, and update using the same persistent signing certificate. Temporary debug builds are not upgrade-compatible. Local data is not covered by the settings backup. Energy estimates are experimental.
