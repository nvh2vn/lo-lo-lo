#!/bin/sh
# Bien dich + chuyen applet thanh CAP bang bo cong cu di kem JCIDE (khong can mo JCIDE).
cd "$(dirname "$0")/../smart_card_music_box" || exit 1
K=C:/JavaCardKit; L=$K/SDK/Tools/JCIDE/lib/java_card_kit/2_2_2
"$K/JDK/bin/javac" -g -source 1.5 -target 1.5 -encoding UTF-8 -cp "$L/lib/api.jar" -d bin src/smart_card/smart_card.java || exit 1
"$K/JDK/bin/java" -cp "$L/lib/converter.jar" com.sun.javacard.converter.Converter -nobanner -classdir bin -exportpath "$L/export_files/api_export_files" \
  -out CAP JCA EXP -applet 0x12:0x34:0x56:0x78:0x90:0x00 smart_card smart_card 0x12:0x34:0x56:0x78:0x90 1.0
