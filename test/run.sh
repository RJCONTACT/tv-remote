#!/bin/bash
# Checks the connection between the two apps on a computer, without a phone or TV
cd "$(dirname "$0")/.."; o=$(mktemp -d)
javac -encoding UTF-8 -d "$o" phone/src/in/rishik/tvremote/{Link,Pointer}.java tv/src/in/rishik/tvreceiver/Server.java tv/full/in/rishik/tvreceiver/Adb.java test/T.java && timeout 60 java -Dfile.encoding=UTF-8 -cp "$o" T
