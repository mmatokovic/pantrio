#!/usr/bin/env bash
set -euo pipefail

event="$1"
ref="$2"
version="$3"
retain_image="$4"

if [[ -z "$version" && "$retain_image" != true ]]; then
    exit 0
fi
if [[ "$event" != workflow_dispatch || "$ref" != refs/heads/main ]]; then
    echo "Release versions and the image handoff require a manual run on main." >&2
    exit 1
fi
if [[ ! "$version" =~ ^(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)$ || ${#version} -gt 64 ]]; then
    echo "Provide a release_version in MAJOR.MINOR.PATCH form (at most 64 characters, no v prefix)." >&2
    exit 1
fi
printf '%s\n' "$version"
