@echo off
set DIRNAME=%~dp0
if "%DIRNAME%"=="" set DIRNAME=.
set APP_BASE_NAME=%~n0
pushd "%DIRNAME%"
set CLASSPATH=gradle\wrapper\gradle-wrapper.jar
if defined JAVA_HOME (
    "%JAVA_HOME%\bin\java.exe" -classpath "%CLASSPATH%" org.gradle.wrapper.GradleWrapperMain %*
) else (
    java -classpath "%CLASSPATH%" org.gradle.wrapper.GradleWrapperMain %*
)
set EXIT_CODE=%ERRORLEVEL%
popd
exit /b %EXIT_CODE%
