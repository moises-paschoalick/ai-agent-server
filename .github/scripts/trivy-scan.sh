#!/usr/bin/env bash
# One Trivy scan: a table in the log, a SARIF file for the Security tab and the result that blocks.
#   trivy-scan.sh vuln-image <name> <image>  |  vuln-files <name> <dir>  |  config <name> <dir>  |  secret <name> <dir>
# TRIVY_BLOCK=1 fails on: a HIGH or CRITICAL CVE that has a fix, a HIGH or CRITICAL setting, or any secret.
set -euo pipefail

kind="$1" name="$2" target="$3"
report="trivy-reports/$name.json"
mkdir -p trivy-reports

common=(--ignorefile .trivyignore.yaml --quiet)
severe=(--severity HIGH,CRITICAL)
case "$kind" in
  vuln-image) scan=(image --scanners vuln "${severe[@]}") gate=(--ignore-unfixed) ;;
  vuln-files) scan=(fs --scanners vuln "${severe[@]}") gate=(--ignore-unfixed) ;;
  config) scan=(config "${severe[@]}") gate=() ;;
  secret) scan=(fs --scanners secret) gate=() ;;
  *) echo "Unknown scan: $kind" >&2; exit 2 ;;
esac

# Everything found, also what has no fix yet
trivy "${scan[@]}" "${common[@]}" --format json --output "$report" "$target"
trivy convert --quiet --format table "$report"
# GitHub accepts several results of one tool only when each has its own id
trivy convert --quiet --format sarif "$report" \
  | jq --arg id "trivy/$name/" '.runs[].automationDetails.id = $id' > "trivy-reports/$name.sarif"

# Only what someone can act on
trivy "${scan[@]}" "${common[@]}" "${gate[@]}" --format json --output /dev/null --exit-code "${TRIVY_BLOCK:-0}" "$target"
