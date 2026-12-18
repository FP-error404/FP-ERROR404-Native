#!/usr/bin/env bash
set -Eeuo pipefail

# Generate the canonical Gradle 8.13 Wrapper using a trusted Gradle 8.13
# installation. This script intentionally does not hand-write wrapper scripts
# or fabricate gradle-wrapper.jar.

readonly GRADLE_VERSION='8.13'
readonly GRADLE_DISTRIBUTION_SHA256='20f1b1176237254a6fc204d8434196fa11a4cfb387567519c61556e8710aed78'
readonly GRADLE_WRAPPER_JAR_SHA256='81a82aaea5abcc8ff68b3dfcb58b3c3c429378efd98e7433460610fecd7ae45f'

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT_DIR"

if [[ ! -f settings.gradle.kts && ! -f settings.gradle ]]; then
  echo 'ERROR: run this script from a Gradle project containing settings.gradle(.kts).' >&2
  exit 2
fi

if ! command -v gradle >/dev/null 2>&1; then
  echo 'ERROR: Gradle 8.13 CLI is not installed. Run this script in the Bootstrap GitHub Actions workflow, or install Gradle 8.13 first.' >&2
  exit 2
fi

if ! gradle --version | grep -Eq "Gradle ${GRADLE_VERSION//./\\.}([[:space:]]|$)"; then
  echo "ERROR: this script requires Gradle ${GRADLE_VERSION} as the generator." >&2
  gradle --version >&2 || true
  exit 2
fi

gradle :wrapper \
  --gradle-version "$GRADLE_VERSION" \
  --distribution-type bin \
  --gradle-distribution-sha256-sum "$GRADLE_DISTRIBUTION_SHA256" \
  --network-timeout 30000 \
  --no-daemon \
  --stacktrace

chmod +x ./gradlew

required_files=(
  'gradlew'
  'gradlew.bat'
  'gradle/wrapper/gradle-wrapper.jar'
  'gradle/wrapper/gradle-wrapper.properties'
)
for file in "${required_files[@]}"; do
  if [[ ! -s "$file" ]]; then
    echo "ERROR: Gradle did not generate a non-empty required file: $file" >&2
    exit 1
  fi
done

actual_jar_sha256="$(sha256sum gradle/wrapper/gradle-wrapper.jar | awk '{print $1}')"
if [[ "$actual_jar_sha256" != "$GRADLE_WRAPPER_JAR_SHA256" ]]; then
  echo 'ERROR: generated gradle-wrapper.jar does not match the official Gradle 8.13 checksum.' >&2
  echo "Expected: $GRADLE_WRAPPER_JAR_SHA256" >&2
  echo "Actual:   $actual_jar_sha256" >&2
  exit 1
fi

mapfile -t configured_distributions < <(
  awk -F= '
    {
      key=$1
      gsub(/^[[:space:]]+|[[:space:]]+$/, "", key)
      if (key == "distributionSha256Sum") {
        value=$2
        gsub(/[[:space:]\r]/, "", value)
        print value
      }
    }
  ' gradle/wrapper/gradle-wrapper.properties
)
if (( ${#configured_distributions[@]} != 1 )) || [[ "${configured_distributions[0]:-}" != "$GRADLE_DISTRIBUTION_SHA256" ]]; then
  echo 'ERROR: gradle-wrapper.properties must contain exactly one valid pinned Gradle distribution checksum.' >&2
  printf 'Expected: %s\n' "$GRADLE_DISTRIBUTION_SHA256" >&2
  printf 'Found:    %s\n' "${configured_distributions[*]:-<none>}" >&2
  exit 1
fi

jar tf gradle/wrapper/gradle-wrapper.jar >/dev/null

echo 'Gradle 8.13 Wrapper generated and verified.'
printf '  %-46s %s\n' 'gradlew' 'present'
printf '  %-46s %s\n' 'gradlew.bat' 'present'
printf '  %-46s %s\n' 'gradle/wrapper/gradle-wrapper.jar' "$actual_jar_sha256"
printf '  %-46s %s\n' 'gradle/wrapper/gradle-wrapper.properties' 'present'
echo 'Next: git add -f gradlew gradlew.bat gradle/wrapper and commit the generated files.'
