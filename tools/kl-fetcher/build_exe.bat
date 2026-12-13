@echo off
rem Builds "Withings Bridge KL Fetcher.exe" into dist\. Run on Windows with Python 3.10+ installed.
rem No administrator rights are needed. Nothing is uploaded anywhere.
setlocal
cd /d "%~dp0"
python -m venv .build-venv || goto :fail
call .build-venv\Scripts\activate.bat || goto :fail
python -m pip install --upgrade pip || goto :fail
python -m pip install -r requirements-build.txt || goto :fail
python -m unittest discover -s tests -t . || goto :fail
pyinstaller --noconfirm --clean --onefile --noconsole --name "Withings Bridge KL Fetcher" main.py || goto :fail
echo.
echo Built: %~dp0dist\Withings Bridge KL Fetcher.exe
echo Compute its SHA-256 with:  certutil -hashfile "dist\Withings Bridge KL Fetcher.exe" SHA256
goto :eof
:fail
echo Build failed.
exit /b 1
