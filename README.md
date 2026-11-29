# RepoAudit

RepoAudit is a SaaS platform that audits public GitHub repositories for hardcoded secrets, software supply chain vulnerabilities, static code quality flaws, and repository health assessment.

---

## Architecture Overview

```text
Next.js Frontend (Planned)
       â†“
Spring Boot API (:8081)
       â†“
PostgreSQL (:5433 host / 5432 container)
       â†“
Redis Scan Queue (:6379)
       â†“
Spring Boot Worker (:8082)
       â†“
Docker Sandbox (alpine/git:latest)
       â†“
Security & Dependency Scanners
  â”œâ”€â”€ Gitleaks (zricethezav/gitleaks:v8.18.4)
  â””â”€â”€ OSV-Scanner (ghcr.io/google/osv-scanner:v1.9.2)
       â†“
Deterministic SHA-256 Deduplication
       â†“
PostgreSQL Persistence (findings)
       â†“
REST API (GET /api/scans/{scanId}/findings)
```

---

## Step 5 Implementation: Security & Dependency Scanning

### 1. Gitleaks Scanner
- **Docker Image**: `zricethezav/gitleaks:v8.18.4` (configurable)
- **Role**: Detects hardcoded secrets, API keys, private keys, and cloud credentials across repository source trees.
- **Isolation**: Runs with `--network none` since secret detection requires zero network access.
- **Redaction**: Runs with `--redact`. Raw secrets are never saved in logs, titles, or fingerprint hashes.

### 2. OSV-Scanner
- **Docker Image**: `ghcr.io/google/osv-scanner:v1.9.2` (configurable)
- **Role**: Audits lockfiles and dependency manifests (Maven `pom.xml`, npm `package-lock.json`, Python `requirements.txt`/lockfiles) against the Open Source Vulnerabilities (OSV) database.
- **Isolation**: Runs in an unprivileged container with dropped capabilities and isolated bridge networking to query the OSV vulnerability database.
- **Resilience**: Exit code `128` (unsupported repository / no manifests found) is cleanly recognized as a zero-finding state.

### 3. Normalized Findings & Deduplication
Every finding from Gitleaks, OSV-Scanner, and future static-analysis engines is mapped into the `Finding` entity:
- Categorized into `SECURITY` or `DEPENDENCY`.
- Assessed as `CRITICAL`, `HIGH`, `MEDIUM`, `LOW`, or `INFO`.
- Indexed by a deterministic SHA-256 fingerprint:
  `SHA-256(scanner : ruleId/vulnId : filePath : lineStart : dependencyName : title)`
  Duplicate entries across scanners or runs are collapsed before persistence.

---

## Configuration

In `backend/worker/src/main/resources/application.yml`:

```yaml
repoaudit:
  queue:
    name: repoaudit:scans:queue
    poll-timeout-seconds: 2
  sandbox:
    image: alpine/git:latest
    memory-limit: 512m
    cpu-limit: "1.0"
    pids-limit: 100
    timeout-seconds: 120
    user: ""
    base-dir: ""
  scanners:
    gitleaks:
      enabled: true
      image: zricethezav/gitleaks:v8.18.4
      timeout-seconds: 120
    osv:
      enabled: true
      image: ghcr.io/google/osv-scanner:v1.9.2
      timeout-seconds: 180
```

---

## Running the Application

### 1. Configure and build

Copy `.env.example` to `.env` and set `POSTGRES_PASSWORD` to a local password. Then build the backend jars and all application images:

```powershell
mvn -f backend\pom.xml clean package
docker compose build
```

### 2. Start the application

```powershell
docker compose up -d
```

The dashboard is available at `http://localhost:3000`, the API at `http://localhost:8081`, and the worker polls Redis for scans.

---

## Triggering a Scan & Viewing Findings

### Submit Scan
```powershell
$response = Invoke-RestMethod -Method Post -Uri "http://localhost:8081/api/scans" `
  -ContentType "application/json" `
  -Body '{"repositoryUrl":"https://github.com/spring-projects/spring-boot"}'

$scanId = $response.id
Write-Host "Scan ID: $scanId"
```

### Check Scan Status
```powershell
Invoke-RestMethod -Method Get -Uri "http://localhost:8081/api/scans/$scanId"
```

### Retrieve Normalized Findings
```powershell
# Get all findings
Invoke-RestMethod -Method Get -Uri "http://localhost:8081/api/scans/$scanId/findings"

# Filter by severity
Invoke-RestMethod -Method Get -Uri "http://localhost:8081/api/scans/$scanId/findings?severity=CRITICAL"

# Filter by category
Invoke-RestMethod -Method Get -Uri "http://localhost:8081/api/scans/$scanId/findings?category=SECURITY"
```

---

## Security Model

1. **Untrusted Input Isolation**: Untrusted repository source code is cloned into ephemeral directories and scanned inside isolated Docker containers.
2. **Container Hardening**:
    - Dropped capabilities (`--cap-drop ALL`)
    - Privilege escalation blocked (`--security-opt no-new-privileges:true`)
    - Container resource limits (CPU, memory, PIDs, execution timeout)
    - Docker socket is never mounted into scanner containers.
3. **Log Sanitization**: Secret contents are redacted and never logged.
4. **Resilient Cleanup**: Ephemeral workspace directories and containers are pruned in `finally` blocks on both success and failure.

---

## Limitations (Current Phase)

- Only public GitHub repositories are supported.
```
