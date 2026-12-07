# Spring WebMVC security remediation

Scope: PR #3, active session branch `arena/9c52b242-smartdukaan`. No deployment or production signing. This report supersedes the earlier staging scan snapshot only where new evidence is explicitly stated.

## Authoritative investigation

Consulted the vendor advisories and GitHub's reviewed advisory records (2026-12-06):

| Issue | Vendor description and prerequisites | Vendor severity | GitHub/Trivy severity |
|---|---|---|---|
| [CVE-2026-47884](https://spring.io/security/cve-2026-47884) / [GHSA-pc63-qcmh-9cmg](https://github.com/advisories/GHSA-pc63-qcmh-9cmg) | XsltView path limitation; SSRF/RCE risk with a `/**` view-rendering mapping and implicit view name | Medium | Critical (CVSS 9.8) |
| [CVE-2026-47890](https://spring.io/security/cve-2026-47890) / [GHSA-j9f9-w8pj-32f8](https://github.com/advisories/GHSA-j9f9-w8pj-32f8) | SSE view fragment stream corruption; attacker-controlled data streamed to another user | Low | Critical (CVSS 9.8) |

For BOTH issues, Spring lists Framework **6.2.0–6.2.19** and **7.0.0–7.0.8** as affected. The XSLT issue additionally affects older framework lines. Vendor fixed versions: **7.0.9 OSS**, **7.0.8.1 enterprise**, **6.2.20 enterprise** (the XSLT advisory also lists older enterprise backports). The GitHub records do not list 6.2.20 as a public first-patched version. This is an availability distinction, not proof that enterprise backports do not exist.

Exact baseline: Boot 3.5.16 resolves spring-webmvc **6.2.19**, within both affected ranges, confirmed by executed SBOM and image scan annotations. Source inspection finds REST controllers, no XsltView setup, no SSE view-fragment endpoints and no view-rendering `/**` application mapping. The documented exploitation prerequisites are therefore not observed in the current application. This is not a penetration-test guarantee or grounds to suppress the package findings. Scanner severity/gates are retained unchanged despite the vendor severity discrepancy.

## Upgrade decision and compatibility safeguards

The smallest framework-line change would be enterprise Framework 6.2.20 with a vendor-supported Boot 3 combination. No approved enterprise repository entitlement/configuration is available. Do not fabricate credentials or fetch unofficial patched jars.

The public remediation candidate uses **Boot 4.0.10** and its **Framework 7.0.11 / Tomcat 11.0.27** dependency set, rather than dropping Framework 7 into Boot 3. Upstream version declarations were inspected in [Boot's tagged gradle.properties](https://github.com/spring-projects/spring-boot/blob/v4.0.10/gradle.properties). The Boot tag's existence alone is not evidence of Maven availability: CI resolution, packaging and tests must pass. Java remains 21. This is a deliberate coordinated major migration, not a patch-level override.

| Component | Before | Candidate | Compatibility intent |
|---|---|---|---|
| Spring Boot | 3.5.16 | 4.0.10 | Supported coordinated framework/security/container modules |
| Framework/WebMVC | 6.2.19 | Boot-managed 7.0.11 | Beyond both OSS fix thresholds |
| Spring Security | Boot 3 managed | Boot 4 managed | New validating password-encoder hooks; existing SHA256-hex→BCrypt cost-12 format unchanged |
| Tomcat | overridden 10.1.59 | Boot-managed 11.0.27 | Servlet/container stack moves together; no Tomcat 10 forced into Boot 4 |
| Jackson 2 | 2.21.9 | 2.21.9 compatibility module | Keep current JSON wire format, decimal serialization and persisted idempotency hashes |
| Jackson 3 | absent | Boot-managed where present | No ad hoc version override; MVC explicitly prefers Jackson 2 |
| PostgreSQL JDBC | 42.7.15 | 42.7.15 | Retain previously scanned remediation |
| springdoc | 2.8.6 | 3.0.3 | Boot 4 compatible generation; docs still disabled by default |
| Container runtime | Temurin 21 Alpine + apk upgrade | Same security-upgrade policy | Rebuild and scan actual image; no deployment |

Boot 4 compatibility adaptations: webmvc starter and test module, auto-configuration import relocation, Jackson 2 property namespace and preferred HTTP converter, BCrypt protected hooks. Jackson 2 compatibility support is deprecated upstream for eventual removal in Boot 4.3; plan a separately tested Jackson 3 migration, including historical idempotency hash compatibility. No schema/Flyway migration or financial calculation behavior is intentionally changed.

## Regression coverage

- `SpringMvcSecurityRegressionTest`: direct XSLT traversal/WEB-INF path rejection before resource lookup; real MVC SSE fragment rendering with injected newlines/event text must prefix each payload line and cannot create an injected event. Test-only controller/view is never registered in the production application.
- `PlatformIntegrationTest.bootUpgradeRetainsJackson2AndRestOnlyApiSurface`: effective MVC converter is the injected Jackson 2 mapper; application handlers remain REST-only and do not expose view/SSE return types.
- `IdempotencyHashTest.preservesPersistedJackson2DecimalAndHashContract`: hardcoded legacy JSON, including decimal scale, produces the unchanged canonical persisted hash.
- `PasswordCompatibilityTest`: old SHA256→BCrypt accounts authenticate; Unicode beyond BCrypt's native limit remains distinct; new encoding is compatible with the old algorithm.
- Existing embedded PostgreSQL integration tests, role/session/CSRF checks, financial/offline/idempotency tests and live HTTP onboarding remain enabled.

## Scan coverage and evidence

Baseline: [47801011219](https://github.com/reyyanking110/SmartDukaan/actions/runs/47801011219), commit `14adba78c6a76ade98d9cc1e9ba7a40f42e79a71`: npm passes; Maven SBOM and container both fail with the two Critical WebMVC 6.2.19 findings. Earlier Tomcat/Jackson/JDBC/OS issues had already been remediated in that baseline.

After-change evidence: pending final CI; see STATUS.md for finalized run identifiers and results. Do not treat an in-progress/cancelled job as a pass.

New Android scan resolves debug/release/staging runtime configurations with Gradle, including transitive modules, and fails resolution on missing artifacts. CycloneDX Maven-coordinate inventory is scanned with the same commit-pinned Trivy action as Maven/image scans. It does not require signing secrets or assemble staging. Android AAR vulnerability indexing is less complete than Maven JAR coverage; no-findings is not proof of security. Build-time Gradle plugins, native SDK tooling, developer machines, lower-severity findings and independent penetration testing require separate assessment. Maven inventory/dependency tree, Android inventory, scanner JSON and backend test XML are uploaded as CI artifacts. No scanner exclusions, CVE ignores, severity downgrades or failing-test removal were added.

## Release decision

No deployment authorized/performed. Keep PR #3 draft until final CI/scans and review finish. Even after these CVEs are remediated, endpoint/DB/TLS/IdP, signing, installation/upgrade, physical devices, restore, monitoring and live staging acceptance gates remain open. See RELEASE-CHECKLIST.md.
