@echo off
set JAVA_HOME=C:\Java\jdk-21
set PATH=%JAVA_HOME%\bin;%PATH%
call gradlew.bat :app:testDebugUnitTest --console=plain
