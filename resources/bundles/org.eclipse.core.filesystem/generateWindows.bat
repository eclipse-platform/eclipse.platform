@REM *******************************************************************************
@REM Copyright (c) 2026, 2026 Hannes Wellmann and others.
@REM
@REM This program and the accompanying materials
@REM are made available under the terms of the Eclipse Public License 2.0
@REM which accompanies this distribution, and is available at
@REM https://www.eclipse.org/legal/epl-2.0/
@REM
@REM SPDX-License-Identifier: EPL-2.0
@REM
@REM Contributors:
@REM     Hannes Wellmann - initial API and implementation
@REM ******************************************************************************/
@echo off

if "%~1"=="clean" (
	call mvn cleanup:remove-unused-code -Dclean.sourceFolder=src-gen
	exit /b 0
)

if not defined MSVC_HOME (
	@REM Call before this script e.g.:
	@REM set "MSVC_HOME=C:\Program Files\Microsoft Visual Studio\18\Community"
	>&2 echo Error: MSVC_HOME is not set.
	exit /b 1
)

call "%MSVC_HOME%\VC\Auxiliary\Build\vcvarsall.bat" x64
@echo on

call jextract --output src-gen ^
	--include-function GetShortPathNameW ^
	--include-function GetFileAttributesW ^
	--include-function SetFileAttributesW ^
	--include-function FindFirstFileW ^
	--include-function FindClose ^
	--include-typedef WIN32_FIND_DATAW ^
	--include-struct _WIN32_FIND_DATAW ^
	--include-typedef FILETIME ^
	--include-struct _FILETIME ^
	--include-constant FILE_ATTRIBUTE_NORMAL ^
	--include-constant FILE_ATTRIBUTE_ARCHIVE ^
	--include-constant FILE_ATTRIBUTE_READONLY ^
	--include-constant FILE_ATTRIBUTE_HIDDEN ^
	--include-constant FILE_ATTRIBUTE_DIRECTORY ^
	--include-constant FILE_ATTRIBUTE_REPARSE_POINT ^
	--include-constant IO_REPARSE_TAG_SYMLINK ^
	--include-constant INVALID_FILE_ATTRIBUTES ^
	--include-constant INVALID_HANDLE_VALUE ^
	--include-constant ERROR_FILE_NOT_FOUND ^
	--include-constant ERROR_PATH_NOT_FOUND ^
	--target-package com.microsoft.windows ^
	--header-class-name FileAPI ^
	--library kernel32 ^
	--include-dir "%INCLUDE%" ^
	"Windows.h"

@REM Inline the to-be-used definition of type-defs
call mvn cleanup:inline-typedefs -Dclean.types=^
com.microsoft.windows.FILETIME,^
com.microsoft.windows.WIN32_FIND_DATAW,^
