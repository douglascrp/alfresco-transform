# Alfresco Repository examples (LibreOffice T-Engine)

## `0200-acosix-libreoffice-alias.json`

ACS Community pipelines such as `officeToImageViaPdf` (used for Share `doclib` / `imgpreview` thumbnails) reference a transformer named exactly **`libreoffice`**.

This T-Engine does **not** register that name. It exposes four family transformers instead:

- `LibreOfficeDocument`
- `LibreOfficeSpreadsheet`
- `LibreOfficePresentation`
- `LibreOfficeDrawing`

When the official Alfresco LibreOffice engine is **not** deployed (`localTransform.libreoffice.url` empty) and only this Acosix engine is configured, the repository Local Transform registry never sees a step named `libreoffice`. Pipelines that depend on it are ignored (log: `step transforms ("libreoffice") do not exist`) and Share/renditions do not call the T-Engine.

### What the example does

The JSON defines a **repository-side** virtual transformer named `libreoffice` with `transformerFailover` pointing at the four Acosix names above, plus a `supportedSourceAndTargetList` aligned with Alfresco's LibreOffice routes. It does not run inside the T-Engine; it is loaded by the **Alfresco Repository**.

### How to deploy

1. Copy the file into the repository classpath, for example:

   `tomcat/shared/classes/alfresco/extension/transform/pipelines/0200-acosix-libreoffice-alias.json`

   Or mount the same path in Docker Compose.

2. Point the repo at this T-Engine, e.g.:

   ```properties
   local.transform.service.enabled=true
   localTransform.libreoffice.url=
   localTransform.acosix-libreoffice.url=http://transform-acosix-libreoffice:8080/
   ```

   (Any `localTransform.<name>.url` key works; the Acosix engine is discovered via `/transform/config`.)

3. Restart the repository (or wait for the Local Transform registry refresh) and confirm pipelines no longer warn about missing `libreoffice`.

See [LibreOffice Transformer](../../../docs/LibreOfficeTransformer.md#alfresco-repository-integration) for the full rationale.
