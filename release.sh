#!/bin/sh

# Versions and releases. The version is revision + changelist of the root pom: revision is the
# declared version with its phase (3.0.0-Alpha, 3.0.0-Beta, 3.0.0-CR, 3.0.0), changelist is
# -SNAPSHOT or empty for a release. The build version replaces SNAPSHOT by the build commit, e.g.
# 3.0.0-Beta-202612261302-abc1234; a release version like 3.0.0 stays as is. A push to master
# builds, tests and stages it in CI with -Dchangelist=$(sh release.sh changelist) (artifact
# release-staging-<version> of the workflow CI). A release publishes exactly that build: publish
# checks the CI run, downloads the staged artifacts, signs them with the local key, uploads the
# bundle to the Central Portal, which waits for Publish in its web UI, and tags the commit. Run in
# a clone of cache2k/cache2k.
#
#   sh release.sh version                     the build version of HEAD
#   sh release.sh changelist                  the changelist of a staged build of HEAD
#   sh release.sh publish <run-id> [--rebuild]
#   sh release.sh tag <run-id>                only the tag, after Publish in the Portal
#
# publish needs gh (logged in), gpg, curl, jq and zip, and in the environment:
#   CENTRAL_TOKEN    user token of the Central Portal, base64 of name:password
#   CACHE2K_GPG_KEY  the signing key, default D37F5C87
# --rebuild builds the commit again and stops if a JAR or pom differs from the staged one; the
# build is reproducible, a difference means another JDK version or a changed artifact.
#
# For tests of the script only: CACHE2K_STAGING_DIR=<dir> signs and bundles a local staging
# directory instead of a CI run; without CENTRAL_TOKEN it stops before the upload.

REPO=cache2k/cache2k
PORTAL=https://central.sonatype.com/api/v1/publisher

die() {
echo "release.sh: $*" >&2;
exit 1;
}

# the build version as the build computes it, the one place of the rule is the pom
version() {
./mvnw -N -q initialize help:evaluate -Dexpression=cache2k.build.version -DforceStdout;
echo;
}

# For -Dchangelist: -<build commit> instead of -SNAPSHOT, so the Maven version is the build
# version; the changelist of a release (empty) as is. A staged version never carries -Dirty.
changelist() {
local pom props
props=$(sh src/scripts/build-commit.sh) || die "build-commit.sh failed";
if [ -n "$(echo "$props" | sed -n 's/^cache2k.build.dirty=//p')" ]; then
  die "the working tree is not clean";
fi
# the value as written in the root pom, no Maven needed; <changelist/> or an empty element is
# a release
pom=$(sed -n 's|.*<changelist>\(.*\)</changelist>.*|\1|p' pom.xml | head -1);
if [ "$pom" = -SNAPSHOT ]; then
  echo "-$(echo "$props" | sed -n 's/^cache2k.build.commit=//p')";
else
  echo "$pom";
fi
}

# Only a successful CI build of a push to master in cache2k/cache2k: a pull request runs its own
# version of the workflow and could stage anything. Sets HEAD_SHA.
checkRun() {
local run=$1 json
json=$(gh api "repos/$REPO/actions/runs/$run") || die "CI run $run not found";
expect() {
  local value;
  value=$(printf '%s' "$json" | jq -r "$1");
  [ "$value" = "$2" ] || die "CI run $run: $1 is '$value', expected '$2'";
}
expect .event push;
expect .head_branch master;
expect .conclusion success;
expect .path .github/workflows/ci.yml;
expect .head_repository.full_name "$REPO";
HEAD_SHA=$(printf '%s' "$json" | jq -r .head_sha);
}

# The version from the name of the staged artifact, so the tag needs no download. No -Dirty, and
# a version with a build commit names the commit of the run. Sets VERSION.
runVersion() {
local run=$1 names
names=$(gh api "repos/$REPO/actions/runs/$run/artifacts" --jq '.artifacts[].name' \
  | grep '^release-staging-') || die "CI run $run has no artifact release-staging-*";
[ "$(echo "$names" | wc -l)" -eq 1 ] || die "CI run $run: more than one staging artifact";
VERSION=${names#release-staging-};
checkVersion "$VERSION" "$HEAD_SHA";
}

checkVersion() {
case "$1" in
  *-Dirty) die "version $1 is from a working tree that was not clean";;
esac
if echo "$1" | grep -Eq -- '-[0-9]{12}-[0-9a-f]+$'; then
  case "$1" in
    *-$(echo "$2" | cut -c1-7)*) ;;
    *) die "version $1 does not name the commit $2";;
  esac
elif ! echo "$1" | grep -Eq '^[0-9]+\.[0-9]+\.[0-9]+$'; then
  die "version $1 is neither a build version nor a release version";
fi
}

# The commit built again in a worktree, the same deploy into a directory as in CI, with the
# changelist of release.sh of that commit; every JAR and pom must be identical.
rebuild() {
local dir=$1 wt="$TMP/worktree" again="$TMP/rebuild" cl
haveCommit;
git worktree add -q --detach "$wt" "$HEAD_SHA" || die "git worktree add failed";
cl=$(cd "$wt" && sh release.sh changelist) || die "changelist of the rebuild failed";
(cd "$wt" && ./mvnw -B -q -Dchangelist="$cl" -DskipTests clean deploy \
  -DaltDeploymentRepository="staging::file://$again") || die "rebuild failed";
git worktree remove --force "$wt";
sums() {
  (cd "$1" && find org \( -name '*.jar' -o -name '*.pom' \) | sort | xargs sha256sum);
}
sums "$dir" > "$TMP/staged.sha256";
sums "$again" > "$TMP/rebuilt.sha256";
if ! diff "$TMP/staged.sha256" "$TMP/rebuilt.sha256"; then
  die "the rebuild differs from the staged artifacts, see above; same JDK version?";
fi
echo "rebuild: all JARs and poms identical";
}

# the commit of the CI run, fetched if this clone does not have it yet
haveCommit() {
if ! git cat-file -e "$HEAD_SHA^{commit}" 2>/dev/null; then
  git fetch -q origin master || die "git fetch failed";
  git cat-file -e "$HEAD_SHA^{commit}" 2>/dev/null || die "commit $HEAD_SHA not in origin master";
fi
}

publish() {
local run=$1 dir id state
[ -n "$run" ] || die "usage: sh release.sh publish <run-id> [--rebuild]";
for tool in gh gpg curl jq zip; do
  command -v $tool > /dev/null || die "$tool is missing";
done
TMP=$(mktemp -d);
# a worktree of --rebuild that a failed build left behind is unregistered by prune
trap 'rm -rf "$TMP"; git worktree prune' EXIT;
if [ -n "$CACHE2K_STAGING_DIR" ]; then
  dir="$TMP/staging";
  cp -a "$CACHE2K_STAGING_DIR" "$dir";
  VERSION=$(cd "$dir/org/cache2k/cache2k-api" && for d in */; do echo "${d%/}"; done);
  HEAD_SHA=$(git rev-parse HEAD);
  checkVersion "$VERSION" "$HEAD_SHA";
else
  [ -n "$CENTRAL_TOKEN" ] || die "CENTRAL_TOKEN is not set";
  checkRun "$run";
  runVersion "$run";
  dir="$TMP/staging";
  gh run download "$run" -R "$REPO" -n "release-staging-$VERSION" -D "$dir" \
    || die "download failed";
  [ -d "$dir/org/cache2k/cache2k-api/$VERSION" ] || die "staging has no cache2k-api $VERSION";
fi
echo "version $VERSION, commit $HEAD_SHA";
if [ "$2" = --rebuild ]; then
  rebuild "$dir";
fi
# xargs fails if one signature fails, a loop in a pipe would only leave its subshell
find "$dir" \( -name '*.jar' -o -name '*.pom' \) -print0 \
  | xargs -0 -n 1 gpg --batch --yes --local-user "${CACHE2K_GPG_KEY:-D37F5C87}" --armor \
    --detach-sign || die "signing failed";
(cd "$dir" && zip -q -r "$TMP/bundle.zip" org -x '*maven-metadata*') || die "zip failed";
if [ -z "$CENTRAL_TOKEN" ]; then
  trap 'git worktree prune' EXIT;
  echo "CENTRAL_TOKEN is not set, stopped before the upload: $TMP/bundle.zip";
  return;
fi
id=$(curl -fsS -H "Authorization: Bearer $CENTRAL_TOKEN" -F "bundle=@$TMP/bundle.zip" \
  "$PORTAL/upload?name=cache2k-$VERSION&publishingType=USER_MANAGED") || die "upload failed";
echo "uploaded, deployment $id";
while true; do
  state=$(curl -fsS -X POST -H "Authorization: Bearer $CENTRAL_TOKEN" "$PORTAL/status?id=$id") \
    || die "status of deployment $id failed";
  case "$(printf '%s' "$state" | jq -r .deploymentState)" in
    VALIDATED) break;;
    FAILED) printf '%s' "$state" | jq .errors >&2; die "validation of deployment $id failed";;
  esac
  sleep 5;
done
echo "validated: check and publish at https://central.sonatype.com/publishing/deployments";
printf 'Published in the Portal? Then tag v%s [y/N] ' "$VERSION";
read -r answer < /dev/tty;
if [ "$answer" = y ]; then
  tagCommit;
else
  echo "later: sh release.sh tag $run";
fi
}

tag() {
local run=$1
[ -n "$run" ] || die "usage: sh release.sh tag <run-id>";
checkRun "$run";
runVersion "$run";
tagCommit;
}

tagCommit() {
haveCommit;
git tag -a "v$VERSION" "$HEAD_SHA" -m "Release $VERSION" || die "git tag failed";
git push origin "v$VERSION" || die "git push failed";
}

updateDownstream() {
local version=$1;
local module="cache2k";        
for I in ../*/pom.xml; do
  if ! grep -q "<$module-version>.*</$module-version>" $I; then
    continue;
  fi
  echo $I;
  sed "s^<$module-version>[0-9].*</$module-version>^<$module-version>$version</$module-version>^" < $I > xy$$
  mv xyz$$ $I;
  rm -f xy$$;
done
}

"$@"
