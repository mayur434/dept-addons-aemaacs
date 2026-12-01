#!/usr/bin/env bash
# Build and test the checked-out code.
#   tools/verify.sh                        build and test
#   tools/verify.sh --matrix               also compile against other API versions of this repository's platform
#                                          (downloads API jars on first use)
#   tools/verify.sh --parity <directory>   also check that the other repository (AEMaaCS or AEM 6.5) differs only in the
#                                          platform lines of pom.xml (compares the committed "main" of both)
set -euo pipefail
cd "$(git rev-parse --show-toplevel)"

flavour="$(sed -n 's:.*<flavour>\(.*\)</flavour>.*:\1:p' pom.xml | head -1)"
# Windows cannot check out a repository that holds such a file name (AEM folders are spelled _jcr_content, not jcr:content).
unusable="$(git ls-files | grep -E '[<>:"|?*\\]|[. ](/|$)|(^|/)(con|prn|aux|nul|com[1-9]|lpt[1-9])(\.[^/]*)?(/|$)' || true)"
if [ -n "$unusable" ]; then
  echo "These file names do not work on Windows:"; echo "$unusable"; exit 1
fi

echo "== build and test: $flavour ($(git rev-parse --abbrev-ref HEAD))"
mvn -B -q clean verify

# The platforms differ in one packaged file: ui.config must hold exactly this flavour's Component Audit repoinit.
packaged="$(unzip -Z1 ui.config/target/dept-addons.ui.config-*.zip | grep -o 'RepositoryInitializer~dept-addons-audit-[a-z-]*' || true)"
if [ "$packaged" != "RepositoryInitializer~dept-addons-audit-author-$flavour" ]; then
  echo "ui.config holds the wrong Component Audit repoinit for $flavour: ${packaged:-none}"; exit 1
fi

# The release script picks these two files by their exact names; a build that names them otherwise cannot be released.
version="$(sed -n 's:^  <version>\(.*\)</version>.*:\1:p' pom.xml | head -1)"
for file in "core/target/dept-addons.core-$flavour-$version.jar" "all/target/dept-addons.all-$flavour-$version.zip"; do
  [ -f "$file" ] || { echo "The release script would not find $file"; exit 1; }
done

while [ "$#" -gt 0 ]; do
  case "$1" in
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
        for v in 2025.8.21994.20250818T175115Z-250800 2025.12.23862.20251217T163328Z-251200 2026.10.28871.20261009T211133Z-260900; do
          echo "== aem-sdk-api $v"
          mvn -B -q clean verify -Daem.api.version="$v"
        done
      fi
      # target/ now holds a build against the last API above, which an older AEM cannot start: build the normal one again.
      echo "== build again against the oldest supported API"
      mvn -B -q clean verify
      shift
      ;;
    --parity)
      [ "$#" -ge 2 ] || { echo "--parity needs the other repository's directory"; exit 2; }
      tools/check-parity.sh "$2"
      shift 2
      ;;
    *)
      echo "Unknown option $1"; exit 2 ;;
  esac
done
echo "verify OK"
