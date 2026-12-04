#!/bin/bash
set -euo pipefail

# Installs LibreOffice, fonts (incl. Microsoft core fonts) and a locale-specific langpack.
# Expected to run as root during image build on a Debian/Ubuntu-based base image.

LIBREOFFICE_LOCALE="${LIBREOFFICE_LOCALE:-pt-BR}"
export DEBIAN_FRONTEND=noninteractive

echo "Installing LibreOffice with locale=${LIBREOFFICE_LOCALE}"

# Derive langpack / dictionary package suffix from locale (pt-BR -> pt-br, de -> de, en-US -> skip extras)
normalize_locale() {
  echo "$1" | tr '[:upper:]' '[:lower:]' | tr '_' '-'
}

# Map BCP47-ish locale to POSIX (pt-BR -> pt_BR.UTF-8, de -> de_DE.UTF-8)
to_posix_locale() {
  local input="$1"
  local base encoding="UTF-8"
  if [[ "${input}" == *.* ]]; then
    encoding="${input##*.}"
    base="${input%.*}"
  else
    base="${input}"
  fi
  base="$(echo "${base}" | tr '-' '_')"
  local lang="${base%%_*}"
  if [[ "${base}" == *_* ]]; then
    local region
    region="$(echo "${base#*_}" | tr '[:lower:]' '[:upper:]')"
    echo "${lang}_${region}.${encoding}"
  else
    local upper
    upper="$(echo "${lang}" | tr '[:lower:]' '[:upper:]')"
    echo "${lang}_${upper}.${encoding}"
  fi
}

LOCALE_NORM="$(normalize_locale "${LIBREOFFICE_LOCALE}")"
POSIX_LOCALE="$(to_posix_locale "${LIBREOFFICE_LOCALE}")"
LANGPACK_CODE="${LOCALE_NORM}"

apt-get update

# Core LibreOffice + common fonts / runtime deps + locales for LANG/LC_ALL
apt-get install -y --no-install-recommends \
  libreoffice \
  libreoffice-writer \
  libreoffice-calc \
  libreoffice-impress \
  libreoffice-draw \
  libreoffice-java-common \
  locales \
  fontconfig \
  fonts-liberation \
  fonts-dejavu-core \
  fonts-noto-core \
  fonts-crosextra-carlito \
  fonts-crosextra-caladea \
  cabextract \
  xfonts-utils \
  wget \
  ca-certificates

# Generate OS locale so LANG/LC_ALL=pt_BR.UTF-8 (etc.) work at runtime
if ! grep -qE "^${POSIX_LOCALE}[[:space:]]+UTF-8" /etc/locale.gen 2>/dev/null; then
  echo "${POSIX_LOCALE} UTF-8" >> /etc/locale.gen
fi
locale-gen "${POSIX_LOCALE}"
echo "Generated OS locale ${POSIX_LOCALE}"

# Microsoft core fonts (EULA accepted non-interactively; fonts downloaded at build time)
echo "ttf-mscorefonts-installer msttcorefonts/accepted-mscorefonts-eula select true" | debconf-set-selections
apt-get install -y --no-install-recommends ttf-mscorefonts-installer || {
  echo "WARN: ttf-mscorefonts-installer unavailable via apt — installing from Debian contrib package if possible"
  apt-get install -y --no-install-recommends wget
}

# en / en-us typically ship with the base package
if [[ "${LANGPACK_CODE}" != "en" && "${LANGPACK_CODE}" != "en-us" && "${LANGPACK_CODE}" != "en-gb" ]]; then
  # Try hyphenated then language-only package names used by Ubuntu/Debian
  CANDIDATES=(
    "libreoffice-l10n-${LANGPACK_CODE}"
    "libreoffice-l10n-${LANGPACK_CODE%%-*}"
    "hunspell-${LANGPACK_CODE}"
    "hunspell-${LANGPACK_CODE%%-*}"
  )
  for pkg in "${CANDIDATES[@]}"; do
    if apt-cache show "${pkg}" >/dev/null 2>&1; then
      apt-get install -y --no-install-recommends "${pkg}" || true
    fi
  done
fi

# Symlink expected officeHome
if [[ ! -e /opt/libreoffice ]]; then
  if [[ -d /usr/lib/libreoffice ]]; then
    ln -s /usr/lib/libreoffice /opt/libreoffice
  elif [[ -d /usr/lib64/libreoffice ]]; then
    ln -s /usr/lib64/libreoffice /opt/libreoffice
  else
    echo "ERROR: LibreOffice installation directory not found" >&2
    exit 1
  fi
fi

fc-cache -f

# Record locale for runtime
mkdir -p /var/lib/acosix-transformer
echo "${LIBREOFFICE_LOCALE}" > /var/lib/acosix-transformer/libreoffice.locale

# Base image creates user "transformer" with -M (no home). LibreOffice/dconf need a writable $HOME.
TRANSFORMER_HOME=/var/lib/acosix-transformer/transformer
mkdir -p "${TRANSFORMER_HOME}/.cache"
chown -R transformer:transformer "${TRANSFORMER_HOME}"

apt-get clean
rm -rf /var/lib/apt/lists/*
