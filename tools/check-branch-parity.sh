#!/usr/bin/env bash
# Both platforms must behave identically, so the two branches may differ ONLY in the platform lines of pom.xml
# (<name>, <flavour> and the "AEM API" properties). Compares the branch tips.
#   tools/check-branch-parity.sh [base-branch] [other-branch]        defaults: main aemams
set -euo pipefail
cd "$(git rev-parse --show-toplevel)"
base="${1:-main}"
other="${2:-aemams}"
for branch in "$base" "$other"; do
  git rev-parse --verify -q "refs/heads/$branch" >/dev/null || { echo "No local branch '$branch'."; exit 2; }
done

# Everything in pom.xml except the lines that are allowed to differ.
normalize_root_pom() {
  awk '
    BEGIN { header = 1; skip = 0 }
    header && /<project/ { header = 0 }
    header { next }
    /^[[:space:]]*<!-- AEM API/ { skip = 1 }
    skip { if ($0 ~ /aem\.api\.classifier/) { skip = 0 } next }
    /^[[:space:]]*<name>/ { next }
    /^[[:space:]]*<flavour>/ { next }
    { print }
  '
}

bad=0
extra="$(git diff --name-only "$base" "$other" | grep -v '^pom\.xml$' || true)"
if [ -n "$extra" ]; then
  echo "These files differ between $base and $other (only pom.xml may):"
  printf '  %s\n' $extra
  bad=1
fi

diff_out="$(diff <(git show "$base:pom.xml" | normalize_root_pom) <(git show "$other:pom.xml" | normalize_root_pom) || true)"
if [ -n "$diff_out" ]; then
  echo "pom.xml differs between $base and $other beyond <name>, <flavour> and the AEM API properties:"
  printf '%s\n' "$diff_out" | sed 's/^/    /'
  bad=1
fi

if [ "$bad" -ne 0 ]; then
  echo
  echo "Develop shared code on '$base', then: git switch $other && git merge $base"
  exit 1
fi
echo "Parity OK: $base and $other differ only in the platform lines of pom.xml."
