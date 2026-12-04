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

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import org.jodconverter.core.office.OfficeException;
import org.jodconverter.core.office.OfficeManager;
import org.jodconverter.local.office.LocalOfficeManager;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import de.acosix.alfresco.transform.base.Context;

/**
 * Creates, starts and stops the JodConverter {@link OfficeManager} based on {@code libreoffice.*} properties.
 *
 * @author Acosix GmbH
 */
public class OfficeManagerLifecycle
{

    private static final Logger LOGGER = LoggerFactory.getLogger(OfficeManagerLifecycle.class);

    private final OfficeManager officeManager;

    private final String locale;

    private final MimetypeFormatRegistry formatRegistry;

    public OfficeManagerLifecycle(final Context context)
    {
        Objects.requireNonNull(context, "context");

        final String officeHome = context.getStringProperty("libreoffice.officeHome", "/opt/libreoffice");
        final String portNumbersRaw = context.getStringProperty("libreoffice.portNumbers", "2002,2003");
        final int maxTasksPerProcess = context.getIntegerProperty("libreoffice.maxTasksPerProcess", 200, 1, Integer.MAX_VALUE);
        final long taskExecutionTimeout = context.getLongProperty("libreoffice.taskExecutionTimeout",
                context.getLongProperty("application.default.transformTimeout", 900000, 1, Long.MAX_VALUE), 1, Long.MAX_VALUE);
        final long taskQueueTimeout = context.getLongProperty("libreoffice.taskQueueTimeout", 30000, 1, Long.MAX_VALUE);
        final long processTimeout = context.getLongProperty("libreoffice.processTimeout", taskExecutionTimeout, 1, Long.MAX_VALUE);
        final String templateProfileDir = context.getStringProperty("libreoffice.templateProfileDir", ProfileTemplate.DEFAULT_MARKER);
        this.locale = context.getStringProperty("libreoffice.locale", "pt-BR");

        if (!Files.isDirectory(Path.of(officeHome)))
        {
            throw new IllegalStateException("libreoffice.officeHome does not exist or is not a directory: " + officeHome);
        }

        final int[] portNumbers = parsePortNumbers(portNumbersRaw);
        final Path profileDir = ProfileTemplate.resolve(context, templateProfileDir);
        final Path workingDir = context.createTempFileSubDirectory("libreoffice-jod");

        final LocalOfficeManager.Builder builder = LocalOfficeManager.builder() //
                .officeHome(officeHome) //
                .portNumbers(portNumbers) //
                .maxTasksPerProcess(maxTasksPerProcess) //
                .taskExecutionTimeout(taskExecutionTimeout) //
                .taskQueueTimeout(taskQueueTimeout) //
                .processTimeout(processTimeout) //
                .workingDir(workingDir.toFile());

        if (profileDir != null)
        {
            builder.templateProfileDir(profileDir.toFile());
        }

        this.officeManager = builder.build();
        this.formatRegistry = MimetypeFormatRegistry.createDefault();

        try
        {
            LOGGER.info("Starting LibreOffice OfficeManager (home={}, ports={}, maxTasksPerProcess={}, locale={})", officeHome,
                    portNumbersRaw, maxTasksPerProcess, this.locale);
            this.officeManager.start();
        }
        catch (final OfficeException e)
        {
            throw new IllegalStateException("Failed to start LibreOffice OfficeManager", e);
        }
    }

    public OfficeManager getOfficeManager()
    {
        return this.officeManager;
    }

    public MimetypeFormatRegistry getFormatRegistry()
    {
        return this.formatRegistry;
    }

    public String getLocale()
    {
        return this.locale;
    }

    public void stop()
    {
        if (this.officeManager != null && this.officeManager.isRunning())
        {
            try
            {
                LOGGER.info("Stopping LibreOffice OfficeManager");
                this.officeManager.stop();
            }
            catch (final OfficeException e)
            {
                LOGGER.warn("Error while stopping LibreOffice OfficeManager", e);
            }
        }
    }

    private static int[] parsePortNumbers(final String portNumbersRaw)
    {
        final String[] tokens = portNumbersRaw.split(",");
        final List<Integer> ports = new ArrayList<>();
        for (final String token : tokens)
        {
            final String trimmed = token.trim();
            if (trimmed.isEmpty())
            {
                continue;
            }
            if (!trimmed.matches("^\\d+$"))
            {
                throw new IllegalStateException("Invalid libreoffice.portNumbers entry: " + trimmed);
            }
            final int port = Integer.parseInt(trimmed);
            if (port < 1 || port > 65535)
            {
                throw new IllegalStateException("libreoffice.portNumbers entry out of range: " + port);
            }
            ports.add(port);
        }
        if (ports.isEmpty())
        {
            throw new IllegalStateException("libreoffice.portNumbers must contain at least one port");
        }
        return ports.stream().mapToInt(Integer::intValue).toArray();
    }
}
