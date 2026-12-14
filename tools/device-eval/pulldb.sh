#!/bin/bash
# copia o banco do app (build debug) para data/db/
export MSYS_NO_PATHCONV=1
mkdir -p "$(dirname "$0")/data/db"; cd "$(dirname "$0")/data/db"
for f in pokescan.db pokescan.db-wal pokescan.db-shm; do adb -s emulator-5554 exec-out run-as br.com.pokescan.inventory cat databases/$f > $f 2>/dev/null; done
