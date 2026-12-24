#!/usr/bin/env bash
# Pin and verify both source and model; no model, keys or dependencies go into Git history.
set -euo pipefail
cd "$(dirname "$0")/.."
dest=app/src/main/cpp/vendor
assets=app/src/main/assets/local-ai
mkdir -p "$dest" "$assets"
tmp="$(mktemp -d)"
trap 'rm -rf "$tmp"' EXIT
curl -fL --retry 3 --connect-timeout 20 --max-time 300 https://codeload.github.com/ggml-org/llama.cpp/tar.gz/refs/tags/b5046 -o "$tmp/llama.tar.gz"
echo "694c69e7975a5950797e068d896c1fbafc45269c03164a64ae49754273eb5e4d  $tmp/llama.tar.gz" | sha256sum -c
tar -xzf "$tmp/llama.tar.gz" -C "$tmp"
rm -rf "$dest/llama"
mv "$tmp/llama.cpp-b5046" "$dest/llama"
cp "$dest/llama/LICENSE" "$assets/llama-LICENSE.txt"
base=https://huggingface.co/Qwen/Qwen2.5-1.5B-Instruct-GGUF/resolve/91cad51170dc346986eccefdc2dd33a9da36ead9
rm -f "$assets/qwen2.5-0.5b-instruct-q4_k_m.gguf"
model="$assets/qwen2.5-1.5b-instruct-q4_k_m.gguf"
if [[ "${TEACHER_EMBED_MODEL:-0}" == 0 ]]; then
    rm -f "$model"
elif ! echo "6a1a2eb6d15622bf3c96857206351ba97e1af16c30d7a74ee38970e434e9407e  $model" | sha256sum -c --status; then
    curl -fL --retry 3 --connect-timeout 20 --max-time 1200 "$base/qwen2.5-1.5b-instruct-q4_k_m.gguf?download=true" -o "$tmp/model.gguf"
    echo "6a1a2eb6d15622bf3c96857206351ba97e1af16c30d7a74ee38970e434e9407e  $tmp/model.gguf" | sha256sum -c
    mv "$tmp/model.gguf" "$model"
fi
curl -fL --retry 3 "$base/LICENSE" -o "$assets/qwen-LICENSE.txt"
curl -fL --retry 3 "$base/README.md" -o "$assets/qwen-model-card.md"
