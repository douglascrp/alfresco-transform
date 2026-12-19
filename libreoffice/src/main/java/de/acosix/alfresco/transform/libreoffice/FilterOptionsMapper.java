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

import java.util.Collections;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

import org.eclipse.jetty.http.HttpStatus;
import org.jodconverter.core.document.DocumentFamily;
import org.jodconverter.core.document.DocumentFormat;

import de.acosix.alfresco.transform.base.RequestConstants;
import de.acosix.alfresco.transform.base.TransformationException;

/**
 * Maps Acosix / OnlyOffice-compatible transform options onto LibreOffice / JodConverter load and store properties.
 *
 * @author Acosix GmbH
 */
public final class FilterOptionsMapper
{

    private static final String APPLICATION_PDF = "application/pdf";

    private FilterOptionsMapper()
    {
        // NO-OP
    }

    public static Map<String, Object> buildStoreProperties(final DocumentFormat targetFormat, final DocumentFamily sourceFamily,
            final String sourceMimetype, final String targetMimetype, final Map<String, String> options)
    {
        Objects.requireNonNull(targetFormat, "targetFormat");
        Objects.requireNonNull(options, "options");

        final Map<String, Object> storeProperties = new HashMap<>();
        final Map<String, Object> base = targetFormat.getStoreProperties(sourceFamily);
        if (base != null)
        {
            storeProperties.putAll(base);
        }

        if (APPLICATION_PDF.equals(targetMimetype))
        {
            applyPdfOptions(storeProperties, options);
            if (isSpreadsheet(sourceFamily, sourceMimetype))
            {
                applySpreadsheetPdfOptions(storeProperties, options);
            }
        }
        else if (targetMimetype != null && targetMimetype.startsWith("image/"))
        {
            applyImageOptions(storeProperties, options);
        }
        else if ("text/csv".equals(targetMimetype) || "text/tab-separated-values".equals(targetMimetype))
        {
            applyCsvStoreOptions(storeProperties, targetMimetype, options);
        }

        return storeProperties;
    }

    public static Map<String, Object> buildLoadProperties(final DocumentFormat sourceFormat, final String sourceMimetype,
            final Map<String, String> options)
    {
        Objects.requireNonNull(options, "options");

        final Map<String, Object> loadProperties = new HashMap<>();
        if (sourceFormat != null && sourceFormat.getLoadProperties() != null)
        {
            loadProperties.putAll(sourceFormat.getLoadProperties());
        }

        // Always prefer safe defaults
        loadProperties.putIfAbsent("Hidden", true);
        loadProperties.putIfAbsent("ReadOnly", true);
        loadProperties.putIfAbsent("UpdateDocMode", 0); // NO_UPDATE

        if ("text/csv".equals(sourceMimetype) || "text/tab-separated-values".equals(sourceMimetype))
        {
            applyCsvLoadOptions(loadProperties, sourceMimetype, options);
        }

        final String encoding = options.get(RequestConstants.SOURCE_ENCODING);
        if (encoding != null && !encoding.isBlank())
        {
            // Text (encoded) filter uses FilterOptions "utf8" etc.; CharsetName is also accepted by some filters
            loadProperties.put("CharsetName", encoding.trim());
        }

        return Collections.unmodifiableMap(loadProperties);
    }

    private static void applyPdfOptions(final Map<String, Object> storeProperties, final Map<String, String> options)
    {
        final boolean pdfa = parseBoolean(options.get("pdfa"), false);
        if (pdfa)
        {
            // 1 = PDF/A-1b
            storeProperties.put("SelectPdfVersion", 1);
        }

        final Integer pageLimit = parsePositiveInteger(options.get("pageLimit"), "pageLimit");
        if (pageLimit != null)
        {
            storeProperties.put("PageRange", "1-" + pageLimit);
        }

        final String exportBookmarks = options.get("exportBookmarks");
        if (exportBookmarks != null && !exportBookmarks.isBlank())
        {
            storeProperties.put("ExportBookmarks", Boolean.parseBoolean(exportBookmarks));
        }
    }

    private static void applySpreadsheetPdfOptions(final Map<String, Object> storeProperties, final Map<String, String> options)
    {
        final String orientation = options.get("pdfOrientation");
        if (orientation != null && !orientation.isBlank())
        {
            final String value = orientation.trim().toLowerCase(Locale.ROOT);
            if (!"portrait".equals(value) && !"landscape".equals(value))
            {
                throw new TransformationException(HttpStatus.BAD_REQUEST_400, "pdfOrientation must be portrait or landscape");
            }
            // LibreOffice uses PaperOrientation in some filters; SinglePageSheets is more reliable for calc
        }

        final Integer scale = parsePositiveInteger(options.get("pdfScale"), "pdfScale");
        if (scale != null)
        {
            storeProperties.put("Scale", scale);
        }

        final Integer fitToWidth = parseNonNegativeInteger(options.get("pdfFitToWidth"), "pdfFitToWidth");
        if (fitToWidth != null)
        {
            storeProperties.put("FitToPagesWide", fitToWidth);
        }
        final Integer fitToHeight = parseNonNegativeInteger(options.get("pdfFitToHeight"), "pdfFitToHeight");
        if (fitToHeight != null)
        {
            storeProperties.put("FitToPagesTall", fitToHeight);
        }

        final String singlePageSheets = options.get("pdfSinglePageSheets");
        if (singlePageSheets != null && !singlePageSheets.isBlank())
        {
            storeProperties.put("SinglePageSheets", Boolean.parseBoolean(singlePageSheets));
        }
    }

    private static void applyImageOptions(final Map<String, Object> storeProperties, final Map<String, String> options)
    {
        final Integer width = parsePositiveInteger(options.get("resizeWidth"), "resizeWidth");
        final Integer height = parsePositiveInteger(options.get("resizeHeight"), "resizeHeight");
        if (width != null)
        {
            storeProperties.put("PixelWidth", width);
        }
        if (height != null)
        {
            storeProperties.put("PixelHeight", height);
        }
        // maintainAspectRatio is honored by LibreOffice export when only one dimension is set
    }

    private static void applyCsvLoadOptions(final Map<String, Object> loadProperties, final String sourceMimetype,
            final Map<String, String> options)
    {
        final String filterOptions = buildCsvFilterOptions(sourceMimetype, options);
        loadProperties.put("FilterOptions", filterOptions);
        loadProperties.putIfAbsent("FilterName", "Text - txt - csv (StarCalc)");
    }

    private static void applyCsvStoreOptions(final Map<String, Object> storeProperties, final String targetMimetype,
            final Map<String, String> options)
    {
        storeProperties.putIfAbsent("FilterName", "Text - txt - csv (StarCalc)");
        storeProperties.put("FilterOptions", buildCsvFilterOptions(targetMimetype, options));
    }

    private static String buildCsvFilterOptions(final String mimetype, final Map<String, String> options)
    {
        // Format: FieldSeparator,TextDelimiter,CharacterSetToken,... — JodConverter defaults use "44,34,0" / "9,34,0"
        final int delimiter;
        final String delimiterOption = options.get("csvDelimiter");
        if (delimiterOption == null || delimiterOption.isEmpty())
        {
            delimiter = "text/tab-separated-values".equals(mimetype) ? '\t' : ',';
        }
        else if (delimiterOption.length() == 1)
        {
            delimiter = delimiterOption.charAt(0);
        }
        else
        {
            throw new TransformationException(HttpStatus.BAD_REQUEST_400, "csvDelimiter can only be one character");
        }

        final String encoding = options.get(RequestConstants.SOURCE_ENCODING);
        final String charsetToken = encoding != null && !encoding.isBlank() ? encoding.trim() : "0";
        return delimiter + ",34," + charsetToken;
    }

    private static boolean isSpreadsheet(final DocumentFamily family, final String sourceMimetype)
    {
        if (family == DocumentFamily.SPREADSHEET)
        {
            return true;
        }
        return sourceMimetype != null && (sourceMimetype.contains("spreadsheet") || sourceMimetype.contains("excel")
                || "text/csv".equals(sourceMimetype) || "text/tab-separated-values".equals(sourceMimetype));
    }

    private static boolean parseBoolean(final String value, final boolean defaultValue)
    {
        if (value == null || value.isBlank())
        {
            return defaultValue;
        }
        return Boolean.parseBoolean(value);
    }

    private static Integer parsePositiveInteger(final String value, final String optionName)
    {
        if (value == null || value.isBlank())
        {
            return null;
        }
        if (!value.matches("^\\d+$"))
        {
            throw new TransformationException(HttpStatus.BAD_REQUEST_400, optionName + " must be a positive integer");
        }
        final int parsed = Integer.parseInt(value);
        if (parsed <= 0)
        {
            throw new TransformationException(HttpStatus.BAD_REQUEST_400, optionName + " must be a positive integer");
        }
        return parsed;
    }

    private static Integer parseNonNegativeInteger(final String value, final String optionName)
    {
        if (value == null || value.isBlank())
        {
            return null;
        }
        if (!value.matches("^\\d+$"))
        {
            throw new TransformationException(HttpStatus.BAD_REQUEST_400, optionName + " must be a non-negative integer");
        }
        return Integer.parseInt(value);
    }
}
