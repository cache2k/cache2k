#!/bin/sh
# SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
# SPDX-License-Identifier: Apache-2.0
#
# Prints the build commit as Java properties, the input of the build version, which the root pom
# computes from them and the property revision. The pom runs it in every module (execution cache2k-build-commit) and reads
# the output; release.sh uses it too. Argument: the commit, HEAD by default, or none for a build
# without git, e.g. from git archive: within a repository git would read the HEAD of that.
#
# cache2k.build.commit           UTC commit time and abbreviated id, e.g. 202612261302-abc1234
# cache2k.build.sha              the full commit id
# cache2k.build.dirty            -Dirty if the working tree is not clean, else empty
# project.build.outputTimestamp  commit time in epoch seconds, the time of every JAR entry,
#                                which makes the JARs reproducible
set -e
ref="${1:-HEAD}"
if [ "$ref" = none ]; then
  printf 'cache2k.build.commit=nogit\ncache2k.build.sha=unknown\ncache2k.build.dirty=\n'
  exit 0
fi
TZ=UTC git log -1 --abbrev=7 --date=format-local:%Y%m%d%H%M \
  --format='cache2k.build.commit=%cd-%h%ncache2k.build.sha=%H%nproject.build.outputTimestamp=%ct' \
  "$ref"
# Only HEAD has a working tree to compare with. Untracked files count: a new source file changes
# the build, unlike for git describe --dirty.
dirty=
if [ "$ref" = HEAD ] && [ -n "$(git status --porcelain)" ]; then
  dirty=-Dirty
fi
echo "cache2k.build.dirty=$dirty"
