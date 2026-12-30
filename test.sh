#!/bin/sh
# Checks that need no phone: only the classes without Android imports.
set -eu
here=$(cd "$(dirname "$0")" && pwd)
out=$(mktemp -d)
trap 'rm -rf "$out"' EXIT
src="$here/src/com/mfc/print"
javac -encoding utf-8 -d "$out" "$src/Dots.java" "$src/Link.java" "$src/Job.java" "$src/NetLink.java" "$src/Money.java" "$src/Bill.java" "$src/Upi.java" "$src/Style.java" "$src/Item.java" "$src/Totals.java" "$src/Backup.java" "$src/Raster.java" "$src/Barcode.java" "$src/Make.java" "$src/Piece.java" "$src/Can.java" "$src/Pcl.java" "$src/Pins.java" "$src/Ipp.java" "$here"/src/io/nayuki/qrcodegen/*.java "$here/test/Tests.java"
java -cp "$out" com.mfc.print.Tests
