# Android architecture migration

Owlcloud follows Android's [architecture recommendations](https://developer.android.com/topic/architecture/recommendations)
and [incremental Compose migration strategy](https://developer.android.com/develop/ui/compose/migrate/strategy).
The first migrated feature is folder uploads and synchronization. This is not yet a whole-app conversion.

## Boundaries implemented

```mermaid
flowchart TD
    Activity[Activity: picker and URI permissions] --> Screen[Compose / Material 3 screen]
    Screen -->|user actions| VM[ViewModel + SavedStateHandle]
    VM -->|immutable StateFlow| Screen
    VM --> Contract[FolderJobRepository interface]
    Contract --> Repository[Android repository: IO dispatcher + Flow]
    Repository --> Jobs[Existing job store + WorkManager scheduler]
    Jobs --> Worker[Existing folder worker]
    Worker --> Cloud[OpenCloud transport]
```

- `owlcloud/domain`: Android-independent destination/job models and the repository contract.
- `owlcloud/data`: Android adapter, storage observation, account filtering and serialized mutations on an IO dispatcher.
- `owlcloud/presentation`: ViewModel with saved selections, observable state, errors and single-submit protection.
- `owlcloud/ui`: Compose screen and restrained Material 3 theme. No storage or transfer calls.
- `FolderJobsActivity`: lifecycle-aware state collection and separate Activity Result launchers for upload/sync folder selection.

Koin remains the application's dependency-injection system. The repository is shared through Koin;
the saved-state ViewModel factory creates screen-scoped state. Existing activities retain account,
security and navigation behavior during migration.

## Persistence and compatibility

Job preference keys, JSON records, baseline storage and WorkManager unique names are unchanged.
No migration clears saved sync pairs, authentication or queued uploads. Successful entries are removed
from a batch selection individually, so retrying a partly failed batch does not enqueue completed items again.
Repository listeners are removed when their Flow collector stops; screen collection follows the STARTED lifecycle.

Compose is pinned to a transitional BOM (`2023.10.01`) and compiler (`1.5.5`) compatible with the inherited
Kotlin 1.9.20 toolchain. These are compatibility pins, not a claim to be the newest releases.
A Kotlin/KSP/Room/Compose compiler upgrade should be validated together in CI before adopting current versions.
See the [compiler compatibility map](https://developer.android.com/jetpack/androidx/releases/compose-kotlin).

## Visual rules

Use typography, spacing and dividers to establish hierarchy. Keep surfaces flat, controls rectangular
with small radii, and status text readable. Support light/dark themes, scalable text and scrolling on small
screens. Do not rebuild the entire view tree when a worker's status changes. Stable lazy-list keys preserve
item identity during updates. Keep confirmation dialogs for stopping work and creating sync pairs.

## Verification

CI's `eu.opencloud.android.owlcloud.*` test filter includes the new ViewModel tests covering partial batch
failure, selection restoration, duplicate selection and double submission. Existing sync decisions and OIDC
authentication tests remain in the pipeline. The login Continue control must exist with the same type in
both portrait and landscape layouts; its missing landscape definition caused the reported Kotlin build failure.

The migration has not been compiled or tested locally because the sandbox cannot resolve the Gradle distribution
host. A device/emulator pass is still needed for Compose layout, rotation, process recreation and persisted URI access.

## Remaining migration work

- Convert login, file browsing, transfers and settings one screen at a time while preserving behavior.
- Extract the folder transfer engine from `CoroutineWorker` behind testable local/remote storage interfaces.
- Migrate job and baseline storage to Room with a transactional import and rollback/recovery tests.
- Consolidate navigation and account-scoped screen state after migrated screens have regression coverage.
- Upgrade the Kotlin/KSP/AndroidX toolchain as a separately verified change.

Do not remove legacy modules or replace Koin solely for stylistic uniformity. Migrate a feature only with its
permission, offline, conflict, account isolation and process recreation behavior covered.
