#!/usr/bin/env bash
# Compiles every example (each is a standalone single-file program) and optionally runs them.
#   ./scripts/compile-all.sh         compile only
#   ./scripts/compile-all.sh --run   compile and run each example
set -euo pipefail
cd "$(dirname "$0")/.."

out=$(mktemp -d)
trap 'rm -rf "$out"' EXIT

status=0
for f in $(find examples -name '*.java' | sort); do
    dir="$out/$(dirname "$f")"
    mkdir -p "$dir"
    if javac -Xlint:all -d "$dir" "$f"; then
        echo "OK    $f"
    else
        echo "FAIL  $f"
        status=1
    fi
done

if [[ "${1:-}" == "--run" && $status -eq 0 ]]; then
    for f in $(find examples -name '*.java' | sort); do
        echo
        echo "=== java $f"
        java -Xmx1g "$f"
    done
fi
exit $status
