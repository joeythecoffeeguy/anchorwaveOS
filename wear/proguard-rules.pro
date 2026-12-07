# The watch app is shrunk so the phone can send it over Bluetooth in a minute (35 MB unshrunk).
# Only unused code is dropped: nothing is renamed or rewritten, and Anchorwave's own classes are all kept.
-dontobfuscate
-dontoptimize
-keep class app.anchorwave.wear.** { *; }
-dontwarn **
