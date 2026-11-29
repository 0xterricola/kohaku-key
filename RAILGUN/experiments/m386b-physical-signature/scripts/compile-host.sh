#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
: "${KC_SDK_JAR:?Set KC_SDK_JAR to pinned status-keycard-java SDK jar}"
: "${BC_JAR:?Set BC_JAR to Bouncy Castle 1.65 jar}"
mkdir -p build/host-classes
javac --release 17 -cp "$KC_SDK_JAR:$BC_JAR" -d build/host-classes host/PhysicalPreflight.java host/ResearchAids.java host/PhysicalStreamingSignature.java host/PhysicalCorrectionRegression.java host/PhysicalIdentity.java host/PhysicalStreamingProvision.java
