#!/bin/bash
# aim.sh <folder of a Pointer.java>: checks the calibration maths
o=$(mktemp -d); sed 's/^package .*//' "$1/Pointer.java" > "$o/Pointer.java"; javac -encoding UTF-8 -d "$o" "$o/Pointer.java" "$(dirname "$0")/Aim.java" && java -cp "$o" Aim
