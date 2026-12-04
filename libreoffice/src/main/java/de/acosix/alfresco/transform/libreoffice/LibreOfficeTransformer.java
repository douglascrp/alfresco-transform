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
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.TimeoutException;

import org.eclipse.jetty.http.HttpStatus;
import org.jodconverter.core.document.DocumentFamily;
import org.jodconverter.core.document.DocumentFormat;
import org.jodconverter.core.office.OfficeException;
import org.jodconverter.core.office.OfficeManager;
import org.jodconverter.local.LocalConverter;
import org.jodconverter.local.office.PasswordProtectedException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import de.acosix.alfresco.transform.base.Context;
import de.acosix.alfresco.transform.base.SharedFileAccessException;
import de.acosix.alfresco.transform.base.TransformationException;
import de.acosix.alfresco.transform.base.TransformationLog;
import de.acosix.alfresco.transform.base.TransformationLog.MutableEntry;
import de.acosix.alfresco.transform.base.impl.AbstractTransformer;

/**
 * LibreOffice-backed transformer using JodConverter's local OfficeManager pool.
 *
 * @author Acosix GmbH
 */
public class LibreOfficeTransformer extends AbstractTransformer
{

    private static final Logger LOGGER = LoggerFactory.getLogger(LibreOfficeTransformer.class);

    /**
     * LibreOffice / UNO error code historically associated with empty Calc documents failing PDF export.
     */
    static final int EMPTY_SPREADSHEET_ERROR_CODE = 3088;

    private final OfficeManager officeManager;

    private final MimetypeFormatRegistry formatRegistry;

    public LibreOfficeTransformer(final String name, final Context context, final TransformationLog transformationLog,
            final OfficeManager officeManager, final MimetypeFormatRegistry formatRegistry)
    {
        super(name, context, transformationLog);
        this.officeManager = Objects.requireNonNull(officeManager, "officeManager");
        this.formatRegistry = Objects.requireNonNull(formatRegistry, "formatRegistry");
    }

    @Override
    protected void doTransform(final MutableEntry logEntry, final Path sourceFile, final String sourceMimetype, final Path targetFile,
            final String targetMimetype, final long timeout, final Map<String, String> options)
    {
        LOGGER.debug("Starting LibreOffice transformation of {} from {} to {} (timeout {} ms, options {})", sourceFile, sourceMimetype,
                targetMimetype, timeout, options);

        final DocumentFormat sourceFormat = this.formatRegistry.requireByMimetype(sourceMimetype);
        final DocumentFormat targetFormat = this.formatRegistry.requireByMimetype(targetMimetype);
        final DocumentFamily sourceFamily = sourceFormat.getInputFamily() != null ? sourceFormat.getInputFamily() : DocumentFamily.TEXT;

        final Map<String, Object> loadProperties = FilterOptionsMapper.buildLoadProperties(sourceFormat, sourceMimetype, options);
        final Map<String, Object> storeProperties = FilterOptionsMapper.buildStoreProperties(targetFormat, sourceFamily, sourceMimetype,
                targetMimetype, options);

        // Request timeout is enforced primarily by OfficeManager.taskExecutionTimeout; a non-positive
        // request timeout falls back to that manager-level limit.
        if (timeout < 0)
        {
            throw new TransformationException(HttpStatus.BAD_REQUEST_400, "Invalid transformation timeout");
        }

        logEntry.markStartOfTransformation();
        try
        {
            LocalConverter.builder() //
                    .officeManager(this.officeManager) //
                    .formatRegistry(this.formatRegistry) //
                    .loadProperties(loadProperties) //
                    .storeProperties(storeProperties) //
                    .build() //
                    .convert(sourceFile.toFile()) //
                    .as(sourceFormat) //
                    .to(targetFile.toFile()) //
                    .as(targetFormat) //
                    .execute();
        }
        catch (final OfficeException e)
        {
            this.handleOfficeException(e, sourceMimetype, targetMimetype, targetFile);
        }
        catch (final TransformationException e)
        {
            throw e;
        }
        catch (final RuntimeException e)
        {
            LOGGER.error("Unexpected failure converting {} to {}", sourceMimetype, targetMimetype, e);
            throw new TransformationException(HttpStatus.INTERNAL_SERVER_ERROR_500, "LibreOffice conversion failed: " + e.getMessage(), e);
        }
        finally
        {
            logEntry.markEndOfTransformation();
        }

        this.assertNonEmptyOutput(targetFile, sourceMimetype, targetMimetype);
        LOGGER.debug("Completed LibreOffice transformation from {} to {} (request timeout hint {} ms)", sourceMimetype, targetMimetype,
                timeout);
    }

    private void handleOfficeException(final OfficeException e, final String sourceMimetype, final String targetMimetype,
            final Path targetFile)
    {
        if (isTimeout(e))
        {
            LOGGER.info("LibreOffice conversion timed out from {} to {}", sourceMimetype, targetMimetype);
            throw new TransformationException(HttpStatus.REQUEST_TIMEOUT_408, "Transformation did not complete within the allowed timeout",
                    e);
        }
        if (isBusy(e))
        {
            LOGGER.warn("LibreOffice process pool busy converting {} to {}", sourceMimetype, targetMimetype);
            throw new TransformationException(HttpStatus.SERVICE_UNAVAILABLE_503, "LibreOffice converter is busy — try again later", e);
        }
        if (isPasswordProtected(e))
        {
            throw new TransformationException(HttpStatus.BAD_REQUEST_400, "Document is password protected", e);
        }
        if (isEmptySpreadsheetPdfFailure(e) && "application/pdf".equals(targetMimetype))
        {
            LOGGER.info("Empty spreadsheet PDF export failed (errCode {}); writing empty PDF fallback", EMPTY_SPREADSHEET_ERROR_CODE);
            writeEmptyPdf(targetFile);
            return;
        }
        if (isInsufficientStorage(e, targetFile))
        {
            throw new SharedFileAccessException(HttpStatus.INSUFFICIENT_STORAGE_507, "Insufficient space to store the conversion result",
                    e);
        }

        LOGGER.info("LibreOffice conversion failed from {} to {}: {}", sourceMimetype, targetMimetype, e.getMessage());
        throw new TransformationException(HttpStatus.BAD_REQUEST_400, "LibreOffice conversion failed: " + e.getMessage(), e);
    }

    private void assertNonEmptyOutput(final Path targetFile, final String sourceMimetype, final String targetMimetype)
    {
        try
        {
            if (!Files.exists(targetFile) || Files.size(targetFile) == 0L)
            {
                throw new TransformationException(HttpStatus.INTERNAL_SERVER_ERROR_500,
                        "LibreOffice failed to create an output file for " + sourceMimetype + " -> " + targetMimetype);
            }
        }
        catch (final IOException e)
        {
            throw new TransformationException(HttpStatus.INTERNAL_SERVER_ERROR_500, "Unable to verify LibreOffice output file", e);
        }
    }

    static boolean isTimeout(final Throwable throwable)
    {
        Throwable current = throwable;
        while (current != null)
        {
            if (current instanceof TimeoutException)
            {
                return true;
            }
            final String message = current.getMessage();
            if (message != null)
            {
                final String lower = message.toLowerCase(Locale.ROOT);
                if (lower.contains("timeout") || lower.contains("timed out") || lower.contains("did not complete within"))
                {
                    return true;
                }
            }
            current = current.getCause();
        }
        return false;
    }

    static boolean isBusy(final Throwable throwable)
    {
        Throwable current = throwable;
        while (current != null)
        {
            final String message = current.getMessage();
            if (message != null)
            {
                final String lower = message.toLowerCase(Locale.ROOT);
                if (lower.contains("no office manager") || lower.contains("queue") && lower.contains("timeout")
                        || lower.contains("currently stopped") || lower.contains("not started"))
                {
                    return true;
                }
            }
            current = current.getCause();
        }
        return false;
    }

    static boolean isPasswordProtected(final Throwable throwable)
    {
        Throwable current = throwable;
        while (current != null)
        {
            if (current instanceof PasswordProtectedException)
            {
                return true;
            }
            final String message = current.getMessage();
            if (message != null && message.toLowerCase(Locale.ROOT).contains("password"))
            {
                return true;
            }
            current = current.getCause();
        }
        return false;
    }

    static boolean isEmptySpreadsheetPdfFailure(final Throwable throwable)
    {
        Throwable current = throwable;
        while (current != null)
        {
            final String message = current.getMessage();
            if (message != null && (message.contains("errorCode: " + EMPTY_SPREADSHEET_ERROR_CODE)
                    || message.contains("errorCode:" + EMPTY_SPREADSHEET_ERROR_CODE)
                    || message.contains(String.valueOf(EMPTY_SPREADSHEET_ERROR_CODE))))
            {
                // Prefer explicit errCode match; also accept classic "could not store document" wording
                if (message.toLowerCase(Locale.ROOT).contains("could not store") || message.contains("errorCode"))
                {
                    return true;
                }
            }
            current = current.getCause();
        }
        return false;
    }

    private static boolean isInsufficientStorage(final Throwable throwable, final Path targetFile)
    {
        try
        {
            if (targetFile != null && targetFile.getParent() != null)
            {
                final long usable = Files.getFileStore(targetFile.getParent()).getUsableSpace();
                if (usable < 64L * 1024L)
                {
                    return true;
                }
            }
        }
        catch (final IOException ignore)
        {
            // fall through to message inspection
        }
        Throwable current = throwable;
        while (current != null)
        {
            if (current instanceof java.io.IOException)
            {
                final String message = current.getMessage();
                if (message != null)
                {
                    final String lower = message.toLowerCase(Locale.ROOT);
                    if (lower.contains("no space") || lower.contains("not enough space"))
                    {
                        return true;
                    }
                }
            }
            current = current.getCause();
        }
        return false;
    }

    static void writeEmptyPdf(final Path targetFile)
    {
        try (InputStream in = LibreOfficeTransformer.class.getClassLoader().getResourceAsStream("empty.pdf"))
        {
            if (in == null)
            {
                throw new TransformationException(HttpStatus.INTERNAL_SERVER_ERROR_500, "empty.pdf fallback resource is missing");
            }
            Files.copy(in, targetFile, StandardCopyOption.REPLACE_EXISTING);
        }
        catch (final TransformationException e)
        {
            throw e;
        }
        catch (final IOException e)
        {
            throw new TransformationException(HttpStatus.INTERNAL_SERVER_ERROR_500, "Failed to write empty PDF fallback", e);
        }
    }
}
