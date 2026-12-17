
set "MSVC_HOME=C:\Program Files\Microsoft Visual Studio\2022\Community"
call "%MSVC_HOME%\VC\Auxiliary\Build\vcvarsall.bat" x64

@echo on

jextract --output src-gen ^
         --include-function FindFirstChangeNotificationW ^
         --include-function FindNextChangeNotification ^
         --include-function FindCloseChangeNotification ^
         --include-function WaitForMultipleObjects ^
         --target-package com.microsoft.windows ^
         --header-class-name Kernel32 ^
         --library kernel32 ^
         --include-dir "%INCLUDE%" ^
         "Windows.h"
