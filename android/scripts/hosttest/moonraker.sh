#!/usr/bin/env bash
# A real Klipper + Moonraker on 127.0.0.1:7125 for MoonrakerRealServerTest, without printer hardware.
# Runs in Linux or WSL (needs git, gcc, make, python3-venv, python3-dev; no root).
#
#   moonraker.sh setup         clone and build into ${KLIPTEST_DIR:-~/b25-klipper-test}
#   moonraker.sh run           start all three and stay in the foreground (Ctrl+C stops them)
#   moonraker.sh stop          stop what "run" or the commands below started
#   moonraker.sh klippy-stop | klippy-start
#   moonraker.sh auth-on       restart Moonraker so that 127.0.0.1 is no trusted client
#   moonraker.sh auth-off      restart it with 127.0.0.1 trusted again
#   moonraker.sh apikey        print the API key
#
# Test (from android/, the server reachable as 127.0.0.1:7125):
#   ORCA_MOONRAKER_URL=http://127.0.0.1:7125 ORCA_MOONRAKER_CTL="wsl.exe -d Ubuntu -- bash /mnt/.../moonraker.sh" \
#     ./gradlew :app:testDebugUnitTest --tests '*MoonrakerRealServerTest'
# From Git Bash also export MSYS2_ENV_CONV_EXCL=ORCA_MOONRAKER_CTL, or the path in it is rewritten.
set -eu
D=${KLIPTEST_DIR:-$HOME/b25-klipper-test}
DATA=$D/data

setup() {
    mkdir -p "$D" "$DATA"/{config,logs,gcodes,comms,run}
    cd "$D"
    [ -d klipper ] || git clone --depth 1 https://github.com/Klipper3d/klipper.git
    [ -d moonraker ] || git clone --depth 1 https://github.com/Arksine/moonraker.git
    [ -d klippy-env ] || python3 -m venv klippy-env
    # Ready-made wheels: building Klipper's pinned cffi and greenlet from source needs libffi-dev.
    grep -viE "^(cffi|greenlet)" klipper/scripts/klippy-requirements.txt > "$DATA/klippy-req.txt"
    klippy-env/bin/pip -q install --only-binary cffi,greenlet cffi greenlet -r "$DATA/klippy-req.txt"
    [ -d moonraker-env ] || python3 -m venv moonraker-env
    moonraker-env/bin/pip -q install -r moonraker/scripts/moonraker-requirements.txt
    stub_hardware
    cd klipper
    printf 'CONFIG_LOW_LEVEL_OPTIONS=y\nCONFIG_MACH_LINUX=y\n' > .config
    make olddefconfig >/dev/null
    make -j4 >/dev/null
    config
    echo "klipper $(git log -1 --format=%h), moonraker $(git -C ../moonraker log -1 --format=%h), in $D"
}

# The "Linux process" MCU without GPIO and ADC devices: outputs go nowhere, every thermistor reads about 25 C.
# Only this hardware layer of the test clone is replaced; the Klipper host and the protocol are the real ones.
stub_hardware() {
    python3 - "$D/klipper/src/linux" <<'PY'
import re, sys, pathlib
d = pathlib.Path(sys.argv[1])
g = (d / "gpio.c").read_text()
if "STUB" not in g:
    g = g[:g.index("static int\nget_chip_fd")] + """// STUB
struct gpio_out gpio_out_setup(uint32_t pin, uint8_t val) {
    struct gpio_out g = { .line = &gpio_lines[pin] };
    g.line->state = !!val;
    return g;
}
void gpio_out_reset(struct gpio_out g, uint8_t val) { g.line->state = !!val; }
void gpio_out_write(struct gpio_out g, uint8_t val) { g.line->state = !!val; }
void gpio_out_toggle_noirq(struct gpio_out g) { gpio_out_write(g, !g.line->state); }
void gpio_out_toggle(struct gpio_out g) { gpio_out_toggle_noirq(g); }
struct gpio_in gpio_in_setup(uint32_t pin, int8_t pull_up) {
    struct gpio_in g = { .line = &gpio_lines[pin] };
    return g;
}
void gpio_in_reset(struct gpio_in g, int8_t pull_up) { }
uint8_t gpio_in_read(struct gpio_in g) { return 0; }
"""
    g = g.replace("static int gpio_chip_fd[16] = {", "static int gpio_chip_fd[16] __attribute__((unused)) = {")
    (d / "gpio.c").write_text(g)
a = (d / "analog.c").read_text()
if "STUB" not in a:
    a = a[:a.index("struct gpio_adc\ngpio_adc_setup")] + """// STUB
struct gpio_adc gpio_adc_setup(uint32_t pin) { return (struct gpio_adc){ .fd = -1 }; }
uint32_t gpio_adc_sample(struct gpio_adc g) { return 0; }
uint16_t gpio_adc_read(struct gpio_adc g) { return 3911; }
void gpio_adc_cancel_sample(struct gpio_adc g) { }
"""
    (d / "analog.c").write_text(a)
PY
}

config() {
    cat > "$DATA/config/printer.cfg" <<CFG
[mcu]
serial: $DATA/comms/mcu
restart_method: command

[printer]
kinematics: none
max_velocity: 300
max_accel: 3000

[virtual_sdcard]
path: $DATA/gcodes

[pause_resume]
[display_status]
[exclude_object]
[respond]

[extruder]
step_pin: gpiochip0/gpio1
dir_pin: gpiochip0/gpio2
enable_pin: !gpiochip0/gpio3
microsteps: 16
rotation_distance: 33.5
nozzle_diameter: 0.400
filament_diameter: 1.750
heater_pin: gpiochip0/gpio4
sensor_type: EPCOS 100K B57560G104F
sensor_pin: analog0
control: watermark
min_temp: 0
max_temp: 300
min_extrude_temp: 0

[heater_bed]
heater_pin: gpiochip0/gpio5
sensor_type: EPCOS 100K B57560G104F
sensor_pin: analog1
control: watermark
min_temp: 0
max_temp: 130

# The stubbed thermistor never warms up.
[verify_heater extruder]
max_error: 1000000
check_gain_time: 100000

[verify_heater heater_bed]
max_error: 1000000
check_gain_time: 100000

[gcode_macro PAUSE]
rename_existing: BASE_PAUSE
gcode: BASE_PAUSE

[gcode_macro RESUME]
rename_existing: BASE_RESUME
gcode: BASE_RESUME

[gcode_macro CANCEL_PRINT]
rename_existing: BASE_CANCEL_PRINT
gcode: BASE_CANCEL_PRINT
CFG
    moonraker_config 127.0.0.1
}

moonraker_config() {
    cat > "$DATA/config/moonraker.conf" <<CFG
[server]
host: 127.0.0.1
port: 7125
klippy_uds_address: $DATA/comms/klippy.sock

[machine]
provider: none
validate_service: False
validate_config: False

[authorization]
trusted_clients:
    $1

[file_manager]
queue_gcode_uploads: True

[job_queue]
CFG
}

alive() { [ -f "$DATA/run/$1.pid" ] && kill -0 "$(cat "$DATA/run/$1.pid")" 2>/dev/null; }

start() { # name command...
    local name=$1; shift
    alive "$name" && return 0
    setsid nohup "$@" >> "$DATA/logs/$name.out" 2>&1 < /dev/null &
    echo $! > "$DATA/run/$name.pid"
}

stop_one() {
    alive "$1" || return 0
    local pid; pid=$(cat "$DATA/run/$1.pid")
    kill "$pid"
    for _ in $(seq 50); do kill -0 "$pid" 2>/dev/null || break; sleep 0.1; done
    kill -9 "$pid" 2>/dev/null || true
    rm -f "$DATA/run/$1.pid"
}

mcu() { start mcu "$D/klipper/out/klipper.elf" -I "$DATA/comms/mcu"; sleep 1; }
klippy() { start klippy "$D/klippy-env/bin/python" "$D/klipper/klippy/klippy.py" "$DATA/config/printer.cfg" -a "$DATA/comms/klippy.sock" -l "$DATA/logs/klippy.log"; }
moonraker() { start moonraker "$D/moonraker-env/bin/python" "$D/moonraker/moonraker/moonraker.py" -d "$DATA"; }
stop_all() { stop_one moonraker; stop_one klippy; stop_one mcu; }

# A process started from a short "wsl.exe" call dies with that call, so "run" does every start itself.
do_command() {
    case $1 in
        klippy-start) alive mcu || mcu; klippy ;;
        auth-on) stop_one moonraker; moonraker_config 192.0.2.1; moonraker ;;
        auth-off) stop_one moonraker; moonraker_config 127.0.0.1; moonraker ;;
    esac
}

ask_run() {
    echo "$1" > "$DATA/run/command"
    for _ in $(seq 100); do [ -f "$DATA/run/command" ] || return 0; sleep 0.1; done
    echo "is \"moonraker.sh run\" running?" >&2
    exit 1
}

case ${1:-} in
    setup) setup ;;
    run)
        trap stop_all EXIT
        trap 'exit 0' INT TERM HUP
        rm -f "$DATA/run/quit" "$DATA/run/command"
        moonraker_config 127.0.0.1
        mcu; klippy; moonraker
        echo "running; logs in $DATA/logs"
        while [ ! -f "$DATA/run/quit" ]; do
            if [ -f "$DATA/run/command" ]; then
                do_command "$(cat "$DATA/run/command")"
                rm -f "$DATA/run/command"
            fi
            sleep 0.2
        done
        rm -f "$DATA/run/quit" ;;
    stop) touch "$DATA/run/quit"; stop_all ;;
    klippy-stop) stop_one klippy ;;
    klippy-start | auth-on | auth-off) ask_run "$1" ;;
    apikey) bash "$D/moonraker/scripts/fetch-apikey.sh" -d "$DATA" | tail -1 ;;
    *) sed -n '2,17p' "$0"; exit 2 ;;
esac
