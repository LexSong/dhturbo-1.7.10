server := "run/dhserver"
# The game itself runs on this Java 8 from the Prism launcher, so the test server does too.
java8 := "D:/minecraft/java/java-1.8.0-openjdk-1.8.0.514.b01-1.win.jre.x86_64/bin/java.exe"

# Feeds the server console through a pipe: waits for each log line before sending the next command. DH keeps the
# terrain it stored, so each run starts on a fresh world.
#
# The server generates and decorates the chunks around the world spawn when it starts, and tests read those chunks.
# Around 0, 0 this seed has no Roofed Forest and no frozen water, so each start moves the spawn and the next start
# decorates the chunks there too: a Roofed Forest at 4832, 224, then frozen rivers and beaches around -768, 544.
[script('bash')]
[doc('Build, then run DH pregen once on a fresh test-server world; logs in run/dhserver/{console,feeder}.log')]
pregen radius="32":
    set -eu
    ./gradlew build -q
    jar=$(ls -t build/libs/dhturbo17-*.jar | grep -v -e '-dev\.jar$' -e '-sources\.jar$' | head -1)
    cp "$jar" {{ server }}/mods/dhturbo17-dev.jar
    cd {{ server }}
    if [ -d world ]; then trash world; fi
    : > feeder.log
    log() { echo "$(date +%T) $*" >> feeder.log; }
    wait_for() { # pattern, timeout in seconds
        local end=$((SECONDS + $2))
        until grep -qE "$1" console.log 2>/dev/null; do
            if [ "$SECONDS" -ge "$end" ]; then log "TIMEOUT waiting for: $1"; return 1; fi
            sleep 2
        done
    }
    # The feeder reads console.log before the server writes to it, so each run empties it first.
    serve() { # reads the console commands from stdin
        "{{ java8 }}" -Xmx2G -jar forge-1.7.10-10.13.4.1614-1.7.10-universal.jar nogui > console.log 2>&1
        log "server exited"
    }
    for spawn in "4832 80 224" "-768 80 544"; do
        : > console.log
        {
            log "start, then spawn at $spawn"
            if wait_for 'Done \(' 300; then
                echo "setworldspawn $spawn"
                wait_for 'Set the world spawn point' 30 || true
            fi
            echo "stop"
        } | serve
    done
    : > console.log
    {
        if wait_for 'Done \(' 300; then
            echo "dh pregen start 0 0 0 {{ radius }}"
            log "sent pregen"
            # A failed tile never completes, and DH's pregen would wait for it forever.
            wait_for 'Pregen is (complete|cancelled)|Pregen failed|Failed to generate LOD tile' 1800 || true
            log "pregen ended"
        fi
        echo "stop"
    } | serve
    # Forge's version check always fails: the URL it reads is long gone.
    grep -E '\[dhturbo17\]|Pregen|Failed to generate|Exception' console.log | grep -v 'Forge Version Check' || true
