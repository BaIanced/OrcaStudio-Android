# JNI: native code looks these up by name.
-keep class app.orcaandroid.core.OrcaNative { *; }
-keep interface app.orcaandroid.core.ProgressListener { *; }
# open-bamboo-networking bridge (core/jni/ObnBridge.cpp): native methods and the progress
# callback it looks up by name.
-keep class app.orcaandroid.net.ObnNative { *; }
-keep interface app.orcaandroid.net.ObnNative$PrintListener { *; }
# Orca plugin runtime (core/jni/OrcaPlugins.cpp): native methods and the listener callbacks it
# looks up by name.
-keep class app.orcaandroid.plugins.PluginNative { *; }
-keep interface app.orcaandroid.plugins.PluginNative$Listener { *; }
# The source is public, so shrink without renaming: crash reports then show real names and lines.
-dontobfuscate
-keepattributes SourceFile,LineNumberTable
