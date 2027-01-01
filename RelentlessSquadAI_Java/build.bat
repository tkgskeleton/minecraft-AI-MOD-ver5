@echo off
setlocal
where java >nul 2>nul || (echo Java 21 is required. & exit /b 1)
where gradle >nul 2>nul || (echo Gradle 8.12 or newer is required. & exit /b 1)
java -version 2>&1 | findstr /C:"21." >nul || (echo This project targets Java 21. Select a Java 21 JDK. & exit /b 1)
gradle --no-daemon clean build
if errorlevel 1 exit /b %errorlevel%
echo Built: build\libs\relentless-squad-ai-0.4.0.jar
