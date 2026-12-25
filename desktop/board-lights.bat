@echo off
rem Board Lights on a Windows desktop. Needs Python 3 (python.org or the Microsoft Store).
py -3 "%~dp0board_lights_desktop.py" %*
if errorlevel 9009 python "%~dp0board_lights_desktop.py" %*
