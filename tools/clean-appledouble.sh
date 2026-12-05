#!/bin/sh
# Removes macOS AppleDouble files ("._name") from the project.
#
# Why they appear: this repo lives on an exFAT drive. exFAT can't store macOS
# extended attributes (e.g. com.apple.provenance), so macOS writes a hidden
# 4 KB "._name" file next to every file an app creates or saves. They contain
# no code and are safe to delete; they are already in .gitignore.
#
# Usage: sh tools/clean-appledouble.sh
set -eu
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
COUNT=$(find "$ROOT" -name '._*' -type f | wc -l | tr -d ' ')
find "$ROOT" -name '._*' -type f -delete
find "$ROOT" -name '.DS_Store' -type f -delete
echo "Removed $COUNT AppleDouble files from $ROOT"
