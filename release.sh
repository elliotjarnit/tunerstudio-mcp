#!/bin/sh
# Builds tsmcp-bridge.jar and publishes it as a GitHub release, so users can install without a JDK.
# Needs TunerStudio installed locally (the jar compiles against it) and the gh CLI, logged in.
#   ./release.sh v0.1.0
set -eu

TAG=${1:?usage: $0 <tag, e.g. v0.1.0>}
HERE=$(cd "$(dirname "$0")" && pwd)
JAR=$HERE/bridge/build/tsmcp-bridge.jar

if [ -n "$(git -C "$HERE" status --porcelain)" ]; then
	echo "Working tree is not clean; commit first so the release matches a commit" >&2
	exit 1
fi

"$HERE/build.sh"

# TunerStudio's bundled Java is 8 on some installs; refuse to ship classes it can't load.
major=$(unzip -p "$JAR" tsmcp/BridgePlugin.class | od -An -j6 -N2 -tu1 | awk '{print $1 * 256 + $2}')
if [ "$major" -gt 52 ]; then
	echo "Classes target Java class version $major; expected 52 (Java 8)" >&2
	exit 1
fi

git -C "$HERE" tag "$TAG"
git -C "$HERE" push origin "$TAG"
gh release create "$TAG" "$JAR" --repo elliotjarnit/tunerstudio-mcp --title "$TAG" --generate-notes
echo "Released $TAG"
