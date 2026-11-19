#!/usr/bin/env bash
# Copy the built artifacts of THIS repository into a working copy of the PUBLIC distribution repository.
#
#   tools/publish-artifacts.sh --public-dir <working copy> [--project <name>] [--push] [--allow-dirty]
#
# Build first (mvn clean verify). The artifact names are dept-component-catalog.core-<flavour>-<version>.jar and
# dept-component-catalog.all-<flavour>-<version>.zip. Layout written into the public repository:
#
#   <flavour>/<project>/<version>/   bundle (core jar), content package (all zip, once the module exists),
#                                    SHA256SUMS, RELEASE.json
#   <flavour>/<project>/CHANGELOG.md copy of this repository's CHANGELOG.md
#   <flavour>/<project>/CONTEXT.md   copy of docs/PUBLIC-CONTEXT.md
#   <flavour>/<project>/LATEST       the version just published
#
# <flavour> is aemaacs or aemams (from pom.xml). <project> is the branch name: "main" is the shared base, any other
# branch is a project (org standard, see CONTRIBUTING.md). Publishing the same version again replaces its directory.
# Without --push the change is only committed in the working copy, so it can be reviewed.
set -euo pipefail

public_dir=""
project=""
push=0
allow_dirty=0
while [ "$#" -gt 0 ]; do
  case "$1" in
    --public-dir) public_dir="${2:?--public-dir needs a directory}"; shift 2 ;;
    --project)    project="${2:?--project needs a name}"; shift 2 ;;
    --push)       push=1; shift ;;
    --allow-dirty) allow_dirty=1; shift ;;
    *) echo "Unknown option $1"; exit 2 ;;
  esac
done
[ -n "$public_dir" ] || { echo "--public-dir is required"; exit 2; }

repo="$(git rev-parse --show-toplevel)"
cd "$repo"
public_dir="$(cd "$public_dir" && git rev-parse --show-toplevel)"
[ "$public_dir" != "$repo" ] || { echo "The public working copy must be a different repository."; exit 2; }

flavour="$(sed -n 's:.*<flavour>\(.*\)</flavour>.*:\1:p' pom.xml | head -1)"
version="$(sed -n 's:^  <version>\(.*\)</version>.*:\1:p' pom.xml | head -1)"
[ -n "$flavour" ] && [ -n "$version" ] || { echo "Could not read flavour and version from pom.xml"; exit 2; }
case "$flavour" in aemaacs|aemams) ;; *) echo "Unexpected flavour '$flavour'"; exit 2 ;; esac

[ -n "$project" ] || project="$(git rev-parse --abbrev-ref HEAD)"
if ! printf '%s' "$project" | grep -Eq '^[a-z0-9][a-z0-9._-]*$'; then
  echo "Project name '$project' is not valid. Release from 'main' or from a project branch named like the project"
  echo "(lower case letters, digits, '.', '_' and '-'; no '/'), or pass --project."
  exit 2
fi
printf '%s' "$version" | grep -Eq '^[A-Za-z0-9][A-Za-z0-9._-]*$' || { echo "Unusable version '$version'"; exit 2; }

if [ "$allow_dirty" -eq 0 ] && [ -n "$(git status --porcelain)" ]; then
  echo "The working tree has uncommitted changes; commit them first (or pass --allow-dirty)."
  exit 2
fi
commit="$(git rev-parse HEAD)"

core_jar="core/target/dept-component-catalog.core-${flavour}-${version}.jar"
[ -f "$core_jar" ] || { echo "Missing $core_jar. Run 'mvn clean verify' first."; exit 2; }
artifacts=("$core_jar")
# The content package is the "all" module's zip. Once that module exists its package is required, and it is picked by
# its exact name so that a stale zip left in target/ by an earlier build or another branch is never published.
if [ -f all/pom.xml ]; then
  all_zip="all/target/dept-component-catalog.all-${flavour}-${version}.zip"
  [ -f "$all_zip" ] || { echo "Missing $all_zip (the all module exists, so its package is required). Run 'mvn clean verify' first."; exit 2; }
  artifacts+=("$all_zip")
fi

if command -v sha256sum >/dev/null 2>&1; then sha256() { sha256sum "$@"; }; else sha256() { shasum -a 256 "$@"; }; fi

dest_root="$public_dir/$flavour/$project"
dest="$dest_root/$version"
case "$dest" in "$public_dir"/*) ;; *) echo "Refusing to write outside the public repository"; exit 2 ;; esac

rm -rf "$dest"
mkdir -p "$dest"
for file in "${artifacts[@]}"; do cp "$file" "$dest/"; done
(cd "$dest" && sha256 -- * > SHA256SUMS)

{
  printf '{\n'
  printf '  "flavour": "%s",\n  "project": "%s",\n  "version": "%s",\n' "$flavour" "$project" "$version"
  printf '  "commit": "%s",\n  "builtAt": "%s",\n  "files": [\n' "$commit" "$(date -u +%Y-%m-%dT%H:%M:%SZ)"
  first=1
  for file in "${artifacts[@]}"; do
    name="$(basename "$file")"
    [ "$first" -eq 1 ] || printf ',\n'
    printf '    { "name": "%s", "sha256": "%s" }' "$name" "$(sha256 "$file" | cut -d' ' -f1)"
    first=0
  done
  printf '\n  ]\n}\n'
} > "$dest/RELEASE.json"

cp CHANGELOG.md "$dest_root/CHANGELOG.md"
if [ -f docs/PUBLIC-CONTEXT.md ]; then cp docs/PUBLIC-CONTEXT.md "$dest_root/CONTEXT.md"; else echo "warning: docs/PUBLIC-CONTEXT.md not found"; fi
printf '%s\n' "$version" > "$dest_root/LATEST"

cd "$public_dir"
git add -A -- "$flavour/$project"
if git diff --cached --quiet; then
  echo "Nothing to publish: the public repository already has this content."
  exit 0
fi
git config user.name  >/dev/null 2>&1 || git config user.name  "github-actions[bot]"
git config user.email >/dev/null 2>&1 || git config user.email "41898282+github-actions[bot]@users.noreply.github.com"
git commit -q -m "Publish $flavour/$project $version (${commit:0:7})"
echo "Committed $flavour/$project/$version in $public_dir"

if [ "$push" -eq 1 ]; then
  branch="$(git rev-parse --abbrev-ref HEAD)"
  for attempt in 1 2 3; do
    # Both private repositories publish into the same public repository, so a push can race; paths never overlap.
    git pull -q --rebase origin "$branch" || true
    if git push -q origin "HEAD:$branch"; then echo "Pushed to origin/$branch"; exit 0; fi
    echo "push failed (attempt $attempt), retrying"; sleep $((attempt * 3))
  done
  echo "Could not push after 3 attempts"; exit 1
else
  echo "Not pushed (use --push)."
fi
