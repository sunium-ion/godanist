#!/usr/bin/env bash
set -euo pipefail

REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
WORK_DIR="${HOME}/mozc-build"
BAZELISK="${HOME}/.local/bin/bazelisk"

mkdir -p "${HOME}/.local/bin" "${WORK_DIR}"

if [ ! -x "${BAZELISK}" ]; then
  echo "Downloading bazelisk..."
  curl -fsSL -o "${BAZELISK}" "https://github.com/bazelbuild/bazelisk/releases/latest/download/bazelisk-linux-amd64"
  chmod +x "${BAZELISK}"
fi

if [ ! -d "${WORK_DIR}/mozc/.git" ]; then
  git clone --depth 1 https://github.com/google/mozc.git "${WORK_DIR}/mozc"
else
  git -C "${WORK_DIR}/mozc" fetch --depth 1 origin
  git -C "${WORK_DIR}/mozc" checkout -- src/data/dictionary_oss/dictionary09.txt src/data/preedit/godan-hiragana.tsv || true
fi

if [ ! -d "${WORK_DIR}/mozcdic-ut-sudachidict/.git" ]; then
  git clone --depth 1 https://github.com/utuhiro78/mozcdic-ut-sudachidict.git "${WORK_DIR}/mozcdic-ut-sudachidict"
fi

MOZC_SRC="${WORK_DIR}/mozc/src"
SUDACHI_BZ2="${WORK_DIR}/mozcdic-ut-sudachidict/mozcdic-ut-sudachidict.txt.bz2"

python3 "${REPO_ROOT}/tools/mozc/patch_godan_tsv.py" "${MOZC_SRC}"
python3 "${REPO_ROOT}/tools/mozc/merge_sudachidict.py" "${MOZC_SRC}" "${SUDACHI_BZ2}"

cd "${MOZC_SRC}"
python3 build_tools/update_deps.py

"${BAZELISK}" build --jobs=4 --config oss_android --config release_build //android/jni:mozc.arm64 //android/jni:mozc.x86_64
"${BAZELISK}" build --jobs=4 --config oss_linux --config release_build //data_manager/oss:mozc.data @com_google_protobuf//:protoc

PROTOC_BIN="${MOZC_SRC}/bazel-bin/external/protobuf+/protoc"
if [ ! -x "${PROTOC_BIN}" ]; then
  PROTOC_BIN="$(find -L "${MOZC_SRC}/bazel-bin/external" -maxdepth 4 -type f -name protoc | head -n 1)"
fi
echo "Using protoc: ${PROTOC_BIN}"

OUT_JAVA="${REPO_ROOT}/app/src/main/java"
mkdir -p "${OUT_JAVA}"
"${PROTOC_BIN}" --proto_path="${MOZC_SRC}" --java_out=lite:"${OUT_JAVA}" \
  protocol/commands.proto \
  protocol/candidate_window.proto \
  protocol/config.proto \
  protocol/engine_builder.proto \
  protocol/user_dictionary_storage.proto

mkdir -p "${REPO_ROOT}/app/src/main/jniLibs/arm64-v8a" \
         "${REPO_ROOT}/app/src/main/jniLibs/x86_64" \
         "${REPO_ROOT}/app/src/main/assets/mozc" \
         "${REPO_ROOT}/app/src/main/assets/licenses"

ARM64_SO="$(find -L "${MOZC_SRC}/bazel-out" -path '*/arm64-v8a-*/bin/android/jni/libmozc.so' | head -n 1)"
X86_64_SO="$(find -L "${MOZC_SRC}/bazel-out" -path '*/x86_64-*/bin/android/jni/libmozc.so' | head -n 1)"
cp -f "${ARM64_SO}" "${REPO_ROOT}/app/src/main/jniLibs/arm64-v8a/libmozc.so"
cp -f "${X86_64_SO}" "${REPO_ROOT}/app/src/main/jniLibs/x86_64/libmozc.so"
cp -f "${MOZC_SRC}/bazel-bin/data_manager/oss/mozc.data" "${REPO_ROOT}/app/src/main/assets/mozc/mozc.data"
cp -f "${MOZC_SRC}/data/installer/credits_en.html" "${REPO_ROOT}/app/src/main/assets/licenses/mozc_credits.html"

MOZC_SHA="$(git -C "${WORK_DIR}/mozc" rev-parse HEAD)"
SUDACHI_SHA="$(git -C "${WORK_DIR}/mozcdic-ut-sudachidict" rev-parse HEAD)"
DATA_SHA256="$(sha256sum "${REPO_ROOT}/app/src/main/assets/mozc/mozc.data" | awk '{print $1}')"

cat > "${REPO_ROOT}/app/src/main/assets/mozc/mozc_build_info.json" <<EOF
{
  "mozcCommit": "${MOZC_SHA}",
  "sudachiDictCommit": "${SUDACHI_SHA}",
  "mozcDataSha256": "${DATA_SHA256}"
}
EOF

echo "Mozc build complete. mozc.data sha256=${DATA_SHA256}"
