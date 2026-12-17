# RSE CFT lib

[RSE CFT lib](https://github.com/hmcts/rse-cft-lib) is a Gradle plugin that delivers a local CCD/ExUI environment in
which et-ccd-callbacks can be developed and tested.
The key advantages of CFT lib over using [ECM CCD Docker](https://github.com/hmcts/ecm-ccd-docker) as a development
environment are:
* a lower PC resource requirement through minimising the use of docker
* version control which prevents problems caused by updates to common components impacting local development

The integration between the plugin and et-ccd-callbacks can be found in
* build.gradle - see bootWithCCD
* src/cftlib
* src/main/resources/application-cftlib.properties

The integration will boot the environment with the following automatically created:
* CCD roles
* Users
* CCD definitions imported (requires additional configuration)
* Starts dm-store service for document management

**_Note the CFTLib plugin supports Spring Boot DevTools automatic restart._**

## Version Control
The RSE CFT lib is integrated into this project as a plugin. The version used should be kept up-to-date.
See `build.gradle`:

```
plugins {
    ...
    id 'com.github.hmcts.rse-cft-lib' version '0.19.343'
}
```

The latest version of the RSE CFT lib can be found [here](https://github.com/hmcts/rse-cft-lib/tags)

## Setup

### Prerequisites
- **Java 21**: Required for Spring Boot 3 compatibility
- **Docker**: For RSE IdAM Simulator and other containerized services
- **Git**: For accessing CCD definition repositories
- **Azure Container Registry (ACR) Access**: Authenticate with HMCTS ACR repositories before using CFTLib:
  ```bash
  az acr login --name hmctsprivate && az acr login --name hmctsprod && az acr login --name hmctspublic
  ```

### Environment Variables
| Variable                       | Purpose                                                                                |
|--------------------------------|----------------------------------------------------------------------------------------|
| ET_COS_CFTLIB_DB_PASSWORD      | Local et_cos database password<br/>Set to `postgres`                                   |
| XUI_LD_ID                      | Launch Darkly Client Id                                                                |
| SPRING_PROFILES_ACTIVE         | Set to ```cftlib``` to use cftlib Spring profile                                       |
| CALLBACKS_PROJECT_PATH         | Set to the path of your local callbacks project. Used to import configuration files.   |
| CFTLIB_IMPORT_CCD_DEFS_ON_BOOT | Optional<br/>Set to `false` to prevent CCD definitions from being imported at startup  |
| ET_LAUNCH_DARKLY_SDK_KEY       | ET Launch Darkly SDK Key - this can be retrieved from the et-aat Key Vault             |
| ET_WORK_ALLOCATION             | Optional<br/>Set to `true` to enable Work Allocation containers, services, and stubs (see [Work Allocation CFTLib](work-allocation-cftlib.md)) |
| WA_LAUNCH_DARKLY_SDK_KEY       | Optional<br/>Work Allocation LaunchDarkly SDK key for `wa-workflow-api` and `wa-case-event-handler` (defaults to `sdk-key`) |
| ET_RETAIN_AND_DISPOSE_MODE     | Optional<br/>Decentralised retain-and-dispose schedule: `off` (default), `dry-run`, or `live`. See [Retain and dispose dry-run](#retain-and-dispose-dry-run) |
| ET_RETAIN_AND_DISPOSE_CRON     | Optional<br/>Spring cron for the retain-and-dispose task (default `0 0 2 * * *` UTC when mode is not `off`) |
| ET_RETAIN_AND_DISPOSE_ZONE     | Optional<br/>Timezone for the cron (default `UTC`) |
| ET_COS_SYSTEM_USER             | Required when retain-and-dispose mode is not `off`<br/>CFTLib default `admin@hmcts.net` (`caseworker-employment-api`) |
| ET_COS_SYSTEM_USER_PASSWORD    | Required when retain-and-dispose mode is not `off`<br/>Use `password` for local IDAM (see [Logins](#logins)) |

These can be set with the ./bin/set_env.sh script. Edit the script to add your own path to config-repos and any missing variables.
Run the script with source, so that the environment variables are set in your current shell that you invoke the gradle command from.
```bash
source ./bin/set_env.sh
```

### Pulling Docker Images

Before starting CFTLib, it is recommended to run the image pull script to pre-fetch all required Docker images (IdAM Simulator, Postgres, Elasticsearch, XUI, DM Store, Wiremock, and Work Allocation containers):

```bash
./bin/pull-cftlib-images.sh
```

## Run
```bash
    ./gradlew bootWithCCD
```

Once the services are all booted (i.e. when the log messages stop) then ExUI is accessible from:

http://localhost:3000

## Logins

All logins use a password of `password`.

| Username                       | Roles                                                                        | Purpose
|--------------------------------|------------------------------------------------------------------------------| --- 
| englandwales@hmcts.net         | caseworker, caseworker-employment, caseworker-employment-englandwales        | Caseworker access to England/Wales cases
| scotland@hmcts.net             | caseworker, caseworker-employment, caseworker-employment-scotland            | Caseworker access to Scotland cases
| admin@hmcts.net                | caseworker, caseworker-employment, caseworker-employment-api                 | Admin account with access to all cases
| solicitor1@etorganisation1.com | caseworker-employment-legalrep-solicitor                                     | Solicitor account |
| superuser@etorganisation1.com  | caseworker-caa, pui-case-manager, pui-organisation-manager, pui-user-manager | Organisation admin account
| citizen@gmail.com              | citizen                                                                      | Claimant Citizen account
| respondent@gmail.com           | citizen                                                                      | Respondent Citizen account

## Importing CCD Definitions

et-ccd-callbacks uses 3 CCD definition files that are maintained in separate repositories:
* [England/Wales](https://github.com/hmcts/et-ccd-definitions-englandwales)
* [Scotland](https://github.com/hmcts/et-ccd-definitions-scotland)
* [ECM Admin](https://github.com/hmcts/et-ccd-definitions-admin)

CCD definitions can be imported automatically at startup and also imported manually.

In order for the CCD definitions to be imported automatically as part of the Gradle bootWithCCD task it is
necessary to
* Configure where the local version is located
* Generate the cftlib versions locally

### Configure local CCD Definition locations
The following environment variables must be set to point to the local directory of the repository:

| Repository                      | Environment Variable 
|---------------------------------| --- 
| et-ccd-definitions-englandwales | ENGLANDWALES_CCD_CONFIG_PATH
| et-ccd-definitions-scotland     | SCOTLAND_CCD_CONFIG_PATH
| et-ccd-definitions-admin        | ADMIN_CCD_CONFIG_PATH

### Generate cftlib CCD definitions
From each of the CCD definition repositories execute:
```bash
yarn generate-excel-cftlib
```

### Import CCD definitions manually
To import directly from the JSON definitions and their spreadsheet templates, execute:

```bash
./bin/import-json-ccd-definition.sh [e|s|a|all]
```

The JSON import defaults to the local CFTLib service URLs. They can be overridden with
`ET_COS_URL`, `CCD_DEF_BASE_URL`, `CCD_DEF_URL`, and `CCD_DEF_AAC_URL`.

To import a generated XLSX definition, the definition locations must have been configured as in the
previous section and the version of the definitions to be imported must have been generated.

Execute the following
```bash
./bin/import-ccd-definition.sh [e|s|a|all]
```
The argument should be:
* `e` for importing England/Wales
* `s` for importing Scotland
* `a` for importing ECM Admin
* `all` for importing all three definitions

### Configure CCD definitions not to be automatically imported
It is possible to configure the bootWithCCD task not to automatically import CCD definitions.
In this scenario it then becomes a manual task to import CCD definitions.

Set the following environment variable to `false`
```bash
CFTLIB_IMPORT_CCD_DEFS_ON_BOOT
```

## Reset
Execute the following command to remove all docker resources created by the CFTlib plugin.
```bash
./bin/cftlib-clean.sh
```

## Work Allocation

Work Allocation support is integrated into CFTLib and can be enabled on demand. For full documentation on architecture, setup steps, environment variables, and testing, see [Work Allocation with CFTLib](work-allocation-cftlib.md).

To start CFTLib with Work Allocation enabled:

```bash
./gradlew bootWithCcdAndWa
```

Or using the environment variable:

```bash
ET_WORK_ALLOCATION=true ./gradlew bootWithCCD
```

## Retain and dispose dry-run

Decentralised retain-and-dispose is **disabled** in CFTLib unless `ET_RETAIN_AND_DISPOSE_MODE` is set. Use **`dry-run`** to log eligible cases without firing `MarkForDisposal` / `ConfirmDisposal` or setting `resolved_ttl`.

### Recommended: Gradle task

After the usual CFTLib setup (`source ./bin/set_env.sh`, Docker images, etc.):

```bash
./gradlew bootWithCcdRetainDryRun
```

This sets:

| Variable | Value |
|----------|--------|
| `ET_RETAIN_AND_DISPOSE_MODE` | `dry-run` |
| `ET_RETAIN_AND_DISPOSE_CRON` | `*/30 * * * * *` (every 30 seconds while testing) |
| `ET_COS_SYSTEM_USER` | `admin@hmcts.net` (unless already exported) |
| `ET_COS_SYSTEM_USER_PASSWORD` | `password` (unless already exported) |

Watch `et-cos` logs for `mode=DRY_RUN`, `Found retain and dispose candidates`, and `Dry run would mark case for disposal`.

### Alternative: environment variables

Equivalent to the task (custom cron allowed):

```bash
export ET_RETAIN_AND_DISPOSE_MODE=dry-run
export ET_RETAIN_AND_DISPOSE_CRON='*/30 * * * * *'
export ET_COS_SYSTEM_USER=admin@hmcts.net
export ET_COS_SYSTEM_USER_PASSWORD=password

./gradlew bootWithCCD
```

### Creating local dry-run candidates

Retention considers **E&W and Scotland** cases in **`Delete`**, expired drafts in **`AWAITING_SUBMISSION_TO_HMCTS`** ( **`created_date`** more than 365 days old), and eligible **`Closed`** cases (see [Closed case candidates](#closed-case-dry-run-candidates) below). CFTLib cannot backdate at create time for drafts, so use **two steps**: create a real draft, then age it in **`et_cos`**.

#### 1. Create the draft

Use **one** channel (same shared CFTLib: `et-cos` on `http://localhost:8081`, ExUI on `http://localhost:3000`).

| Channel | Who | What to do | Case type |
|---------|-----|------------|-----------|
| **Claimant portal (SYA)** | `citizen@gmail.com` / `password` | Start ET1 and **save as draft** (do not submit). Point local SYA at `ET_SYA_API_HOST=http://localhost:8081`. | `ET_EnglandWales` or `ET_Scotland` from journey |
| **Manage Cases (ExUI)** | `englandwales@hmcts.net` or `scotland@hmcts.net` / `password` | Create case → **Create Draft Case** (`INITIATE_CASE_DRAFT`). | Matching jurisdiction |

Note the **CCD case ID** (numeric reference) from ExUI case details. To list recent local drafts after `source ./bin/set_env.sh`, use `psql` against the CFTLib `et_cos` database (`application-cftlib.yaml` — host `localhost`, port `6432`) with `PGPASSWORD` set from **`ET_COS_CFTLIB_DB_PASSWORD`**:

```sql
SELECT reference,
       case_type_id,
       state,
       created_date::date AS created,
       data->>'ethosCaseReference' AS ethos_case_reference
FROM ccd.case_data
WHERE case_type_id IN ('ET_EnglandWales', 'ET_Scotland')
  AND state = 'AWAITING_SUBMISSION_TO_HMCTS'
ORDER BY created_date DESC
LIMIT 20;
```

The `reference` column is what retain-and-dispose uses.

For **two candidates** (e.g. one E&W and one Scotland), repeat once per jurisdiction.

#### 2. Backdate `created_date` in local `et_cos`

```sql
UPDATE ccd.case_data
SET created_date = current_timestamp - interval '366 days'
WHERE reference = <ccd_reference>
  AND case_type_id IN ('ET_EnglandWales', 'ET_Scotland')
  AND state = 'AWAITING_SUBMISSION_TO_HMCTS';
```

Use **366 days** so `findCandidatesForDisposal` treats the draft as eligible.

After the next dry-run cron tick, confirm **state** stays `AWAITING_SUBMISSION_TO_HMCTS` and **`resolved_ttl`** stays null. Check `et-cos` logs for `Dry run would mark case for disposal caseReference=<ccd_reference>`.

### Closed case dry-run candidates

Use a case already in **`Closed`** (for example via ExUI **Close Case** / `disposeCase` in nonprod definitions), then backdate closure in **`et_cos`**:

```sql
UPDATE ccd.case_data
SET last_state_modified_date = current_timestamp - interval '366 days',
    last_modified = current_timestamp - interval '366 days'
WHERE reference = <ccd_reference>
  AND case_type_id IN ('ET_EnglandWales', 'ET_Scotland')
  AND state = 'Closed';
```

Ensure `data` is a **single** (`caseType` = `Single`) and satisfies closed disposal rules (rejected at pre-accept, or accepted with fully disposed `jurCodesCollection`). Cases in a multiple are not candidates. Example minimal rejected payload:

```json
{"caseType": "Single", "preAcceptCase": {"caseAccepted": "No"}}
```

After the next dry-run cron tick:

- **state** remains `Closed`
- **`resolved_ttl`** remains null
- Logs include `Found retain and dispose candidates` and `Dry run would mark case for disposal caseReference=<ccd_reference>`

Re-import CCD definitions locally if `MarkForDisposal` pre-states were updated (`./bin/import-json-ccd-definition.sh e` or `s`) before testing **live** mode.

For live disposal behaviour see `RetainAndDisposeCftlibTest` (`./gradlew cftlibTest`).

Further detail: [decentralisation.md](decentralisation.md) section 5 and the [DTSSE retain-and-dispose guide](https://github.com/hmcts/dtsse-ccd-config-generator/blob/master/docs/retain-and-dispose.md).
