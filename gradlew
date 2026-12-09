#!/bin/sh
# Gradle wrapper script (minimal, compatible with gradle-wrapper.properties)
# If gradle-wrapper.jar is missing, CI generates it via `gradle wrapper`.
APP_NAME="Gradle"
APP_BASE_NAME=`basename "$0"`
DEFAULT_JVM_OPTS='"-Xmx64m" "-Xms64m"'
MAX_FD=maximum
GRADLE_OPTS=""
DIRNAME=`dirname "$0"`
if [ "$DIRNAME" = "." ]; then
  APP_HOME=`pwd`
else
  APP_HOME=`cd "$DIRNAME" >/dev/null; pwd`
fi
CLASSPATH="$APP_HOME/gradle/wrapper/gradle-wrapper.jar"
if [ ! -f "$CLASSPATH" ]; then
  echo "gradle-wrapper.jar not found. Run: gradle wrapper --gradle-version 8.11.1" >&2
  echo "Or install Gradle and run: gradle assembleDebug" >&2
  exit 1
fi
exec java $DEFAULT_JVM_OPTS $GRADLE_OPTS -classpath "$CLASSPATH" org.gradle.wrapper.GradleWrapperMain "$@"
