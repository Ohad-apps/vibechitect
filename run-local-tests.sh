#!/bin/bash
# Local JVM test run (core + ai + non-Android export) without the Android SDK.
set -e
cd "$(dirname "$0")"
export JAVA_HOME=$(echo $HOME/workspace/.toolchain/jdk-*)
export PATH=$JAVA_HOME/bin:$HOME/workspace/.toolchain/kotlinc/bin:$PATH
TC=$HOME/workspace/.toolchain
rm -rf /tmp/vibe-test/classes && mkdir -p /tmp/vibe-test/classes
kotlinc -cp $TC/json.jar:$TC/junit.jar -d /tmp/vibe-test/classes \
  $(find app/src/main/java/com/ohadapps/archivibe/core app/src/main/java/com/ohadapps/archivibe/ai app/src/test -name "*.kt" ! -name "NvidiaClient.kt") \
  app/src/main/java/com/ohadapps/archivibe/export/ExportCommon.kt \
  app/src/main/java/com/ohadapps/archivibe/export/DxfExport.kt \
  app/src/main/java/com/ohadapps/archivibe/export/IfcExport.kt \
  app/src/main/java/com/ohadapps/archivibe/export/SvgExport.kt \
  app/src/main/java/com/ohadapps/archivibe/export/GltfExport.kt
java -cp /tmp/vibe-test/classes:$TC/json.jar:$TC/junit.jar:$TC/hamcrest.jar:$HOME/workspace/.toolchain/kotlinc/lib/kotlin-stdlib.jar \
  org.junit.runner.JUnitCore \
  com.ohadapps.vibechitect.core.CoreTest \
  com.ohadapps.vibechitect.AiModuleTest \
  com.ohadapps.vibechitect.CadWorldTest \
  com.ohadapps.vibechitect.ExportModuleTest \
  com.ohadapps.vibechitect.ProCadTest \
  com.ohadapps.vibechitect.SketchEngineTest \
  com.ohadapps.vibechitect.CameraEraserRenderTest \
  com.ohadapps.vibechitect.ImproveSpatialTest
