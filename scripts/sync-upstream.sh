#!/usr/bin/env bash
# Rebase this fork's patches on top of the upstream HyperEdge release.
#
#   ./scripts/sync-upstream.sh            # fetch + rebase + unit tests
#   ./scripts/sync-upstream.sh --no-test  # skip the JVM test run
#
# Our commits always stay on top of upstream/main so a plain `git rebase` is
# enough; the only manual work is resolving the `when (EdgeAction)` branches
# documented in docs/FORK.md.
set -euo pipefail

UPSTREAM_REMOTE="${UPSTREAM_REMOTE:-upstream}"
UPSTREAM_BRANCH="${UPSTREAM_BRANCH:-main}"
RUN_TESTS=1
[[ "${1:-}" == "--no-test" ]] && RUN_TESTS=0

cd "$(dirname "$0")/.."

if ! git remote get-url "$UPSTREAM_REMOTE" >/dev/null 2>&1; then
    echo "error: remote '$UPSTREAM_REMOTE' missing. Add it first:" >&2
    echo "  git remote add upstream https://github.com/Ziadzero0/HyperEdge.git" >&2
    exit 1
fi

if [[ -n "$(git status --porcelain)" ]]; then
    echo "error: working tree is dirty, commit or stash first" >&2
    exit 1
fi

echo "==> fetching $UPSTREAM_REMOTE/$UPSTREAM_BRANCH"
git fetch "$UPSTREAM_REMOTE" --tags

BEHIND="$(git rev-list --count HEAD.."$UPSTREAM_REMOTE/$UPSTREAM_BRANCH")"
AHEAD="$(git rev-list --count "$UPSTREAM_REMOTE/$UPSTREAM_BRANCH"..HEAD)"
echo "==> upstream is $BEHIND commit(s) ahead, our branch is $AHEAD commit(s) ahead"

if [[ "$BEHIND" == "0" ]]; then
    echo "==> already up to date"
    exit 0
fi

echo "==> rebasing our $AHEAD commit(s) onto $UPSTREAM_REMOTE/$UPSTREAM_BRANCH"
if ! git rebase "$UPSTREAM_REMOTE/$UPSTREAM_BRANCH"; then
    cat >&2 <<'EOF'
rebase stopped on conflicts.

conflict map (see docs/FORK.md):
  core/model/EdgeTypes.kt                       keep upstream actions + re-add SIDEBAR("sidebar")
  ui/components/ActionMetadata.kt               re-add the four SIDEBAR branches
  xposed/systemui/HyperActionExecutor.kt        re-add the SIDEBAR branch
  xposed/overlay/EdgeGestureIndicatorView.kt    re-add "Sidebar" short label
  META-INF/xposed/scope.list                    keep com.miui.securitycenter

resolve, then:  git add -A && git rebase --continue
give up with:   git rebase --abort
EOF
    exit 1
fi

if [[ "$RUN_TESTS" == "1" ]]; then
    echo "==> running JVM unit tests"
    ./gradlew --no-daemon testDebugUnitTest
fi

echo "==> done. HEAD is now on $(git rev-parse --short HEAD) ($(git log -1 --pretty=%s))"
echo "    next: ./gradlew assembleDebug && git push origin main --tags"
