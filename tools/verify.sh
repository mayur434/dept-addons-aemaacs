#!/usr/bin/env bash
# Build and test the branch that is checked out.
#   tools/verify.sh             build and test this branch
#   tools/verify.sh --matrix    also compile against other platform API versions for this branch's platform
#                               (downloads API jars on first use)
#   tools/verify.sh --parity    also check that main and aemams differ only in pom.xml (needs both local branches)
set -euo pipefail
cd "$(git rev-parse --show-toplevel)"

flavour="$(sed -n 's:.*<flavour>\(.*\)</flavour>.*:\1:p' pom.xml | head -1)"
echo "== build and test: $flavour ($(git rev-parse --abbrev-ref HEAD))"
mvn -B -q clean verify

for arg in "$@"; do
  case "$arg" in
    --matrix)
      if [ "$flavour" = "aemams" ]; then
        # The baseline is 6.5.0; newer service packs and AEM 6.5 LTS (6.6.x) must compile and pass the same tests.
        for v in 6.5.12 6.5.21 6.5.25; do
          echo "== uber-jar $v (apis-with-deprecations)"
          mvn -B -q clean verify -Daem.api.version="$v" -Daem.api.classifier=apis-with-deprecations
        done
        for v in 6.6.0 6.6.3; do
          echo "== AEM 6.5 LTS uber-jar $v (apis)"
          mvn -B -q clean verify -Daem.api.version="$v" -Daem.api.classifier=apis
        done
      else
        for v in 2025.8.21994.20250818T175115Z-250800 2026.7.27083.20260713T105930Z-260600; do
          echo "== aem-sdk-api $v"
          mvn -B -q clean verify -Daem.api.version="$v"
        done
      fi
      ;;
    --parity)
      tools/check-branch-parity.sh
      ;;
    *)
      echo "Unknown option $arg"; exit 2 ;;
  esac
done
echo "verify OK"
