#!/usr/bin/env bash
set -euo pipefail

project_dir=$(cd -- "$(dirname -- "$0")" && pwd)
image=ros2-obstacle-pygame:jazzy

if (( $# != 0 )); then
    printf 'Usage: bash %s\n' "$0" >&2
    exit 2
fi
if [[ -z "${DISPLAY:-}" ]] || ! command -v xauth >/dev/null; then
    printf 'Run the demo from a graphical Linux login with DISPLAY and xauth available.\n' >&2
    exit 1
fi

docker build -t "$image" "$project_dir"

# Docker installed through Snap cannot bind the host's private /tmp socket.
if [[ "$(command -v docker)" == /snap/bin/docker ]]; then
    display_args=(--network host)
else
    display_args=(--mount type=bind,source=/tmp/.X11-unix,target=/tmp/.X11-unix,readonly)
fi

authority=$(mktemp "$project_dir/.display-cookie.XXXXXX")
trap 'rm -f -- "$authority"' EXIT
# FamilyWild lets the container use the local display cookie under its own hostname.
xauth nlist "$DISPLAY" | sed 's/^..../ffff/' | xauth -f "$authority" nmerge -
if [[ ! -s "$authority" ]]; then
    printf 'No X11 authorization cookie found for DISPLAY=%s.\n' "$DISPLAY" >&2
    exit 1
fi

docker run --rm --init \
    --user "$(id -u):$(id -g)" --env HOME=/tmp \
    --env DISPLAY --env XAUTHORITY=/tmp/demo.xauth --env SDL_VIDEODRIVER=x11 \
    --env LIBGL_ALWAYS_SOFTWARE=1 \
    "${display_args[@]}" \
    --mount "type=bind,source=$authority,target=/tmp/demo.xauth,readonly" \
    "$image"
