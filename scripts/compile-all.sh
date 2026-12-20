#!/usr/bin/env bash
# Compiles every example with the JDK on PATH (Java 25 required) and optionally runs them.
#   ./scripts/compile-all.sh         compile only
#   ./scripts/compile-all.sh --run   compile and run each example
#
# Conventions:
#   - Each .java file is a standalone program, except files under a "multifile" directory,
#     which are compiled together and started from Main.java.
#   - A first-lines comment "// javac-flags: ..." adds compiler flags (e.g. --enable-preview --release 25);
#     the same flags, minus --release, are used to run it.
#   - "// run-flags: ..." adds runtime-only flags (e.g. --enable-native-access=ALL-UNNAMED).
set -euo pipefail
cd "$(dirname "$0")/.."

feature=$(java -XshowSettings:properties -version 2>&1 | awk -F'= ' '/java.specification.version/ {print $2}')
if (( feature < 25 )); then
    echo "Java 25+ required, found Java $feature" >&2
    exit 1
fi

out=$(mktemp -d)
trap 'rm -rf "$out"' EXIT

flags_of() { # $1 = file, $2 = javac-flags|run-flags
    sed -n "1,5s#^// $2: ##p" "$1"
}

status=0
programs=()

for f in $(find examples -name '*.java' -not -path '*/multifile/*' | sort); do
    dir="$out/$(dirname "$f")/$(basename "$f" .java)"
    mkdir -p "$dir"
    # shellcheck disable=SC2046
    if javac -Xlint:all,-preview $(flags_of "$f" javac-flags) -d "$dir" "$f" 2>"$dir.log"; then
        echo "OK    $f"
        programs+=("$f")
    else
        echo "FAIL  $f"; cat "$dir.log"; status=1
    fi
done

for d in $(find examples -type d -name multifile | sort); do
    if javac -Xlint:all -d "$out/$d" "$d"/*.java; then
        echo "OK    $d/ (multi-file program)"
        programs+=("$d/Main.java")
    else
        echo "FAIL  $d/"; status=1
    fi
done

if [[ "${1:-}" == "--run" && $status -eq 0 ]]; then
    for f in "${programs[@]}"; do
        jflags=$(flags_of "$f" javac-flags | sed 's/--release [0-9]*//')
        rflags=$(flags_of "$f" run-flags)
        echo
        echo "=== java $jflags $rflags $f"
        # shellcheck disable=SC2086
        java -Xmx1g $jflags $rflags "$f"
    done
fi
exit $status
