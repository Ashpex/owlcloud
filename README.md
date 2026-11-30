# Owlcloud for Android

An Android client for OpenCloud, based on the OpenCloud Android source supplied at
`/Users/vybui/projects/android`. The server implementation at
`/Users/vybui/projects/opencloud` was consulted for WebDAV behavior.
The upstream GPL-2.0 license and attribution are retained. Owlcloud is an independent fork.

## Files and folders

In a cloud folder, open **Upload from files**:

- **Select multiple files** opens Android's multi-select document picker and uses the existing transfer queue.
- **Folder uploads and sync** opens the Owlcloud folder dashboard.
- Add multiple folders individually, then upload the batch. Nested and empty folders retain their structure.
- Pair a local folder with the current cloud folder for periodic two-way synchronization of their contents.
- The dashboard displays current work, completion, errors and conflicts, and lets you stop/remove jobs.

Folder access uses Android's Storage Access Framework and persistent grants. Sync requires read/write access.
Cloud destinations retain their account and space identifiers. Encrypted vault folders are excluded.

## Sync policy

- New files and edits flow both ways. Deleting on one side restores the remaining copy; this is not a deletion mirror.
- SHA-256 local hashes and remote ETags identify edits. A baseline is committed after each completed, verified transfer.
- Files that differ on both sides (including initial pairing) are left intact and listed as conflicts. Rename one copy to keep both, or make both copies identical, to resolve a conflict on the next run.
- Local replacement stages and verifies the new file first, then preserves the old document as a `.owlcloud-backup-…` sibling before renaming the staged file. Recovery files consume storage and can be removed manually after verification.
- Names beginning with `.owlcloud-` are reserved and excluded from sync. Interrupted staging files are preserved for recovery.
- New cloud files upload to a temporary name and use DAV MOVE with `Overwrite: F`. The supplied server's DAV PUT handler does not forward `If-None-Match`. Updates use `If-Match` with the recorded ETag.
- Overlapping sync roots are rejected where the document provider exposes hierarchical IDs. Keep pairs disjoint; aliases from different providers cannot always be detected.
- One-off folder uploads preserve existing cloud files and report collisions.

Android schedules connected sync approximately every 15 minutes; battery policy may delay it.
Folder jobs currently use serial WebDAV transfers, not resumable TUS uploads or foreground long-running work.
Very large transfers can exceed Android's worker time budget. Temporary cloud files from interrupted new-file uploads may need manual cleanup.
SAF does not guarantee atomic replacement; a concurrent local editor can still race the final rename. Keep recovery copies until changes are verified.

## Architecture and UI

The folder dashboard uses Jetpack Compose and Material 3 with a restrained, flat visual style.
A ViewModel exposes immutable StateFlow state, a repository owns storage and scheduling access,
and Android folder pickers use Activity Result contracts. Existing OpenCloud screens are being migrated
incrementally; see [architecture and migration status](docs/architecture.md).

## Build

Use JDK 17, Android SDK platform 36, and the included Gradle wrapper:

```sh
./gradlew :opencloudApp:testOriginalDebugUnitTest --tests 'eu.opencloud.android.owlcloud.*'
./gradlew :opencloudApp:assembleOriginalRelease
```

Release application ID: `io.owlcloud.android`; debug adds `.debug`.
Release APKs are unsigned unless the existing `OC_RELEASE_KEYSTORE`,
`OC_RELEASE_KEYSTORE_PASSWORD`, `OC_RELEASE_KEY_ALIAS`, and `OC_RELEASE_KEY_PASSWORD`
environment variables are supplied.

The upstream OAuth client/redirect URI is retained for compatibility with OpenCloud's
registered Android client. If both clients are installed, Android may ask which app handles the login redirect.
A dedicated OAuth registration and redirect URI can be configured in `setup.xml` later.

## Authelia sign-in

Enter the OpenCloud URL on the login screen, not the Authelia portal URL. Owlcloud
uses discovery and opens the browser for sign-in and two-factor authentication.
The Android client must be public, use authorization code with S256 PKCE and refresh
tokens, and set `token_endpoint_auth_method: none`. Its redirect URI is
`oc://android.opencloud.eu`. Match the client ID to OpenCloud's
`WEBFINGER_ANDROID_OIDC_CLIENT_ID`; without a WebFinger override, the app defaults
to `OpenCloudAndroid`. The web and Android clients are separate registrations.

See [Authelia's OpenCloud integration guide](https://www.authelia.com/integration/openid-connect/clients/opencloud/)
for server configuration. No live Authelia configuration was changed by this project.

## Automatic signed release builds

`.github/workflows/android-release.yml` runs on pushes to `main`, `v*` tags,
and manual dispatch. Release builds run the sync and authentication tests,
build a signed release, verify its signature, and save the APK plus SHA-256 checksum
as a 30-day Actions artifact.

Pull requests use `.github/workflows/android-pr.yml`. Its single **Tests and build**
check runs app/library unit tests and assembles the debug APK in one Gradle invocation,
with build caching and cancellation of superseded runs. It does not sign or upload an APK.
Wrapper validation runs inside that same check. Only failing test reports are uploaded.

To enforce this gate, configure a branch rule/ruleset for `main` requiring a pull request
and the **Tests and build** status check. This repository setting is not created by the
workflow file; remove any obsolete required check names when switching workflows.
The pipeline does not publish GitHub Releases or upload to an app store.

Release signing is configured through these GitHub Actions repository secrets in
`Ashpex/owlcloud`:

- `ANDROID_KEYSTORE_BASE64`
- `ANDROID_KEYSTORE_PASSWORD`
- `ANDROID_KEY_ALIAS`
- `ANDROID_KEY_PASSWORD`

The keystore and passwords live in `.signing/`, excluded from Git and restricted to the
local user. **Back up that directory securely.** Reuse the same key for future updates.
Do not create a fresh key in each CI run.

## Current validation status

Source/XML and pipeline syntax checks were performed locally. Android compilation,
unit tests and device/UI verification have not run: Gradle download is blocked by DNS/network
restrictions, and this machine lacks the expected Android SDK/JDK 17 setup.
The release key was generated and verified. The repository has been initialized, and all
four signing secrets were configured through the user's terminal. A successful CI build
and generated APK have not yet been verified.

Before distribution, run the build/tests and test folder grants, nested/empty folders,
conflicts, concurrent edits, offline recovery, process termination and account removal
on a device against a test OpenCloud account.
