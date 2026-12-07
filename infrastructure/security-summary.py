"""CI diagnostics from an allowlist of package metadata, never process environment/secrets."""
import json
import pathlib
import sys

report = pathlib.Path(sys.argv[1])
if not report.exists():
    print("::warning::Security report unavailable; inspect scan setup/download failures. This is not a clean scan.")
    raise SystemExit(0)  # Diagnostics never mask or replace the prior scan step exit code.
data = json.loads(report.read_text())
count = 0
for result in data.get("Results", []):
    for vulnerability in result.get("Vulnerabilities", []):
        if vulnerability.get("Severity") not in ("HIGH", "CRITICAL"):
            continue
        fields = [vulnerability.get(k, "unknown") for k in (
            "Severity", "VulnerabilityID", "PkgName", "InstalledVersion", "FixedVersion"
        )]
        message = " | ".join(str(f) for f in fields)
        print("::error::" + message.replace("%", "%25").replace("\n", "%0A").replace("\r", "%0D")[:2000])
        count += 1
        if count >= 40:
            break
    if count >= 40:
        break
print(f"Published {count} high/critical package findings (at most 40); the scan step controls failure.")

# Retain full scanner JSON as an artifact; this summary never changes its verdict.
from collections import Counter
severities = Counter(
    v.get("Severity", "UNKNOWN")
    for r in data.get("Results", []) for v in r.get("Vulnerabilities", [])
)
print("Scanner severity totals: " + json.dumps(dict(sorted(severities.items()))))
