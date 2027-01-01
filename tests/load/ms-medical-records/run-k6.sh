#!/bin/sh
set -eu

# k6 reads the MREC_LOAD_* settings from the environment of the container.
exec k6 run /scripts/records-load.js
