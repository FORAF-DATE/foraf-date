#!/usr/bin/env bash
# Sourced by the deployment workflow: strips surrounding whitespace from the named variables.
trim_env() {
  local name value
  for name in "$@"; do
    value=${!name-}
    value=${value#"${value%%[![:space:]]*}"}
    value=${value%"${value##*[![:space:]]}"}
    export "$name=$value"
  done
}
