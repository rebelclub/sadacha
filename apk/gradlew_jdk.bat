@echo off
setlocal EnableExtensions EnableDelayedExpansion

REM Runs Gradle wrapper with a Java 17+ runtime (required for Gradle 8 / AGP 8).
REM Prefer Android Studio embedded JBR (recommended), otherwise fallback to existing JAVA_HOME.

set "ROOT=%~dp0"
set "GRADLEW=%ROOT%gradlew.bat"

if not exist "%GRADLEW%" (
  echo [gradlew_jdk] ERROR: gradlew.bat not found at: "%GRADLEW%"
  exit /b 1
)

call :pick_java_home
if errorlevel 1 (
  echo.
  echo [gradlew_jdk] Fix options:
  echo   1^) Install Android Studio ^(it includes JDK 17+ in ^"jbr^" folder^), then re-run.
  echo   2^) Or set JAVA_HOME to a JDK 17+ path, e.g.:
  echo      set "JAVA_HOME=C:\Program Files\Java\jdk-17"
  echo      "%~f0" %*
  exit /b 1
)

set "JAVA_EXE=%JAVA_HOME%\bin\java.exe"
if not exist "%JAVA_EXE%" (
  echo [gradlew_jdk] ERROR: java.exe not found under JAVA_HOME: "%JAVA_HOME%"
  exit /b 1
)

REM Quick sanity log
echo [gradlew_jdk] Using JAVA_HOME=%JAVA_HOME%

REM Ensure Gradle sees this Java first
set "PATH=%JAVA_HOME%\bin;%PATH%"

call "%GRADLEW%" %*
exit /b %ERRORLEVEL%

:pick_java_home
REM 1) If JAVA_HOME already points to Java 17+, keep it
if defined JAVA_HOME (
  call :is_java_17 "%JAVA_HOME%" && exit /b 0
)

REM 2) Try Android Studio embedded JBR locations
for %%D in (
  "C:\Program Files\Android Studio\jbr"
  "C:\Program Files\Android Studio\jbr-jdk"
  "%ProgramFiles%\Android\Android Studio\jbr"
  "%ProgramFiles%\Android\Android Studio\jbr-jdk"
  "%LocalAppData%\Programs\Android Studio\jbr"
  "%LocalAppData%\Programs\Android Studio\jbr-jdk"
  "%ProgramFiles%\JetBrains\Toolbox\apps\AndroidStudio\ch-0\*\jbr"
  "%ProgramFiles%\JetBrains\Toolbox\apps\AndroidStudio\ch-0\*\jbr-jdk"
  "%LocalAppData%\JetBrains\Toolbox\apps\AndroidStudio\ch-0\*\jbr"
  "%LocalAppData%\JetBrains\Toolbox\apps\AndroidStudio\ch-0\*\jbr-jdk"
) do (
  if exist "%%~fD\bin\java.exe" (
    call :is_java_17 "%%~fD" && (
      set "JAVA_HOME=%%~fD"
      exit /b 0
    )
  )
)

REM 3) Try common JDK install locations
for /d %%D in (
  "%ProgramFiles%\Java\jdk-*"
  "%ProgramFiles%\Eclipse Adoptium\jdk-*"
  "%ProgramFiles%\Microsoft\jdk-*"
  "%ProgramFiles%\Amazon Corretto\jdk*"
  "%LocalAppData%\Programs\Eclipse Adoptium\jdk-*"
) do (
  if exist "%%~fD\bin\java.exe" (
    call :is_java_17 "%%~fD" && (
      set "JAVA_HOME=%%~fD"
      exit /b 0
    )
  )
)

REM 4) Try java.exe from PATH
for /f "usebackq delims=" %%J in (`where java 2^>nul`) do (
  for %%P in ("%%~fJ") do (
    for %%H in ("%%~dpP..") do (
      call :is_java_17 "%%~fH" && (
        set "JAVA_HOME=%%~fH"
        exit /b 0
      )
    )
  )
)

REM 5) Nothing found
exit /b 1

:is_java_17
set "CAND=%~1"
set "JEXE=%CAND%\bin\java.exe"
if not exist "%JEXE%" exit /b 1

REM Parse: java version "17.0.x" or "1.8.0_x"
set "VER="
set "TMP_VER=%TEMP%\_java_ver_%RANDOM%_%RANDOM%.txt"
"%JEXE%" -version >"%TMP_VER%" 2>&1
for /f "tokens=3" %%V in ('findstr /i /c:version "%TMP_VER%"') do (
  set "VER=%%~V"
  goto :got_ver
)
:got_ver
del /q "%TMP_VER%" >nul 2>&1
if not defined VER exit /b 1

for /f "tokens=1 delims=." %%M in ("%VER%") do set "MAJOR=%%M"
if "%MAJOR%"=="1" (
  for /f "tokens=2 delims=." %%M in ("%VER%") do set "MAJOR=%%M"
)

if not defined MAJOR exit /b 1

for /f "delims=0123456789" %%X in ("%MAJOR%") do exit /b 1

if %MAJOR% GEQ 17 exit /b 0
exit /b 1
