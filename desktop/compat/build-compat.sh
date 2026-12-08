#!/usr/bin/env sh
# Builds Suwayomi's AndroidCompat and copies it, with its runtime classpath, into compat/libs.
# Needs git and JDK 21.
set -e
cd "$(dirname "$0")"
COMMIT=4081b05f02456ec099c85127dfa5253e968d48a7
if [ ! -d suwayomi ]; then
    git clone https://github.com/Suwayomi/Suwayomi-Server suwayomi
fi
git -C suwayomi fetch --quiet origin "$COMMIT" || true
git -C suwayomi checkout --quiet "$COMMIT"
(cd suwayomi && ./gradlew -I ../copy-deps.init.gradle.kts :AndroidCompat:dantotsuCopyDeps)
