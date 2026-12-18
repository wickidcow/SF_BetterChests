#!/usr/bin/env bash
# Explicit, tag-pinned or exact version-marker publication only. Never mutate existing releases.
set -euo pipefail

: "${GITHUB_REPOSITORY:?}"
: "${GITHUB_SHA:?}"
: "${GITHUB_REF:?}"
: "${GITHUB_EVENT_NAME:?}"
: "${VERSION:?}"
: "${OUTPUT_NAME:?}"

tag="v${VERSION}"
marker=false
if [[ "$GITHUB_EVENT_NAME" == "push" && "$GITHUB_REF" == "refs/heads/main" && "$VERSION" == "1.0.6" ]]; then
  test "$(git rev-parse HEAD)" = "$GITHUB_SHA"
  git log -1 --format=%B | grep -Fq '[release-betterchests-1.0.6]'
  marker=true
elif [[ "$GITHUB_EVENT_NAME" != "workflow_dispatch" || "$GITHUB_REF" != "refs/tags/${tag}" ]]; then
  echo "Refusing publication: exact manual tag or explicit current-version main marker required." >&2
  exit 1
fi
if [[ "$OUTPUT_NAME" != "SF_BetterChests${VERSION}.jar" ]]; then
  echo "Refusing publication: release artifact name and version disagree." >&2
  exit 1
fi

jar="dist/${OUTPUT_NAME}"
if [[ ! -s "$jar" ]]; then
  echo "Refusing publication: verified raw plugin JAR is missing." >&2
  exit 1
fi
unzip -tqq "$jar"

# Existing releases are immutable even when their current asset digest matches.
# A failed read is not permission to upload to an existing release: the only
# permitted write is a create, which GitHub rejects for existing releases.
if gh release view "$tag" --repo "$GITHUB_REPOSITORY" >/dev/null 2>&1; then
  echo "Refusing publication: release $tag already exists; bump the version." >&2
  exit 1
fi

if [[ "$marker" == true ]]; then
  test "$(gh api "repos/$GITHUB_REPOSITORY/git/ref/heads/main" --jq '.object.sha')" = "$GITHUB_SHA"
  for endpoint in "releases/tags/$tag" "git/ref/tags/$tag"; do
    error_file="$(mktemp)"
    if gh api "repos/$GITHUB_REPOSITORY/$endpoint" >/dev/null 2>"$error_file"; then
      rm -f "$error_file"
      echo "Refusing to reuse existing tag or release" >&2
      exit 1
    elif ! grep -Fq 'HTTP 404' "$error_file"; then
      cat "$error_file" >&2
      rm -f "$error_file"
      exit 1
    fi
    rm -f "$error_file"
  done
  test "$(gh api "repos/$GITHUB_REPOSITORY/git/ref/heads/main" --jq '.object.sha')" = "$GITHUB_SHA"
  gh api --method POST "repos/$GITHUB_REPOSITORY/git/refs" -f "ref=refs/tags/$tag" -f "sha=$GITHUB_SHA" >/dev/null
fi

digest="$(sha256sum "$jar" | awk '{print $1}')"
echo "Creating distinct $tag from $GITHUB_SHA with raw JAR sha256:$digest"
gh release create "$tag" "$jar" --repo "$GITHUB_REPOSITORY" --verify-tag \
  --target "$GITHUB_SHA" --title "SF_BetterChests $tag" \
  --notes "BetterChests ${VERSION} adds guarded v2 drawer template updates for Slimefun Legacy 4.1.85. Back up all server data and pause cargo before using Doctor. The drawer verifies the original item, ledger count and cargo mirror. Old drawer formats and portable items remain protected. See the README for the console procedure."
mkdir -p verified-release
gh release download "$tag" --repo "$GITHUB_REPOSITORY" --pattern "$OUTPUT_NAME" --dir verified-release
cmp "$jar" "verified-release/$OUTPUT_NAME"
