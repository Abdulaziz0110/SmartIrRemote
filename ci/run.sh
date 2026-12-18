#!/bin/bash
# runs one emulator scenario and keeps its output next to the screenshots
name=$1; shift
timeout 900 python3 -u ci/smoke.py shots "$name" "$@" > "shots/$name.txt" 2>&1
code=$?
echo "exit $code" >> "shots/$name.txt"
cat "shots/$name.txt"
killall -INT crashpad_handler 2>/dev/null
exit $code
