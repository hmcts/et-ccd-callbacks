# HMCTS AI Gateway — Architecture & Implementation Guide

This guide explains how `et-ccd-callbacks` integrates with the **HMCTS AI Gateway** end to end—covering Entra ID + Key Vault authentication, shared vs BYO Azure OpenAI backends and two-layer content filtering, Spring Boot client design, bounded async threading, attachment extraction, and production observability.

**ET1 AI Vetting** is used throughout as the concrete reference implementation, but the gateway client, attachment extractor, and executor pattern apply to any AI feature added to this service.

---

## 1. High-Level Architecture

All traffic between `et-cos` and Azure OpenAI stays on private HMCTS networks and passes through the central **HMCTS AI Gateway** (private Azure Application Gateway + Azure API Management). Services never hold Azure OpenAI API keys directly.

```mermaid
flowchart LR
    subgraph AKS["AKS Cluster (e.g. cft-demo / cft-aat / cft-prod)"]
        Pod["et-cos (Spring Boot)"]
        CSI["Key Vault CSI Driver<br/>/mnt/secrets/sps-ai-kv-stg/"]
        MI["Workload Identity<br/>(e.g. et-demo-mi / et-aat-mi)"]
        Pod --> CSI
        Pod --> MI
    end

    Entra["Microsoft Entra ID<br/>(v2 Bearer Token)"]
    KV["Shared AI Key Vault<br/>(sps-ai-kv-stg / sps-ai-kv-prod)"]
    DNS["Azure Private DNS<br/>(staging.platform.hmcts.net)"]

    subgraph AIGW["HMCTS AI Gateway (sps-ai)"]
        AppGW["Private App Gateway"]
        APIM["Azure APIM<br/>JWT + Sub Key + Quotas +<br/>Content Safety (Layer 1)"]
        AppGW --> APIM
    end

    subgraph OpenAI["Azure OpenAI Backend"]
        Shared["Shared Foundry<br/>(destination: shared)"]
        BYO["Team BYO OpenAI<br/>(destination: byo)<br/>RAI Policy (Layer 2)"]
    end

    MI -->|"api://<client-id>/.default"| Entra
    CSI -->|"RBAC: Key Vault Secrets User"| KV
    Pod -.->|"Resolve private FQDN"| DNS
    Pod -->|"HTTPS + Bearer JWT +<br/>Ocp-Apim-Subscription-Key"| AppGW
    APIM -->|"APIM Managed Identity<br/>(Cognitive Services User)"| Shared
    APIM -->|"Private Endpoint +<br/>APIM Managed Identity"| BYO
```

### Example Asynchronous Flow (ET1 AI Vetting)

```mermaid
sequenceDiagram
    participant CCD as CCD / ExUI
    participant Pod as et-cos (Tomcat HTTP Thread)
    participant DB as PostgreSQL (ai_job_queue)
    participant Pool as AiJobQueueProcessor + aiJobTaskExecutor
    participant Entra as Microsoft Entra ID
    participant APIM as HMCTS AI Gateway (APIM)
    participant AOAI as BYO Azure OpenAI

    CCD->>Pod: Case submission callback
    Pod->>DB: INSERT PENDING job ((case_reference, job_type) PK, zero PII)
    Pod-->>CCD: 200 OK (immediate response)
    Pool->>DB: Poll claimable jobs for registered AiJobHandlers & lockJob
    Pool->>CCD: Retrieve fresh CaseDetails (system account)
    Pool->>Entra: Acquire Entra v2 token (DefaultAzureCredential)
    Entra-->>Pool: Bearer JWT (aud = gateway client ID)
    Pool->>APIM: POST /ai/platform/v1/chat/completions<br/>(Bearer JWT + Ocp-Apim-Subscription-Key)
    APIM->>APIM: Validate JWT oid/groups, subscription key, RPM/TPM quotas
    APIM->>AOAI: Forward via Private Endpoint (APIM Managed Identity)
    AOAI-->>APIM: Structured JSON completion + usage
    APIM-->>Pool: 200 OK + JSON response
    Pool->>CCD: System-account update (startEvent + submitEvent)
    Pool->>DB: Mark job COMPLETED (or retry/FAILED)
```

---

## 2. Authentication & Secret Management

Every request to the AI Gateway requires **two credentials**:

1. **Entra ID Bearer Token (`Authorization: Bearer <jwt>`)**
   - Acquired at runtime using `DefaultAzureCredentialBuilder().build()` (`azure-identity`) with scope `api://<AI_GATEWAY_CLIENT_ID>/.default` (see [`AiGatewayClient.java`](../src/main/java/uk/gov/hmcts/ethos/replacement/docmosis/service/ai/AiGatewayClient.java)).
   - In AKS, `DefaultAzureCredential` authenticates automatically via **Azure Workload Identity** (e.g. `et-demo-mi`, `et-aat-mi`).
   - APIM validates the token's `aud` (the gateway app registration client ID configured via `AI_GATEWAY_CLIENT_ID`) and checks that the caller's `oid` (or `groups` claim) is listed under `accessType.service-principal.ids` in `hmcts/platform-ai-gateway-infra` (`environments/<env>/ai-gateway-onboarding.yaml`).

2. **APIM Subscription Key (`Ocp-Apim-Subscription-Key`)**
   - Created automatically by `hmcts/platform-ai-gateway-infra` in the shared AI Key Vault (`sps-ai-kv-stg` for non-prod, `sps-ai-kv-prod` for prod) as `apim-subscription-<app>-<service>`.
   - Onboarding grants each listed Managed Identity **Key Vault Secrets User** RBAC on that secret.

### Mounting the Secret in AKS + Spring Boot

The HMCTS `java` Helm chart mounts Key Vault secrets as **CSI volume files** rather than container environment variables, so two pieces of configuration are required:

1. **Flux HelmRelease (`hmcts/cnp-flux-config`)** — mount the shared vault with `excludeEnvironmentSuffix: true` so Helm does not append `-demo`/`-aat` to `sps-ai-kv-stg`:
   ```yaml
   keyVaults:
     sps-ai-kv-stg:
       excludeEnvironmentSuffix: true
       secrets:
         - name: apim-subscription-et-cos-et1-vetting-eu
           alias: AI_GATEWAY_SUBSCRIPTION_KEY
   ```
   This mounts the secret file at `/mnt/secrets/sps-ai-kv-stg/AI_GATEWAY_SUBSCRIPTION_KEY`.

2. **Spring Boot `spring.config.import` ([`application.yaml`](../src/main/resources/application.yaml))** — import the mounted configtree directories:
   ```yaml
   spring:
     config:
       import: optional:configtree:/mnt/secrets/et-cos/,optional:configtree:/mnt/secrets/et/,optional:configtree:/mnt/secrets/sps-ai-kv-stg/,optional:configtree:/mnt/secrets/sps-ai-kv-prod/
   ```
   Using `optional:configtree:` ensures environments where those vaults are not mounted (local CFTLib, preview, etc.) start up cleanly.

> **Gotcha:** If `/mnt/secrets/sps-ai-kv-stg/` is omitted from `spring.config.import`, the pod will still reach `1/1 Running` (because the CSI volume mounts cleanly), but `${AI_GATEWAY_SUBSCRIPTION_KEY:}` will resolve to an empty string.

---

## 3. Shared vs BYO Backends & Two-Layer Content Filtering

Services onboarded to the AI Gateway specify either `destination.type: shared` or `destination.type: byo` in `ai-gateway-onboarding.yaml`:

| Aspect | Shared Foundry (`destination.type: shared`) | Bring Your Own (`destination.type: byo`) |
| :--- | :--- | :--- |
| **Azure OpenAI Resource** | Managed centrally in `platform-ai-gateway-infra` | Owned by the team (e.g. `hmcts/et-shared-infrastructure`, `openai.tf`) |
| **Model / Region / TPM** | Restricted to centrally deployed models | Team chooses models, TPM capacity, and region |
| **APIM → OpenAI Auth** | Managed centrally | Team grants APIM's Managed Identity `Cognitive Services User`; gateway manages the Private Endpoint |
| **Layer 1: APIM Content Safety** | Controlled by `chatContentSafety` in `ai-gateway-onboarding.yaml` | Controlled by `chatContentSafety` in `ai-gateway-onboarding.yaml` |
| **Layer 2: Azure OpenAI RAI Policy** | When `chatContentSafety.enabled: false`, APIM injects `x-policy-id` to select the shared Foundry's relaxed RAI policy | APIM strips `x-policy-id` and does **not** re-add it; team **must** attach a custom `azurerm_cognitive_account_rai_policy` to their own deployment |

### Example: Why Both Layers Are Required for ET1 Claims

Employment Tribunal claims legitimately contain allegations of harassment, discrimination, violence, or self-harm, which Azure OpenAI's default `Microsoft.DefaultV2` filter blocks:

1. **Layer 1 (APIM)**: Set `chatContentSafety: enabled: false` in `hmcts/platform-ai-gateway-infra` (`environments/stg/ai-gateway-onboarding.yaml`).
2. **Layer 2 (BYO Azure OpenAI)**: Create an `azurerm_cognitive_account_rai_policy` (`base_policy_name = "Microsoft.DefaultV2"`, `mode = "Asynchronous_filter"`) in `hmcts/et-shared-infrastructure` (`openai.tf`) disabling `Hate`, `Sexual`, `Violence`, and `Selfharm` while keeping `Jailbreak` (Prompt) and `Protected Material Text` (Completion) enabled and blocking, and bind `rai_policy_name` on the deployment.
   - *HMCTS Jenkins Terraform whitelist*: `azurerm_cognitive_account_rai_policy` must be whitelisted for the infrastructure repo in `hmcts/cnp-jenkins-config` (`terraform-infra-approvals/<repo>.json`).

---

## 4. Application Implementation

The AI integration in `et-ccd-callbacks` is structured into reusable components under `config/ai/` and `service/ai/`:

### 4.1 Configuration (`AiJobQueueProperties`, `AiAttachmentProperties`, `AiGatewayProperties`)
Shared, provider-agnostic settings are separated from provider-specific settings in [`application.yaml`](../src/main/resources/application.yaml):

| Prefix / Class | Properties | Default | Purpose |
| :--- | :--- | :--- | :--- |
| `ai.queue.*` ([`AiJobQueueProperties.java`](../src/main/java/uk/gov/hmcts/ethos/replacement/docmosis/config/ai/AiJobQueueProperties.java)) | `enabled` / `pollIntervalMs` / `batchSize` / `lockDurationMinutes` / `maxRetries` / `retryDelaySeconds` | `true` / `5,000` / `4` / `10` / `3` / `60` | PostgreSQL `ai_job_queue` polling, batch size, stale-lock recovery, and progressive retry backoff |
| `ai.queue.*` | `retentionDays` / `cleanupIntervalMs` | `7` / `3,600,000` | Retention window and hourly purge schedule for aged queue & expired cache rows |
| `ai.queue.executor.*` | `corePoolSize` / `maxPoolSize` / `queueCapacity` / `shutdownWaitSeconds` | `4` / `4` / `50` / `30` | Bounds background worker concurrency, queue depth, and graceful shutdown |
| `ai.attachments.*` ([`AiAttachmentProperties.java`](../src/main/java/uk/gov/hmcts/ethos/replacement/docmosis/config/ai/AiAttachmentProperties.java)) | `maxCount` / `maxBytes` / `maxTotalBytes` / `maxExtractedCharsPerDocument` | `10` / `15 MB` / `25 MB` / `60,000` | Hard caps protecting pod heap and token budgets across all providers |
| `ai.gateway.*` ([`AiGatewayProperties.java`](../src/main/java/uk/gov/hmcts/ethos/replacement/docmosis/config/ai/AiGatewayProperties.java)) | `enabled` / `baseUrl` / `apiVersion` / `model` / `temperature` / `reasoningEffort` / `connectTimeoutMs` / `readTimeoutMs` / `maxRetries` | `false` / `2024-10-21` / `gpt-6.2-sol` / `10,000` / `90,000` / `2` | HMCTS Azure AI Gateway endpoint, model, timeouts, and retries |

### 4.2 Gateway HTTP Client (`AiGatewayClient`)
[`AiGatewayClient.java`](../src/main/java/uk/gov/hmcts/ethos/replacement/docmosis/service/ai/AiGatewayClient.java):
- Acquires and caches Entra ID v2 tokens via `DefaultAzureCredential`.
- Sends Chat Completions requests with a static `system` prompt first (enabling Azure OpenAI prompt prefix caching) and `response_format: { "type": "json_object" }` for structured JSON output.
- Retries transient `429` and `5xx` responses; fails open (logs and returns `null`) on permanent errors so core case-management flows are never blocked.

### 4.3 Multi-Format Document Extraction (`AiAttachmentExtractor`)
[`AiAttachmentExtractor.java`](../src/main/java/uk/gov/hmcts/ethos/replacement/docmosis/service/ai/AiAttachmentExtractor.java) converts uploaded documents into LLM content parts with strict memory caps:
- **PDFs**: Extracts AcroForm fields and text via Apache PDFBox; falls back to `100 DPI` page rasterisation capped at **8 pages** and **1.5 MB** total image bytes for scanned PDFs.
- **Office & text formats**: Extracts text from `.docx`, `.xlsx`, `.pptx`, legacy `.doc`/`.xls`/`.ppt`, `.rtf`, `.csv`, and `.txt` (truncated at `maxExtractedCharsPerDocument`).
- **Images**: Sends PNG/JPEG/WebP/GIF directly as base64 `image_url` parts and converts BMP/TIFF to PNG.

### 4.4 Reusable DB-Backed AI Job Queue, Handler Registry, Bounded Threading & Cleanup

LLM calls are high-latency blocking I/O. Running them on Tomcat request threads or an in-memory-only queue risks thread starvation, unbounded heap growth, or dropped jobs on pod restarts.

Background AI workloads share a reusable **PostgreSQL-backed queue** (`public.ai_job_queue`, created in [`V025__CreateAiJobQueue.sql`](../src/main/resources/db/migration/V025__CreateAiJobQueue.sql), keyed by `(case_reference, job_type)`) paired with a Spring-discovered handler registry and dedicated bounded worker pool:

- **Enqueueing (`AiJobQueueService`)**: [`AiJobQueueService.java`](../src/main/java/uk/gov/hmcts/ethos/replacement/docmosis/service/ai/AiJobQueueService.java) provides fail-open `enqueueIfAbsent(...)` (once-per-case, e.g. `ET1_VETTING`) and `enqueueOrRequeueTerminal(...)` (re-runnable after `COMPLETED`/`FAILED`) helpers. Rows store only `(case_reference, job_type)` + `case_type_id` and status metadata (zero PII). The composite primary key enforces cross-pod deduplication on duplicate triggers or CCD callback retries.
- **Handler Registry & Polling (`AiJobHandler` + `AiJobQueueProcessor`)**: Any AI feature implements [`AiJobHandler.java`](../src/main/java/uk/gov/hmcts/ethos/replacement/docmosis/service/ai/AiJobHandler.java) for its [`AiJobType`](../src/main/java/uk/gov/hmcts/ethos/replacement/docmosis/domain/ai/AiJobType.java) (e.g. `Et1AiVettingService` handles `ET1_VETTING`). [`AiJobQueueProcessor.java`](../src/main/java/uk/gov/hmcts/ethos/replacement/docmosis/service/ai/AiJobQueueProcessor.java) auto-discovers all `AiJobHandler` beans, polls `ai_job_queue` every `5s` **only for registered job types** (safe across rolling deploys), atomically locks claimable rows (`PENDING` or expired `PROCESSING` locks) **before** dispatching to `aiJobTaskExecutor`, and executes the handler outside any DB transaction (so HikariCP connections are never held open during LLM I/O). If the executor rejects a task, `releaseLock()` immediately returns the row to `PENDING` for the next poll.
- **Dedicated Bounded Executor (`AiExecutorConfig`)**: [`AiExecutorConfig.java`](../src/main/java/uk/gov/hmcts/ethos/replacement/docmosis/config/ai/AiExecutorConfig.java) defines `aiJobTaskExecutor` (`4` `ai-job-*` worker threads, `50` queue capacity, `AbortPolicy`, `30s` graceful shutdown) alongside `@Primary applicationTaskExecutor` so `AcasCaseService` and other async work are completely isolated.
- **Cross-Pod Result Cache & Cleanup (`AiJobCleanupJob`)**: During CCD `et1Vetting` submission, the computed result is cached briefly in `public.ai_vetting_pending_result` (`10`-minute TTL, [`V024__CreateAiVettingPendingResult.sql`](../src/main/resources/db/migration/V024__CreateAiVettingPendingResult.sql)) so any replica handling `aboutToStart` can consume it. [`AiJobCleanupJob.java`](../src/main/java/uk/gov/hmcts/ethos/replacement/docmosis/service/ai/AiJobCleanupJob.java) runs hourly to purge expired pending results and `COMPLETED`/`FAILED` `ai_job_queue` rows older than `7` days.

---

## 5. Observability & Production Monitoring

Low-cardinality, PII-free **Micrometer** metrics (`MeterRegistry`) are emitted automatically to **Azure Application Insights** (`customMetrics`) and **Dynatrace** (`dynatrace-operator`), and are also queryable on the internal Actuator endpoint at `/metrics` (for example `/metrics/et.ai.executor.queued` or `/metrics/et.ai.gateway.request.duration`):

| Metric | Type | Tags | Purpose |
| :--- | :--- | :--- | :--- |
| `et.ai.executor.active` | Gauge | — | Active AI worker threads |
| `et.ai.executor.pool.size` | Gauge | — | Current executor pool size |
| `et.ai.executor.queued` | Gauge | — | Queued tasks waiting for a worker |
| `et.ai.executor.queue.capacity` | Gauge | — | Configured max queue depth |
| `et.ai.executor.rejected` | Counter | `job_type` | Tasks deferred because the executor queue was full |
| `et.ai.queue.enqueued` | Counter | `job_type` | Jobs enqueued into `ai_job_queue` |
| `et.ai.queue.enqueue_failed` | Counter | `job_type` | Fail-open enqueue errors |
| `et.ai.queue.jobs` | Counter | `job_type`, `outcome` (`completed`/`retried`/`failed`) | DB queue worker outcomes |
| `et.ai.queue.duration` | Timer | `job_type`, `outcome` | End-to-end queued job execution latency |
| `et.ai.cleanup.deleted` | Counter | `table` (`pending_result`/`job_queue`) | Rows purged by the hourly cleanup job |
| `et.ai.runs` | Counter | `job_type`, `outcome` (`success`/`empty`/`error`) | Per-handler AI execution outcomes |
| `et.ai.duration` | Timer | `job_type`, `outcome` | Per-handler AI processing + CCD submission latency |
| `et.ai.gateway.request.duration` | Timer | `model`, `outcome` | AI Gateway HTTP latency (including retries) |
| `et.ai.gateway.retries` | Counter | `model`, `reason` (`429`/`5xx`) | Rate-limit (`429`) and upstream `5xx` retry volume |
| `et.ai.gateway.tokens` | Counter | `model`, `type` (`prompt`/`completion`/`cached`/`reasoning`) | Token consumption & prompt prefix-cache hits |

### Example App Insights KQL Queries

```kusto
// Executor saturation, retries, and latency
customMetrics
| where name startswith "et.ai."
| summarize avg(value), max(value), sum(valueCount) by name, tostring(customDimensions), bin(timestamp, 1m)
| order by timestamp desc
```

```kusto
// Structured timing and queue-rejection logs (PII-free: caseId & durationMs only)
traces
| where message has_any (
    "AI Gateway call succeeded",
    "AI job executor queue is full",
    "Successfully triggered and submitted ET1 Vetting",
    "Failed to automatically trigger ET1 Vetting"
  )
| project timestamp, severityLevel, message
| order by timestamp desc
```
