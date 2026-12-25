#!/bin/sh
# Board Lights on a Linux desktop. Options: see board_lights_desktop.py --help
exec python3 "$(dirname "$0")/board_lights_desktop.py" "$@"
