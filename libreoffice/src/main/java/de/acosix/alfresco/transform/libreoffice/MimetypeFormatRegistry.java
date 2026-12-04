/*
 * Copyright 2021 - 2026 Acosix GmbH
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package de.acosix.alfresco.transform.libreoffice;

import java.io.IOException;
import java.io.InputStream;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import org.jodconverter.core.document.DocumentFamily;
import org.jodconverter.core.document.DocumentFormat;
import org.jodconverter.core.document.DocumentFormatRegistry;
import org.jodconverter.core.document.JsonDocumentFormatRegistry;
import org.jodconverter.core.document.SimpleDocumentFormatRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Document format registry keyed primarily by Alfresco / ACS mimetypes, extending JodConverter's defaults with
 * aliases for formats that Alfresco names differently (or that are missing from the stock registry).
 *
 * @author Acosix GmbH
 */
public class MimetypeFormatRegistry implements DocumentFormatRegistry
{

    private static final Logger LOGGER = LoggerFactory.getLogger(MimetypeFormatRegistry.class);

    private final SimpleDocumentFormatRegistry delegate;

    private MimetypeFormatRegistry(final SimpleDocumentFormatRegistry delegate)
    {
        this.delegate = Objects.requireNonNull(delegate, "delegate");
    }

    public static MimetypeFormatRegistry createDefault()
    {
        try (InputStream in = DocumentFormatRegistry.class.getResourceAsStream("/document-formats.json"))
        {
            if (in == null)
            {
                throw new IllegalStateException("JodConverter document-formats.json not found on classpath");
            }
            final JsonDocumentFormatRegistry base = JsonDocumentFormatRegistry.create(in);
            final MimetypeFormatRegistry registry = new MimetypeFormatRegistry(base);
            registry.registerAlfrescoAliases();
            return registry;
        }
        catch (final IOException e)
        {
            throw new IllegalStateException("Failed to load JodConverter document format registry", e);
        }
    }

    public DocumentFormat requireByMimetype(final String mimetype)
    {
        final DocumentFormat format = this.getFormatByMediaType(mimetype);
        if (format == null)
        {
            throw new IllegalArgumentException("Unsupported mimetype for LibreOffice conversion: " + mimetype);
        }
        return format;
    }

    @Override
    public DocumentFormat getFormatByExtension(final String extension)
    {
        return this.delegate.getFormatByExtension(extension);
    }

    @Override
    public DocumentFormat getFormatByMediaType(final String mediaType)
    {
        return this.delegate.getFormatByMediaType(mediaType);
    }

    @Override
    public Set<DocumentFormat> getOutputFormats(final DocumentFamily documentFamily)
    {
        return this.delegate.getOutputFormats(documentFamily);
    }

    private void registerAlfrescoAliases()
    {
        // Alfresco uses application/rtf; JodConverter defaults to text/rtf
        this.aliasFromExisting("text/rtf", "application/rtf", "rtf");

        // Visio mimetypes differ between Alfresco and JodConverter stock registry
        this.aliasFromExisting("application/vnd-visio", "application/vnd.visio", "vsd");
        this.aliasFromExisting("application/vnd-ms-visio.drawing", "application/vnd.visio2013", "vsdx");

        // Macro-enabled / template variants share filters with their base OOXML / OLE counterparts
        this.aliasFromExisting("application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                "application/vnd.ms-word.document.macroenabled.12", "docm");
        this.aliasFromExisting("application/vnd.openxmlformats-officedocument.wordprocessingml.template",
                "application/vnd.ms-word.template.macroenabled.12", "dotm");

        this.aliasFromExisting("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                "application/vnd.ms-excel.sheet.macroenabled.12", "xlsm");
        this.aliasFromExisting("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                "application/vnd.ms-excel.sheet.binary.macroenabled.12", "xlsb");
        this.aliasFromExisting("application/vnd.openxmlformats-officedocument.spreadsheetml.template",
                "application/vnd.ms-excel.template.macroenabled.12", "xltm");

        this.aliasFromExisting("application/vnd.openxmlformats-officedocument.presentationml.presentation",
                "application/vnd.ms-powerpoint.presentation.macroenabled.12", "pptm");
        this.aliasFromExisting("application/vnd.openxmlformats-officedocument.presentationml.template",
                "application/vnd.ms-powerpoint.template.macroenabled.12", "potm");
        this.aliasFromExisting("application/vnd.openxmlformats-officedocument.presentationml.presentation",
                "application/vnd.ms-powerpoint.addin.macroenabled.12", "ppam");
        this.aliasFromExisting("application/vnd.openxmlformats-officedocument.presentationml.presentation",
                "application/vnd.ms-powerpoint.slide.macroenabled.12", "sldm");
        this.aliasFromExisting("application/vnd.openxmlformats-officedocument.presentationml.presentation",
                "application/vnd.ms-powerpoint.slideshow.macroenabled.12", "ppsm");
        this.aliasFromExisting("application/vnd.openxmlformats-officedocument.presentationml.presentation",
                "application/vnd.openxmlformats-officedocument.presentationml.slideshow", "ppsx");

        this.registerOrAlias("application/vnd.openxmlformats-officedocument.presentationml.slide", "sldx", DocumentFamily.PRESENTATION,
                "application/vnd.openxmlformats-officedocument.presentationml.presentation");

        this.aliasFromExisting("application/vnd.sun.xml.writer", "application/vnd.sun.xml.writer.template", "stw");
        this.aliasFromExisting("application/vnd.sun.xml.calc", "application/vnd.sun.xml.calc.template", "stc");
        this.aliasFromExisting("application/vnd.sun.xml.impress", "application/vnd.sun.xml.impress.template", "sti");

        // Treat XML / DITA as text for PDF export (LibreOffice Writer HTML/XML path)
        this.registerOrAlias("text/xml", "xml", DocumentFamily.TEXT, "text/html");
        this.registerOrAlias("application/dita+xml", "dita", DocumentFamily.TEXT, "text/html");

        // PNG / JPEG export filters for thumbnail support
        this.registerImageExport("image/png", "png", "writer_png_Export", "calc_png_Export", "impress_png_Export", "draw_png_Export");
        this.registerImageExport("image/jpeg", "jpg", "writer_jpg_Export", "calc_jpg_Export", "impress_jpg_Export", "draw_jpg_Export");

        LOGGER.debug("Registered Alfresco mimetype aliases in LibreOffice format registry");
    }

    private void aliasFromExisting(final String sourceMediaType, final String aliasMediaType, final String extension)
    {
        final DocumentFormat source = this.delegate.getFormatByMediaType(sourceMediaType);
        if (source == null)
        {
            LOGGER.warn("Cannot create alias {} — base format {} not found", aliasMediaType, sourceMediaType);
            return;
        }
        if (this.delegate.getFormatByMediaType(aliasMediaType) != null)
        {
            return;
        }

        final DocumentFormat.Builder builder = DocumentFormat.builder().from(source).mediaType(aliasMediaType).extension(extension)
                .name(source.getName() + " (" + aliasMediaType + ")");
        this.delegate.addFormat(builder.build());
    }

    private void registerOrAlias(final String mediaType, final String extension, final DocumentFamily family, final String baseMediaType)
    {
        if (this.delegate.getFormatByMediaType(mediaType) != null)
        {
            return;
        }
        final DocumentFormat base = this.delegate.getFormatByMediaType(baseMediaType);
        if (base != null)
        {
            this.aliasFromExisting(baseMediaType, mediaType, extension);
            return;
        }
        final DocumentFormat.Builder builder = DocumentFormat.builder().name(mediaType).mediaType(mediaType).extension(extension)
                .inputFamily(family);
        this.delegate.addFormat(builder.build());
    }

    private void registerImageExport(final String mediaType, final String extension, final String writerFilter, final String calcFilter,
            final String impressFilter, final String drawFilter)
    {
        if (this.delegate.getFormatByMediaType(mediaType) != null)
        {
            return;
        }

        final Map<DocumentFamily, Map<String, Object>> storeProps = new LinkedHashMap<>();
        storeProps.put(DocumentFamily.TEXT, Map.of("FilterName", writerFilter));
        storeProps.put(DocumentFamily.SPREADSHEET, Map.of("FilterName", calcFilter));
        storeProps.put(DocumentFamily.PRESENTATION, Map.of("FilterName", impressFilter));
        storeProps.put(DocumentFamily.DRAWING, Map.of("FilterName", drawFilter));

        final DocumentFormat.Builder builder = DocumentFormat.builder().name(mediaType).mediaType(mediaType).extension(extension);
        storeProps.forEach((family, props) -> props.forEach((k, v) -> builder.storeProperty(family, k, v)));
        this.delegate.addFormat(builder.build());
    }
}
