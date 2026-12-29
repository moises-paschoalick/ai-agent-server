#!/usr/bin/env bash
# Installs a fixed Trivy release. The checksum is kept here, not downloaded, so a replaced release file is refused.
# To update: change both values, with the checksum from trivy_<version>_checksums.txt of the new release.
set -euo pipefail

version=0.77.0
sha256=c9504e6ff8184b91e8e7266c84ad8538f76347f1e5488e07cb083855883cd9a6

dir="$(mktemp -d)"
file="trivy_${version}_Linux-64bit.tar.gz"
curl -fsSL --retry 3 -o "$dir/$file" "https://github.com/aquasecurity/trivy/releases/download/v${version}/${file}"
echo "$sha256  $dir/$file" | sha256sum --check --strict
mkdir -p "$HOME/.local/bin"
tar -xzf "$dir/$file" -C "$HOME/.local/bin" trivy
if [ -n "${GITHUB_PATH:-}" ]; then
  echo "$HOME/.local/bin" >> "$GITHUB_PATH"
fi
"$HOME/.local/bin/trivy" --version
