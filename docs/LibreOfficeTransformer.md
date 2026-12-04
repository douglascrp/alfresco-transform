# LibreOffice Transformer

## Overview

This transformer runs LibreOffice (`soffice`) locally inside the T-Engine container via [JodConverter](https://github.com/jodconverter/jodconverter) `jodconverter-local-lo` 4.4.x. A process pool converts Office / ODF / HTML / CSV documents without depending on an external DocumentServer.

It is designed to complement the [OnlyOffice transformer](./OnlyOfficeTransformer.md):

- LibreOffice default priority is `50` (same as Alfresco's LibreOffice engine)
- OnlyOffice stays at `45` for MS Office formats (preferred)
- LibreOffice wins on native ODF formats because OnlyOffice uses priority `55` for those routes

## Supported transformations

Parity with Alfresco's `libreoffice_engine_config.json` (192 source→target pairs), plus PNG/JPEG thumbnail exports.

Families registered as separate transformers:

- `LibreOfficeDocument`
- `LibreOfficeSpreadsheet`
- `LibreOfficePresentation`
- `LibreOfficeDrawing`

## Configuration properties

| Property | Default | Remarks |
| :--- | :--- | :--- |
| libreoffice.officeHome | `/opt/libreoffice` | Installation directory containing `program/soffice.bin` |
| libreoffice.portNumbers | `2002,2003` | UNO socket ports — one soffice process per port (pool size) |
| libreoffice.maxTasksPerProcess | `200` | Recycle each soffice process after N conversions |
| libreoffice.taskExecutionTimeout | `${application.default.transformTimeout}` | Max time for a single conversion |
| libreoffice.taskQueueTimeout | `30000` | Max time waiting for a free process |
| libreoffice.processTimeout | `${libreoffice.taskExecutionTimeout}` | Max time to start / connect to soffice |
| libreoffice.templateProfileDir | `acosix_default` | Profile template; `acosix_default` extracts a hardened `registrymodifications.xcu` |
| libreoffice.locale | `pt-BR` | Locale aligned with the language pack installed in the image |

Override any property with environment variables prefixed by `T_` (for example `T_libreoffice.locale=de`).

## Transform options

| Option | Applies to | Remarks |
| :--- | :--- | :--- |
| pdfa | PDF targets | Defaults to `true` (PDF/A-1b via `SelectPdfVersion`) |
| pageLimit | PDF targets | Exports pages `1..N` |
| exportBookmarks | PDF targets | Optional boolean |
| resizeWidth / resizeHeight / maintainAspectRatio | Image targets | Pixel dimensions for PNG/JPEG export |
| csvDelimiter | CSV/TSV | Single character; defaults depend on mimetype |
| pdfOrientation / pdfScale / pdfFitToWidth / pdfFitToHeight / pdfSinglePageSheets | Spreadsheet → PDF | LibreOffice Calc export hints |
| thumbnail / allowEnlargement | Image targets | Accepted for Alfresco doclib compatibility; effectively ignored |

## Docker image

The image installs:

- LibreOffice from distro packages
- Metric-compatible fonts (Liberation, DejaVu, Noto, Carlito, Caladea)
- **Microsoft core fonts** via `ttf-mscorefonts-installer` (EULA accepted non-interactively at image build time; fonts are downloaded during the build and are **not** redistributed in this Git repository)
- A language pack / dictionary derived from build-arg `LIBREOFFICE_LOCALE` (Maven property `libreoffice.locale`, default `pt-BR`)
- Matching OS locale generated at image build time (`pt-BR` → `pt_BR.UTF-8`) so `LANG` / `LC_ALL` work without `setlocale` warnings
- Writable `$HOME` for the `transformer` user (required by LibreOffice / dconf under `/var/lib/acosix-transformer/transformer`)

Example:

```bash
mvn -pl libreoffice -am package -Dlibreoffice.locale=pt-BR
```

```yaml
environment:
  - T_libreoffice.locale=pt-BR
  - T_libreoffice.officeHome=/opt/libreoffice
  - LANG=pt_BR.UTF-8
  - LC_ALL=pt_BR.UTF-8
```

## Security notes

The default user profile template enables:

- `BlockUntrustedRefererLinks=true` (mitigates blind SSRF via untrusted referers)
- `MacroSecurityLevel=3` and `DisableMacrosExecution=true`
- Link update mode set to never auto-update

Documents are opened read-only with `UpdateDocMode=NO_UPDATE`.

## Error mapping

| Condition | HTTP status |
| :--- | :--- |
| Task / conversion timeout | 408 |
| Pool busy / manager not running | 503 |
| Password-protected or invalid option / LibreOffice conversion error | 400 |
| Empty spreadsheet PDF export (UNO errCode 3088) | 200 with empty PDF fallback |
| Missing / empty output | 500 |
| Insufficient disk space | 507 |
