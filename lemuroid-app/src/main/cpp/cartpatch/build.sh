#!/bin/bash
set -eu
cd "$(dirname "$0")"
"$1" -O2 -fPIC -shared -fvisibility=hidden -Wl,-z,max-page-size=16384,-z,relro,-z,now,--no-undefined \
  -DSIZEOF_SIZE_T=8 -DSIZEOF_UNSIGNED_LONG=8 -DSIZEOF_UNSIGNED_LONG_LONG=8 -DSIZEOF_UNSIGNED_INT=4 \
  -D_POSIX_C_SOURCE=200809L -DXD3_ENCODER=0 -DXD3_MAIN=0 -DSECONDARY_DJW=1 -DSECONDARY_FGK=0 -DSECONDARY_LZMA=1 \
  decode.c upstream/xdelta3.c -ldl -o "$2" "${@:3}"
