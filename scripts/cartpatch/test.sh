#!/bin/bash
set -eu
root="$(cd "$(dirname "$0")/../.." && pwd)"
tmp="$(mktemp -d)"
trap 'rm -f "$tmp"/{base,delta,out1,out2,out3,out4,out5,libcartpatch.so}; rmdir "$tmp"' EXIT
cd "$tmp"
bash "$root/lemuroid-app/src/main/cpp/cartpatch/build.sh" cc "$tmp/libcartpatch.so" -I"$JAVA_HOME/include" -I"$JAVA_HOME/include/linux"
"$JAVA_HOME/bin/java" "$root/scripts/cartpatch/Xdelta.java" "$tmp/libcartpatch.so"
