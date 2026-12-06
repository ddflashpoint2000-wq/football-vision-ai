#!/usr/bin/env sh
APP_BASE_NAME=${0##*/}
APP_HOME=$(pwd -P)
exec java -jar "$APP_HOME/gradle/wrapper/gradle-wrapper.jar" "$@"
