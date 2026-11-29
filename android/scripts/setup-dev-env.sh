#!/usr/bin/env bash
# setup-dev-env.sh - Entwicklungsumgebung fuer die Android-App einrichten:
# JDK 17 und Android-SDK systemweit ueber apt (Ubuntu/Debian), passend fuer
# den Gradle-Wrapper (Gradle 8.14) und das Android-Gradle-Plugin 8.7.
#
# Aufruf (im Verzeichnis android/ oder von ueberall):
#   scripts/setup-dev-env.sh                    # alles einrichten, fragt nach
#                                               #   sudo und Lizenzen
#   scripts/setup-dev-env.sh --dry-run          # nur anzeigen, nichts aendern
#   scripts/setup-dev-env.sh --check            # nur pruefen, was fehlt
#   scripts/setup-dev-env.sh --build-tools 35.0.0  # andere Build-Tools-Version
#   scripts/setup-dev-env.sh --no-profile       # /etc/profile.d nicht anlegen
#   scripts/setup-dev-env.sh --verify           # danach ./gradlew --version
#   scripts/setup-dev-env.sh --help             # diese Kurzhilfe
#
# Ausfuehrliche Beschreibung: scripts/setup-dev-env.sh --man
#--man--
#
# BESCHREIBUNG
#   Installiert per apt-get (mit sudo):
#     openjdk-17-jdk                               JDK 17 (Gradle 8.14 laeuft
#                                                  nicht mit JDK 25)
#     google-android-cmdline-tools-<V>-installer   sdkmanager, neueste Version
#                                                  aus dem Repo
#     google-android-platform-<SDK>-installer      <SDK> = compileSdk aus
#                                                  app/build.gradle.kts
#     google-android-build-tools-<BT>-installer    buildToolsVersion aus
#                                                  app/build.gradle.kts, sonst
#                                                  34.0.0 (Vorgabe von AGP 8.7)
#     google-android-platform-tools-installer      adb
#   Die google-android-*-installer-Pakete stammen aus "multiverse" und laden
#   das SDK bei der Installation von dl.google.com (Internet noetig). Dabei
#   fragt debconf nach der Google-Lizenz. Ziel ist /usr/lib/android-sdk.
#
#   Danach:
#     - /etc/profile.d/ferdium-android-dev.sh mit JAVA_HOME (JDK 17) und
#       ANDROID_HOME (wirkt ab der naechsten Login-Shell, fuer alle Benutzer);
#       ein anderes Standard-JDK (z.B. 25) bleibt installiert und unberuehrt.
#     - local.properties im android/-Verzeichnis mit sdk.dir (gitignored),
#       sofern dort noch kein sdk.dir steht.
#     - Fehlt /usr/lib/android-sdk/licenses/android-sdk-license, wird
#       "sudo sdkmanager --licenses" interaktiv aufgerufen.
#
# SICHERHEITSNETZE
#   - Bereits installierte Pakete werden uebersprungen; erneuter Lauf ist
#     harmlos.
#   - Fehlt ein Paket im Repo (z.B. multiverse nicht aktiv), bricht das
#     Skript VOR jeder Aenderung ab und nennt die Abhilfe.
#   - --dry-run und --check aendern nichts und brauchen kein sudo.
#   - Eine vorhandene local.properties mit sdk.dir wird nicht ueberschrieben.
#
# GRENZEN
#   /usr/lib/android-sdk gehoert root. Fehlt dem Build eine andere SDK-
#   Version, kann Gradle sie NICHT selbst nachladen; dann das passende
#   google-android-*-installer-Paket nachinstallieren (oder --build-tools).
#   Gradle selbst kommt ueber ./gradlew; das apt-Paket "gradle" (4.x) ist
#   zu alt und wird bewusst nicht installiert.
#
# OPTIONEN
#   --dry-run           Befehle nur ausgeben.
#   --check             Nur Ist-Stand melden; Rueckgabe 1, wenn etwas fehlt.
#   --build-tools VER   Build-Tools-Version (Standard: buildToolsVersion aus
#                       app/build.gradle.kts, sonst 34.0.0).
#   --platform SDK      Platform-Version statt compileSdk aus der Builddatei.
#   --no-profile        /etc/profile.d-Datei nicht schreiben.
#   --verify            Am Ende "./gradlew --version" mit JDK 17 ausfuehren.
#   -h, --help          Kurzhilfe.
#   --man               Diese Beschreibung.
#
# UMGEBUNG
#   PAGER               Anzeigeprogramm fuer --man (Standard less).
#
# DATEIEN
#   /etc/profile.d/ferdium-android-dev.sh   JAVA_HOME, ANDROID_HOME
#   <android>/local.properties              sdk.dir=/usr/lib/android-sdk
#
# RUECKGABEWERTE
#   0  alles eingerichtet bzw. (bei --check) nichts fehlt
#   1  etwas fehlt (--check) oder ein Schritt ist fehlgeschlagen
#   2  falscher Aufruf
#
# PLATTFORMEN
#   Linux mit apt (Ubuntu 26.04 getestet nach Aktenlage). Cygwin/Windows:
#   kein apt; dort Android Studio installieren (bringt JDK und SDK mit) oder
#   die Command-line Tools von developer.android.com. Das Skript bricht dort
#   mit einem Hinweis ab.
set -euo pipefail

SKRIPT="$(basename "$0")"
SKRIPT_DIR="$(cd "$(dirname "$0")" && pwd)"
ANDROID_DIR="$(cd "$SKRIPT_DIR/.." && pwd)"
SDK_ROOT=/usr/lib/android-sdk
JDK_PKG=openjdk-17-jdk
PROFILE_FILE=/etc/profile.d/ferdium-android-dev.sh

DRY_RUN=0
CHECK=0
BUILD_TOOLS=
PLATFORM_SDK=
PROFILE=1
VERIFY=0

kopfkommentar() { sed -n '2,/^set -euo pipefail$/{/^set -euo/d;s/^# \{0,1\}//;p}' "$0"; }
hilfe()    { kopfkommentar | sed '/^--man--$/,$d'; }
handbuch() {
    if [ -t 1 ]; then kopfkommentar | sed '/^--man--$/d' | "${PAGER:-less}"
    else kopfkommentar | sed '/^--man--$/d'; fi
}
fehler()   { echo "$SKRIPT: $*" >&2; }
falsch()   { fehler "$*"; hilfe >&2; exit 2; }

while [ $# -gt 0 ]; do
    case "$1" in
        --dry-run)     DRY_RUN=1 ;;
        --check)       CHECK=1 ;;
        --build-tools) [ $# -ge 2 ] || falsch "--build-tools braucht eine Version"
                       BUILD_TOOLS=$2; shift ;;
        --platform)    [ $# -ge 2 ] || falsch "--platform braucht eine Zahl"
                       PLATFORM_SDK=$2; shift ;;
        --no-profile)  PROFILE=0 ;;
        --verify)      VERIFY=1 ;;
        -h|--help)     hilfe; exit 0 ;;
        --man)         handbuch; exit 0 ;;
        *)             falsch "unbekannte Option: $1" ;;
    esac
    shift
done

case "$(uname -s)" in
    CYGWIN*|MINGW*|MSYS*) PLATFORM=cygwin ;;
    Linux)                PLATFORM=linux  ;;
    *)                    PLATFORM=other  ;;
esac
case "$PLATFORM" in
    linux) ;;
    cygwin)
        fehler "unter Windows/Cygwin gibt es kein apt. Android Studio installieren"
        fehler "(bringt JDK 17 und SDK mit) und JAVA_HOME/ANDROID_HOME setzen."
        exit 1 ;;
    *)
        fehler "ungetestete Plattform $(uname -s); nur Linux mit apt wird unterstuetzt."
        exit 1 ;;
esac
command -v apt-get >/dev/null 2>&1 || { fehler "apt-get nicht gefunden (kein Debian/Ubuntu)."; exit 1; }

# Befehl ausfuehren bzw. bei --dry-run nur zeigen.
run() {
    if [ "$DRY_RUN" = 1 ]; then printf '  [dry-run]'; printf ' %q' "$@"; echo
    else "$@"; fi
}

# compileSdk aus der Builddatei, sofern nicht vorgegeben.
if [ -z "$PLATFORM_SDK" ]; then
    PLATFORM_SDK=$(sed -n 's/^[[:space:]]*compileSdk[[:space:]]*=[[:space:]]*\([0-9][0-9]*\).*/\1/p' \
        "$ANDROID_DIR/app/build.gradle.kts" 2>/dev/null | head -n1)
    [ -n "$PLATFORM_SDK" ] || { fehler "compileSdk nicht in app/build.gradle.kts gefunden; --platform angeben."; exit 1; }
fi

# buildToolsVersion aus der Builddatei; ohne Eintrag nimmt AGP 8.7 die 34.0.0.
if [ -z "$BUILD_TOOLS" ]; then
    BUILD_TOOLS=$(sed -n 's/^[[:space:]]*buildToolsVersion[[:space:]]*=[[:space:]]*"\([0-9.]*\)".*/\1/p' \
        "$ANDROID_DIR/app/build.gradle.kts" 2>/dev/null | head -n1)
    BUILD_TOOLS=${BUILD_TOOLS:-34.0.0}
fi

# Neueste cmdline-tools-Version im Repo (Paketnamen nach Version sortiert).
CMDLINE_PKG=$(apt-cache search --names-only '^google-android-cmdline-tools-[0-9.]+-installer$' 2>/dev/null \
    | awk '{print $1}' | sort -V | tail -n1)

PAKETE=("$JDK_PKG" "${CMDLINE_PKG:-google-android-cmdline-tools-installer}"
        "google-android-platform-${PLATFORM_SDK}-installer"
        "google-android-build-tools-${BUILD_TOOLS}-installer"
        "google-android-platform-tools-installer")

kandidat()   { apt-cache policy "$1" 2>/dev/null | awk '/Candidate:/{print $2}'; }
installiert() { dpkg-query -W -f='${Status}' "$1" 2>/dev/null | grep -q 'install ok installed'; }

echo "== Pakete (compileSdk $PLATFORM_SDK, Build-Tools $BUILD_TOOLS) =="
FEHLT_IM_REPO=()
ZU_INSTALLIEREN=()
for p in "${PAKETE[@]}"; do
    if installiert "$p"; then
        printf '  %-50s installiert\n' "$p"
    else
        k=$(kandidat "$p")
        if [ -z "$k" ] || [ "$k" = "(none)" ]; then
            printf '  %-50s NICHT IM REPO\n' "$p"; FEHLT_IM_REPO+=("$p")
        else
            printf '  %-50s fehlt (%s)\n' "$p" "$k"; ZU_INSTALLIEREN+=("$p")
        fi
    fi
done

if [ ${#FEHLT_IM_REPO[@]} -gt 0 ]; then
    fehler "Pakete nicht im Repo: ${FEHLT_IM_REPO[*]}"
    fehler "Abhilfe: 'sudo add-apt-repository multiverse && sudo apt-get update'"
    fehler "bzw. eine vorhandene Version mit --build-tools/--platform waehlen"
    fehler "(apt-cache search google-android-build-tools)."
    exit 1
fi

JAVA17_HOME=/usr/lib/jvm/java-17-openjdk-$(dpkg --print-architecture)

if [ "$CHECK" = 1 ]; then
    rc=0
    [ ${#ZU_INSTALLIEREN[@]} -eq 0 ] || rc=1
    echo "== Umgebung =="
    for f in "$PROFILE_FILE" "$SDK_ROOT/licenses/android-sdk-license"; do
        if [ -e "$f" ]; then printf '  %-50s vorhanden\n' "$f"
        else printf '  %-50s fehlt\n' "$f"; rc=1; fi
    done
    exit $rc
fi

if [ ${#ZU_INSTALLIEREN[@]} -gt 0 ]; then
    echo "== Installation (sudo apt-get) =="
    run sudo apt-get update
    run sudo apt-get install -y "${ZU_INSTALLIEREN[@]}"
fi

if [ "$DRY_RUN" = 0 ] && [ ! -x "$JAVA17_HOME/bin/java" ]; then
    fehler "JDK 17 nicht unter $JAVA17_HOME gefunden."; exit 1
fi

if [ "$PROFILE" = 1 ]; then
    echo "== $PROFILE_FILE =="
    PROFIL_INHALT="# Angelegt von ferdium-app android/scripts/$SKRIPT
export JAVA_HOME=$JAVA17_HOME
export ANDROID_HOME=$SDK_ROOT"
    if [ -f "$PROFILE_FILE" ] && [ "$(cat "$PROFILE_FILE")" = "$PROFIL_INHALT" ]; then
        echo "  unveraendert"
    elif [ "$DRY_RUN" = 1 ]; then
        printf '%s\n' "$PROFIL_INHALT" | sed 's/^/  [dry-run] /'
    else
        printf '%s\n' "$PROFIL_INHALT" | sudo tee "$PROFILE_FILE" >/dev/null
        echo "  geschrieben (wirkt ab der naechsten Login-Shell)"
    fi
fi

echo "== local.properties =="
LP="$ANDROID_DIR/local.properties"
if [ -f "$LP" ] && grep -q '^sdk\.dir=' "$LP"; then
    echo "  sdk.dir schon gesetzt: $(grep '^sdk\.dir=' "$LP")"
elif [ "$DRY_RUN" = 1 ]; then
    echo "  [dry-run] sdk.dir=$SDK_ROOT >> $LP"
else
    echo "sdk.dir=$SDK_ROOT" >> "$LP"
    echo "  sdk.dir=$SDK_ROOT eingetragen"
fi

echo "== Lizenzen =="
if [ -f "$SDK_ROOT/licenses/android-sdk-license" ]; then
    echo "  vorhanden"
else
    SDKMANAGER=$(find "$SDK_ROOT/cmdline-tools" -path '*/bin/sdkmanager' 2>/dev/null | sort -V | tail -n1 || true)
    if [ -z "$SDKMANAGER" ] && [ "$DRY_RUN" = 1 ]; then
        echo "  [dry-run] sudo JAVA_HOME=$JAVA17_HOME <sdkmanager> --sdk_root=$SDK_ROOT --licenses"
    elif [ -z "$SDKMANAGER" ]; then
        fehler "sdkmanager unter $SDK_ROOT/cmdline-tools nicht gefunden."; exit 1
    else
        run sudo env JAVA_HOME="$JAVA17_HOME" "$SDKMANAGER" --sdk_root="$SDK_ROOT" --licenses
    fi
fi

if [ "$VERIFY" = 1 ]; then
    echo "== ./gradlew --version (JDK 17) =="
    ( cd "$ANDROID_DIR" && run env JAVA_HOME="$JAVA17_HOME" ANDROID_HOME="$SDK_ROOT" ./gradlew --version )
fi

echo "Fertig. Neue Login-Shell oeffnen (oder: export JAVA_HOME=$JAVA17_HOME ANDROID_HOME=$SDK_ROOT),"
echo "dann: ./gradlew :app:assembleDebug"
