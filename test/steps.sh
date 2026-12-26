#!/bin/bash
# Checks how a drag on the scroll strip turns into steps
d=$(mktemp -d); trap 'rm -rf "$d"' EXIT; cd "$(dirname "$0")"
javac -d "$d" ../tv/src/in/rishik/tvreceiver/Steps.java StepsTest.java && java -cp "$d" in.rishik.tvreceiver.StepsTest
