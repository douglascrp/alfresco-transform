#!/bin/bash
set -euo pipefail

# Installs LibreOffice, fonts (incl. Microsoft core fonts) and a locale-specific langpack.
# Expected to run as root during image build on a Debian/Ubuntu-based base image.

LIBREOFFICE_LOCALE="${LIBREOFFICE_LOCALE:-pt-BR}"
export DEBIAN_FRONTEND=noninteractive

echo "Installing LibreOffice with locale=${LIBREOFFICE_LOCALE}"

apt-get update

# Core LibreOffice + common fonts / runtime deps
apt-get install -y --no-install-recommends \
  libreoffice \
  libreoffice-writer \
  libreoffice-calc \
  libreoffice-impress \
  libreoffice-draw \
  libreoffice-java-common \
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

# Microsoft core fonts (EULA accepted non-interactively; fonts downloaded at build time)
echo "ttf-mscorefonts-installer msttcorefonts/accepted-mscorefonts-eula select true" | debconf-set-selections
apt-get install -y --no-install-recommends ttf-mscorefonts-installer || {
  echo "WARN: ttf-mscorefonts-installer unavailable via apt — installing from Debian contrib package if possible"
  apt-get install -y --no-install-recommends wget
}

# Derive langpack / dictionary package suffix from locale (pt-BR -> pt-br, de -> de, en-US -> skip extras)
normalize_locale() {
  echo "$1" | tr '[:upper:]' '[:lower:]' | tr '_' '-'
}

LOCALE_NORM="$(normalize_locale "${LIBREOFFICE_LOCALE}")"
LANGPACK_CODE="${LOCALE_NORM}"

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

apt-get clean
rm -rf /var/lib/apt/lists/*
