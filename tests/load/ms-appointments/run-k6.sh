#!/bin/sh
set -eu

# k6 reads the APPT_LOAD_* settings from the environment of the container.
exec k6 run /scripts/appointments-load.js
