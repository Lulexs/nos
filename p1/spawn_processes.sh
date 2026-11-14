#!/bin/bash

if [ "$#" -ne 2 ] || ! [[ "$1" =~ ^[1-9][0-9]*$ ]] ||
   [[ "$2" != "sleep" && "$2" != "cpu" ]]; then
    echo "Usage: $0 <number_of_processes> <sleep|cpu>"
    exit 1
fi

NUM=$1
MODE=$2
FILE="/tmp/test_$$.txt"

echo "Kernel syscall test" > "$FILE"

for ((i = 0; i < NUM; i++)); do
    if [ "$MODE" = "sleep" ]; then
        bash -c 'exec 3<"$1"; exec sleep 300' _ "$FILE" &
    else
        bash -c '
            exec 3<"$1"

            end=$((SECONDS + 300))
            while (( SECONDS < end )); do
                while IFS= read -r line <&3; do
                    value=0
                    for ((j = 0; j < 1000; j++)); do
                        ((value += j * j))
                    done
                done

                # Return to the beginning of the file.
                seek_position=0
                exec 3<&-
                exec 3<"$1"
            done
        ' _ "$FILE" &
    fi
done

echo "Spawned $NUM $MODE processes"
echo "File: $FILE"
