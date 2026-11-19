#!/usr/bin/env bash
# The AEMaaCS and the AEM 6.5 repositories must ship the same functionality, so their shared branch ("main") may differ
# ONLY in the platform lines of the root pom.xml (<name>, <flavour> and the "AEM API" properties). CHANGELOG.md is
# per repository (the two release independently) and is not compared.
# Compares the COMMITTED trees, not the working directories.
#
#   tools/check-parity.sh <other-repository-directory> [this-ref] [other-ref]      defaults: main main
set -euo pipefail

other_dir="${1:?usage: tools/check-parity.sh <other-repository-directory> [this-ref] [other-ref]}"
this_ref="${2:-main}"
other_ref="${3:-main}"

this_dir="$(git rev-parse --show-toplevel)"
other_dir="$(cd "$other_dir" && git rev-parse --show-toplevel)"
[ "$this_dir" != "$other_dir" ] || { echo "Give the OTHER repository, not this one."; exit 2; }

for pair in "$this_dir:$this_ref" "$other_dir:$other_ref"; do
  git -C "${pair%%:*}" rev-parse --verify -q "${pair#*:}^{commit}" >/dev/null \
    || { echo "No ref '${pair#*:}' in ${pair%%:*}."; exit 2; }
done

# "<blob-id> <path>" for every committed file except the ones that may differ.
tree_of() { # dir ref
  git -C "$1" ls-tree -r "$2" | awk -F'\t' '{ split($1, m, " "); print m[3], $2 }' \
    | grep -v -e ' pom\.xml$' -e ' CHANGELOG\.md$' | sort -k2
}

# Everything in the root pom.xml except the lines that are allowed to differ.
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
files_diff="$(diff <(tree_of "$this_dir" "$this_ref") <(tree_of "$other_dir" "$other_ref") || true)"
if [ -n "$files_diff" ]; then
  echo "Files differ between the two repositories (only pom.xml and CHANGELOG.md may):"
  printf '%s\n' "$files_diff" | sed 's/^/    /'
  bad=1
fi

pom_diff="$(diff <(git -C "$this_dir" show "$this_ref:pom.xml" | normalize_root_pom) \
                 <(git -C "$other_dir" show "$other_ref:pom.xml" | normalize_root_pom) || true)"
if [ -n "$pom_diff" ]; then
  echo "pom.xml differs beyond the name, the flavour and the AEM API properties:"
  printf '%s\n' "$pom_diff" | sed 's/^/    /'
  bad=1
fi

if [ "$bad" -ne 0 ]; then
  echo
  echo "Shared code is developed in the AEMaaCS repository and merged into the AEM 6.5 repository (see CONTRIBUTING.md)."
  exit 1
fi
echo "Parity OK: $this_dir ($this_ref) and $other_dir ($other_ref) differ only in the platform lines of pom.xml."
