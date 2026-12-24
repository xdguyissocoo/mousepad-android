#!/bin/bash
# Build Linux MousePad host server
gcc -o linux/mousepad-server linux/src/mousepad-server.c -lpthread
echo "Build complete: linux/mousepad-server"
