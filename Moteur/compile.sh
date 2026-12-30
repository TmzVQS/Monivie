#!/bin/bash
# Compile le moteur pour l'iPhone ou le simulateur ; lancé par Xcode avant chaque construction.
set -euo pipefail
cd "$(dirname "$0")"
export PATH="/opt/homebrew/opt/rustup/bin:$HOME/.cargo/bin:$PATH"
command -v cargo >/dev/null || { echo "error: Rust manque : https://rustup.rs, puis rustup target add aarch64-apple-ios aarch64-apple-ios-sim"; exit 1; }
cible=aarch64-apple-ios; [ "$PLATFORM_NAME" = iphonesimulator ] && cible=aarch64-apple-ios-sim
mode=debug; plus=(); [ "$CONFIGURATION" = Release ] && { mode=release; plus=(--release); }
# Aucun chemin de ce Mac dans l'appli publiée
[ $mode = release ] && export RUSTFLAGS="--remap-path-prefix=$HOME=/x"
export CARGO_TARGET_DIR="$PWD/target"
# Le SDK de l'iPhone ne doit pas servir aux outils qui tournent sur ce Mac
unset SDKROOT LIBRARY_PATH
cargo build --quiet --target $cible ${plus[@]+"${plus[@]}"}
mkdir -p "$BUILT_PRODUCTS_DIR"
cmp -s "target/$cible/$mode/libmonivie_moteur.a" "$BUILT_PRODUCTS_DIR/libmonivie_moteur.a" || cp "target/$cible/$mode/libmonivie_moteur.a" "$BUILT_PRODUCTS_DIR/"
