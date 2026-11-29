#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
if [[ $# -ne 2 || "$1" != --operation ]]; then
  echo 'Usage: hardware.sh --operation preflight|cap|install|identity|keygen|sign|negative|cleanup' >&2
  exit 2
fi
: "${HARDWARE_AUTHORIZATION:?Set HARDWARE_AUTHORIZATION to the exact operation name after card-owner authorization}"
operation=$2
if [[ "$HARDWARE_AUTHORIZATION" != "$operation" ]]; then
  echo 'HARDWARE_AUTHORIZATION does not match operation' >&2; exit 2
fi
case "$operation" in
  cap) python3 scripts/verify-cap.py --cap "${CAP_FILE:-build/original-m385.cap}" ;;
  preflight)
    : "${READER_NAME:?Set READER_NAME}"
    java -cp build/host-classes zknox.kcsim.PhysicalPreflight "$READER_NAME" AUTHORIZE_PREFLIGHT ;;
  identity)
    : "${READER_NAME:?Set READER_NAME}"
    : "${RUN_DIR:?Set RUN_DIR to a private directory outside this kit}"
    java -cp "build/host-classes:$KC_SDK_JAR:$BC_JAR" zknox.kcsim.PhysicalIdentity "$RUN_DIR" "$READER_NAME" AUTHORIZE_IDENTITY ;;
  keygen)
    : "${READER_NAME:?Set READER_NAME}"
    : "${RUN_DIR:?Set RUN_DIR}"
    java -cp "build/host-classes:$KC_SDK_JAR:$BC_JAR" zknox.kcsim.PhysicalStreamingProvision "$RUN_DIR" "$RUN_DIR/research-ca-public.bin" "$RUN_DIR/research-certificate.bin" "$READER_NAME" AUTHORIZE_KEYGEN ;;
  sign|negative)
    : "${READER_NAME:?Set READER_NAME}"
    : "${RUN_DIR:?Set RUN_DIR}"
    if [[ "$operation" == sign ]]; then class=PhysicalStreamingSignature; gate=AUTHORIZE_SIGN
    else class=PhysicalCorrectionRegression; gate=AUTHORIZE_NEGATIVE; fi
    java -cp "build/host-classes:$KC_SDK_JAR:$BC_JAR" "zknox.kcsim.$class" "$RUN_DIR" "$RUN_DIR/research-ca-public.bin" "$RUN_DIR/research-certificate.bin" "$RUN_DIR/railgun-public-key.bin" "$READER_NAME" "$gate" ;;
  install|cleanup)
    echo 'This operation requires a card-specific manager with interactive SCP credentials and registry/memory safeguards. See REPRODUCTION.md. No APDU sent.' >&2
    exit 3 ;;
  *) echo 'Unknown operation' >&2; exit 2 ;;
esac
